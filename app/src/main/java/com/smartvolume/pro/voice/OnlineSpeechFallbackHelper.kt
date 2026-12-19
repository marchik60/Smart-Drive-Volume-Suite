package com.smartvolume.pro.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import java.util.Locale

class OnlineSpeechFallbackHelper(private val context: Context) {

    private val appCtx = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var recognizer: SpeechRecognizer? = null

    @Volatile
    private var isListening = false

    @Volatile
    private var currentCallback: ((String?) -> Unit)? = null

    private val timeoutRunnable = Runnable {
        if (isListening) {
            AppLog.w("VOICE", "Таймаут облачного распознавания — возврат к Vosk")
            finishSession(null)
        }
    }

    fun isAvailable(): Boolean {
        if (!isInternetAvailable(appCtx)) return false
        if (SpeechRecognizer.isRecognitionAvailable(appCtx)) return true
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(appCtx)
    }

    fun listenSingleCommand(maxDurationMs: Long = 8_000L, onResult: (String?) -> Unit) {
        if (!isAvailable()) {
            onResult(null)
            return
        }

        mainHandler.post {
            cleanupInternal()
            currentCallback = onResult
            isListening = true

            VoiceSessionBridge.pauseListening()
            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Слушаю вопрос (HD-распознавание)...",
                "Listening (HD speech recognition)..."
            )

            try {
                val sr = if (SpeechRecognizer.isRecognitionAvailable(appCtx)) {
                    SpeechRecognizer.createSpeechRecognizer(appCtx)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(appCtx)
                } else {
                    SpeechRecognizer.createSpeechRecognizer(appCtx)
                }
                recognizer = sr
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        AppLog.i("VOICE", "HD-микрофон готов к приёму вопроса")
                    }

                    override fun onBeginningOfSpeech() {
                        mainHandler.removeCallbacks(timeoutRunnable)
                        mainHandler.postDelayed(timeoutRunnable, maxDurationMs)
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                        SettingsStore.currentMicLevel = norm
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        SettingsStore.voiceEngineStatus = AppStrings.tr(
                            "Обрабатываю речь...",
                            "Processing speech..."
                        )
                    }

                    override fun onError(error: Int) {
                        AppLog.w("VOICE", "HD-распознаватель код завершения: $error")
                        finishSession(null)
                    }

                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val best = pickBestMatch(matches)
                        AppLog.i("VOICE", "HD-распознано: ${best ?: "<пусто>"}")
                        finishSession(best)
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                        if (!partial.isNullOrBlank()) {
                            SettingsStore.lastVoiceHeardText = "${SettingsStore.voiceWakeWord} → $partial..."
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })

                val localeTag = SettingsStore.resolveVoiceLocaleTag()
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_500L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1_200L)
                }

                mainHandler.postDelayed(timeoutRunnable, maxDurationMs)
                sr.startListening(intent)
            } catch (t: Throwable) {
                AppLog.w("VOICE", "Ошибка запуска HD-распознавателя: ${t.message}")
                finishSession(null)
            }
        }
    }

    private fun pickBestMatch(matches: List<String>?): String? {
        if (matches.isNullOrEmpty()) return null
        val wakeWord = SettingsStore.voiceWakeWord.trim().lowercase(Locale.ROOT)
        val nonEmpty = matches.map { it.trim() }.filter { it.isNotBlank() }
        if (nonEmpty.isEmpty()) return null
        return nonEmpty.firstOrNull { it.lowercase(Locale.ROOT) != wakeWord } ?: nonEmpty.first()
    }

    fun cancel() {
        mainHandler.post {
            finishSession(null)
        }
    }

    private fun finishSession(result: String?) {
        mainHandler.removeCallbacks(timeoutRunnable)
        val cb = currentCallback
        currentCallback = null
        isListening = false
        SettingsStore.currentMicLevel = 0f
        cleanupInternal()
        VoiceSessionBridge.resumeListening()
        cb?.invoke(result)
    }

    private fun cleanupInternal() {
        runCatching { recognizer?.stopListening() }
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }
}
