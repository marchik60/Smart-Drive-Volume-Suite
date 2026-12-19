package com.smartvolume.pro.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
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
import kotlin.math.sqrt

class OfflineVoiceEngine(private val context: Context) {

    private val running = AtomicBoolean(false)
    private val paused = AtomicBoolean(false)
    private var workerThread: Thread? = null

    @Volatile
    private var currentModel: Model? = null

    @Volatile
    private var currentRecognizer: Recognizer? = null

    private var onlineAssistant: OnlineAssistantHelper? = null

    private val arbiter = VoiceAudioArbiter(
        context = context,
        onPauseVosk = { isPaused -> setPaused(isPaused) },
        onOnlineQuery = { query ->
            val helper = onlineAssistant ?: OnlineAssistantHelper(
                context = context,
                onBeforeSpeak = { arbiter.prepareSpeechVolume() },
                onAfterSpeak = { arbiter.restoreDuckAfterSpeech() },
                onSpeechDone = {
                    arbiter.onAssistantCycleFinished()
                    if (!SettingsStore.isInspectorRecordingNow) {
                        setPaused(false)
                    }
                },
                onFollowUpWindow = { delayMs ->
                    arbiter.openFollowUpConversationWindow(delayAfterSpeechMs = delayMs)
                }
            ).also { onlineAssistant = it }
            helper.askQuestion(query)
        },
        onSpeakClarification = { question, contextPrefix ->
            val helper = onlineAssistant ?: OnlineAssistantHelper(
                context = context,
                onBeforeSpeak = { arbiter.prepareSpeechVolume() },
                onAfterSpeak = { arbiter.restoreDuckAfterSpeech() },
                onSpeechDone = {
                    arbiter.onAssistantCycleFinished()
                    if (!SettingsStore.isInspectorRecordingNow) {
                        setPaused(false)
                    }
                },
                onFollowUpWindow = { delayMs ->
                    arbiter.openFollowUpConversationWindow(delayAfterSpeechMs = delayMs)
                }
            ).also { onlineAssistant = it }
            helper.speakClarificationPrompt(question) { speechDurationMs ->
                arbiter.openClarificationWindow(
                    contextPrefix = contextPrefix,
                    delayAfterSpeechMs = speechDurationMs
                )
            }
        }
    )

    private var noiseFloorRms = 180.0
    private var speechHangoverFrames = 0

    fun start() {
        if (running.getAndSet(true)) return
        paused.set(false)
        arbiter.start()
        ProDriveFeaturesManager.initTts(context)
        if (onlineAssistant == null) {
            onlineAssistant = OnlineAssistantHelper(
                context = context,
                onBeforeSpeak = { arbiter.prepareSpeechVolume() },
                onAfterSpeak = { arbiter.restoreDuckAfterSpeech() },
                onSpeechDone = {
                    arbiter.onAssistantCycleFinished()
                    if (!SettingsStore.isInspectorRecordingNow) {
                        setPaused(false)
                    }
                },
                onFollowUpWindow = { delayMs ->
                    arbiter.openFollowUpConversationWindow(delayAfterSpeechMs = delayMs)
                }
            )
        }
        workerThread = Thread({ runLoop() }, "SmartVolume-VoskEngine").apply {
            priority = Thread.NORM_PRIORITY + 1
            start()
        }
    }

    fun stop() {
        running.set(false)
        paused.set(false)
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
        VoiceSessionBridge.setBusy(false)
        VoiceSessionBridge.setSpeaking(false)
        paused.set(false)
        arbiter.onAssistantCycleFinished()
    }

    private fun runLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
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
        var model: Model? = null
        var recognizer: Recognizer? = null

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

            recorder = createAudioRecord(sampleRate, minBuf * 2)
            if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                SettingsStore.isVoiceListening = false
                SettingsStore.voiceEngineStatus = AppStrings.tr(
                    "Микрофон занят другим приложением",
                    "Microphone busy"
                )
                AppLog.e("VOICE", "Не удалось инициализировать AudioRecord")
                running.set(false)
                return
            }

            val sessionId = recorder.audioSessionId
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

            recorder.startRecording()
            SettingsStore.isVoiceListening = true
            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Микрофон активен — жду «${SettingsStore.voiceWakeWord}»",
                "Mic active — waiting for \"${SettingsStore.voiceWakeWord}\""
            )
            AppLog.i("VOICE", "Vosk + DSP-шумоподавление запущены (16 кГц)")

            val buffer = ByteArray(2048)
            var lastPartialSentAt = 0L

            while (running.get() && !Thread.currentThread().isInterrupted) {
                if (paused.get() || VoiceSessionBridge.isBusy) {
                    SettingsStore.currentMicLevel = 0f
                    Thread.sleep(55)
                    continue
                }

                val read = recorder.read(buffer, 0, buffer.size)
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
                        if (now - lastPartialSentAt >= 120L) {
                            lastPartialSentAt = now
                            val partial = parsePartialJson(recognizer.partialResult)
                            if (partial.isNotBlank()) {
                                arbiter.onVoskHypothesis(partial, isFinal = false)
                            }
                        }
                    }
                } else {
                    Thread.sleep(15)
                }
            }
        } catch (ie: InterruptedException) {
            // Корректная остановка потока
        } catch (t: Throwable) {
            AppLog.e("VOICE", "Сбой офлайн-движка Vosk: ${t.message}")
            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Ошибка движка: ${t.message}",
                "Engine error: ${t.message}"
            )
        } finally {
            SettingsStore.isVoiceListening = false
            SettingsStore.currentMicLevel = 0f
            runCatching { ns?.release() }
            runCatching { aec?.release() }
            runCatching {
                if (recorder?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    recorder.stop()
                }
                recorder?.release()
            }
            runCatching { recognizer?.close() }
            runCatching { model?.close() }
            currentRecognizer = null
            currentModel = null
        }
    }

    private fun processSpeechDsp(pcmBytes: ByteArray, bytesRead: Int): Boolean {
        val sampleCount = bytesRead / 2
        if (sampleCount <= 0) return false

        val samples = ShortArray(sampleCount)
        var rawSumSq = 0.0
        for (i in 0 until sampleCount) {
            val lo = pcmBytes[i * 2].toInt() and 0xFF
            val hi = pcmBytes[i * 2 + 1].toInt()
            val s = ((hi shl 8) or lo).toShort()
            samples[i] = s
            val d = s.toDouble()
            rawSumSq += d * d
        }

        val rawRms = sqrt(rawSumSq / sampleCount)

        if (rawRms < noiseFloorRms * 1.45) {
            noiseFloorRms = (noiseFloorRms * 0.96 + rawRms * 0.04).coerceIn(60.0, 2600.0)
        }

        val musicActiveNow = SettingsStore.isTrackPlaying && !SettingsStore.isMuted && SettingsStore.currentDisplayVolume > 0
        val snrMultiplier = if (musicActiveNow) 1.55 else 1.32
        val speechThreshold = (noiseFloorRms * snrMultiplier).coerceAtLeast(if (musicActiveNow) 230.0 else 155.0)
        val isSpeech = rawRms > speechThreshold
        if (isSpeech) {
            speechHangoverFrames = 14
        } else if (speechHangoverFrames > 0) {
            speechHangoverFrames--
        }

        val speechDetectedInChunk = isSpeech || speechHangoverFrames > 0
        val userGain = SettingsStore.micGain.coerceIn(1.0f, 4.0f)
        val effectiveGain = if (speechDetectedInChunk) {
            userGain
        } else {
            (userGain * 0.30f).coerceAtLeast(0.35f)
        }

        var peak = 1
        for (i in 0 until sampleCount) {
            val v = abs(samples[i].toInt())
            if (v > peak) peak = v
        }
        val maxSafeGain = (31000f / peak.toFloat()).coerceAtMost(effectiveGain)

        var processedSumSq = 0.0
        for (i in 0 until sampleCount) {
            val amplified = (samples[i] * maxSafeGain).toInt().coerceIn(-32768, 32767)
            pcmBytes[i * 2] = (amplified and 0xFF).toByte()
            pcmBytes[i * 2 + 1] = ((amplified shr 8) and 0xFF).toByte()
            val d = amplified.toDouble()
            processedSumSq += d * d
        }

        val normLevel = (sqrt(processedSumSq / sampleCount) / 7000.0).toFloat().coerceIn(0f, 1f)
        SettingsStore.currentMicLevel = normLevel
        return speechDetectedInChunk
    }

    private fun createAudioRecord(sampleRate: Int, bufferSize: Int): AudioRecord? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC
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
        val baseDir = File(context.filesDir, "vosk_models")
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
        val rootList = runCatching { context.assets.list("") }.getOrNull() ?: return null
        val match = rootList.firstOrNull { it.startsWith(prefix, ignoreCase = true) } ?: return null
        return match
    }

    private fun copyAssetFolder(assetPath: String, destDir: File) {
        val children = context.assets.list(assetPath) ?: return
        if (children.isEmpty()) {
            context.assets.open(assetPath).use { input ->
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
                if (!hitUncertain && c >= 0.65f && w.isNotBlank()) {
                    prefixWords.add(w)
                } else if (c < 0.65f) {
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
