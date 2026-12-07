package com.smartvolume.pro.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import androidx.core.content.ContextCompat
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

class OfflineVoiceEngine(private val context: Context) {

    private val appCtx = context.applicationContext
    private val isRunning = AtomicBoolean(false)
    private val isPaused = AtomicBoolean(false)

    @Volatile
    private var model: Model? = null

    @Volatile
    private var audioRecord: AudioRecord? = null

    @Volatile
    private var workerThread: Thread? = null

    private val arbiter = VoiceAudioArbiter(
        context = appCtx,
        onPauseVosk = { paused -> setPaused(paused) },
        onOnlineQuery = { query -> dispatchOnlineQuery(query) }
    )

    init {
        VoiceSessionBridge.arbiter = arbiter
    }

    fun start() {
        if (!SettingsStore.voiceAssistantEnabled) {
            SettingsStore.voiceEngineStatus = AppStrings.tr("Выключен", "Disabled")
            return
        }

        if (ContextCompat.checkSelfPermission(appCtx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            SettingsStore.voiceEngineStatus = AppStrings.tr("Нет разрешения на микрофон!", "Microphone permission required!")
            AppLog.w("VOICE", "Ожидание разрешения RECORD_AUDIO")
            return
        }

        isPaused.set(false)
        VoiceSessionBridge.arbiter = arbiter
        arbiter.start()

        val currentThread = workerThread
        if (isRunning.get() && currentThread != null && currentThread.isAlive) {
            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Слушаю: жду «${SettingsStore.wakeWord}»",
                "Listening: waiting for \"${SettingsStore.wakeWord}\""
            )
            return
        }

        stopWorkerOnly()
        isRunning.set(true)

        workerThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            runCaptureLoop()
        }, "SmartDrive-Vosk-Mic").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        isRunning.set(false)
        isPaused.set(true)
        arbiter.stop()
        stopWorkerOnly()
        SettingsStore.voiceEngineStatus = AppStrings.tr("Остановлен", "Stopped")
    }

    fun setPaused(paused: Boolean) {
        isPaused.set(paused)
        val rec = audioRecord ?: return
        try {
            if (paused) {
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
            } else if (isRunning.get() && rec.state == AudioRecord.STATE_INITIALIZED) {
                if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    rec.startRecording()
                }
            }
        } catch (t: Throwable) {
            AppLog.w("VOICE", "Ошибка переключения паузы микрофона: ${t.message}")
        }
    }

    private fun stopWorkerOnly() {
        try {
            audioRecord?.let { rec ->
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
                rec.release()
            }
        } catch (_: Throwable) { }
        audioRecord = null

        try {
            workerThread?.interrupt()
        } catch (_: Throwable) { }
        workerThread = null
    }

    @SuppressLint("MissingPermission")
    private fun runCaptureLoop() {
        var recognizer: Recognizer? = null
        try {
            if (model == null) {
                SettingsStore.voiceEngineStatus = AppStrings.tr(
                    "Загрузка голосовой модели...",
                    "Loading voice model..."
                )
                AppLog.i("VOICE", "Инициализация офлайн-модели Vosk...")
                val modelDir = resolveOrUnpackModelDir()
                if (modelDir == null) {
                    SettingsStore.voiceEngineStatus = AppStrings.tr(
                        "Голосовая модель не найдена",
                        "Voice model not found"
                    )
                    AppLog.e("VOICE", "Не найдена офлайн-модель Vosk в assets/filesDir")
                    isRunning.set(false)
                    return
                }
                model = Model(modelDir.absolutePath)
                AppLog.i("VOICE", "Модель Vosk загружена: ${modelDir.name}")
            }

            if (!isRunning.get()) return

            val sampleRate = 16000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)
            val bufferSize = minBuf * 2

            val rec = createBestAudioRecord(sampleRate, bufferSize)
            if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) {
                SettingsStore.voiceEngineStatus = AppStrings.tr(
                    "Микрофон занят или недоступен",
                    "Microphone busy or unavailable"
                )
                AppLog.e("VOICE", "Не удалось инициализировать AudioRecord")
                isRunning.set(false)
                return
            }

            audioRecord = rec
            recognizer = Recognizer(model, sampleRate.toFloat())

            if (!isPaused.get()) {
                rec.startRecording()
            }

            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Микрофон активен — жду «${SettingsStore.wakeWord}»",
                "Mic active — waiting for \"${SettingsStore.wakeWord}\""
            )
            AppLog.i("VOICE", "Микрофон запущен (16 kHz, wakeWord='${SettingsStore.wakeWord}')")

            val buffer = ShortArray(2048)
            while (isRunning.get() && !Thread.currentThread().isInterrupted) {
                if (isPaused.get()) {
                    Thread.sleep(60L)
                    continue
                }

                if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    runCatching { rec.startRecording() }
                    Thread.sleep(40L)
                    continue
                }

                val read = rec.read(buffer, 0, buffer.size)
                if (read > 0) {
                    if (recognizer.acceptWaveForm(buffer, read)) {
                        val text = extractJsonField(recognizer.result, "text")
                        if (text.isNotBlank()) {
                            AppLog.i("VOICE", "Распознано: $text")
                            arbiter.onVoskHypothesis(text, isFinal = true)
                        }
                    } else {
                        val partial = extractJsonField(recognizer.partialResult, "partial")
                        if (partial.isNotBlank()) {
                            arbiter.onVoskHypothesis(partial, isFinal = false)
                        }
                    }
                } else {
                    Thread.sleep(25L)
                }
            }
        } catch (_: InterruptedException) {
            // Штатная остановка потока
        } catch (t: Throwable) {
            AppLog.e("VOICE", "Ошибка голосового потока: ${t.message}")
            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Ошибка микрофона: ${t.message ?: "сбой"}",
                "Mic error: ${t.message ?: "failure"}"
            )
        } finally {
            isRunning.set(false)
            runCatching { recognizer?.close() }
            runCatching {
                audioRecord?.let {
                    if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) it.stop()
                    it.release()
                }
            }
            audioRecord = null
        }
    }

    @SuppressLint("MissingPermission")
    private fun createBestAudioRecord(sampleRate: Int, bufferSize: Int): AudioRecord? {
        val sources = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.DEFAULT
        )
        for (src in sources) {
            try {
                val candidate = AudioRecord(
                    src,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
                if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                    AppLog.i("VOICE", "Выбран аудиовход AudioSource=$src")
                    return candidate
                }
                candidate.release()
            } catch (t: Throwable) {
                AppLog.w("VOICE", "AudioSource=$src недоступен: ${t.message}")
            }
        }
        return null
    }

    private fun extractJsonField(json: String?, key: String): String {
        if (json.isNullOrBlank()) return ""
        return try {
            JSONObject(json).optString(key, "").trim()
        } catch (_: Throwable) {
            ""
        }
    }

    private fun resolveOrUnpackModelDir(): File? {
        findValidVoskDir(appCtx.filesDir)?.let { return it }

        // Ищем распакованную модель в assets и копируем в filesDir
        val rootAssets = runCatching { appCtx.assets.list("") }.getOrNull().orEmpty()
        for (entry in rootAssets) {
            if (entry.contains("vosk", ignoreCase = true) || entry.contains("model", ignoreCase = true)) {
                val targetDir = File(appCtx.filesDir, entry)
                if (copyAssetFolder(entry, targetDir)) {
                    findValidVoskDir(targetDir)?.let { return it }
                }
            }
        }
        return null
    }

    private fun findValidVoskDir(dir: File): File? {
        if (!dir.exists() || !dir.isDirectory) return null
        val hasConf = File(dir, "conf/mfcc.conf").exists() || File(dir, "conf/model.conf").exists()
        val hasAm = File(dir, "am/final.mdl").exists() || File(dir, "final.mdl").exists()
        if (hasConf || hasAm) return dir

        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                findValidVoskDir(child)?.let { return it }
            }
        }
        return null
    }

    private fun copyAssetFolder(assetPath: String, destDir: File): Boolean {
        return try {
            val children = appCtx.assets.list(assetPath) ?: return false
            if (children.isEmpty()) {
                destDir.parentFile?.mkdirs()
                appCtx.assets.open(assetPath).use { input ->
                    FileOutputStream(destDir).use { output ->
                        input.copyTo(output)
                    }
                }
            } else {
                destDir.mkdirs()
                for (child in children) {
                    copyAssetFolder("$assetPath/$child", File(destDir, child))
                }
            }
            true
        } catch (t: Throwable) {
            AppLog.w("VOICE", "Ошибка распаковки $assetPath: ${t.message}")
            false
        }
    }

    private fun dispatchOnlineQuery(query: String) {
        AppLog.i("VOICE", "Онлайн-запрос: $query")
        runCatching {
            val cls = Class.forName("com.smartvolume.pro.voice.OnlineAssistantHelper")
            val method = cls.methods.firstOrNull { it.name == "ask" || it.name == "handleQuery" }
            if (method != null) {
                val instance = runCatching { cls.getField("INSTANCE").get(null) }.getOrNull()
                if (method.parameterCount == 2) {
                    method.invoke(instance, appCtx, query)
                } else if (method.parameterCount == 1) {
                    method.invoke(instance, query)
                }
            }
        }
    }
}
