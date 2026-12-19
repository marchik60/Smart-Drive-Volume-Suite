package com.smartvolume.pro.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.core.content.ContextCompat
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.pro.ProDriveFeaturesManager
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

class OfflineVoiceEngine(private val context: Context) {

    private val appCtx: Context = context.applicationContext
    private val audioManager: AudioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler: Handler = Handler(Looper.getMainLooper())

    private val running: AtomicBoolean = AtomicBoolean(false)
    private val paused: AtomicBoolean = AtomicBoolean(false)
    private val externalMicInUse: AtomicBoolean = AtomicBoolean(false)
    private var workerThread: Thread? = null

    @Volatile
    private var currentModel: Model? = null

    @Volatile
    private var currentRecognizer: Recognizer? = null

    private var onlineAssistant: OnlineAssistantHelper? = null

    private val arbiter: VoiceAudioArbiter by lazy {
        VoiceAudioArbiter(
            context = appCtx,
            onPauseVosk = { isPaused: Boolean -> setPaused(isPaused) },
            onOnlineQuery = { query: String ->
                val helper: OnlineAssistantHelper = getOrCreateOnlineAssistant()
                helper.askQuestion(query)
            },
            onSpeakClarification = { question: String, contextPrefix: String ->
                val helper: OnlineAssistantHelper = getOrCreateOnlineAssistant()
                helper.speakClarificationPrompt(question) { speechDurationMs: Long ->
                    arbiter.openClarificationWindow(
                        contextPrefix = contextPrefix,
                        delayAfterSpeechMs = speechDurationMs
                    )
                }
            }
        )
    }

    private val recordingCallback: AudioManager.AudioRecordingCallback? = createRecordingCallback()

    private fun createRecordingCallback(): AudioManager.AudioRecordingCallback? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return null
        return object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
                val activeList = configs.orEmpty()
                val otherAppRecording = if (paused.get() || externalMicInUse.get()) {
                    activeList.isNotEmpty()
                } else {
                    activeList.size > 1
                }
                if (otherAppRecording && !externalMicInUse.getAndSet(true)) {
                    AppLog.i("VOICE", "Обнаружена запись микрофона в другом приложении — уступаю тракт")
                    SettingsStore.voiceEngineStatus = AppStrings.tr(
                        "Микрофон уступлен другому приложению...",
                        "Mic yielded to another app..."
                    )
                } else if (!otherAppRecording && externalMicInUse.getAndSet(false)) {
                    AppLog.i("VOICE", "Сторонняя запись завершена — возвращаю микрофон ассистенту")
                }
            }
        }
    }

    private var prevRawSample: Float = 0f
    private var prevFilteredSample: Float = 0f
    private var noiseFloorRms: Double = 140.0
    private var speechHangoverFrames: Int = 0

    private fun getOrCreateOnlineAssistant(): OnlineAssistantHelper {
        val existing = onlineAssistant
        if (existing != null) return existing
        val created = OnlineAssistantHelper(
            context = appCtx,
            onBeforeSpeak = { arbiter.prepareSpeechVolume() },
            onAfterSpeak = { arbiter.restoreDuckAfterSpeech() },
            onSpeechDone = {
                arbiter.onAssistantCycleFinished()
                if (!SettingsStore.isInspectorRecordingNow) {
                    setPaused(false)
                }
            },
            onFollowUpWindow = { delayMs: Long ->
                arbiter.openFollowUpConversationWindow(delayAfterSpeechMs = delayMs)
            }
        )
        onlineAssistant = created
        return created
    }

    fun start() {
        if (running.getAndSet(true)) return
        paused.set(false)
        externalMicInUse.set(false)
        VoiceSessionBridge.bindVoskPauseHook { isPaused -> setPaused(isPaused) }
        arbiter.start()
        ProDriveFeaturesManager.initTts(appCtx)
        getOrCreateOnlineAssistant()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            recordingCallback?.let { cb ->
                runCatching {
                    audioManager.registerAudioRecordingCallback(cb, mainHandler)
                }
            }
        }

        workerThread = Thread({ runLoop() }, "SmartVolume-VoskEngine").apply {
            priority = Thread.NORM_PRIORITY + 1
            start()
        }
    }

    fun stop() {
        running.set(false)
        paused.set(false)
        externalMicInUse.set(false)
        VoiceSessionBridge.bindVoskPauseHook(null)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            recordingCallback?.let { cb ->
                runCatching {
                    audioManager.unregisterAudioRecordingCallback(cb)
                }
            }
        }
        arbiter.stop()
        onlineAssistant?.shutdown()
        onlineAssistant = null
        workerThread?.interrupt()
        workerThread = null
        SettingsStore.isVoiceListening = false
        SettingsStore.currentMicLevel = 0f
        SettingsStore.voiceEngineStatus = AppStrings.tr("Офлайн-движок остановлен", "Offline engine stopped")
    }

    fun setPaused(isPaused: Boolean) {
        paused.set(isPaused)
        if (isPaused) {
            SettingsStore.currentMicLevel = 0f
        }
    }

    fun forceResetAfterStuck() {
        VoiceSessionBridge.resetAll()
        paused.set(false)
        externalMicInUse.set(false)
        arbiter.onAssistantCycleFinished()
    }

    private fun runLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)

        if (ContextCompat.checkSelfPermission(appCtx, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            SettingsStore.isVoiceListening = false
            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Нет разрешения на микрофон",
                "Microphone permission denied"
            )
            AppLog.w("VOICE", "Нет разрешения RECORD_AUDIO")
            running.set(false)
            return
        }

        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        var recorder: AudioRecord? = null
        var ns: NoiseSuppressor? = null
        var aec: AcousticEchoCanceler? = null
        var agc: AutomaticGainControl? = null
        var model: Model? = null
        var recognizer: Recognizer? = null

        fun releaseRecorderHardware() {
            runCatching { ns?.release() }
            runCatching { aec?.release() }
            runCatching { agc?.release() }
            ns = null
            aec = null
            agc = null
            runCatching {
                if (recorder?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    recorder?.stop()
                }
                recorder?.release()
            }
            recorder = null
            SettingsStore.isVoiceListening = false
            SettingsStore.currentMicLevel = 0f
        }

        fun acquireRecorderHardware(): Boolean {
            if (recorder != null && recorder?.state == AudioRecord.STATE_INITIALIZED) return true
            val created = createAudioRecord(sampleRate, minBuf * 2) ?: return false
            if (created.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { created.release() }
                return false
            }
            recorder = created
            val sessionId = created.audioSessionId
            if (SettingsStore.micNoiseSuppression && NoiseSuppressor.isAvailable()) {
                ns = runCatching {
                    NoiseSuppressor.create(sessionId)?.apply { enabled = true }
                }.getOrNull()
            }
            if (SettingsStore.micEchoCanceler && AcousticEchoCanceler.isAvailable()) {
                aec = runCatching {
                    AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
                }.getOrNull()
            }
            if (AutomaticGainControl.isAvailable()) {
                agc = runCatching {
                    AutomaticGainControl.create(sessionId)?.apply { enabled = true }
                }.getOrNull()
            }
            return runCatching {
                created.startRecording()
                SettingsStore.isVoiceListening = true
                true
            }.getOrElse {
                releaseRecorderHardware()
                false
            }
        }

        try {
            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Загрузка голосовой модели...",
                "Loading offline voice model..."
            )
            val modelDir = resolveOrExtractModelDir()
            if (modelDir == null || !modelDir.exists()) {
                SettingsStore.isVoiceListening = false
                SettingsStore.voiceEngineStatus = AppStrings.tr(
                    "Офлайн-модель речи не найдена",
                    "Offline speech model missing"
                )
                AppLog.e("VOICE", "Папка модели Vosk не найдена")
                running.set(false)
                return
            }

            model = Model(modelDir.absolutePath)
            recognizer = Recognizer(model, sampleRate.toFloat()).apply {
                setWords(true)
            }
            currentModel = model
            currentRecognizer = recognizer

            val buffer = ByteArray(2048)
            var lastPartialSentAt = 0L

            while (running.get() && !Thread.currentThread().isInterrupted) {
                val mustYieldMic = (paused.get() || VoiceSessionBridge.isBusy || externalMicInUse.get()) &&
                    !SettingsStore.isInspectorRecordingNow

                if (mustYieldMic) {
                    if (recorder != null) {
                        releaseRecorderHardware()
                    }
                    Thread.sleep(90)
                    continue
                }

                if (recorder == null) {
                    if (!acquireRecorderHardware()) {
                        SettingsStore.voiceEngineStatus = AppStrings.tr(
                            "Микрофон занят другим приложением...",
                            "Microphone busy..."
                        )
                        Thread.sleep(450)
                        continue
                    }
                    prevRawSample = 0f
                    prevFilteredSample = 0f
                    SettingsStore.voiceEngineStatus = AppStrings.tr(
                        "Микрофон активен — жду «${SettingsStore.voiceWakeWord}»",
                        "Mic active — waiting for \"${SettingsStore.voiceWakeWord}\""
                    )
                    AppLog.i("VOICE", "Vosk + DSP-шумоподавление активны (16 кГц)")
                }

                val activeRec = recorder ?: continue
                val read = activeRec.read(buffer, 0, buffer.size)
                if (read > 0) {
                    if (SettingsStore.isInspectorRecordingNow) {
                        ProDriveFeaturesManager.feedInspectorPcmChunk(buffer, read)
                    }

                    val speechDetected = processSpeechDsp(buffer, read)

                    if (VoiceSessionBridge.isSpeaking) {
                        SettingsStore.currentMicLevel = 0f
                        continue
                    }

                    if (speechDetected) {
                        arbiter.onFastVoiceActivityHint()
                    }

                    if (recognizer.acceptWaveForm(buffer, read)) {
                        val parsed = parseVoskResult(recognizer.result, isFinal = true)
                        if (parsed.text.isNotBlank()) {
                            arbiter.onVoskHypothesis(
                                rawText = parsed.text,
                                isFinal = true,
                                minConfidence = parsed.minConf,
                                avgConfidence = parsed.avgConf,
                                lowestConfidenceWord = parsed.lowestConfWord,
                                confidentPrefix = parsed.confidentPrefix
                            )
                        }
                    } else {
                        val now = System.currentTimeMillis()
                        if (now - lastPartialSentAt >= 110L) {
                            lastPartialSentAt = now
                            val partial = parsePartialJson(recognizer.partialResult)
                            if (partial.isNotBlank()) {
                                arbiter.onVoskHypothesis(partial, isFinal = false)
                            }
                        }
                    }
                } else {
                    releaseRecorderHardware()
                    Thread.sleep(250)
                }
            }
        } catch (_: InterruptedException) {
        } catch (t: Throwable) {
            AppLog.e("VOICE", "Сбой офлайн-движка Vosk: ${t.message}")
            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Ошибка движка: ${t.message}",
                "Engine error: ${t.message}"
            )
        } finally {
            releaseRecorderHardware()
            runCatching { recognizer?.close() }
            runCatching { model?.close() }
            currentRecognizer = null
            currentModel = null
        }
    }

    private fun processSpeechDsp(pcmBytes: ByteArray, bytesRead: Int): Boolean {
        val sampleCount = bytesRead / 2
        if (sampleCount <= 0) return false

        val samples = FloatArray(sampleCount)
        var filteredSumSq = 0.0
        val hpAlpha = 0.945f

        for (i in 0 until sampleCount) {
            val lo = pcmBytes[i * 2].toInt() and 0xFF
            val hi = pcmBytes[i * 2 + 1].toInt()
            val raw = ((hi shl 8) or lo).toShort().toFloat()

            val hp = hpAlpha * (prevFilteredSample + raw - prevRawSample)
            prevRawSample = raw
            prevFilteredSample = hp

            samples[i] = hp
            filteredSumSq += (hp * hp).toDouble()
        }

        val currentRms = sqrt(filteredSumSq / sampleCount)

        if (currentRms < noiseFloorRms * 1.65) {
            noiseFloorRms = (noiseFloorRms * 0.97 + currentRms * 0.03).coerceIn(55.0, 1350.0)
        } else {
            noiseFloorRms = (noiseFloorRms * 0.992 + min(currentRms, 1350.0) * 0.008).coerceIn(55.0, 1350.0)
        }

        val musicActiveNow = SettingsStore.isTrackPlaying && !SettingsStore.isMuted && SettingsStore.currentDisplayVolume > 0
        val snrMultiplier = if (musicActiveNow) 1.38 else 1.24
        val speechThreshold = (noiseFloorRms * snrMultiplier).coerceAtLeast(if (musicActiveNow) 185.0 else 135.0)
        val isSpeech = currentRms > speechThreshold
        if (isSpeech) {
            speechHangoverFrames = 18
        } else if (speechHangoverFrames > 0) {
            speechHangoverFrames--
        }

        val speechDetectedInChunk = isSpeech || speechHangoverFrames > 0
        val userGain = SettingsStore.micGain.coerceIn(1.2f, 4.0f)

        val noiseBoost = if (noiseFloorRms > 450.0) 1.35f else 1.0f
        val effectiveGain = if (speechDetectedInChunk) {
            (userGain * noiseBoost).coerceAtMost(4.8f)
        } else {
            (userGain * 0.55f).coerceAtLeast(0.65f)
        }

        var peak = 1f
        for (i in 0 until sampleCount) {
            val v = abs(samples[i])
            if (v > peak) peak = v
        }
        val maxSafeGain = (30500f / peak).coerceAtMost(effectiveGain)

        var processedSumSq = 0.0
        for (i in 0 until sampleCount) {
            val amplified = (samples[i] * maxSafeGain).toInt().coerceIn(-32768, 32767)
            pcmBytes[i * 2] = (amplified and 0xFF).toByte()
            pcmBytes[i * 2 + 1] = ((amplified shr 8) and 0xFF).toByte()
            val d = amplified.toDouble()
            processedSumSq += d * d
        }

        val normLevel = (sqrt(processedSumSq / sampleCount) / 6500.0).toFloat().coerceIn(0f, 1f)
        SettingsStore.currentMicLevel = normLevel
        return speechDetectedInChunk
    }

    private fun createAudioRecord(sampleRate: Int, bufferSize: Int): AudioRecord? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION
        )
        for (src in sources) {
            val rec = runCatching {
                AudioRecord(
                    src,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                return rec
            }
            runCatching { rec?.release() }
        }
        return null
    }

    private fun resolveOrExtractModelDir(): File? {
        WakewordModelManager.getModelDir(appCtx)?.let { return it }

        val baseDir = File(appCtx.filesDir, "vosk_models")
        val targetDir = File(baseDir, "model-ru")
        val marker = File(targetDir, ".extracted_ok")

        if (marker.exists() && targetDir.isDirectory) {
            return targetDir
        }

        val assetModelPath = findModelAssetPath("vosk-model")
            ?: findModelAssetPath("model-ru")
            ?: findModelAssetPath("model")
            ?: return null

        if (targetDir.exists()) {
            targetDir.deleteRecursively()
        }
        targetDir.mkdirs()

        copyAssetFolder(assetModelPath, targetDir)
        marker.writeText("ok")
        return targetDir
    }

    private fun findModelAssetPath(prefix: String): String? {
        val rootList = runCatching { appCtx.assets.list("") }.getOrNull() ?: return null
        return rootList.firstOrNull { it.startsWith(prefix, ignoreCase = true) }
    }

    private fun copyAssetFolder(assetPath: String, destDir: File) {
        val children = appCtx.assets.list(assetPath) ?: return
        if (children.isEmpty()) {
            appCtx.assets.open(assetPath).use { input ->
                destDir.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        } else {
            destDir.mkdirs()
            for (child in children) {
                copyAssetFolder("$assetPath/$child", File(destDir, child))
            }
        }
    }

    private data class VoskParsedResult(
        val text: String,
        val minConf: Float,
        val avgConf: Float,
        val lowestConfWord: String,
        val confidentPrefix: String
    )

    private fun parseVoskResult(jsonStr: String?, isFinal: Boolean): VoskParsedResult {
        if (jsonStr.isNullOrBlank()) return VoskParsedResult("", 1f, 1f, "", "")
        return runCatching {
            val obj = JSONObject(jsonStr)
            val text = if (isFinal) obj.optString("text", "").trim() else obj.optString("partial", "").trim()
            val arr = obj.optJSONArray("result")
            if (arr == null || arr.length() == 0) {
                return@runCatching VoskParsedResult(text, 1f, 1f, "", text)
            }
            var minC = 1.0f
            var sumC = 0.0f
            var lowestWord = ""
            val prefixWords = mutableListOf<String>()
            var hitUncertain = false

            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val w = item.optString("word", "").trim()
                val c = item.optDouble("conf", 1.0).toFloat()
                sumC += c
                if (c < minC) {
                    minC = c
                    lowestWord = w
                }
                if (!hitUncertain && c >= 0.62f && w.isNotBlank()) {
                    prefixWords.add(w)
                } else if (c < 0.62f) {
                    hitUncertain = true
                }
            }
            val avgC = sumC / arr.length().toFloat()
            VoskParsedResult(
                text = text,
                minConf = minC,
                avgConf = avgC,
                lowestConfWord = lowestWord,
                confidentPrefix = prefixWords.joinToString(" ")
            )
        }.getOrDefault(VoskParsedResult("", 1f, 1f, "", ""))
    }

    private fun parsePartialJson(jsonStr: String?): String {
        if (jsonStr.isNullOrBlank()) return ""
        return runCatching {
            JSONObject(jsonStr).optString("partial", "").trim()
        }.getOrDefault("")
    }
}
