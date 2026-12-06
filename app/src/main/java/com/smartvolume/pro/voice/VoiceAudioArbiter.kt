package com.smartvolume.pro.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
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
import androidx.core.content.ContextCompat
import com.smartvolume.pro.audio.MediaControlManager
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.CarFinderHelper
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.network.HotspotController
import java.util.Locale
import kotlin.math.min

fun isInternetAvailable(ctx: Context): Boolean {
    return try {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    } catch (_: Exception) {
        false
    }
}


object VoiceSessionBridge {
    @Volatile
    var arbiter: VoiceAudioArbiter? = null

    fun onVoskHypothesis(text: String, isFinal: Boolean) {
        arbiter?.onVoskHypothesis(text, isFinal)
    }

    fun setAssistantSpeaking(speaking: Boolean) {
        arbiter?.setAssistantSpeaking(speaking)
    }
}

class VoiceAudioArbiter(
    private val context: Context,
    private val onPauseVosk: (Boolean) -> Unit = {},
    private val onOnlineQuery: ((String) -> Unit)? = null
) {
    enum class State {
        STOPPED,
        MUTED_FOR_TTS,
        LISTENING_WAKE_WORD,
        SWITCHING_TO_COMMAND,
        LISTENING_COMMAND
    }

    private val appCtx = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    @Volatile
    var state: State = State.STOPPED
        private set

    @Volatile
    private var voskFeedDetected = false

    private var speechRecognizer: SpeechRecognizer? = null
    private var transientFocusRequest: AudioFocusRequest? = null
    private var hasTransientFocus = false
    private var consecutiveErrors = 0
    private var lastCommandSig = ""
    private var lastCommandAtMs = 0L
    private var resumeMusicAfterCommand = false

    private val commandTimeoutRunnable = Runnable {
        if (state == State.LISTENING_COMMAND || state == State.SWITCHING_TO_COMMAND) {
            AppLog.w("VOICE", "Таймаут ожидания голосовой команды")
            finishCommandSession(resumeMusic = true)
        }
    }

    private val fallbackListenRunnable = Runnable {
        if (state == State.LISTENING_WAKE_WORD && !voskFeedDetected) {
            startSpeechRecognizerSession(continuousFallback = true)
        }
    }

    fun start() {
        mainHandler.post {
            if (state != State.STOPPED) return@post
            consecutiveErrors = 0
            state = State.LISTENING_WAKE_WORD
            onPauseVosk(false)
            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Слушаю (${SettingsStore.resolveVoiceLocaleTag()})...",
                "Listening (${SettingsStore.resolveVoiceLocaleTag()})..."
            )
            mainHandler.postDelayed(fallbackListenRunnable, 350L)
        }
    }

    fun stop() {
        mainHandler.post {
            state = State.STOPPED
            mainHandler.removeCallbacks(commandTimeoutRunnable)
            mainHandler.removeCallbacks(fallbackListenRunnable)
            onPauseVosk(true)
            abandonAssistantAudioFocus()
            destroyRecognizer()
            SettingsStore.voiceEngineStatus = AppStrings.tr("Остановлен", "Stopped")
        }
    }

    fun setAssistantSpeaking(speaking: Boolean) {
        mainHandler.post {
            if (state == State.STOPPED) return@post
            if (speaking) {
                state = State.MUTED_FOR_TTS
                mainHandler.removeCallbacks(commandTimeoutRunnable)
                mainHandler.removeCallbacks(fallbackListenRunnable)
                onPauseVosk(true)
                destroyRecognizer()
                SettingsStore.voiceEngineStatus = AppStrings.tr("Озвучиваю ответ...", "Speaking response...")
            } else if (state == State.MUTED_FOR_TTS) {
                abandonAssistantAudioFocus()
                state = State.LISTENING_WAKE_WORD
                mainHandler.postDelayed({
                    if (state == State.LISTENING_WAKE_WORD) {
                        onPauseVosk(false)
                        if (!voskFeedDetected) {
                            mainHandler.postDelayed(fallbackListenRunnable, 200L)
                        }
                    }
                }, 350L)
            }
        }
    }

    fun onVoskHypothesis(rawText: String, isFinal: Boolean) {
        voskFeedDetected = true
        mainHandler.removeCallbacks(fallbackListenRunnable)

        val normalized = normalize(rawText)
        if (normalized.isBlank() || state != State.LISTENING_WAKE_WORD) return

        val tailCommand = extractTailAfterWakeWord(normalized) ?: return
        SettingsStore.lastVoiceHeard = rawText.trim()

        if (tailCommand.isNotEmpty() && executeOfflineCommand(tailCommand, isPartial = !isFinal)) {
            return
        }

        if (isFinal || tailCommand.isEmpty()) {
            activateCommandCapture()
        }
    }

    private fun activateCommandCapture() {
        mainHandler.post {
            if (state != State.LISTENING_WAKE_WORD) return@post
            state = State.SWITCHING_TO_COMMAND

            onPauseVosk(true)
            requestAssistantAudioFocus()
            resumeMusicAfterCommand = MediaControlManager.pauseForAssistant(appCtx)

            SettingsStore.voiceEngineStatus = AppStrings.tr("Слушаю команду...", "Listening for command...")
            mainHandler.removeCallbacks(commandTimeoutRunnable)
            mainHandler.postDelayed(commandTimeoutRunnable, 6000L)

            mainHandler.postDelayed({
                if (state == State.SWITCHING_TO_COMMAND) {
                    startSpeechRecognizerSession(continuousFallback = false)
                }
            }, 140L)
        }
    }

    private fun requestAssistantAudioFocus() {
        if (hasTransientFocus) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .build()
                transientFocusRequest = req
                hasTransientFocus = audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            } else {
                @Suppress("DEPRECATION")
                hasTransientFocus = audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
                ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }
        } catch (_: Exception) { }
    }

    private fun abandonAssistantAudioFocus() {
        if (!hasTransientFocus) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                transientFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(null)
            }
        } catch (_: Exception) { }
        hasTransientFocus = false
    }

    private fun startSpeechRecognizerSession(continuousFallback: Boolean) {
        if (!SpeechRecognizer.isRecognitionAvailable(appCtx)) {
            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Нет сервиса распознавания речи на устройстве",
                "Speech recognition service unavailable"
            )
            if (!continuousFallback) finishCommandSession(resumeMusic = true)
            return
        }

        if (ContextCompat.checkSelfPermission(appCtx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            SettingsStore.voiceEngineStatus = AppStrings.tr("Нет разрешения на микрофон", "Microphone permission required")
            if (!continuousFallback) finishCommandSession(resumeMusic = true)
            return
        }

        destroyRecognizer()
        state = State.LISTENING_COMMAND

        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appCtx).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    consecutiveErrors = 0
                }

                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit

                override fun onError(error: Int) {
                    val isSilenceTimeout = error == SpeechRecognizer.ERROR_NO_MATCH ||
                        error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                    val backoffMs = if (isSilenceTimeout) {
                        consecutiveErrors = 0
                        220L
                    } else {
                        consecutiveErrors++
                        min(10_000L, 400L * (1L shl consecutiveErrors.coerceAtMost(5)))
                    }
                    finishCommandSession(
                        resumeMusic = !continuousFallback,
                        voskResumeDelayMs = backoffMs
                    )
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val list = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    val first = list.firstOrNull()?.trim().orEmpty()
                    if (first.isNotEmpty()) {
                        SettingsStore.lastVoiceHeard = first
                        val clean = if (continuousFallback) {
                            extractTailAfterWakeWord(normalize(first)) ?: return
                        } else {
                            stripWakeWordIfPresent(normalize(first))
                        }
                        if (clean.isNotEmpty() && executeOfflineCommand(clean, isPartial = true)) {
                            finishCommandSession(resumeMusic = false)
                        }
                    }
                }

                override fun onResults(results: Bundle?) {
                    consecutiveErrors = 0
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    val bestRaw = matches.firstOrNull()?.trim().orEmpty()
                    if (bestRaw.isNotEmpty()) {
                        SettingsStore.lastVoiceHeard = bestRaw
                    }

                    var handledOffline = false
                    var keepPaused = false

                    for (m in matches) {
                        val norm = normalize(m)
                        val clean = if (continuousFallback) {
                            extractTailAfterWakeWord(norm) ?: continue
                        } else {
                            stripWakeWordIfPresent(norm)
                        }
                        if (clean.isEmpty()) continue
                        if (executeOfflineCommand(clean, isPartial = false)) {
                            handledOffline = true
                            keepPaused = isMediaControlCommand(clean)
                            break
                        }
                    }

                    var onlineDispatched = false
                    if (!handledOffline && bestRaw.isNotEmpty() && isInternetAvailable(appCtx)) {
                        val normBest = normalize(bestRaw)
                        val allowed = !continuousFallback || extractTailAfterWakeWord(normBest) != null
                        if (allowed) {
                            val query = stripWakeWordIfPresent(bestRaw)
                            if (query.isNotBlank() && onOnlineQuery != null) {
                                onlineDispatched = true
                                resumeMusicAfterCommand = false
                                onOnlineQuery.invoke(query)
                            }
                        }
                    }

                    finishCommandSession(
                        resumeMusic = !continuousFallback && !keepPaused && !onlineDispatched
                    )
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
        }

        val langTag = SettingsStore.resolveVoiceLocaleTag()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appCtx.packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 750L)
        }

        try {
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            AppLog.e("VOICE", "Ошибка запуска SpeechRecognizer: ${e.message}")
            finishCommandSession(resumeMusic = !continuousFallback, voskResumeDelayMs = 800L)
        }
    }

    private fun finishCommandSession(resumeMusic: Boolean, voskResumeDelayMs: Long = 220L) {
        mainHandler.post {
            mainHandler.removeCallbacks(commandTimeoutRunnable)
            destroyRecognizer()
            if (state != State.MUTED_FOR_TTS) {
                abandonAssistantAudioFocus()
            }

            if (resumeMusic && resumeMusicAfterCommand) {
                MediaControlManager.resumeAfterAssistant(appCtx)
            }
            resumeMusicAfterCommand = false

            if (state != State.STOPPED && state != State.MUTED_FOR_TTS) {
                state = State.LISTENING_WAKE_WORD
                mainHandler.postDelayed({
                    if (state == State.LISTENING_WAKE_WORD) {
                        onPauseVosk(false)
                        SettingsStore.voiceEngineStatus = AppStrings.tr(
                            "Слушаю (${SettingsStore.resolveVoiceLocaleTag()})...",
                            "Listening (${SettingsStore.resolveVoiceLocaleTag()})..."
                        )
                        if (!voskFeedDetected) {
                            mainHandler.postDelayed(fallbackListenRunnable, 180L)
                        }
                    }
                }, voskResumeDelayMs)
            }
        }
    }

    private fun destroyRecognizer() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) { }
        speechRecognizer = null
    }

    private fun isDuplicate(sig: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (sig == lastCommandSig && now - lastCommandAtMs < 1500L) return true
        lastCommandSig = sig
        lastCommandAtMs = now
        return false
    }

    private fun isMediaControlCommand(cmd: String): Boolean {
        return cmd.contains("стоп") || cmd.contains("пауза") || cmd.contains("останови") ||
            cmd.contains("stop") || cmd.contains("pause") ||
            cmd.contains("воспроизвед") || cmd.contains("включи музыку") || cmd.contains("play")
    }

    private fun executeOfflineCommand(cmd: String, isPartial: Boolean): Boolean {
        if (cmd == "стоп" || cmd == "пауза" || cmd == "stop" || cmd == "pause" ||
            cmd.contains("останови") || cmd.contains("выключи музыку")
        ) {
            if (isDuplicate("STOP")) return true
            resumeMusicAfterCommand = false
            MediaControlManager.pause(appCtx)
            SettingsStore.voiceEngineStatus = AppStrings.tr("Команда: Пауза", "Command: Pause")
            return true
        }

        if (cmd.contains("воспроизвед") || cmd.contains("включи музыку") || cmd.contains("запусти музыку") ||
            cmd == "играй" || cmd == "play" || cmd.contains("play music") || cmd.contains("resume")
        ) {
            if (isDuplicate("PLAY")) return true
            resumeMusicAfterCommand = false
            MediaControlManager.play(appCtx)
            SettingsStore.voiceEngineStatus = AppStrings.tr("Команда: Воспроизведение", "Command: Play")
            return true
        }

        if (isPartial) return false

        if (cmd.contains("громче") || cmd.contains("прибав") || cmd.contains("volume up")) {
            if (isDuplicate("VOL_UP")) return true
            VolumeController.stepVolume(appCtx, 2, showUi = true)
            return true
        }

        if (cmd.contains("тише") || cmd.contains("убав") || cmd.contains("volume down")) {
            if (isDuplicate("VOL_DOWN")) return true
            VolumeController.stepVolume(appCtx, -2, showUi = true)
            return true
        }

        if (cmd.contains("без звука") || cmd.contains("выключи звук") || cmd == "mute") {
            if (isDuplicate("MUTE")) return true
            if (!SettingsStore.isMuted) VolumeController.toggleMute(appCtx)
            return true
        }

        if (cmd.contains("включи звук") || cmd.contains("верни звук") || cmd == "unmute") {
            if (isDuplicate("UNMUTE")) return true
            if (SettingsStore.isMuted) VolumeController.toggleMute(appCtx)
            return true
        }

        if (cmd.contains("следующ") || cmd.contains("дальше") || cmd.contains("next")) {
            if (isDuplicate("NEXT")) return true
            MediaControlManager.nextTrack(appCtx)
            return true
        }

        if (cmd.contains("предыдущ") || cmd.contains("назад") || cmd.contains("previous")) {
            if (isDuplicate("PREV")) return true
            MediaControlManager.previousTrack(appCtx)
            return true
        }

        if (cmd.contains("найти авто") || cmd.contains("найди машин") || cmd.contains("где машин") || cmd.contains("find car")) {
            if (isDuplicate("FIND_CAR")) return true
            CarFinderHelper.findMyCar(appCtx)
            return true
        }

        if (cmd.contains("точка доступа") || cmd.contains("раздай интернет") || cmd.contains("hotspot")) {
            if (isDuplicate("HOTSPOT")) return true
            HotspotController.triggerHotspotToggle(appCtx, true)
            return true
        }

        return false
    }

    private fun isInternetAvailable(ctx: Context): Boolean {
        return try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) {
            false
        }
    }

    private fun normalize(text: String): String {
        return text.lowercase(Locale.getDefault())
            .replace('ё', 'е')
            .replace(Regex("[^a-zа-я0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun wakeAliases(): List<String> {
        val custom = normalize(SettingsStore.wakeWord)
        return buildList {
            if (custom.isNotBlank()) add(custom)
            if (custom.isBlank() || custom.contains("марчик")) {
                addAll(listOf("марчик", "мальчик", "марчи", "марк", "marchik"))
            }
        }.distinct()
    }

    private fun extractTailAfterWakeWord(normalized: String): String? {
        if (!SettingsStore.voiceRequireWakeWord) return normalized
        for (wake in wakeAliases()) {
            if (normalized == wake) return ""
            if (normalized.startsWith("$wake ")) return normalized.removePrefix(wake).trim()
            val idx = normalized.indexOf(" $wake ")
            if (idx >= 0) return normalized.substring(idx + wake.length + 2).trim()
        }
        return null
    }

    private fun stripWakeWordIfPresent(text: String): String {
        var result = text.trim()
        for (wake in wakeAliases()) {
            if (result.equals(wake, ignoreCase = true)) return ""
            if (result.lowercase(Locale.getDefault()).startsWith("$wake ")) {
                result = result.substring(wake.length).trim()
            }
        }
        return result
    }
}
