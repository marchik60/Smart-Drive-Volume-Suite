package com.smartvolume.pro.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.core.content.ContextCompat
import com.smartvolume.pro.audio.MediaControlManager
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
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
    private val audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private val isRunning = AtomicBoolean(false)
    private val isPaused = AtomicBoolean(false)
    private val isYieldedToExternalApp = AtomicBoolean(false)
    private val isPreparingModel = AtomicBoolean(false)

    @Volatile
    private var model: Model? = null

    @Volatile
    private var loadedLangKey: String? = null

    @Volatile
    private var audioRecord: AudioRecord? = null

    @Volatile
    private var hwNoiseSuppressor: NoiseSuppressor? = null

    @Volatile
    private var hwEchoCanceler: AcousticEchoCanceler? = null

    @Volatile
    private var workerThread: Thread? = null

    @Volatile
    private var recordingCallback: AudioManager.AudioRecordingCallback? = null

    // Каскадный полосовой фильтр 2-го порядка (260 Гц – 3600 Гц)
    private var hp1PrevIn = 0f
    private var hp1PrevOut = 0f
    private var hp2PrevIn = 0f
    private var hp2PrevOut = 0f
    private var lp1Prev = 0f
    private var lp2Prev = 0f
    private var preEmphPrev = 0f

    // Спектральный шумоподавитель (FFT 256 точек с 50% перекрытием)
    private val fftSize = 256
    private val halfFft = fftSize / 2
    private val hannWindow = FloatArray(fftSize) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (fftSize - 1)))).toFloat()
    }
    private val cosTable = FloatArray(halfFft) { k -> cos(2.0 * PI * k / fftSize).toFloat() }
    private val sinTable = FloatArray(halfFft) { k -> sin(2.0 * PI * k / fftSize).toFloat() }

    private val prevInputHalf = FloatArray(halfFft)
    private val overlapTail = FloatArray(halfFft)
    private val noiseProfileMag = FloatArray(halfFft + 1) { 180f }
    private val prevCleanMag = FloatArray(halfFft + 1)
    private val fftReal = FloatArray(fftSize)
    private val fftImag = FloatArray(fftSize)

    // Динамическая АРУ (AGC) и вокальный детектор
    private var agcEnvelope = 1.0f
    private var speechHangoverFrames = 0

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
        isYieldedToExternalApp.set(false)
        VoiceSessionBridge.arbiter = arbiter
        arbiter.start()
        registerExternalMicWatcher()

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
        isYieldedToExternalApp.set(false)
        SettingsStore.currentMicLevel = 0f
        unregisterExternalMicWatcher()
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
        applyHardwareRecordState()
    }

    private fun applyHardwareRecordState() {
        val shouldPause = isPaused.get() || isYieldedToExternalApp.get()
        if (shouldPause) {
            SettingsStore.currentMicLevel = 0f
        }
        if (!isRunning.get()) return
        val rec = audioRecord ?: return
        try {
            if (shouldPause) {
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

    private fun registerExternalMicWatcher() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        if (recordingCallback != null) return

        val cb = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
                val ownSessionId = audioRecord?.audioSessionId ?: -1
                val otherAppRecording = configs.any { cfg ->
                    cfg.clientAudioSessionId != ownSessionId
                }

                if (otherAppRecording && !isYieldedToExternalApp.get()) {
                    isYieldedToExternalApp.set(true)
                    releaseHardwareAudioEffects()
                    applyHardwareRecordState()
                    SettingsStore.voiceEngineStatus = AppStrings.tr(
                        "Микрофон занят другим приложением...",
                        "Microphone in use by another app..."
                    )
                    AppLog.i("VOICE", "Уступил микрофон и очистил эффекты для стороннего приложения")
                } else if (!otherAppRecording && isYieldedToExternalApp.get()) {
                    isYieldedToExternalApp.set(false)
                    audioRecord?.audioSessionId?.let { attachHardwareAudioEffects(it) }
                    applyHardwareRecordState()
                    if (isRunning.get() && !isPaused.get()) {
                        SettingsStore.voiceEngineStatus = AppStrings.tr(
                            "Микрофон активен — жду «${SettingsStore.voiceWakeWord}»",
                            "Mic active — waiting for \"${SettingsStore.voiceWakeWord}\""
                        )
                    }
                    AppLog.i("VOICE", "Стороннее приложение освободило микрофон — возобновляю прослушивание")
                }
            }
        }
        recordingCallback = cb
        runCatching {
            audioManager.registerAudioRecordingCallback(cb, mainHandler)
        }
    }

    private fun unregisterExternalMicWatcher() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        recordingCallback?.let { cb ->
            runCatching { audioManager.unregisterAudioRecordingCallback(cb) }
        }
        recordingCallback = null
    }

    private fun resolveTargetLangKey(): String {
        val tag = SettingsStore.resolveVoiceLocaleTag()
        return if (tag.startsWith("ru", ignoreCase = true)) "ru" else "en"
    }

    private fun releaseHardwareAudioEffects() {
        runCatching { hwNoiseSuppressor?.release() }
        hwNoiseSuppressor = null
        runCatching { hwEchoCanceler?.release() }
        hwEchoCanceler = null
    }

    private fun attachHardwareAudioEffects(sessionId: Int) {
        releaseHardwareAudioEffects()
        if (sessionId <= 0) return

        // Используем только локальные эффекты сессии (NS + AEC).
        // Аппаратный AutomaticGainControl намеренно НЕ включаем, чтобы не менять усиление
        // микрофонного тракта на уровне HAL для Telegram, WhatsApp и диктофона.
        if (SettingsStore.micNoiseSuppression && NoiseSuppressor.isAvailable()) {
            runCatching {
                hwNoiseSuppressor = NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            }
        }
        if (SettingsStore.micEchoCanceler && AcousticEchoCanceler.isAvailable()) {
            runCatching {
                hwEchoCanceler = AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
            }
        }
        AppLog.i(
            "VOICE",
            "Локальные эффекты сессии: NS=${hwNoiseSuppressor?.enabled == true}, AEC=${hwEchoCanceler?.enabled == true}"
        )
    }

    private fun stopWorkerOnly() {
        releaseHardwareAudioEffects()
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

    private fun resetDspState() {
        hp1PrevIn = 0f
        hp1PrevOut = 0f
        hp2PrevIn = 0f
        hp2PrevOut = 0f
        lp1Prev = 0f
        lp2Prev = 0f
        preEmphPrev = 0f
        prevInputHalf.fill(0f)
        overlapTail.fill(0f)
        noiseProfileMag.fill(180f)
        prevCleanMag.fill(0f)
        agcEnvelope = 1.0f
        speechHangoverFrames = 0
    }

    @SuppressLint("MissingPermission")
    private fun runCaptureLoop(targetLang: String) {
        var recognizer: Recognizer? = null
        resetDspState()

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
            if (!isYieldedToExternalApp.get()) {
                attachHardwareAudioEffects(rec.audioSessionId)
            }

            recognizer = Recognizer(model, sampleRate.toFloat()).apply {
                runCatching { setWords(true) }
            }

            if (!isPaused.get() && !isYieldedToExternalApp.get()) {
                rec.startRecording()
            }

            val gainPct = (SettingsStore.micGain * 100f).roundToInt()
            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Микрофон активен ($gainPct%) — жду «${SettingsStore.voiceWakeWord}»",
                "Mic active ($gainPct%) — waiting for \"${SettingsStore.voiceWakeWord}\""
            )
            AppLog.i("VOICE", "Микрофон запущен (16 kHz, gain=$gainPct%, wakeWord='${SettingsStore.voiceWakeWord}')")

            val buffer = ShortArray(1024)
            while (isRunning.get() && !Thread.currentThread().isInterrupted) {
                if (isPaused.get() || isYieldedToExternalApp.get()) {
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
                    val rmsLevel = processSpeechDsp(buffer, read, SettingsStore.micGain)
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
                    Thread.sleep(20L)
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
            unregisterExternalMicWatcher()
            releaseHardwareAudioEffects()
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

    private fun processSpeechDsp(samples: ShortArray, count: Int, rawGain: Float): Float {
        if (count <= 0) return 0f
        val userGain = rawGain.coerceIn(1.0f, 3.8f)
        val filtered = FloatArray(count)
        val musicActiveNow = SettingsStore.isTrackPlaying ||
            audioManager.isMusicActive ||
            MediaControlManager.isAnyMusicPlaying(appCtx)

        // Шаг 1: Каскадный полосовой фильтр 2-го порядка (260 Гц .. 3600 Гц) + подсчёт Zero-Crossing Rate (ZCR)
        var zeroCrossings = 0
        var prevSign = 0
        for (i in 0 until count) {
            val x = samples[i].toFloat()

            val hp1 = 0.905f * (hp1PrevOut + x - hp1PrevIn)
            hp1PrevIn = x
            hp1PrevOut = hp1

            val hp2 = 0.898f * (hp2PrevOut + hp1 - hp2PrevIn)
            hp2PrevIn = hp1
            hp2PrevOut = hp2

            val lp1 = lp1Prev + 0.56f * (hp2 - lp1Prev)
            lp1Prev = lp1
            val lp2 = lp2Prev + 0.56f * (lp1 - lp2Prev)
            lp2Prev = lp2

            filtered[i] = lp2
            val sign = if (lp2 >= 0f) 1 else -1
            if (prevSign != 0 && sign != prevSign) {
                zeroCrossings++
            }
            prevSign = sign
        }

        // Шум воды / шипение имеет высокий ZCR (> 0.31); вокальная речь имеет ZCR в диапазоне 0.04..0.28
        val zcrRatio = zeroCrossings.toFloat() / count.toFloat()
        val isWaterOrHissLike = zcrRatio > 0.31f

        // Шаг 2: Пофреймовое спектральное шумоподавление (FFT 256 точек, Эфраим–Малах + подавление воды)
        val numHops = count / halfFft
        var speechDetectedInChunk = false

        for (hop in 0 until numHops) {
            val offset = hop * halfFft

            for (i in 0 until halfFft) {
                fftReal[i] = prevInputHalf[i] * hannWindow[i]
                fftImag[i] = 0f
            }
            for (i in 0 until halfFft) {
                val cur = filtered[offset + i]
                fftReal[halfFft + i] = cur * hannWindow[halfFft + i]
                fftImag[halfFft + i] = 0f
                prevInputHalf[i] = cur
            }

            fft(fftReal, fftImag, inverse = false)

            // Форманты человеческого голоса: бины 4..36 (250 Гц .. 2250 Гц)
            // Высокочастотный шум воды: бины 44..96 (2750 Гц .. 6000 Гц)
            var vocalFormantEnergy = 0f
            var vocalNoiseEnergy = 0f
            var highHissEnergy = 0f

            for (k in 4..36) {
                val mag = hypot(fftReal[k], fftImag[k])
                vocalFormantEnergy += mag
                vocalNoiseEnergy += noiseProfileMag[k]
            }
            for (k in 44..96) {
                highHissEnergy += hypot(fftReal[k], fftImag[k])
            }

            val snrRatio = vocalFormantEnergy / max(vocalNoiseEnergy, 1f)
            val hissDominance = highHissEnergy / max(vocalFormantEnergy, 1f)
            val isLikelySpeech = !isWaterOrHissLike &&
                hissDominance < 1.35f &&
                snrRatio > (if (musicActiveNow) 1.55f else 1.42f)

            if (isLikelySpeech) {
                speechHangoverFrames = 20
                speechDetectedInChunk = true
            } else if (speechHangoverFrames > 0) {
                speechHangoverFrames--
            }

            val noiseAdaptUp = when {
                speechHangoverFrames == 0 -> 0.065f
                isWaterOrHissLike -> 0.040f
                else -> 0.002f
            }
            val noiseAdaptDown = 0.24f
            val overSubtraction = when {
                isWaterOrHissLike -> 1.85f
                musicActiveNow -> 1.65f
                else -> 1.35f
            }
            val spectralFloor = if (speechHangoverFrames > 0) 0.11f else 0.05f

            for (k in 0..halfFft) {
                val re = fftReal[k]
                val im = fftImag[k]
                val mag = hypot(re, im)

                val nMag = noiseProfileMag[k]
                noiseProfileMag[k] = if (mag < nMag) {
                    nMag * (1f - noiseAdaptDown) + mag * noiseAdaptDown
                } else {
                    nMag * (1f - noiseAdaptUp) + mag * noiseAdaptUp
                }.coerceAtLeast(15f)

                val updatedNoise = noiseProfileMag[k]
                val postSnr = max((mag * mag) / max(updatedNoise * updatedNoise * overSubtraction, 1f) - 1f, 0f)
                val priorSnr = 0.82f * ((prevCleanMag[k] * prevCleanMag[k]) / max(updatedNoise * updatedNoise, 1f)) +
                    0.18f * postSnr
                val wienerGain = (priorSnr / (1f + priorSnr)).coerceIn(spectralFloor, 1.0f)

                val cleanMag = mag * wienerGain
                prevCleanMag[k] = cleanMag

                fftReal[k] = re * wienerGain
                fftImag[k] = im * wienerGain
                if (k in 1 until halfFft) {
                    val mirror = fftSize - k
                    fftReal[mirror] = fftReal[mirror] * wienerGain
                    fftImag[mirror] = fftImag[mirror] * wienerGain
                }
            }

            fft(fftReal, fftImag, inverse = true)

            for (i in 0 until halfFft) {
                filtered[offset + i] = overlapTail[i] + fftReal[i]
                overlapTail[i] = fftReal[halfFft + i]
            }
        }

        if (speechDetectedInChunk && musicActiveNow) {
            arbiter.onFastVoiceActivityHint()
        }

        // Шаг 3: Вокальная АРУ (AGC) + Pre-emphasis + мягкий лимитер
        var cleanSumSq = 0.0
        for (i in 0 until count) {
            val v = filtered[i]
            cleanSumSq += (v * v).toDouble()
        }
        val cleanRms = sqrt(cleanSumSq / count.toDouble()).toFloat()

        val targetSpeechRms = 5200f
        val desiredAgc = if (speechHangoverFrames > 0 && cleanRms > 110f) {
            (targetSpeechRms / cleanRms).coerceIn(0.85f, 3.4f)
        } else {
            0.75f
        }
        agcEnvelope = if (desiredAgc > agcEnvelope) {
            agcEnvelope * 0.76f + desiredAgc * 0.24f
        } else {
            agcEnvelope * 0.58f + desiredAgc * 0.42f
        }

        val totalGain = (userGain * agcEnvelope).coerceIn(0.65f, 4.8f)
        val threshold = 24000f
        val maxVal = 32767f
        val headroom = maxVal - threshold

        var outSumSq = 0.0
        for (i in 0 until count) {
            val s = filtered[i]
            val emphasized = s - 0.26f * preEmphPrev
            preEmphPrev = s

            var amplified = emphasized * totalGain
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
        return (outRms / 11000f).coerceIn(0f, 1f)
    }

    private fun fft(real: FloatArray, imag: FloatArray, inverse: Boolean) {
        val n = fftSize
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]
                real[i] = real[j]
                real[j] = tr
                val ti = imag[i]
                imag[i] = imag[j]
                imag[j] = ti
            }
        }

        var len = 2
        while (len <= n) {
            val halfLen = len shr 1
            val step = n / len
            for (i in 0 until n step len) {
                var tableIdx = 0
                for (k in 0 until halfLen) {
                    val wr = cosTable[tableIdx]
                    val wi = if (inverse) sinTable[tableIdx] else -sinTable[tableIdx]
                    val evenIdx = i + k
                    val oddIdx = evenIdx + halfLen

                    val tr = wr * real[oddIdx] - wi * imag[oddIdx]
                    val ti = wr * imag[oddIdx] + wi * real[oddIdx]

                    real[oddIdx] = real[evenIdx] - tr
                    imag[oddIdx] = imag[evenIdx] - ti
                    real[evenIdx] += tr
                    imag[evenIdx] += ti

                    tableIdx += step
                }
            }
            len = len shl 1
        }

        if (inverse) {
            val invN = 1f / n.toFloat()
            for (i in 0 until n) {
                real[i] *= invN
                imag[i] *= invN
            }
        }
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
        val sources = buildList {
            add(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                add(MediaRecorder.AudioSource.UNPROCESSED)
            }
            add(MediaRecorder.AudioSource.MIC)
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

    fun openFollowUpConversationWindow(speechDurationMs: Long = 0L) {
        arbiter?.openFollowUpConversationWindow(speechDurationMs)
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
