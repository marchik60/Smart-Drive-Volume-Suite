package com.smartvolume.pro.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.CarFinderHelper
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.network.HotspotController
import java.util.Locale

fun isInternetAvailable(context: Context): Boolean {
    return try {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH))
    } catch (_: Exception) {
        false
    }
}

class OfflineVoiceEngine(private val context: Context) {

    private val appCtx = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var speechRecognizer: SpeechRecognizer? = null
    private var isRunning = false
    private var isListening = false
    private var lastCommandTimeMs = 0L
    private var lastCommandSignature = ""

    private val restartRunnable = Runnable {
        if (isRunning) {
            beginListeningSession()
        }
    }

    fun start() {
        mainHandler.post {
            if (isRunning) return@post
            if (!SpeechRecognizer.isRecognitionAvailable(appCtx)) {
                SettingsStore.voiceEngineStatus = AppStrings.tr(
                    "Сервис распознавания речи недоступен",
                    "Speech recognition service unavailable"
                )
                return@post
            }
            isRunning = true
            initRecognizer()
            beginListeningSession()
        }
    }

    fun stop() {
        mainHandler.post {
            isRunning = false
            isListening = false
            mainHandler.removeCallbacks(restartRunnable)
            destroyRecognizer()
            SettingsStore.voiceEngineStatus = AppStrings.tr("Остановлен", "Stopped")
        }
    }

    private fun initRecognizer() {
        destroyRecognizer()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appCtx).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                    val lang = SettingsStore.resolveVoiceLocaleTag()
                    SettingsStore.voiceEngineStatus = AppStrings.tr(
                        "Слушаю ($lang)...",
                        "Listening ($lang)..."
                    )
                }

                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    isListening = false
                }

                override fun onError(error: Int) {
                    isListening = false
                    if (!isRunning) return

                    val delayMs = when (error) {
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 900L
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> 3000L
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 200L
                        else -> 600L
                    }
                    if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == SpeechRecognizer.ERROR_CLIENT) {
                        initRecognizer()
                    }
                    scheduleRestart(delayMs)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partials = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    if (!partials.isNullOrEmpty()) {
                        processCandidates(partials, isPartial = true)
                    }
                }

                override fun onResults(results: Bundle?) {
                    isListening = false
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    if (!matches.isNullOrEmpty()) {
                        processCandidates(matches, isPartial = false)
                    }
                    if (isRunning) {
                        scheduleRestart(250L)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
        }
    }

    private fun destroyRecognizer() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) { }
        speechRecognizer = null
        isListening = false
    }

    private fun scheduleRestart(delayMs: Long) {
        mainHandler.removeCallbacks(restartRunnable)
        if (isRunning) {
            mainHandler.postDelayed(restartRunnable, delayMs)
        }
    }

    private fun beginListeningSession() {
        if (!isRunning || isListening) return
        if (ContextCompat.checkSelfPermission(appCtx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            SettingsStore.voiceEngineStatus = AppStrings.tr("Нет разрешения на микрофон", "Microphone permission required")
            return
        }

        if (speechRecognizer == null) {
            initRecognizer()
        }

        val langTag = SettingsStore.resolveVoiceLocaleTag()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appCtx.packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 500L)
        }

        try {
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            AppLog.e("VOICE", "Ошибка запуска распознавания: ${e.message}")
            initRecognizer()
            scheduleRestart(800L)
        }
    }

    private fun processCandidates(candidates: List<String>, isPartial: Boolean) {
        val rawFirst = candidates.firstOrNull()?.trim().orEmpty()
        if (rawFirst.isNotEmpty()) {
            SettingsStore.lastVoiceHeard = rawFirst
        }

        for (candidate in candidates) {
            val cleaned = normalizeText(candidate)
            if (cleaned.isEmpty()) continue

            val commandText = extractCommandAfterWakeWord(cleaned) ?: continue
            if (commandText.isEmpty()) continue

            if (tryExecuteCommand(commandText, isPartial)) {
                return
            }
        }
    }

    private fun normalizeText(text: String): String {
        return text.lowercase(Locale.getDefault())
            .replace('ё', 'е')
            .replace(Regex("[^a-zа-я0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun extractCommandAfterWakeWord(normalized: String): String? {
        if (!SettingsStore.voiceRequireWakeWord) {
            return normalized
        }

        val configuredWake = normalizeText(SettingsStore.wakeWord)
        val wakeAliases = buildList {
            if (configuredWake.isNotBlank()) add(configuredWake)
            if (configuredWake.contains("марчик") || configuredWake.isBlank()) {
                addAll(listOf("марчик", "мальчик", "марчи", "марк", "marchik", "magic"))
            }
        }.distinct()

        for (wake in wakeAliases) {
            if (normalized == wake) return ""
            if (normalized.startsWith("$wake ")) {
                return normalized.removePrefix(wake).trim()
            }
            val idx = normalized.indexOf(" $wake ")
            if (idx >= 0) {
                return normalized.substring(idx + wake.length + 2).trim()
            }
        }
        return null
    }

    private fun isDuplicateCommand(signature: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (signature == lastCommandSignature && (now - lastCommandTimeMs) < 1600L) {
            return true
        }
        lastCommandSignature = signature
        lastCommandTimeMs = now
        return false
    }

    private fun tryExecuteCommand(cmd: String, isPartial: Boolean): Boolean {
        // 1. СТОП / ПАУЗА МУЗЫКИ
        val isStopCmd = cmd == "стоп" || cmd == "топ" || cmd == "стоб" ||
            cmd == "пауза" || cmd == "stop" || cmd == "pause" ||
            cmd.contains("останови") || cmd.contains("остановить") ||
            cmd.contains("выключи музыку") || cmd.contains("выключить музыку") ||
            cmd.contains("паузу") || cmd.contains("хватит")

        if (isStopCmd) {
            if (isDuplicateCommand("MEDIA_STOP")) return true
            executeMediaStop()
            return true
        }

        // 2. ВОСПРОИЗВЕДИ МУЗЫКУ / PLAY
        val isPlayCmd = cmd.contains("воспроизвед") || cmd.contains("воспроизвест") ||
            cmd.contains("включи музыку") || cmd.contains("включить музыку") ||
            cmd.contains("запусти музыку") || cmd.contains("запустить музыку") ||
            cmd.contains("продолжи") || cmd.contains("продолжить") ||
            cmd == "играй" || cmd == "музыка" || cmd == "плей" ||
            cmd == "play" || cmd.contains("play music") || cmd.contains("resume")

        if (isPlayCmd) {
            if (isDuplicateCommand("MEDIA_PLAY")) return true
            executeMediaPlay()
            return true
        }

        if (isPartial) return false

        // 3. ГРОМЧЕ / ТИШЕ / БЕЗ ЗВУКА
        if (cmd.contains("громче") || cmd.contains("прибав") || cmd.contains("louder") || cmd.contains("volume up")) {
            if (isDuplicateCommand("VOL_UP")) return true
            VolumeController.stepVolume(appCtx, 2, showUi = true)
            SettingsStore.voiceEngineStatus = AppStrings.tr("Команда: Громче", "Command: Volume Up")
            return true
        }

        if (cmd.contains("тише") || cmd.contains("убав") || cmd.contains("quieter") || cmd.contains("volume down")) {
            if (isDuplicateCommand("VOL_DOWN")) return true
            VolumeController.stepVolume(appCtx, -2, showUi = true)
            SettingsStore.voiceEngineStatus = AppStrings.tr("Команда: Тише", "Command: Volume Down")
            return true
        }

        if (cmd.contains("без звука") || cmd.contains("выключи звук") || cmd == "мут" || cmd == "mute") {
            if (isDuplicateCommand("MUTE")) return true
            if (!SettingsStore.isMuted) VolumeController.toggleMute(appCtx)
            SettingsStore.voiceEngineStatus = AppStrings.tr("Команда: Без звука", "Command: Mute")
            return true
        }

        if (cmd.contains("включи звук") || cmd.contains("верни звук") || cmd == "unmute") {
            if (isDuplicateCommand("UNMUTE")) return true
            if (SettingsStore.isMuted) VolumeController.toggleMute(appCtx)
            SettingsStore.voiceEngineStatus = AppStrings.tr("Команда: Звук включён", "Command: Unmute")
            return true
        }

        // 4. СЛЕДУЮЩИЙ / ПРЕДЫДУЩИЙ ТРЕК
        if (cmd.contains("следующ") || cmd.contains("дальше") || cmd.contains("переключ") || cmd.contains("next")) {
            if (isDuplicateCommand("NEXT")) return true
            dispatchMediaKeySafe(KeyEvent.KEYCODE_MEDIA_NEXT)
            SettingsStore.voiceEngineStatus = AppStrings.tr("Команда: Следующий трек", "Command: Next Track")
            return true
        }

        if (cmd.contains("предыдущ") || cmd.contains("назад") || cmd.contains("previous")) {
            if (isDuplicateCommand("PREV")) return true
            dispatchMediaKeySafe(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            SettingsStore.voiceEngineStatus = AppStrings.tr("Команда: Предыдущий трек", "Command: Previous Track")
            return true
        }

        // 5. НАЙТИ АВТОМОБИЛЬ
        if (cmd.contains("найти авто") || cmd.contains("найди авто") ||
            cmd.contains("найди машин") || cmd.contains("где машин") ||
            cmd.contains("где авто") || cmd.contains("find car")
        ) {
            if (isDuplicateCommand("FIND_CAR")) return true
            CarFinderHelper.findMyCar(appCtx)
            return true
        }

        // 6. РАЗДАЧА WI-FI
        if (cmd.contains("точка доступа") || cmd.contains("раздай интернет") || cmd.contains("включи интернет") || cmd.contains("hotspot")) {
            if (isDuplicateCommand("HOTSPOT_ON")) return true
            HotspotController.triggerHotspotToggle(appCtx, true)
            return true
        }

        return false
    }

    private fun executeMediaPlay() {
        AppLog.i("VOICE", "Выполняем команду: Воспроизвести музыку")
        SettingsStore.voiceEngineStatus = AppStrings.tr("Команда: Воспроизведение", "Command: Play Music")

        mainHandler.removeCallbacks(restartRunnable)
        destroyRecognizer()

        if (!audioManager.isMusicActive) {
            dispatchMediaKeySafe(KeyEvent.KEYCODE_MEDIA_PLAY)
            sendMusicServiceBroadcast("play")

            mainHandler.postDelayed({
                if (!audioManager.isMusicActive) {
                    dispatchMediaKeySafe(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                }
            }, 180L)
        }

        scheduleRestart(700L)
    }

    private fun executeMediaStop() {
        AppLog.i("VOICE", "Выполняем команду: Стоп / Пауза")
        SettingsStore.voiceEngineStatus = AppStrings.tr("Команда: Стоп", "Command: Stop")

        mainHandler.removeCallbacks(restartRunnable)
        destroyRecognizer()

        dispatchMediaKeySafe(KeyEvent.KEYCODE_MEDIA_PAUSE)
        dispatchMediaKeySafe(KeyEvent.KEYCODE_MEDIA_STOP)
        sendMusicServiceBroadcast("pause")
        sendMusicServiceBroadcast("stop")

        mainHandler.postDelayed({
            if (audioManager.isMusicActive) {
                dispatchMediaKeySafe(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            }
        }, 180L)

        scheduleRestart(600L)
    }

    private fun dispatchMediaKeySafe(keyCode: Int) {
        try {
            val now = SystemClock.uptimeMillis()
            audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            audioManager.dispatchMediaKeyEvent(KeyEvent(now + 15L, now + 15L, KeyEvent.ACTION_UP, keyCode, 0))
        } catch (e: Exception) {
            AppLog.e("VOICE", "Ошибка отправки медиа-кнопки $keyCode: ${e.message}")
        }
    }

    private fun sendMusicServiceBroadcast(command: String) {
        try {
            val intent = Intent("com.android.music.musicservicecommand").apply {
                putExtra("command", command)
            }
            appCtx.sendBroadcast(intent)
        } catch (_: Exception) { }
    }
}
