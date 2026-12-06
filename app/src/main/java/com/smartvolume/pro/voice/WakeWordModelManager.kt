package com.smartvolume.pro.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream

class WakewordModelManager(private val context: Context) {

    companion object {
        private const val MODELS_ROOT_DIR = "vosk_models"
        private const val MODEL_RU_NAME = "vosk-model-small-ru-0.22"
        private const val MODEL_EN_NAME = "vosk-model-small-en-us-0.15"
        private const val MODEL_RU_URL = "https://alphacephei.com/vosk/models/vosk-model-small-ru-0.22.zip"
        private const val MODEL_EN_URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"

        private val executor = Executors.newSingleThreadExecutor()
        private val isDownloading = AtomicBoolean(false)

        fun isModelReady(
            context: Context,
            localeTag: String = SettingsStore.resolveVoiceLocaleTag()
        ): Boolean = WakewordModelManager(context).isModelReady(localeTag)

        fun getModelDir(
            context: Context,
            localeTag: String = SettingsStore.resolveVoiceLocaleTag()
        ): File? = WakewordModelManager(context).getModelDir(localeTag)

        fun ensureModel(
            context: Context,
            localeTag: String = SettingsStore.resolveVoiceLocaleTag(),
            onStatus: ((String) -> Unit)? = null,
            onReady: (File?) -> Unit
        ) {
            WakewordModelManager(context).ensureModel(localeTag, onStatus, onReady)
        }

        fun getOrDownloadModelSync(
            context: Context,
            localeTag: String = SettingsStore.resolveVoiceLocaleTag(),
            onStatus: ((String) -> Unit)? = null
        ): File? = WakewordModelManager(context).getOrDownloadModelSync(localeTag, onStatus)
    }

    private val appCtx = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var cancelled = false

    fun isModelReady(localeTag: String = SettingsStore.resolveVoiceLocaleTag()): Boolean {
        return getModelDir(localeTag) != null
    }

    fun getModelDir(localeTag: String = SettingsStore.resolveVoiceLocaleTag()): File? {
        val spec = resolveModelSpec(localeTag)
        val dir = File(File(appCtx.filesDir, MODELS_ROOT_DIR), spec.folderName)
        return if (isValidVoskModelDir(dir)) dir else null
    }

    fun ensureModel(
        localeTag: String = SettingsStore.resolveVoiceLocaleTag(),
        onStatus: ((String) -> Unit)? = null,
        onReady: (File?) -> Unit
    ) {
        cancelled = false
        val existing = getModelDir(localeTag)
        if (existing != null) {
            mainHandler.post { onReady(existing) }
            return
        }

        if (!isInternetAvailable(appCtx)) {
            val msg = AppStrings.tr(
                "Нет интернета для загрузки голосовой модели",
                "No internet to download voice model"
            )
            SettingsStore.voiceEngineStatus = msg
            mainHandler.post {
                onStatus?.invoke(msg)
                onReady(null)
            }
            return
        }

        executor.execute {
            val readyDir = getOrDownloadModelSync(localeTag, onStatus)
            if (!cancelled) {
                mainHandler.post { onReady(readyDir) }
            }
        }
    }

    fun getOrDownloadModelSync(
        localeTag: String = SettingsStore.resolveVoiceLocaleTag(),
        onStatus: ((String) -> Unit)? = null
    ): File? {
        getModelDir(localeTag)?.let { return it }

        if (!isInternetAvailable(appCtx)) {
            val msg = AppStrings.tr(
                "Нет сети для загрузки офлайн-модели речи",
                "Offline: cannot download speech model"
            )
            SettingsStore.voiceEngineStatus = msg
            notifyStatus(onStatus, msg)
            return null
        }

        if (!isDownloading.compareAndSet(false, true)) {
            return getModelDir(localeTag)
        }

        val spec = resolveModelSpec(localeTag)
        val modelsRoot = File(appCtx.filesDir, MODELS_ROOT_DIR).apply { mkdirs() }
        val targetDir = File(modelsRoot, spec.folderName)
        val tempZip = File(appCtx.cacheDir, "${spec.folderName}.zip.tmp")
        val tempExtractDir = File(appCtx.cacheDir, "${spec.folderName}_extract")

        return try {
            val startMsg = AppStrings.tr(
                "Загрузка офлайн-модели голоса (${spec.shortLabel})...",
                "Downloading offline voice model (${spec.shortLabel})..."
            )
            SettingsStore.voiceEngineStatus = startMsg
            notifyStatus(onStatus, startMsg)
            AppLog.i("VOSK", "Скачивание модели ${spec.url}")

            downloadFile(spec.url, tempZip) { pct ->
                if (!cancelled) {
                    val progressMsg = AppStrings.tr(
                        "Загрузка голосовой модели: $pct%",
                        "Downloading voice model: $pct%"
                    )
                    SettingsStore.voiceEngineStatus = progressMsg
                    notifyStatus(onStatus, progressMsg)
                }
            }

            if (cancelled) return null

            val unpackMsg = AppStrings.tr(
                "Распаковка голосовой модели...",
                "Unpacking voice model..."
            )
            SettingsStore.voiceEngineStatus = unpackMsg
            notifyStatus(onStatus, unpackMsg)

            if (tempExtractDir.exists()) tempExtractDir.deleteRecursively()
            tempExtractDir.mkdirs()

            unzipSafely(tempZip, tempExtractDir)

            val extractedModelFolder = findModelFolderInside(tempExtractDir, spec.folderName)
            if (extractedModelFolder == null || !isValidVoskModelDir(extractedModelFolder)) {
                AppLog.e("VOSK", "Архив модели повреждён или имеет неверную структуру")
                return null
            }

            if (targetDir.exists()) targetDir.deleteRecursively()
            if (!extractedModelFolder.renameTo(targetDir)) {
                extractedModelFolder.copyRecursively(targetDir, overwrite = true)
            }

            if (isValidVoskModelDir(targetDir)) {
                AppLog.i("VOSK", "Офлайн-модель голоса готова: ${targetDir.absolutePath}")
                targetDir
            } else {
                null
            }
        } catch (e: Exception) {
            AppLog.e("VOSK", "Ошибка загрузки голосовой модели: ${e.message}", e)
            val errMsg = AppStrings.tr(
                "Ошибка загрузки модели, работаю через системный голос",
                "Model download failed, using system speech recognizer"
            )
            SettingsStore.voiceEngineStatus = errMsg
            notifyStatus(onStatus, errMsg)
            null
        } finally {
            runCatching { tempZip.delete() }
            runCatching { tempExtractDir.deleteRecursively() }
            isDownloading.set(false)
        }
    }

    fun cancel() {
        cancelled = true
    }

    fun release() {
        cancelled = true
    }

    private fun notifyStatus(onStatus: ((String) -> Unit)?, msg: String) {
        if (onStatus != null) {
            mainHandler.post { onStatus(msg) }
        }
    }

    private data class ModelSpec(
        val folderName: String,
        val url: String,
        val shortLabel: String
    )

    private fun resolveModelSpec(localeTag: String): ModelSpec {
        val isRu = localeTag.lowercase(Locale.ROOT).startsWith("ru")
        return if (isRu) {
            ModelSpec(MODEL_RU_NAME, MODEL_RU_URL, "RU 45 МБ")
        } else {
            ModelSpec(MODEL_EN_NAME, MODEL_EN_URL, "EN 40 MB")
        }
    }

    private fun isValidVoskModelDir(dir: File): Boolean {
        if (!dir.exists() || !dir.isDirectory) return false
        val hasConf = File(dir, "conf").isDirectory
        val hasAmOrFinal = File(dir, "am").isDirectory || File(dir, "final.mdl").exists()
        val hasGraph = File(dir, "graph").isDirectory
        return hasConf && (hasAmOrFinal || hasGraph)
    }

    private fun findModelFolderInside(root: File, expectedName: String): File? {
        val direct = File(root, expectedName)
        if (isValidVoskModelDir(direct)) return direct
        if (isValidVoskModelDir(root)) return root
        return root.listFiles()?.firstOrNull { it.isDirectory && isValidVoskModelDir(it) }
    }

    private fun downloadFile(urlStr: String, destFile: File, onProgress: (Int) -> Unit) {
        var currentUrl = urlStr
        var redirects = 0
        var conn: HttpURLConnection? = null

        try {
            while (redirects < 5) {
                conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "SmartDriveSuite/2.0")
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location") ?: break
                    conn.disconnect()
                    currentUrl = location
                    redirects++
                } else {
                    break
                }
            }

            val activeConn = conn ?: throw IllegalStateException("No HTTP connection")
            if (activeConn.responseCode !in 200..299) {
                throw IllegalStateException("HTTP ${activeConn.responseCode}")
            }

            val totalBytes = activeConn.contentLengthLong
            var downloaded = 0L
            var lastReportedPct = -1

            BufferedInputStream(activeConn.inputStream).use { input ->
                FileOutputStream(destFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (!cancelled) {
                        val count = input.read(buffer)
                        if (count == -1) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        if (totalBytes > 0) {
                            val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            if (pct >= lastReportedPct + 5 || pct == 100) {
                                lastReportedPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                    output.flush()
                }
            }
        } finally {
            conn?.disconnect()
        }
    }

    private fun unzipSafely(zipFile: File, targetDir: File) {
        val canonicalTarget = targetDir.canonicalPath + File.separator
        ZipInputStream(BufferedInputStream(zipFile.inputStream())).use { zis ->
            var entry = zis.nextEntry
            val buffer = ByteArray(8192)
            while (entry != null && !cancelled) {
                val outFile = File(targetDir, entry.name)
                val canonicalOut = outFile.canonicalPath
                if (!canonicalOut.startsWith(canonicalTarget)) {
                    throw SecurityException("Blocked unsafe zip entry: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        while (true) {
                            val len = zis.read(buffer)
                            if (len == -1) break
                            fos.write(buffer, 0, len)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }
}
