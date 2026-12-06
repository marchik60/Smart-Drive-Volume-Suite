package com.smartvolume.pro.voice

import android.content.Context
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import org.vosk.Model
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

object WakeWordModelManager {

    private const val RU_MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-ru-0.22.zip"
    private const val EN_MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"

    @Volatile
    private var isDownloading = false

    fun getModelDir(context: Context): File {
        val langTag = if (AppStrings.isEnglish()) "en" else "ru"
        return File(context.filesDir, "vosk-model-$langTag")
    }

    fun isModelReady(context: Context): Boolean {
        val dir = getModelDir(context)
        return dir.exists() && dir.isDirectory && (dir.listFiles()?.isNotEmpty() == true)
    }

    fun loadOrDownloadModel(
        context: Context,
        onReady: (Model) -> Unit,
        onStatus: (String) -> Unit
    ) {
        val targetDir = getModelDir(context)
        if (isModelReady(context)) {
            thread(name = "VoskModelLoader") {
                try {
                    onStatus(AppStrings.tr("Загрузка голосовой модели...", "Loading voice model..."))
                    val model = Model(targetDir.absolutePath)
                    onReady(model)
                } catch (e: Exception) {
                    AppLog.e("VOSK", "Ошибка загрузки модели: ${e.message}")
                    targetDir.deleteRecursively()
                    onStatus(AppStrings.tr("Ошибка модели речи", "Speech model error"))
                }
            }
            return
        }

        if (isDownloading) return
        if (!OfflineVoiceEngine.isInternetAvailable(context)) {
            onStatus(
                AppStrings.tr(
                    "Нет интернета для загрузки офлайн-базы имени",
                    "No internet to download offline wake-word base"
                )
            )
            return
        }

        isDownloading = true
        thread(name = "VoskModelDownloader") {
            val zipFile = File(context.cacheDir, "vosk_model_temp.zip")
            val extractTempDir = File(context.cacheDir, "vosk_extract_temp")
            try {
                onStatus(AppStrings.tr("Скачивание базы голоса (45 МБ)...", "Downloading voice base (45 MB)..."))
                AppLog.i("VOSK", "Начинаем загрузку офлайн-модели распознавания...")

                val urlStr = if (AppStrings.isEnglish()) EN_MODEL_URL else RU_MODEL_URL
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 15000
                    instanceFollowRedirects = true
                }
                if (conn.responseCode != 200) {
                    throw IllegalStateException("HTTP ${conn.responseCode}")
                }

                BufferedInputStream(conn.inputStream).use { input ->
                    FileOutputStream(zipFile).use { output ->
                        val buf = ByteArray(8192)
                        var len: Int
                        while (input.read(buf).also { len = it } != -1) {
                            output.write(buf, 0, len)
                        }
                    }
                }
                conn.disconnect()

                onStatus(AppStrings.tr("Распаковка голосовой базы...", "Unpacking voice base..."))
                if (extractTempDir.exists()) extractTempDir.deleteRecursively()
                extractTempDir.mkdirs()
                val canonicalRoot = extractTempDir.canonicalPath + File.separator

                ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val outFile = File(extractTempDir, entry.name)
                        if (!outFile.canonicalPath.startsWith(canonicalRoot)) {
                            throw SecurityException("Invalid zip entry path")
                        }
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos ->
                                zis.copyTo(fos)
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }

                val unpackedRoot = extractTempDir.listFiles()?.firstOrNull { it.isDirectory }
                    ?: throw IllegalStateException("Empty zip archive")

                if (targetDir.exists()) targetDir.deleteRecursively()
                unpackedRoot.renameTo(targetDir)

                AppLog.i("VOSK", "Офлайн-модель успешно установлена")
                onStatus(AppStrings.tr("Запуск прослушивания...", "Starting listener..."))
                val model = Model(targetDir.absolutePath)
                onReady(model)
            } catch (e: Exception) {
                AppLog.e("VOSK", "Ошибка скачивания модели: ${e.message}")
                SettingsStore.voiceEngineStatus = AppStrings.tr("Ошибка загрузки базы", "Model download failed")
            } finally {
                isDownloading = false
                try { zipFile.delete() } catch (_: Exception) { }
                try { extractTempDir.deleteRecursively() } catch (_: Exception) { }
            }
        }
    }
}
