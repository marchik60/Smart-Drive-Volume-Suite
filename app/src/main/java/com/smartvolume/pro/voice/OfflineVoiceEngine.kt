package com.smartvolume.pro.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
import java.util.Locale

data class SpeechEngineCheckResult(
    val isRecognizerAvailable: Boolean,
    val isTtsAndLanguageReady: Boolean,
    val hasInternet: Boolean,
    val missingDetails: String
)

class OfflineVoiceEngine(private val context: Context) {

    companion object {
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
                if (!hasSpeechApp) {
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
                        isRecognizerAvailable = hasSpeechApp,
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

    private var speechRecognizer: SpeechRecognizer? = null
    private val assistantHelper = OnlineAssistantHelper(context)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isListening = false
    private var lastCommandTimestamp = 0L

    fun start() {
        if (!SettingsStore.voiceAssistantEnabled) {
            stop()
            return
        }
        mainHandler.post {
            if (isListening) return@post
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                SettingsStore.voiceEngineStatus = AppStrings.tr("Не установлен движок речи", "Speech engine missing")
                return@post
            }
            try {
                speechRecognizer?.destroy()
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(listener)
                }
                beginListenCycle()
            } catch (e: Exception) {
                SettingsStore.voiceEngineStatus = "Ошибка: ${e.message}"
                AppLog.e("Voice", "Start failed: ${e.message}")
            }
        }
    }

    fun stop() {
        mainHandler.post {
            isListening = false
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            } catch (_: Exception) { }
            speechRecognizer = null
            assistantHelper.shutdown()
            SettingsStore.voiceEngineStatus = AppStrings.tr("Выключен", "Disabled")
        }
    }

    private fun beginListenCycle() {
        if (!SettingsStore.voiceAssistantEnabled) {
            stop()
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            val langTag = if (AppStrings.isEnglish()) "en-US" else "ru-RU"
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
        }
        try {
            speechRecognizer?.startListening(intent)
            isListening = true
            SettingsStore.voiceEngineStatus = AppStrings.tr("Слушаю", "Listening")
        } catch (_: Exception) {
            isListening = false
            scheduleRestart(1200L)
        }
    }

    private fun scheduleRestart(delayMs: Long = 450L) {
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({
            if (SettingsStore.voiceAssistantEnabled) {
                beginListenCycle()
            }
        }, delayMs)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            SettingsStore.voiceEngineStatus = AppStrings.tr("Активен", "Active")
        }

        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {
            isListening = false
        }

        override fun onError(error: Int) {
            isListening = false
            val backoff = when (error) {
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1000L
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 350L
                else -> 800L
            }
            scheduleRestart(backoff)
        }

        override fun onResults(results: Bundle?) {
            isListening = false
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            if (matches.isNotEmpty()) {
                SettingsStore.lastVoiceHeard = matches.first()
                processRecognizedPhrases(matches)
            }
            scheduleRestart(350L)
        }

        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun processRecognizedPhrases(phrases: List<String>) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastCommandTimestamp < 1800L) return

        val wakeVariants = AppStrings.getWakeWordVariants(SettingsStore.wakeWord)

        for (rawPhrase in phrases) {
            val cleaned = rawPhrase
                .lowercase(Locale.getDefault())
                .replace(Regex("[^\\p{L}\\p{Nd}\\s]"), " ")
                .trim()
                .replace(Regex("\\s+"), " ")

            if (cleaned.isBlank()) continue
            val words = cleaned.split(" ")

            val commandText: String? = if (SettingsStore.voiceRequireWakeWord) {
                val wakeIdx = words.indexOfFirst { token ->
                    wakeVariants.any { variant -> isWordCloseMatch(token, variant) }
                }
                if (wakeIdx in 0..1 && wakeIdx + 1 < words.size) {
                    words.drop(wakeIdx + 1).joinToString(" ")
                } else {
                    null
                }
            } else {
                cleaned
            }

            if (!commandText.isNullOrBlank()) {
                // 1. Сначала пробуем локальные команды управления авто/музыкой
                if (executeExactCommand(commandText)) {
                    lastCommandTimestamp = now
                    AppLog.i("Voice", "Команда: '$commandText'")
                    break
                }
                // 2. Если произнесено имя ассистента + вопрос — передаём в онлайн-помощник
                if (SettingsStore.voiceRequireWakeWord || looksLikeQuestion(commandText)) {
                    lastCommandTimestamp = now
                    AppLog.i("Voice", "Вопрос помощнику: '$commandText'")
                    assistantHelper.handleQuestion(commandText)
                    break
                }
            }
        }
    }

    private fun looksLikeQuestion(text: String): Boolean {
        val qStarters = listOf(
            "какая", "какое", "какой", "сколько", "погода", "что такое", "кто такой",
            "кто такая", "почему", "зачем", "где", "когда", "как", "what", "who", "weather"
        )
        return qStarters.any { text.startsWith(it) || text.contains("погод") || text.contains("населен") }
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

    private fun executeExactCommand(cmd: String): Boolean {
        val tokens = cmd.split(" ")
        if (tokens.size > 4) return false
        return when {
            tokens.any { it in setOf("громче", "прибавь", "louder", "up") } -> {
                VolumeController.stepVolume(context, 2, showUi = true)
                true
            }
            tokens.any { it in setOf("тише", "убавь", "quieter", "down") } -> {
                VolumeController.stepVolume(context, -2, showUi = true)
                true
            }
            tokens.any { it in setOf("мут", "беззвучный", "тишина", "mute", "unmute") } -> {
                VolumeController.toggleMute(context)
                true
            }
            tokens.any { it in setOf("дальше", "следующий", "трек", "next", "skip") } -> {
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                true
            }
            tokens.any { it in setOf("назад", "предыдущий", "back", "previous") } -> {
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                true
            }
            tokens.any { it in setOf("пауза", "стоп", "останови", "pause", "stop") } -> {
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
                true
            }
            tokens.any { it in setOf("играй", "включи", "продолжи", "play", "resume") } -> {
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
                true
            }
            else -> false
        }
    }

    private fun dispatchMediaKey(keyCode: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val eventTime = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0))
    }
}
