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
import android.view.InputDevice
import android.view.KeyCharacterMap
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
                    val primary = ttsRef?.isLanguageAvailable(targetLocale) ?: TextToSpeech.LANG_MISSING_DATA
                    if (primary >= TextToSpeech.LANG_AVAILABLE) primary
                    else ttsRef?.isLanguageAvailable(Locale(targetLocale.language)) ?: TextToSpeech.LANG_MISSING_DATA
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
    private val engineLock = Any()

    private val assistantHelper = OnlineAssistantHelper(context) {
        mainHandler.post {
            endAssistantInteraction(resumeMusic = wasMusicActiveBeforeWake, forcePermanentStop = false)
        }
    }

    @Volatile
    private var voskModel: Model? = null

    @Volatile
    private var audioRecord: AudioRecord? = null

    @Volatile
    private var isEngineRunning = false

    @Volatile
    private var isLoopActive = false

    @Volatile
    private var isRespondingNow = false

    @Volatile
    private var wasMusicActiveBeforeWake = false

    private var transientFocusRequest: AudioFocusRequest? = null
    private var permanentStopFocusRequest: AudioFocusRequest? = null
    private var lastCommandTimestamp = 0L

    fun start() {
        if (!SettingsStore.voiceAssistantEnabled) {
            stop()
            return
        }
        synchronized(engineLock) {
            if (isEngineRunning) return
            isEngineRunning = true
        }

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
        synchronized(engineLock) {
            isEngineRunning = false
            isLoopActive = false
            isRespondingNow = false
        }
        mainHandler.removeCallbacksAndMessages(null)
        stopAudioRecordSafely()
        mainHandler.post {
            releaseTransientAudioFocus()
            releasePermanentStopFocus()
            assistantHelper.shutdown()
            SettingsStore.voiceEngineStatus = AppStrings.tr("Выключен", "Disabled")
        }
    }

    @SuppressLint("MissingPermission")
    private fun startUnifiedFastVoiceLoop() {
        synchronized(engineLock) {
            if (!isEngineRunning || isLoopActive) return
            isLoopActive = true
        }
        val model = voskModel ?: run {
            isLoopActive = false
            return
        }

        SettingsStore.voiceEngineStatus = AppStrings.tr("Жду имя ассистента", "Waiting for wake word")

        thread(name = "FastUnifiedVoiceLoop", priority = Thread.MAX_PRIORITY) {
            var wakeRecognizer: Recognizer? = null
            var commandRecognizer: Recognizer? = null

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
                wakeRecognizer = Recognizer(model, SAMPLE_RATE.toFloat())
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

                    if (isRespondingNow || assistantHelper.isSpeakingNow) {
                        continue
                    }

                    if (!isCommandMode) {
                        val isFinal = wakeRecognizer.acceptWaveForm(buffer, read)
                        val jsonText = if (isFinal) wakeRecognizer.result else wakeRecognizer.partialResult
                        val heard = extractVoskText(jsonText, isFinal)

                        if (heard.isNotBlank() && containsWakeWord(heard)) {
                            AppLog.i("Voice", "Активация по имени: '$heard'")
                            wakeRecognizer.reset()
                            commandRecognizer.reset()
                            isCommandMode = true
                            lastPartialCommand = ""
                            val now = SystemClock.elapsedRealtime()
                            commandDeadlineMs = now + 4800L
                            lastSpeechActivityMs = now

                            val trailing = stripLeadingWakeWord(heard)
                            if (trailing.isNotBlank()) {
                                lastPartialCommand = trailing
                            }
                            commandRecognizer.acceptWaveForm(buffer, read)

                            mainHandler.post {
                                onInstantWakeTriggered()
                            }
                        }
                    } else {
                        val now = SystemClock.elapsedRealtime()
                        val isFinal = commandRecognizer.acceptWaveForm(buffer, read)

                        if (isFinal) {
                            val finalCmd = extractVoskText(commandRecognizer.result, true)
                            val resolved = finalCmd.ifBlank { lastPartialCommand }
                            isCommandMode = false
                            commandRecognizer.reset()

                            if (resolved.isNotBlank()) {
                                isRespondingNow = true
                                SettingsStore.lastVoiceHeard = resolved
                                mainHandler.post {
                                    handleRecognizedCommandOrQuestion(resolved)
                                }
                            } else {
                                mainHandler.post {
                                    endAssistantInteraction(resumeMusic = wasMusicActiveBeforeWake, forcePermanentStop = false)
                                }
                            }
                        } else {
                            val partial = extractVoskText(commandRecognizer.partialResult, false)
                            if (partial.isNotBlank() && partial != lastPartialCommand) {
                                lastPartialCommand = partial
                                lastSpeechActivityMs = now

                                val instantCmd = stripLeadingWakeWord(partial)
                                if (isInstantActionCommand(instantCmd)) {
                                    isCommandMode = false
                                    commandRecognizer.reset()
                                    isRespondingNow = true
                                    SettingsStore.lastVoiceHeard = instantCmd
                                    mainHandler.post {
                                        handleRecognizedCommandOrQuestion(instantCmd)
                                    }
                                    continue
                                }
                            }

                            val spokeSomething = lastPartialCommand.isNotBlank()
                            val silenceElapsed = now - lastSpeechActivityMs
                            if ((spokeSomething && silenceElapsed > 700L) || now > commandDeadlineMs) {
                                val finalForced = extractVoskText(commandRecognizer.finalResult, true)
                                    .ifBlank { lastPartialCommand }
                                isCommandMode = false
                                commandRecognizer.reset()

                                if (finalForced.isNotBlank()) {
                                    isRespondingNow = true
                                    SettingsStore.lastVoiceHeard = finalForced
                                    mainHandler.post {
                                        handleRecognizedCommandOrQuestion(finalForced)
                                    }
                                } else {
                                    mainHandler.post {
                                        endAssistantInteraction(resumeMusic = wasMusicActiveBeforeWake, forcePermanentStop = false)
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                AppLog.e("Voice", "Ошибка голосового цикла: ${e.message}")
            } finally {
                isLoopActive = false
                try { wakeRecognizer?.close() } catch (_: Exception) { }
                try { commandRecognizer?.close() } catch (_: Exception) { }
                stopAudioRecordSafely()
            }
        }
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
                .trim()
                .replace(Regex("\\s+"), " ")
                .lowercase(Locale.getDefault())
        } catch (_: Exception) {
            ""
        }
    }

    private fun getAllWakeCandidates(): List<String> {
        val raw = SettingsStore.wakeWord.trim().lowercase(Locale.getDefault())
        val base = AppStrings.getWakeWordVariants(raw).toMutableSet()
        if (raw.isNotBlank()) {
            base.add(raw)
            base.add(raw.replace('к', 'х'))
            base.add(raw.replace('е', 'э'))
            base.add(raw.replace('о', 'а'))
        }
        return base.filter { it.isNotBlank() }
    }

    private fun containsWakeWord(phrase: String): Boolean {
        val candidates = getAllWakeCandidates()
        val words = phrase.split(" ").filter { it.isNotBlank() }
        if (words.isEmpty()) return false

        if (words.any { token -> candidates.any { variant -> isWordCloseMatch(token, variant) } }) {
            return true
        }
        for (i in 0 until words.size - 1) {
            val glued = words[i] + words[i + 1]
            if (candidates.any { variant -> isWordCloseMatch(glued, variant) }) {
                return true
            }
        }
        return false
    }

    private fun stripLeadingWakeWord(phrase: String): String {
        val candidates = getAllWakeCandidates()
        val words = phrase.split(" ").filter { it.isNotBlank() }
        if (words.isEmpty()) return ""

        if (words.size >= 2) {
            val gluedFirstTwo = words[0] + words[1]
            if (candidates.any { isWordCloseMatch(gluedFirstTwo, it) }) {
                return words.drop(2).joinToString(" ")
            }
        }
        val wakeIdx = words.take(2).indexOfFirst { token ->
            candidates.any { isWordCloseMatch(token, it) }
        }
        if (wakeIdx != -1) {
            return words.drop(wakeIdx + 1).joinToString(" ")
        }
        return phrase
    }

    private fun isInstantActionCommand(cmd: String): Boolean {
        if (cmd.isBlank()) return false
        val tokens = cmd.split(" ")
        if (tokens.size > 3) return false
        val instantKeywords = setOf(
            "громче", "погромче", "тише", "потише",
            "мут", "тишина", "заглуши",
            "дальше", "следующий", "назад", "предыдущий",
            "пауза", "стоп", "останови", "играй", "плей",
            "louder", "quieter", "mute", "next", "previous", "pause", "stop", "play"
        )
        return tokens.any { it in instantKeywords }
    }

    private fun onInstantWakeTriggered() {
        if (!isEngineRunning) return
        SettingsStore.voiceEngineStatus = AppStrings.tr("Слушаю команду...", "Listening for command...")

        wasMusicActiveBeforeWake = audioManager.isMusicActive
        pauseMusicTemporarilyForListening()
        playShortConfirmationTick()
    }

    private fun pauseMusicTemporarilyForListening() {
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
                transientFocusRequest = req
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

    private fun releaseTransientAudioFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                transientFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(null)
            }
        } catch (_: Exception) { }
        transientFocusRequest = null
    }

    /**
     * Запрашивает постоянный AUDIOFOCUS_GAIN, чтобы сторонние плееры (Яндекс Музыка, Spotify, VK, YouTube)
     * получили AUDIOFOCUS_LOSS и окончательно остановили воспроизведение без автовозврата.
     */
    private fun forcePermanentMediaStop() {
        releaseTransientAudioFocus()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .build()
                permanentStopFocusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                )
            }
        } catch (_: Exception) { }

        dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
        dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_STOP)

        mainHandler.postDelayed({
            releasePermanentStopFocus()
        }, 400L)
    }

    private fun releasePermanentStopFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                permanentStopFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(null)
            }
        } catch (_: Exception) { }
        permanentStopFocusRequest = null
    }

    private fun endAssistantInteraction(resumeMusic: Boolean, forcePermanentStop: Boolean) {
        isRespondingNow = false

        if (forcePermanentStop) {
            wasMusicActiveBeforeWake = false
            forcePermanentMediaStop()
        } else {
            releaseTransientAudioFocus()
            if (resumeMusic) {
                mainHandler.postDelayed({
                    dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
                }, 150L)
            }
            wasMusicActiveBeforeWake = false
        }

        if (isEngineRunning && SettingsStore.voiceAssistantEnabled) {
            SettingsStore.voiceEngineStatus = AppStrings.tr("Жду имя ассистента", "Waiting for wake word")
        }
    }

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
        if (now - lastCommandTimestamp < 650L) {
            endAssistantInteraction(resumeMusic = wasMusicActiveBeforeWake, forcePermanentStop = false)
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
            endAssistantInteraction(resumeMusic = wasMusicActiveBeforeWake, forcePermanentStop = false)
            return
        }

        val cmdResult = executeVoiceCommand(cleaned)
        if (cmdResult != CommandOutcome.NOT_A_COMMAND) {
            AppLog.i("Voice", "Команда выполнена: '$cleaned' -> $cmdResult")
            when (cmdResult) {
                CommandOutcome.EXECUTED_KEEP_PAUSED -> {
                    endAssistantInteraction(resumeMusic = false, forcePermanentStop = true)
                }
                CommandOutcome.EXECUTED_FORCE_PLAY -> {
                    endAssistantInteraction(resumeMusic = true, forcePermanentStop = false)
                }
                CommandOutcome.EXECUTED_RESUME_PREVIOUS -> {
                    endAssistantInteraction(resumeMusic = wasMusicActiveBeforeWake, forcePermanentStop = false)
                }
                else -> Unit
            }
            return
        }

        isRespondingNow = true
        SettingsStore.voiceEngineStatus = AppStrings.tr("Ищу ответ...", "Searching...")
        AppLog.i("Voice", "Вопрос помощнику: '$cleaned'")
        assistantHelper.handleQuestion(cleaned)
    }

    private enum class CommandOutcome {
        NOT_A_COMMAND,
        EXECUTED_RESUME_PREVIOUS,
        EXECUTED_KEEP_PAUSED,
        EXECUTED_FORCE_PLAY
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
            return CommandOutcome.EXECUTED_RESUME_PREVIOUS
        }

        return when {
            tokens.any { it in setOf("громче", "погромче", "прибавь", "добавь", "увеличь", "louder", "up") } -> {
                VolumeController.stepVolume(context, 3, showUi = true)
                CommandOutcome.EXECUTED_RESUME_PREVIOUS
            }
            tokens.any { it in setOf("тише", "потише", "убавь", "уменьши", "quieter", "down") } -> {
                VolumeController.stepVolume(context, -3, showUi = true)
                CommandOutcome.EXECUTED_RESUME_PREVIOUS
            }
            tokens.any { it in setOf("мут", "беззвучный", "тишина", "заглуши", "mute", "unmute") } -> {
                VolumeController.toggleMute(context)
                CommandOutcome.EXECUTED_RESUME_PREVIOUS
            }
            tokens.any { it in setOf("дальше", "следующий", "трек", "песню", "next", "skip") } -> {
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                CommandOutcome.EXECUTED_RESUME_PREVIOUS
            }
            tokens.any { it in setOf("назад", "предыдущий", "верни", "back", "previous") } -> {
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                CommandOutcome.EXECUTED_RESUME_PREVIOUS
            }
            tokens.any { it in setOf("пауза", "стоп", "останови", "выключи", "pause", "stop") } &&
                !cmd.contains("погод") -> {
                CommandOutcome.EXECUTED_KEEP_PAUSED
            }
            tokens.any { it in setOf("играй", "включи", "продолжи", "музыку", "плей", "play", "resume") } -> {
                CommandOutcome.EXECUTED_FORCE_PLAY
            }
            else -> CommandOutcome.NOT_A_COMMAND
        }
    }

    private fun normalizePhonetic(s: String): String {
        return s
            .replace('ё', 'е')
            .replace('э', 'е')
            .replace('х', 'к')
            .replace('о', 'а')
            .replace('д', 'т')
            .replace('б', 'п')
            .replace('г', 'к')
            .replace('з', 'с')
    }

    private fun isWordCloseMatch(token: String, target: String): Boolean {
        if (token == target) return true
        val normToken = normalizePhonetic(token)
        val normTarget = normalizePhonetic(target)
        if (normToken == normTarget) return true
        if (normTarget.length < 3 || kotlin.math.abs(normToken.length - normTarget.length) > 1) return false
        val maxDist = if (normTarget.length >= 5) 2 else 1
        return levenshtein(normToken, normTarget) <= maxDist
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
        val downEvent = KeyEvent(
            eventTime,
            eventTime,
            KeyEvent.ACTION_DOWN,
            keyCode,
            0,
            0,
            KeyCharacterMap.VIRTUAL_KEYBOARD,
            0,
            KeyEvent.FLAG_FROM_SYSTEM,
            InputDevice.SOURCE_KEYBOARD
        )
        val upEvent = KeyEvent(
            eventTime,
            eventTime,
            KeyEvent.ACTION_UP,
            keyCode,
            0,
            0,
            KeyCharacterMap.VIRTUAL_KEYBOARD,
            0,
            KeyEvent.FLAG_FROM_SYSTEM,
            InputDevice.SOURCE_KEYBOARD
        )
        audioManager.dispatchMediaKeyEvent(downEvent)
        audioManager.dispatchMediaKeyEvent(upEvent)
    }
}
