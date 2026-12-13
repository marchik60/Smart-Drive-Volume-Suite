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
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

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
        if (SettingsStore.isInspectorRecordingNow) {
            ProDriveFeaturesManager.stopInspectorRecording()
        }
        onlineAssistant.stopSpeaking()
        arbiter.stop()
        stopWorkerOnly()
        SettingsStore.voiceEngineStatus = AppStrings.tr("Остановлен", "Stopped")
    }

    fun setPaused(paused: Boolean) {
        isPaused.set(paused)
        if (paused) {
            SettingsStore.currentMicLevel = 0f
        }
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
            val pcmByteBuffer = ByteArray(buffer.size * 2)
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

                    if (SettingsStore.isInspectorRecordingNow) {
                        for (i in 0 until read) {
                            val sample = buffer[i].toInt()
                            pcmByteBuffer[i * 2] = (sample and 0xFF).toByte()
                            pcmByteBuffer[i * 2 + 1] = ((sample shr 8) and 0xFF).toByte()
                        }
                        ProDriveFeaturesManager.feedInspectorPcmChunk(pcmByteBuffer, read * 2)
                    }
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
     * Двухкаскадный фильтр верхних частот (срезает DC-смещение питания и низкочастотный гул/бас музыки < 160 Гц),
     * усиливает сигнал на [rawGain] с мягким шумопорогом и лимитером без жёсткого клиппинга согласных.
     */
    private fun applyPreampAndLimiter(samples: ShortArray, count: Int, rawGain: Float): Float {
        val gain = rawGain.coerceIn(1.0f, 3.0f)
        var sumSq = 0.0
        val threshold = 22500f
        val maxVal = 32767f
        val headroom = maxVal - threshold
        val noiseGate = if (SettingsStore.isTrackPlaying) 130f else 85f

        for (i in 0 until count) {
            val x = samples[i].toFloat()

            // 1-й каскад: удаление DC offset
            val hp1 = x - dcPrevInput + 0.992f * dcPrevOutput
            dcPrevInput = x
            dcPrevOutput = hp1

            // 2-й каскад: ослабление низкочастотного гула салона и баса музыки (~150 Гц при 16 кГц)
            val hp2 = hp1 - bassPrevInput + 0.942f * bassPrevOutput
            bassPrevInput = hp1
            bassPrevOutput = hp2

            val gated = if (abs(hp2) < noiseGate) hp2 * 0.18f else hp2

            var amplified = gated * gain
            val absAmp = abs(amplified)
            if (absAmp > threshold) {
                val excess = absAmp - threshold
                val compressed = threshold + headroom * (excess / (excess + headroom))
                amplified = if (amplified >= 0f) compressed else -compressed
            }

            val finalSample = amplified.roundToInt().coerceIn(-32768, 32767)
            samples[i] = finalSample.toShort()
            sumSq += (finalSample * finalSample).toDouble()
        }

        val rms = sqrt(sumSq / count.coerceAtLeast(1)).toFloat()
        return (rms / 12000f).coerceIn(0f, 1f)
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
        // Если включено эхоподавление (AEC), VOICE_COMMUNICATION активирует системный DSP-фильтр
        // вычитания звука музыки из микрофона на большинстве смартфонов и магнитол.
        val sources = buildList {
            if (SettingsStore.micEchoCanceler) {
                add(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
            }
            add(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                add(MediaRecorder.AudioSource.UNPROCESSED)
            }
            add(MediaRecorder.AudioSource.MIC)
            if (!SettingsStore.micEchoCanceler) {
                add(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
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
                    if (NoiseSuppressor.isAvailable()) {
                        runCatching {
                            nsEffect = NoiseSuppressor.create(sessionId)?.apply {
                                enabled = SettingsStore.micNoiseSuppression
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

    private fun ensureModelAvailable(langKey: String): File? {
        val langDir = File(appCtx.filesDir, "vosk_models/$langKey")
        findValidVoskDir(langDir)?.let { return it }

        val rootAssets = runCatching { appCtx.assets.list("") }.getOrNull().orEmpty()
        for (entry in rootAssets) {
            if (entry.contains("vosk", ignoreCase = true) || entry.contains("model", ignoreCase = true)) {
                val targetDir = File(appCtx.filesDir, entry)
                if (copyAssetFolder(entry, targetDir)) {
                    findValidVoskDir(targetDir)?.let { return it }
                }
            }
        }

        val downloadUrl = if (langKey == "ru") MODEL_URL_RU else MODEL_URL_EN
        return downloadAndExtractModel(downloadUrl, langDir, langKey)
    }

    private fun downloadAndExtractModel(urlStr: String, targetLangDir: File, langKey: String): File? {
        val tempZip = File(appCtx.cacheDir, "vosk_model_$langKey.zip.part")
        var connection: HttpURLConnection? = null
        try {
            AppLog.i("VOICE", "Скачивание модели Vosk ($langKey): $urlStr")
            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Скачивание голосовой модели ($langKey): 0%...",
                "Downloading voice model ($langKey): 0%..."
            )

            var currentUrl = urlStr
            var redirects = 0
            while (redirects < 5) {
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "SmartDriveSuite/2.0")
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (location.isNullOrBlank()) break
                    currentUrl = location
                    redirects++
                } else {
                    connection = conn
                    break
                }
            }

            val conn = connection ?: return null
            if (conn.responseCode !in 200..299) {
                AppLog.e("VOICE", "Ошибка сервера при скачивании модели: HTTP ${conn.responseCode}")
                return null
            }

            val totalBytes = conn.contentLengthLong
            var downloadedBytes = 0L
            var lastReportedPct = -1

            if (tempZip.exists()) tempZip.delete()

            BufferedInputStream(conn.inputStream, 16_384).use { input ->
                FileOutputStream(tempZip).use { output ->
                    val chunk = ByteArray(16_384)
                    while (true) {
                        if (!isRunning.get() || Thread.currentThread().isInterrupted) {
                            AppLog.w("VOICE", "Скачивание модели прервано")
                            return null
                        }
                        val read = input.read(chunk)
                        if (read == -1) break
                        output.write(chunk, 0, read)
                        downloadedBytes += read

                        if (totalBytes > 0L) {
                            val pct = ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            if (pct != lastReportedPct && (pct % 5 == 0 || pct == 100)) {
                                lastReportedPct = pct
                                SettingsStore.voiceEngineStatus = AppStrings.tr(
                                    "Скачивание голосовой модели ($langKey): $pct%...",
                                    "Downloading voice model ($langKey): $pct%..."
                                )
                            }
                        } else {
                            val mb = downloadedBytes / (1024 * 1024)
                            SettingsStore.voiceEngineStatus = AppStrings.tr(
                                "Скачивание голосовой модели ($langKey): $mb МБ...",
                                "Downloading voice model ($langKey): $mb MB..."
                            )
                        }
                    }
                    output.flush()
                }
            }

            if (!isRunning.get()) return null

            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Распаковка голосовой модели...",
                "Extracting voice model..."
            )
            AppLog.i("VOICE", "Архив скачан (${downloadedBytes / (1024 * 1024)} МБ), распаковка...")

            if (targetLangDir.exists()) {
                targetLangDir.deleteRecursively()
            }
            targetLangDir.mkdirs()

            val destCanonical = targetLangDir.canonicalPath + File.separator
            ZipInputStream(BufferedInputStream(FileInputStream(tempZip), 16_384)).use { zis ->
                var entry = zis.nextEntry
                val buf = ByteArray(16_384)
                while (entry != null) {
                    if (!isRunning.get() || Thread.currentThread().isInterrupted) {
                        return null
                    }
                    val outFile = File(targetLangDir, entry.name)
                    if (!outFile.canonicalPath.startsWith(destCanonical)) {
                        throw SecurityException("Invalid zip entry path: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            while (true) {
                                val count = zis.read(buf)
                                if (count == -1) break
                                fos.write(buf, 0, count)
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            tempZip.delete()
            val readyDir = findValidVoskDir(targetLangDir)
            if (readyDir != null) {
                AppLog.i("VOICE", "Модель Vosk ($langKey) успешно распакована")
            }
            return readyDir
        } catch (t: Throwable) {
            AppLog.e("VOICE", "Сбой загрузки модели Vosk: ${t.message}")
            return null
        } finally {
            runCatching { connection?.disconnect() }
            if (tempZip.exists()) {
                runCatching { tempZip.delete() }
            }
        }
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

    fun openClarificationWindow(contextPrefix: String, speechDurationMs: Long) {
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
