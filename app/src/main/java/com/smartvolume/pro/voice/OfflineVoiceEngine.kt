package com.smartvolume.pro.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.KeyEvent
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import java.util.Locale

class OfflineVoiceEngine(private val context: Context) {

    private var speechRecognizer: SpeechRecognizer? = null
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
                SettingsStore.voiceEngineStatus = AppStrings.tr("Недоступен на устройстве", "Not available on device")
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
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false) // отключаем промежуточный мусор из песен!
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            val langTag = if (AppStrings.isEnglish()) "en-US" else "ru-RU"
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
        }
        try {
            speechRecognizer?.startListening(intent)
            isListening = true
            SettingsStore.voiceEngineStatus = AppStrings.tr("Слушаю (офлайн)", "Listening (offline)")
        } catch (e: Exception) {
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

        override fun onPartialResults(partialResults: Bundle?) {
            // Игнорируем partial-результаты, чтобы музыка из динамиков не вызывала случайных команд
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun processRecognizedPhrases(phrases: List<String>) {
        val now = SystemClock.elapsedRealtime()
        // Защита от дребезга: не чаще 1 команды в 1.8 секунды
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
                // Имя ассистента ОБЯЗАТЕЛЬНО должно быть первым (или вторым после "эй/привет") отдельным словом!
                val wakeIdx = words.indexOfFirst { token ->
                    wakeVariants.any { variant -> isWordCloseMatch(token, variant) }
                }
                if (wakeIdx in 0..1 && wakeIdx + 1 < words.size) {
                    words.drop(wakeIdx + 1).joinToString(" ")
                } else {
                    null
                }
            } else {
                // Даже без имени ассистента игнорируем длинные фразы из песен/радио (> 3 слов)
                if (words.size <= 3) cleaned else null
            }

            if (!commandText.isNullOrBlank() && executeExactCommand(commandText)) {
                lastCommandTimestamp = now
                AppLog.i("Voice", "Executed: '$commandText' from '$rawPhrase'")
                break
            }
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

    private fun executeExactCommand(cmd: String): Boolean {
        val tokens = cmd.split(" ")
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
