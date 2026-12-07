package com.smartvolume.pro.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Process
import androidx.core.content.ContextCompat
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.service.ProDriveFeaturesManager
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream

class OfflineVoiceEngine(private val context: Context) {

    companion object {
        private const val MODEL_URL_RU = "https://alphacephei.com/vosk/models/vosk-model-small-ru-0.22.zip"
        private const val MODEL_URL_EN = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
    }

    private data class VoskParsedResult(
        val text: String,
        val minConfidence: Float,
        val avgConfidence: Float,
        val lowestWord: String,
        val confidentPrefix: String
    )

    private val appCtx = context.applicationContext
    private val isRunning = AtomicBoolean(false)
    private val isPaused = AtomicBoolean(false)
    private val isPreparingModel = AtomicBoolean(false)

    @Volatile
    private var model: Model? = null

    @Volatile
    private var loadedLangKey: String? = null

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

        val targetLang = resolveTargetLangKey()
        val currentThread = workerThread

        if (isRunning.get() && isPreparingModel.get() && currentThread != null && currentThread.isAlive) {
            return
        }

        if (isRunning.get() && currentThread != null && currentThread.isAlive && loadedLangKey == targetLang && audioRecord != null) {
            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Микрофон активен — жду «${SettingsStore.wakeWord}»",
                "Mic active — waiting for \"${SettingsStore.wakeWord}\""
            )
            return
        }

        stopWorkerOnly()
        isRunning.set(true)

        workerThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            runCaptureLoop(targetLang)
        }, "SmartDrive-Vosk-Mic").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        isRunning.set(false)
        isPaused.set(true)
        if (SettingsStore.isInspectorRecordingNow) {
            ProDriveFeaturesManager.stopInspectorRecording()
        }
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

    private fun resolveTargetLangKey(): String {
        val tag = SettingsStore.resolveVoiceLocaleTag()
        return if (tag.startsWith("ru", ignoreCase = true)) "ru" else "en"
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
    private fun runCaptureLoop(targetLang: String) {
        var recognizer: Recognizer? = null
        try {
            if (model == null || loadedLangKey != targetLang) {
                isPreparingModel.set(true)
                try {
                    runCatching { model?.close() }
                    model = null
                    loadedLangKey = null

                    SettingsStore.voiceEngineStatus = AppStrings.tr(
                        "Проверка голосовой модели ($targetLang)...",
                        "Checking voice model ($targetLang)..."
                    )
                    AppLog.i("VOICE", "Поиск или загрузка офлайн-модели Vosk ($targetLang)...")

                    val modelDir = ensureModelAvailable(targetLang)
                    if (modelDir == null) {
                        if (isRunning.get()) {
                            SettingsStore.voiceEngineStatus = AppStrings.tr(
                                "Не удалось скачать модель (проверьте интернет)",
                                "Model download failed (check internet)"
                            )
                            AppLog.e("VOICE", "Не удалось получить офлайн-модель Vosk ($targetLang)")
                        }
                        isRunning.set(false)
                        return
                    }

                    if (!isRunning.get()) return

                    SettingsStore.voiceEngineStatus = AppStrings.tr(
                        "Загрузка модели в память...",
                        "Loading voice model..."
                    )
                    model = Model(modelDir.absolutePath)
                    loadedLangKey = targetLang
                    AppLog.i("VOICE", "Модель Vosk загружена: ${modelDir.name}")
                } finally {
                    isPreparingModel.set(false)
                }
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
            recognizer = Recognizer(model, sampleRate.toFloat()).apply {
                // Включаем пословную оценку уверенности распознавания (conf)
                runCatching { setWords(true) }
            }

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
                    if (SettingsStore.isInspectorRecordingNow) {
                        for (i in 0 until read) {
                            val boosted = (buffer[i].toInt() * 32) / 10
                            buffer[i] = boosted.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                        }
                        ProDriveFeaturesManager.feedInspectorPcmChunk(buffer, read)
                    }
                    if (recognizer.acceptWaveForm(buffer, read)) {
                        val parsed = parseVoskResult(recognizer.result)
                        if (parsed.text.isNotBlank()) {
                            AppLog.i(
                                "VOICE",
                                "Распознано: ${parsed.text} (minConf=${String.format("%.2f", parsed.minConfidence)})"
                            )
                            arbiter.onVoskHypothesis(
                                rawText = parsed.text,
                                isFinal = true,
                                minConfidence = parsed.minConfidence,
                                avgConfidence = parsed.avgConfidence,
                                lowestConfidenceWord = parsed.lowestWord,
                                confidentPrefix = parsed.confidentPrefix
                            )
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
            isPreparingModel.set(false)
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

    private fun parseVoskResult(json: String?): VoskParsedResult {
        if (json.isNullOrBlank()) {
            return VoskParsedResult("", 1.0f, 1.0f, "", "")
        }
        return try {
            val obj = JSONObject(json)
            val
