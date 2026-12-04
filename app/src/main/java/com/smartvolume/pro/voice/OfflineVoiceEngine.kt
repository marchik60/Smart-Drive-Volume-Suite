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
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.view.KeyEvent
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import org.json.JSONArray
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
        // Малый размер чанка (32 мс) для мгновенной реакции на имя без буферной задержки
        private const val READ_CHUNK_SHORTS = 512

        fun isInternetAvailable(context: Context): Boolean {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }

        fun checkSpeechCapabilities(context: Context, onResult: (SpeechEngineCheckResult) -> Unit) {
            val hasInternet = isInternetAvailable(context)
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
                        isRecognizerAvailable = true,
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
        mainHandler.post {
            endAssistantInteractionAndResumeMusic()
        }
    }

    private var voskModel: Model? = null
    private var audioRecord: AudioRecord? = null

    @Volatile
    private var isEngineRunning = false

    @Volatile
    private var isLoopActive = false

    @Volatile
    private var isRespondingNow = false

    private var wasMusicActiveBeforeWake = false
    private var interactionFocusRequest: AudioFocusRequest? = null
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
                startUnifiedFastVoiceLoop()
            },
            onStatus = { statusText ->
                SettingsStore.voiceEngineStatus = statusText
            }
        )
    }

    fun stop() {
        isEngineRunning = false
        isLoopActive = false
        isRespondingNow = false
        mainHandler.removeCallbacksAndMessages(null)
        stopAudioRecordSafely()
        mainHandler.post {
            releaseInteractionAudioFocus()
            assistantHelper.shutdown()
            SettingsStore.voiceEngineStatus = AppStrings.tr("Выключен", "Disabled")
        }
    }

    /**
     * Единый непрерывный аудиопоток без переоткрытия микрофона и без Google SpeechRecognizer:
     * 1) В режиме ожидания работает узкая грамматика ["марчик", "[unk]"] -> срабатывает за ~100 мс.
     * 2) В момент обнаружения имени музыка мгновенно ставится на паузу, а тот же поток
     *    без паузы 0 мс переключается на полнословарный Recognizer для приёма команды.
     */
    @SuppressLint("MissingPermission")
    private fun startUnifiedFastVoiceLoop() {
        if (!isEngineRunning || isLoopActive) return
        val model = voskModel ?: return

        isLoopActive = true
        SettingsStore.voiceEngineStatus = AppStrings.tr("Жду имя ассистента", "Waiting for wake word")

        thread(name = "FastUnifiedVoiceLoop", priority = Thread.MAX_PRIORITY) {
            var wakeRecognizer: Recognizer? = null
            var commandRecognizer: Recognizer? = null
            var lastWakeGrammarJson = ""

            try {
                val minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(2048)

                val recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    recorder.release()
                    isLoopActive = false
                    SettingsStore.voiceEngineStatus = AppStrings.tr("Микрофон занят", "Microphone busy")
                    return@thread
                }

                audioRecord = recorder
                // Предварительно прогреваем полнословарный распознаватель команд, чтобы при активации не было задержки
                commandRecognizer = Recognizer(model, SAMPLE_RATE.toFloat())
                recorder.startRecording()

                val buffer = ShortArray(READ_CHUNK_SHORTS)
                var isCommandMode = false
                var commandDeadlineMs = 0L
                var lastSpeechActivityMs = 0L
                var lastPartialCommand = ""

                while (isEngineRunning && isLoopActive) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read <= 0) continue

                    // Пока ассистент озвучивает ответ голосом — не слушаем собственный динамик
                    if (isRespondingNow || assistantHelper.isSpeakingNow) {
                        continue
                    }

                    if (!isCommandMode) {
                        // Пересоздаём узкую грамматику только если пользователь поменял имя в настройках
                        val currentGrammar = buildWakeGrammarJson()
                        if (wakeRecognizer == null || currentGrammar != lastWakeGrammarJson) {
                            try { wakeRecognizer?.close() } catch (_: Exception) { }
                            wakeRecognizer = Recognizer(model, SAMPLE_RATE.toFloat(), currentGrammar)
                            lastWakeGrammarJson = currentGrammar
                        }

                        val isFinal = wakeRecognizer.acceptWaveForm(buffer, read)
                        val jsonText = if (isFinal) wakeRecognizer.result else wakeRecognizer.partialResult
                        val heard = extractVoskText(jsonText, isFinal)

                        if (heard.isNotBlank() && containsWakeWord(heard)) {
                            // МГНОВЕННАЯ АКТИВАЦИЯ (0 мс переключения)
                            wakeRecognizer.reset()
                            commandRecognizer.reset()
                            isCommandMode = true
                            lastPartialCommand = ""
                            val now = SystemClock.elapsedRealtime()
                            commandDeadlineMs = now + 4500L
                            lastSpeechActivityMs = now

                            // Подаём этот же буфер в commandRecognizer на случай слитной фразы «Марчик громче»
                            commandRecognizer.acceptWaveForm(buffer, read)

                            mainHandler.post {
                                onInstantWakeTriggered()
                            }
                        }
                    } else {
                        // Режим приёма команды/вопроса в том же потоке
                        val now = SystemClock.elapsedRealtime()
                        val isFinal = commandRecognizer.acceptWaveForm(buffer, read)

                        if (isFinal) {
                            val finalCmd = extractVoskText(commandRecognizer.result, true)
                            val resolved = finalCmd.ifBlank { lastPartialCommand }
                            isCommandMode = false
                            commandRecognizer.reset()

                            if (resolved.isNotBlank()) {
                                SettingsStore.lastVoiceHeard = resolved
                                mainHandler.post {
                                    handleRecognizedCommandOrQuestion(resolved)
                                }
                            } else {
                                mainHandler.post {
                                    endAssistantInteractionAndResumeMusic()
                                }
                            }
                        } else {
                            val partial = extractVoskText(commandRecognizer.partialResult, false)
                            if (partial.isNotBlank() && partial != lastPartialCommand) {
                                lastPartialCommand = partial
                                lastSpeechActivityMs = now

                                // Быстрый триггер для коротких команд управления (громче/тише/пауза/дальше/назад)
                                // Срабатывает сразу по partial, не дожидаясь конца фразы!
                                val instantCmd = stripLeadingWakeWord(partial)
                                if (isInstantActionCommand(instantCmd)) {
                                    isCommandMode = false
                                    commandRecognizer.reset()
                                    SettingsStore.lastVoiceHeard = instantCmd
                                    mainHandler.post {
                                        handleRecognizedCommandOrQuestion(instantCmd)
                                    }
                                    continue
                                }
                            }

                            // Короткий таймаут тишины после окончания речи (650 мс вместо 2–3 сек)
                            val spokeSomething = lastPartialCommand.isNotBlank()
                            val silenceElapsed = now - lastSpeechActivityMs
                            if ((spokeSomething && silenceElapsed > 650L) || now > commandDeadlineMs) {
                                val finalForced = extractVoskText(commandRecognizer.finalResult, true)
                                    .ifBlank { lastPartialCommand }
                                isCommandMode = false
                                commandRecognizer.reset()

                                if (finalForced.isNotBlank()) {
                                    SettingsStore.lastVoiceHeard = finalForced
                                    mainHandler.post {
                                        handleRecognizedCommandOrQuestion(finalForced)
                                    }
                                } else {
                                    mainHandler.post {
                                        endAssistantInteractionAndResumeMusic()
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                AppLog.e("Voice", "Ошибка быстрого голосового цикла: ${e.message}")
            } finally {
                isLoopActive = false
                try { wakeRecognizer?.close() } catch (_: Exception) { }
                try { commandRecognizer?.close() } catch (_: Exception) { }
                stopAudioRecordSafely()
            }
        }
    }

    /**
     * Формирует JSON-грамматику для Vosk только из вариантов имени помощника и токена [unk].
     * Благодаря этому распознавание имени работает за ~100 мс без перебора всего словаря.
     */
    private fun buildWakeGrammarJson(): String {
        val variants = AppStrings.getWakeWordVariants(SettingsStore.wakeWord)
            .map { it.trim().lowercase(Locale.getDefault()) }
            .filter { it.isNotBlank() }
            .distinct()
            .toMutableList()
        if (variants.isEmpty()) {
            variants.add("марчик")
        }
        variants.add("[unk]")
        return JSONArray(variants).toString()
    }

    private fun stopAudioRecordSafely() {
        try { audioRecord?.stop() } catch (_: Exception) { }
        try { audioRecord?.release() } catch (_: Exception) { }
        audioRecord = null
    }

    private fun extractVoskText(jsonStr: String, isFinal: Boolean): String {
        return try {
            val obj = JSONObject(jsonStr)
            val key = if (isFinal) "text" else "partial"
            obj.optString(key, "")
                .replace("[unk]", "")
                .trim()
                .replace(Regex("\\s+"), " ")
                .lowercase(Locale.getDefault())
        } catch (_: Exception) {
            ""
        }
    }

    private fun containsWakeWord(phrase: String): Boolean {
        val wakeVariants = AppStrings.getWakeWordVariants(SettingsStore.wakeWord)
        val words = phrase.split(" ")
        return words.any { token ->
            token.isNotBlank() && wakeVariants.any { variant -> isWordCloseMatch(token, variant) }
        }
    }

    private fun stripLeadingWakeWord(phrase: String): String {
        val wakeVariants = AppStrings.getWakeWordVariants(SettingsStore.wakeWord)
        val words = phrase.split(" ").filter { it.isNotBlank() }
        if (words.isNotEmpty() && wakeVariants.any { isWordCloseMatch(words.first(), it) }) {
            return words.drop(1).joinToString(" ")
        }
        return phrase
    }

    /**
     * Проверяет, является ли фраза короткой командой управления, которую можно выполнить
     * мгновенно в момент произнесения без ожидания паузы.
     */
    private fun isInstantActionCommand(cmd: String): Boolean {
        if (cmd.isBlank()) return false
        val tokens = cmd.split(" ")
        if (tokens.size > 3) return false
        val instantKeywords = setOf(
            "громче", "погромче", "тише", "потише",
            "мут", "тишина", "заглуши",
            "дальше", "следующий", "назад", "предыдущий",
            "пауза", "стоп", "играй", "плей",
            "louder", "quieter", "mute", "next", "previous", "pause", "stop", "play"
        )
        return tokens.any { it in instantKeywords }
    }

    private fun onInstantWakeTriggered() {
        if (!isEngineRunning) return
        SettingsStore.voiceEngineStatus = AppStrings.tr("Слушаю команду...", "Listening for command...")

        wasMusicActiveBeforeWake = audioManager.isMusicActive
        pauseMusicForAssistant()
        playShortConfirmationTick()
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
        isRespondingNow = false
        releaseInteractionAudioFocus()

        if (wasMusicActiveBeforeWake) {
            mainHandler.postDelayed({
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
            }, 150L)
        }
        wasMusicActiveBeforeWake = false

        if (isEngineRunning && SettingsStore.voiceAssistantEnabled) {
            SettingsStore.voiceEngineStatus = AppStrings.tr("Жду имя ассистента", "Waiting for wake word")
        }
    }

    /**
     * Ультракороткий мягкий тик (60 мс) вместо длинного бипа — не мешает говорить сразу после имени
     */
    private fun playShortConfirmationTick() {
        try {
            val toneGen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75)
            toneGen.startTone(ToneGenerator.TONE_PROP_ACK, 60)
            mainHandler.postDelayed({
                try { toneGen.release() } catch (_: Exception) { }
            }, 120L)
        } catch (_: Exception) { }
    }

    private fun handleRecognizedCommandOrQuestion(rawPhrase: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastCommandTimestamp < 700L) {
            endAssistantInteractionAndResumeMusic()
            return
        }
        lastCommandTimestamp = now

        val cleaned = stripLeadingWakeWord(
            rawPhrase
                .lowercase(Locale.getDefault())
                .replace(Regex("[^\\p{L}\\p{Nd}\\s]"), " ")
                .trim()
                .replace(Regex("\\s+"), " ")
        )

        if (cleaned.isBlank()) {
            endAssistantInteractionAndResumeMusic()
            return
        }

        val cmdResult = executeVoiceCommand(cleaned)
        if (cmdResult != CommandOutcome.NOT_A_COMMAND) {
            AppLog.i("Voice", "Мгновенная команда: '$cleaned'")
            if (cmdResult == CommandOutcome.EXECUTED_KEEP_PAUSED) {
                wasMusicActiveBeforeWake = false
            }
            endAssistantInteractionAndResumeMusic()
            return
        }

        isRespondingNow = true
        SettingsStore.voiceEngineStatus = AppStrings.tr("Ищу ответ...", "Searching...")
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
