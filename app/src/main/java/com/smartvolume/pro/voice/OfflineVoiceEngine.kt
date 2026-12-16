package com.smartvolume.pro.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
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
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

class OfflineVoiceEngine(private val context: Context) {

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
    private var agcEffect: AutomaticGainControl? = null

    @Volatile
    private var nsEffect: NoiseSuppressor? = null

    @Volatile
    private var aecEffect: AcousticEchoCanceler? = null

    @Volatile
    private var workerThread: Thread? = null

    private var dcPrevInput = 0f
    private var dcPrevOutput = 0f
    private var bassPrevInput = 0f
    private var bassPrevOutput = 0f
    private var hissLowPassPrev = 0f

    // Состояние адаптивного шумоподавления (музыка + стационарный шум воды / дороги)
    private var noiseFloorRms = 120f
    private var gateEnvelope = 0.12f
    private var preEmphPrev = 0f

    private val onlineAssistant by lazy { OnlineAssistantHelper(appCtx) }

    private val arbiter = VoiceAudioArbiter(
        context = appCtx,
        onPauseVosk = { paused -> setPaused(paused) },
        onOnlineQuery = { query -> dispatchOnlineQuery(query) },
        onSpeakClarification = { question, prefix ->
            onlineAssistant.speakClarification(question, prefix)
        }
    )

    init {
        VoiceSessionBridge.arbiter = arbiter
    }

    fun start() {
        if (!SettingsStore.voiceAssistantEnabled) {
            SettingsStore.voiceEngineStatus = AppStrings.tr("Выключен", "Disabled")
            SettingsStore.currentMicLevel = 0f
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
                "Микрофон активен — жду «${SettingsStore.voiceWakeWord}»",
                "Mic active — waiting for \"${SettingsStore.voiceWakeWord}\""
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
        SettingsStore.currentMicLevel = 0f
        stopWorkerOnly()
        if (SettingsStore.isInspectorRecordingNow) {
            ProDriveFeaturesManager.stopInspectorRecording()
        }
        onlineAssistant.stopSpeaking()
        arbiter.stop()
        SettingsStore.voiceEngineStatus = AppStrings.tr("Остановлен", "Stopped")
    }

    fun setPaused(paused: Boolean) {
        isPaused.set(paused)
        if (paused) {
            SettingsStore.currentMicLevel = 0f
        }
        if (!isRunning.get()) return
        val rec = audioRecord ?: return
        try {
            if (paused) {
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
            } else if (rec.state == AudioRecord.STATE_INITIALIZED) {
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

    private fun releaseAudioEffects() {
        runCatching { agcEffect?.release() }
        agcEffect = null
        runCatching { nsEffect?.release() }
        nsEffect = null
        runCatching { aecEffect?.release() }
        aecEffect = null
    }

    private fun stopWorkerOnly() {
        releaseAudioEffects()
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
        dcPrevInput = 0f
        dcPrevOutput = 0f
        bassPrevInput = 0f
        bassPrevOutput = 0f
        hissLowPassPrev = 0f
        noiseFloorRms = 120f
        gateEnvelope = 0.12f
        preEmphPrev = 0f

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

                    val localeTag = SettingsStore.resolveVoiceLocaleTag()
                    val modelDir: File? = WakewordModelManager.getOrDownloadModelSync(
                        context = appCtx,
                        localeTag = localeTag
                    )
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
                runCatching { setWords(true) }
            }

            if (!isPaused.get()) {
                rec.startRecording()
            }

            val gainPct = (SettingsStore.micGain * 100f).roundToInt()
            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Микрофон активен ($gainPct%) — жду «${SettingsStore.voiceWakeWord}»",
                "Mic active ($gainPct%) — waiting for \"${SettingsStore.voiceWakeWord}\""
            )
            AppLog.i("VOICE", "Микрофон запущен (16 kHz, gain=$gainPct%, wakeWord='${SettingsStore.voiceWakeWord}')")

            val buffer = ShortArray(2048)
            while (isRunning.get() && !Thread.currentThread().isInterrupted) {
                if (isPaused.get()) {
                    SettingsStore.currentMicLevel = 0f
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
                    val rmsLevel = applyPreampAndLimiter(buffer, read, SettingsStore.micGain)
                    SettingsStore.currentMicLevel = rmsLevel

                    if (recognizer.acceptWaveForm(buffer, read)) {
                        val parsed = parseVoskResult(recognizer.result)
                        if (parsed.text.isNotBlank()) {
                            AppLog.i(
                                "VOICE",
                                "Распознано: ${parsed.text} (minConf=${String.format(Locale.US, "%.2f", parsed.minConfidence)})"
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
            SettingsStore.currentMicLevel = 0f
            runCatching { recognizer?.close() }
            releaseAudioEffects()
            runCatching {
                audioRecord?.let {
                    if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) it.stop()
                    it.release()
                }
            }
            audioRecord = null
        }
    }

    /**
     * Адаптивный голосовой DSP-тракт для работы на фоне музыки и стационарного шума (вода, дорога, вентилятор):
     * 1. Полосовая фильтрация (240 Гц – 3800 Гц): удаляет DC-смещение, гул/бас музыки и ВЧ-шипение воды.
     * 2. Адаптивный шумовой гейт с оценкой речевой модуляции (ZCR): в паузах прижимает фон (не раздувая его на rawGain),
     *    а при появлении голоса мгновенно открывается с полным усилением и мягким лимитером.
     */
    private fun applyPreampAndLimiter(samples: ShortArray, count: Int, rawGain: Float): Float {
        if (count <= 0) return 0f
        val userGain = rawGain.coerceIn(1.0f, 3.0f)
        val threshold = 23500f
        val maxVal = 32767f
        val headroom = maxVal - threshold

        var bandSumSq = 0.0
        var zeroCrossings = 0
        var prevSign = 0

        // 1. Полосовая фильтрация: срез DC + бас/гул (< 240 Гц) + шипение воды (> 3800 Гц при 16 кГц)
        for (i in 0 until count) {
            val x = samples[i].toFloat()

            // DC-блокер
            val hp1 = x - dcPrevInput + 0.992f * dcPrevOutput
            dcPrevInput = x
            dcPrevOutput = hp1

            // ФВЧ ~240 Гц (режет сабвуфер, мидбас музыки и гул дороги)
            val hp2 = hp1 - bassPrevInput + 0.910f * bassPrevOutput
            bassPrevInput = hp1
            bassPrevOutput = hp2

            // ФНЧ ~3800 Гц (режет высокочастотное шипение воды и тарелки)
            val lp = hissLowPassPrev + 0.60f * (hp2 - hissLowPassPrev)
            hissLowPassPrev = lp

            samples[i] = lp.roundToInt().coerceIn(-32768, 32767).toShort()
            bandSumSq += (lp * lp).toDouble()

            val sign = if (lp > 35f) 1 else if (lp < -35f) -1 else 0
            if (sign != 0 && prevSign != 0 && sign != prevSign) {
                zeroCrossings++
            }
            if (sign != 0) prevSign = sign
        }

        val frameRms = sqrt(bandSumSq / count.toDouble()).toFloat()
        val zcr = zeroCrossings.toFloat() / count.toFloat()

        // Для речи характерна умеренная плотность пересечений нуля (0.04..0.35).
        // Сплошное шипение воды даёт ZCR > 0.42, чистый бас — < 0.03.
        val voiceLikelihood = when {
            zcr in 0.04f..0.35f -> 1.0f
            zcr in 0.025f..0.42f -> 0.65f
            else -> 0.25f
        }

        val minFloor = if (SettingsStore.isTrackPlaying) 170f else 90f

        // 2. Адаптивная шумовая полка (подстраивается под фон музыки + воды)
        if (frameRms < noiseFloorRms) {
            noiseFloorRms = noiseFloorRms * 0.80f + frameRms * 0.20f
        } else if (frameRms < noiseFloorRms * 1.70f) {
            noiseFloorRms = noiseFloorRms * 0.955f + frameRms * 0.045f
        }
        noiseFloorRms = noiseFloorRms.coerceIn(minFloor, 4800f)

        // 3. Проверка превышения речевого порога с учётом спектрального профиля (voiceLikelihood)
        val speechThreshold = noiseFloorRms * (if (SettingsStore.isTrackPlaying) 1.75f else 1.55f) + 50f
        val effectiveSnr = (frameRms / speechThreshold) * voiceLikelihood

        val targetGate = when {
            effectiveSnr >= 0.95f -> 1.0f
            effectiveSnr >= 0.68f -> 0.35f + 0.65f * ((effectiveSnr - 0.68f) / 0.27f)
            else -> 0.08f
        }

        gateEnvelope = if (targetGate > gateEnvelope) {
            gateEnvelope * 0.22f + targetGate * 0.78f
        } else {
            gateEnvelope * 0.76f + targetGate * 0.24f
        }

        val effectiveGain = 0.10f + (userGain - 0.10f) * gateEnvelope

        // 4. Усиление речи и мягкий лимитер
        var outSumSq = 0.0
        for (i in 0 until count) {
            val s = samples[i].toFloat()
            val emphasized = s - 0.14f * preEmphPrev
            preEmphPrev = s

            var amplified = emphasized * effectiveGain
            val absAmp = abs(amplified)
            if (absAmp > threshold) {
                val excess = absAmp - threshold
                val compressed = threshold + headroom * (excess / (excess + headroom))
                amplified = if (amplified >= 0f) compressed else -compressed
            }

            val finalSample = amplified.roundToInt().coerceIn(-32768, 32767)
            samples[i] = finalSample.toShort()
            outSumSq += (finalSample * finalSample).toDouble()
        }

        val outRms = sqrt(outSumSq / count.toDouble()).toFloat()
        return (outRms / 12000f).coerceIn(0f, 1f)
    }

    private fun parseVoskResult(json: String?): VoskParsedResult {
        if (json.isNullOrBlank()) {
            return VoskParsedResult("", 1.0f, 1.0f, "", "")
        }
        return try {
            val obj = JSONObject(json)
            val text = obj.optString("text", "").trim()
            val wordsArr = obj.optJSONArray("result")
            if (wordsArr == null || wordsArr.length() == 0) {
                return VoskParsedResult(text, 1.0f, 1.0f, "", text)
            }

            var minConf = 1.0f
            var sumConf = 0f
            var counted = 0
            var lowestWord = ""
            val confidentWords = mutableListOf<String>()

            for (i in 0 until wordsArr.length()) {
                val item = wordsArr.optJSONObject(i) ?: continue
                val word = item.optString("word", "").trim()
                val conf = item.optDouble("conf", 1.0).toFloat()
                if (word.isEmpty()) continue

                val isFirstWord = (i == 0 && wordsArr.length() > 1)
                if (!isFirstWord) {
                    sumConf += conf
                    counted++
                    if (conf < minConf) {
                        minConf = conf
                        lowestWord = word
                    }
                    if (conf >= 0.65f) {
                        confidentWords.add(word)
                    }
                }
            }

            val avgConf = if (counted > 0) sumConf / counted else 1.0f
            VoskParsedResult(
                text = text,
                minConfidence = minConf,
                avgConfidence = avgConf,
                lowestWord = lowestWord,
                confidentPrefix = confidentWords.joinToString(" ")
            )
        } catch (_: Throwable) {
            VoskParsedResult(extractJsonField(json, "text"), 1.0f, 1.0f, "", "")
        }
    }

    @SuppressLint("MissingPermission")
    private fun createBestAudioRecord(sampleRate: Int, bufferSize: Int): AudioRecord? {
        val highGainMode = SettingsStore.micGain > 1.30f
        val sources = buildList {
            if (highGainMode) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    add(MediaRecorder.AudioSource.UNPROCESSED)
                }
                add(MediaRecorder.AudioSource.MIC)
                add(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                if (SettingsStore.micEchoCanceler) {
                    add(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                }
            } else {
                if (SettingsStore.micEchoCanceler) {
                    add(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                }
                add(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    add(MediaRecorder.AudioSource.UNPROCESSED)
                }
                add(MediaRecorder.AudioSource.MIC)
            }
            add(MediaRecorder.AudioSource.DEFAULT)
        }.distinct()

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
                    val sessionId = candidate.audioSessionId
                    val useHardwareAgc = SettingsStore.micGain <= 1.15f
                    if (AutomaticGainControl.isAvailable()) {
                        runCatching {
                            agcEffect = AutomaticGainControl.create(sessionId)?.apply {
                                enabled = useHardwareAgc
                            }
                        }
                    }
                    val enableNsEffect = SettingsStore.micNoiseSuppression &&
                        src != MediaRecorder.AudioSource.VOICE_COMMUNICATION
                    if (NoiseSuppressor.isAvailable()) {
                        runCatching {
                            nsEffect = NoiseSuppressor.create(sessionId)?.apply {
                                enabled = enableNsEffect
                            }
                        }
                    }
                    if (AcousticEchoCanceler.isAvailable()) {
                        runCatching {
                            aecEffect = AcousticEchoCanceler.create(sessionId)?.apply {
                                enabled = SettingsStore.micEchoCanceler
                            }
                        }
                    }
                    AppLog.i(
                        "VOICE",
                        "Выбран аудиовход AudioSource=$src (AGC=${agcEffect?.enabled}, NS=${nsEffect?.enabled}, AEC=${aecEffect?.enabled})"
                    )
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

    private fun dispatchOnlineQuery(query: String) {
        AppLog.i("VOICE", "Онлайн-запрос: $query")
        onlineAssistant.handleQuery(query)
    }
}

object VoiceSessionBridge {
    @Volatile
    var arbiter: VoiceAudioArbiter? = null

    @Volatile
    private var speakingFlag: Boolean = false

    @Volatile
    private var busyFlag: Boolean = false

    val isSpeaking: Boolean
        get() = speakingFlag

    val isAssistantSpeaking: Boolean
        get() = speakingFlag

    val isBusy: Boolean
        get() = busyFlag

    fun setAssistantSpeaking(speaking: Boolean) {
        setSpeaking(speaking)
    }

    fun setSpeaking(speaking: Boolean) {
        speakingFlag = speaking
        arbiter?.setPaused(speaking || busyFlag)
        if (!speaking && !busyFlag) {
            arbiter?.onAssistantCycleFinished()
        }
    }

    fun setBusy(busy: Boolean) {
        busyFlag = busy
        arbiter?.setPaused(busyFlag || speakingFlag)
        if (!busyFlag && !speakingFlag) {
            arbiter?.onAssistantCycleFinished()
        }
    }

    fun openClarificationWindow(contextPrefix: String, speechDurationMs: Long = 0L) {
        arbiter?.openClarificationWindow(contextPrefix, speechDurationMs)
    }

    fun pauseListening() {
        arbiter?.setPaused(true)
    }

    fun resumeListening() {
        if (!speakingFlag && !busyFlag) {
            arbiter?.setPaused(false)
        }
    }
}
