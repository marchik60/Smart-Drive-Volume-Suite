package com.smartvolume.pro.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.KeyEvent
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.util.Locale
import kotlin.concurrent.thread

data class SpeechEngineCheckResult(
    val isRecognizerAvailable: Boolean,
    val isTtsAndLanguageReady: Boolean,
    val hasInternet: Boolean,
    val missingDetails: String
)

class OfflineVoiceEngine(private val context: Context) {

    companion object {
        private const val SAMPLE_RATE = 16000

        fun isInternetAvailable(context: Context): Boolean {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }

        fun checkSpeechCapabilities(context: Context, onResult: (SpeechEngineCheckResult) -> Unit) {
            val hasInternet = isInternetAvailable(context)
            val recAvailable = SpeechRecognizer.isRecognitionAvailable(context)
            val pm = context.packageManager
            val recServices = pm.queryIntentServices(Intent("android.speech.RecognitionService"), 0)
            val hasSpeechApp = recAvailable || recServices.isNotEmpty()

            val targetLocale = if (AppStrings.isEnglish()) Locale.US else Locale("ru", "RU")
            var ttsRef: TextToSpeech? = null
            ttsRef = TextToSpeech(context.applicationContext) { status ->
                val langStatus = if (status == TextToSpeech.SUCCESS) {
                    ttsRef?.isLanguageAvailable(targetLocale) ?: TextToSpeech.LANG_MISSING_DATA
                } else {
                    TextToSpeech.LANG_NOT_SUPPORTED
                }
                val langReady = langStatus >= TextToSpeech.LANG_AVAILABLE
                try { ttsRef?.shutdown() } catch (_: Exception) { }

                val missingList = mutableListOf<String>()
                if (!hasSpeechApp && !WakeWordModelManager.isModelReady(context)) {
                    missingList.add(
                        AppStrings.tr(
                            "Служба распознавания речи (Google Speech Services)",
                            "Speech Recognition Service (Google Speech Services)"
                        )
                    )
                }
                if (!langReady) {
                    missingList.add(
                        AppStrings.tr(
                            "Синтезатор речи / языковой пакет (${if (AppStrings.isEnglish()) "English" else "Русский"})",
                            "Speech Synthesis / Language pack (${if (AppStrings.isEnglish()) "English" else "Russian"})"
                        )
                    )
                }

                onResult(
                    SpeechEngineCheckResult(
                        isRecognizerAvailable = hasSpeechApp || WakeWordModelManager.isModelReady(context),
                        isTtsAndLanguageReady = langReady,
                        hasInternet = hasInternet,
                        missingDetails = missingList.joinToString("\n• ", prefix = if (missingList.isNotEmpty()) "• " else "")
                    )
                )
            }
        }

        fun openInstallVoiceData(context: Context) {
            val intents = listOf(
                Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) },
                Intent("com.android.settings.TTS_SETTINGS").apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) },
                Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) },
                Intent(android.provider.Settings.ACTION_LOCALE_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            )
            for (intent in intents) {
                try {
                    if (intent.resolveActivity(context.packageManager) != null) {
                        context.startActivity(intent)
                        return
                    }
                } catch (_: Exception) { }
            }
        }
    }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private val assistantHelper = OnlineAssistantHelper(context) {
        // Вызывается по завершении голосового ответа помощника — возвращаем музыку
        mainHandler.post {
            endAssistantInteractionAndResumeMusic()
        }
    }

    // Vosk фоновый детектор имени (работает БЕЗ захвата аудиофокуса — музыка играет беспрерывно)
    private var voskModel: Model? = null
    private var audioRecord: AudioRecord? = null

    @Volatile
    private var isEngineRunning = false

    @Volatile
    private var isPassiveWakeListening = false

    @Volatile
    private var isActiveCommandSession = false

    // Запоминаем, играла ли музыка до обращения к помощнику
    private var wasMusicActiveBeforeWake = false
    private var interactionFocusRequest: AudioFocusRequest? = null
    private var activeSpeechRecognizer: SpeechRecognizer? = null
    private var lastCommandTimestamp = 0L

    fun start() {
        if (!SettingsStore.voiceAssistantEnabled) {
            stop()
            return
        }
        if (isEngineRunning) return
        isEngineRunning = true

        WakeWordModelManager.loadOrDownloadModel(
            context = context,
            onReady = { model ->
                if (!isEngineRunning) {
                    try { model.close() } catch (_: Exception) { }
                    return@loadOrDownloadModel
                }
                voskModel = model
                startPassiveWakeWordLoop()
            },
            onStatus = { statusText ->
                SettingsStore.voiceEngineStatus = statusText
            }
        )
    }

    fun stop() {
        isEngineRunning = false
        isPassiveWakeListening = false
        isActiveCommandSession = false
        mainHandler.removeCallbacksAndMessages(null)
        stopAudioRecordSafely()
        mainHandler.post {
            destroyActiveSpeechRecognizer()
            releaseInteractionAudioFocus()
            assistantHelper.shutdown()
            SettingsStore.voiceEngineStatus = AppStrings.tr("Выключен", "Disabled")
        }
    }

    /**
     * Пассивное прослушивание имени помощника («Марчик») через AudioRecord + Vosk.
     * Не запрашивает аудиофокус -> музыка на любом смартфоне/магнитоле играет беспрерывно.
     */
    @SuppressLint("MissingPermission")
    private fun startPassiveWakeWordLoop() {
        if (!isEngineRunning || isPassiveWakeListening || isActiveCommandSession) return
        val model = voskModel ?: return

        isPassiveWakeListening = true
        SettingsStore.voiceEngineStatus = AppStrings.tr("Жду имя ассистента", "Waiting for wake word")

        thread(name = "PassiveWakeListener") {
            var recognizer: Recognizer? = null
            try {
                val minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(4096)

                val recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    recorder.release()
                    isPassiveWakeListening = false
                    SettingsStore.voiceEngineStatus = AppStrings.tr("Микрофон занят", "Microphone busy")
                    return@thread
                }

                audioRecord = recorder
                recognizer = Recognizer(model, SAMPLE_RATE.toFloat())
                recorder.startRecording()

                val buffer = ShortArray(2048)
                while (isEngineRunning && isPassiveWakeListening && !isActiveCommandSession) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        val isFinal = recognizer.acceptWaveForm(buffer, read)
                        val jsonText = if (isFinal) recognizer.result else recognizer.partialResult
                        val heard = extractVoskText(jsonText, isFinal)

                        if (heard.isNotBlank()) {
                            val wakeCheck = checkWakeWordAndTrailingCommand(heard)
                            if (wakeCheck != null) {
                                val (matchedWake, trailingCommand) = wakeCheck
                                AppLog.i("Voice", "Активация по имени '$matchedWake' (фраза: '$heard')")
                                SettingsStore.lastVoiceHeard = heard

                                // Останавливаем фоновый AudioRecord и переходим в активный диалог
                                isPassiveWakeListening = false
                                stopAudioRecordSafely()
                                mainHandler.post {
                                    onWakeWordTriggered(trailingCommand)
                                }
                                break
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                AppLog.e("Voice", "Ошибка фонового детектора: ${e.message}")
            } finally {
                isPassiveWakeListening = false
                try { recognizer?.close() } catch (_: Exception) { }
                stopAudioRecordSafely()
            }
        }
    }

    private fun stopAudioRecordSafely() {
        try {
            audioRecord?.stop()
        } catch (_: Exception) { }
        try {
            audioRecord?.release()
        } catch (_: Exception) { }
        audioRecord = null
    }

    private fun extractVoskText(jsonStr: String, isFinal: Boolean): String {
        return try {
            val obj = JSONObject(jsonStr)
            val key = if (isFinal) "text" else "partial"
            obj.optString(key, "").trim().lowercase(Locale.getDefault())
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Проверяет, прозвучало ли имя помощника. Возвращает Pair(имя, хвост_команды_если_сказали_слитно).
     */
    private fun checkWakeWordAndTrailingCommand(phrase: String): Pair<String, String>? {
        val wakeVariants = AppStrings.getWakeWordVariants(SettingsStore.wakeWord)
        val cleaned = phrase
            .replace(Regex("[^\\p{L}\\p{Nd}\\s]"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")
        if (cleaned.isBlank()) return null

        val words = cleaned.split(" ")
        val wakeIdx = words.indexOfFirst { token ->
            wakeVariants.any { variant -> isWordCloseMatch(token, variant) }
        }
        if (wakeIdx == -1) return null

        val trailing = if (wakeIdx + 1 < words.size) {
            words.drop(wakeIdx + 1).joinToString(" ")
        } else {
            ""
        }
        return words[wakeIdx] to trailing
    }

    /**
     * Сработало имя помощника:
     * 1) Ставим музыку на паузу (если она играла)
     * 2) Подаём звуковой сигнал (бип)
     * 3) Слушаем команду / вопрос
     */
    private fun onWakeWordTriggered(trailingCommandFromVosk: String) {
        if (!isEngineRunning || isActiveCommandSession) return
        isActiveCommandSession = true
        SettingsStore.voiceEngineStatus = AppStrings.tr("Слушаю команду...", "Listening for command...")

        // Запоминаем состояние плеера и ставим музыку на паузу
        wasMusicActiveBeforeWake = audioManager.isMusicActive
        pauseMusicForAssistant()
        playActivationBeep()

        // Запускаем распознавание команды после короткой паузы (чтобы бип не попал в микрофон)
        mainHandler.postDelayed({
            if (!isEngineRunning) return@postDelayed
            startActiveCommandRecognition(fallbackCommand = trailingCommandFromVosk)
        }, 320L)
    }

    private fun pauseMusicForAssistant() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .build()
                interactionFocusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                )
            }
        } catch (_: Exception) { }

        if (wasMusicActiveBeforeWake) {
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
        }
    }

    private fun releaseInteractionAudioFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                interactionFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(null)
            }
        } catch (_: Exception) { }
        interactionFocusRequest = null
    }

    private fun endAssistantInteractionAndResumeMusic() {
        destroyActiveSpeechRecognizer()
        releaseInteractionAudioFocus()

        if (wasMusicActiveBeforeWake) {
            mainHandler.postDelayed({
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
            }, 250L)
        }
        wasMusicActiveBeforeWake = false
        isActiveCommandSession = false

        // Возвращаемся в фоновый режим ожидания имени («Марчик») без паузы музыки
        if (isEngineRunning && SettingsStore.voiceAssistantEnabled) {
            mainHandler.postDelayed({
                startPassiveWakeWordLoop()
            }, 450L)
        }
    }

    private fun playActivationBeep() {
        try {
            val toneGen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85)
            toneGen.startTone(ToneGenerator.TONE_PROP_BEEP, 160)
            mainHandler.postDelayed({
                try { toneGen.release() } catch (_: Exception) { }
            }, 250L)
        } catch (_: Exception) { }
    }

    /**
     * Активное распознавание команды/вопроса после слова «Марчик».
     * Использует SpeechRecognizer (если доступен) или Vosk-распознаватель команды, если Google Speech отсутствует.
     */
    private fun startActiveCommandRecognition(fallbackCommand: String) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            destroyActiveSpeechRecognizer()
            try {
                val sr = SpeechRecognizer.createSpeechRecognizer(context)
                activeSpeechRecognizer = sr

                // Страховочный таймаут 6.5 сек, если пользователь промолчал после «Марчик»
                val timeoutRunnable = Runnable {
                    AppLog.i("Voice", "Таймаут ожидания команды")
                    if (fallbackCommand.length >= 3) {
                        handleRecognizedCommandOrQuestion(fallbackCommand)
                    } else {
                        endAssistantInteractionAndResumeMusic()
                    }
                }
                mainHandler.postDelayed(timeoutRunnable, 6500L)

                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}

                    override fun onError(error: Int) {
                        mainHandler.removeCallbacks(timeoutRunnable)
                        if (fallbackCommand.length >= 3) {
                            handleRecognizedCommandOrQuestion(fallbackCommand)
                        } else {
                            endAssistantInteractionAndResumeMusic()
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        mainHandler.removeCallbacks(timeoutRunnable)
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                        val bestPhrase = matches.firstOrNull().orEmpty().ifBlank { fallbackCommand }
                        if (bestPhrase.isNotBlank()) {
                            SettingsStore.lastVoiceHeard = bestPhrase
                            handleRecognizedCommandOrQuestion(bestPhrase)
                        } else {
                            endAssistantInteractionAndResumeMusic()
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    val langTag = if (AppStrings.isEnglish()) "en-US" else "ru-RU"
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
                }
                sr.startListening(intent)
                return
            } catch (e: Exception) {
                AppLog.e("Voice", "Ошибка SpeechRecognizer: ${e.message}")
            }
        }

        // Если системного SpeechRecognizer нет (например, урезанная прошивка ГУ) — слушаем команду через сам Vosk
        listenCommandWithVoskFallback(fallbackCommand)
    }

    @SuppressLint("MissingPermission")
    private fun listenCommandWithVoskFallback(initialTrailing: String) {
        val model = voskModel
        if (model == null) {
            if (initialTrailing.isNotBlank()) {
                handleRecognizedCommandOrQuestion(initialTrailing)
            } else {
                endAssistantInteractionAndResumeMusic()
            }
            return
        }

        thread(name = "VoskCommandListener") {
            var recognizer: Recognizer? = null
            var capturedText = initialTrailing
            try {
                val minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(4096)
                val recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    recorder.release()
                    mainHandler.post { endAssistantInteractionAndResumeMusic() }
                    return@thread
                }
                audioRecord = recorder
                recognizer = Recognizer(model, SAMPLE_RATE.toFloat())
                recorder.startRecording()

                val deadline = SystemClock.elapsedRealtime() + 4500L
                val buffer = ShortArray(2048)
                while (isEngineRunning && SystemClock.elapsedRealtime() < deadline) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0 && recognizer.acceptWaveForm(buffer, read)) {
                        val res = extractVoskText(recognizer.result, true)
                        if (res.isNotBlank()) {
                            capturedText = res
                            break
                        }
                    }
                }
                if (capturedText.isBlank()) {
                    val finalRes = extractVoskText(recognizer.finalResult, true)
                    if (finalRes.isNotBlank()) capturedText = finalRes
                }
            } catch (_: Exception) {
            } finally {
                try { recognizer?.close() } catch (_: Exception) { }
                stopAudioRecordSafely()
            }

            mainHandler.post {
                if (capturedText.isNotBlank()) {
                    SettingsStore.lastVoiceHeard = capturedText
                    handleRecognizedCommandOrQuestion(capturedText)
                } else {
                    endAssistantInteractionAndResumeMusic()
                }
            }
        }
    }

    private fun destroyActiveSpeechRecognizer() {
        try {
            activeSpeechRecognizer?.stopListening()
            activeSpeechRecognizer?.cancel()
            activeSpeechRecognizer?.destroy()
        } catch (_: Exception) { }
        activeSpeechRecognizer = null
    }

    private fun handleRecognizedCommandOrQuestion(rawPhrase: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastCommandTimestamp < 1000L) {
            endAssistantInteractionAndResumeMusic()
            return
        }
        lastCommandTimestamp = now

        // Очищаем фразу и отрезаем слово-активатор, если пользователь повторил «Марчик, ...»
        var cleaned = rawPhrase
            .lowercase(Locale.getDefault())
            .replace(Regex("[^\\p{L}\\p{Nd}\\s]"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")

        val wakeVariants = AppStrings.getWakeWordVariants(SettingsStore.wakeWord)
        val words = cleaned.split(" ")
        if (words.isNotEmpty() && wakeVariants.any { isWordCloseMatch(words.first(), it) }) {
            cleaned = words.drop(1).joinToString(" ")
        }

        if (cleaned.isBlank()) {
            endAssistantInteractionAndResumeMusic()
            return
        }

        // 1. Проверяем локальные команды управления авто/звуком/плеером
        val cmdResult = executeVoiceCommand(cleaned)
        if (cmdResult != CommandOutcome.NOT_A_COMMAND) {
            AppLog.i("Voice", "Команда выполнена: '$cleaned' ($cmdResult)")
            // Если пользователь попросил поставить на паузу — не возобновляем музыку автоматически
            if (cmdResult == CommandOutcome.EXECUTED_KEEP_PAUSED) {
                wasMusicActiveBeforeWake = false
            }
            endAssistantInteractionAndResumeMusic()
            return
        }

        // 2. Иначе это вопрос в интернет — после ответа TTS сам вызовет endAssistantInteractionAndResumeMusic()
        AppLog.i("Voice", "Вопрос помощнику: '$cleaned'")
        assistantHelper.handleQuestion(cleaned)
    }

    private enum class CommandOutcome {
        NOT_A_COMMAND,
        EXECUTED_RESUME_MUSIC,
        EXECUTED_KEEP_PAUSED
    }

    private fun executeVoiceCommand(cmd: String): CommandOutcome {
        val tokens = cmd.split(" ")
        if (tokens.size > 5) return CommandOutcome.NOT_A_COMMAND

        val numberToken = tokens.firstOrNull { it.toIntOrNull() != null }?.toIntOrNull()
        if (numberToken != null && (cmd.contains("громк") || cmd.contains("звук") || cmd.contains("volume"))) {
            val max = SettingsStore.maxVolumeSteps.coerceAtLeast(15)
            val target = numberToken.coerceIn(0, max)
            SettingsStore.baseVolume = target
            SettingsStore.isMuted = (target == 0)
            VolumeController.applyTargetVolume(context, target, showSystemUi = true)
            return CommandOutcome.EXECUTED_RESUME_MUSIC
        }

        return when {
            tokens.any { it in setOf("громче", "погромче", "прибавь", "добавь", "увеличь", "louder", "up") } -> {
                VolumeController.stepVolume(context, 3, showUi = true)
                CommandOutcome.EXECUTED_RESUME_MUSIC
            }
            tokens.any { it in setOf("тише", "потише", "убавь", "уменьши", "quieter", "down") } -> {
                VolumeController.stepVolume(context, -3, showUi = true)
                CommandOutcome.EXECUTED_RESUME_MUSIC
            }
            tokens.any { it in setOf("мут", "беззвучный", "тишина", "заглуши", "mute", "unmute") } -> {
                VolumeController.toggleMute(context)
                CommandOutcome.EXECUTED_RESUME_MUSIC
            }
            tokens.any { it in setOf("дальше", "следующий", "трек", "песню", "next", "skip") } -> {
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                CommandOutcome.EXECUTED_RESUME_MUSIC
            }
            tokens.any { it in setOf("назад", "предыдущий", "верни", "back", "previous") } -> {
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                CommandOutcome.EXECUTED_RESUME_MUSIC
            }
            tokens.any { it in setOf("пауза", "стоп", "останови", "выключи", "pause", "stop") } &&
                !cmd.contains("погод") -> {
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
                CommandOutcome.EXECUTED_KEEP_PAUSED
            }
            tokens.any { it in setOf("играй", "включи", "продолжи", "музыку", "плей", "play", "resume") } -> {
                wasMusicActiveBeforeWake = true
                CommandOutcome.EXECUTED_RESUME_MUSIC
            }
            else -> CommandOutcome.NOT_A_COMMAND
        }
    }

    private fun isWordCloseMatch(token: String, target: String): Boolean {
        if (token == target) return true
        if (target.length < 4 || kotlin.math.abs(token.length - target.length) > 1) return false
        return levenshtein(token, target) <= 1
    }

    private fun levenshtein(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = i - 1
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                dp[j] = if (a[i - 1] == b[j - 1]) prev else 1 + minOf(prev, dp[j], dp[j - 1])
                prev = temp
            }
        }
        return dp[b.length]
    }

    private fun dispatchMediaKey(keyCode: Int) {
        val eventTime = SystemClock.uptimeMillis()
        audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0))
        audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0))
    }
}
