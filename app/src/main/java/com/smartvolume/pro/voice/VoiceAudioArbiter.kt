package com.smartvolume.pro.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.smartvolume.pro.audio.MediaControlManager
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.CarFinderHelper
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.network.HotspotController
import com.smartvolume.pro.pro.ProDriveFeaturesManager
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

class VoiceAudioArbiter(
    private val context: Context,
    private val onPauseVosk: (Boolean) -> Unit = {},
    private val onOnlineQuery: (String) -> Unit = {},
    private val onSpeakClarification: (String, String) -> Unit = { question, _ ->
        ProDriveFeaturesManager.speakText(context, question, forceSpeak = true)
    }
) {
    private val appCtx = context.applicationContext
    private val audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val duckLock = Any()

    @Volatile
    private var isActive = false

    @Volatile
    private var activeCommandWindowUntil = 0L

    @Volatile
    private var partialWakeDetectedAtMs = 0L

    @Volatile
    private var pendingClarificationPrefix: String = ""

    @Volatile
    private var clarificationAttemptCount: Int = 0

    @Volatile
    private var lastExecutedFingerprint = ""

    @Volatile
    private var lastExecutedAtMs = 0L

    @Volatile
    private var isDucked = false

    @Volatile
    private var savedMusicStreamVol = -1

    @Volatile
    private var savedBaseVol = -1

    @Volatile
    private var savedDisplayVol = -1

    private var duckFocusRequest: AudioFocusRequest? = null

    private val autoRestoreRunnable = Runnable {
        releaseVoiceDucking(restoreVolume = true)
        if (isActive && SettingsStore.voiceAssistantEnabled) {
            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Микрофон активен — жду «${SettingsStore.voiceWakeWord}»",
                "Mic active — waiting for \"${SettingsStore.voiceWakeWord}\""
            )
        }
    }

    fun start() {
        isActive = true
        activeCommandWindowUntil = 0L
        partialWakeDetectedAtMs = 0L
        pendingClarificationPrefix = ""
        clarificationAttemptCount = 0
    }

    fun stop() {
        isActive = false
        activeCommandWindowUntil = 0L
        partialWakeDetectedAtMs = 0L
        pendingClarificationPrefix = ""
        clarificationAttemptCount = 0
        releaseVoiceDucking(restoreVolume = true)
    }

    fun setPaused(paused: Boolean) {
        onPauseVosk(paused)
        if (!paused && !VoiceSessionBridge.isSpeaking && !VoiceSessionBridge.isBusy) {
            releaseVoiceDucking(restoreVolume = true)
        }
    }

    fun onAssistantCycleFinished() {
        if (!VoiceSessionBridge.isSpeaking && !VoiceSessionBridge.isBusy) {
            releaseVoiceDucking(restoreVolume = true)
            if (isActive && SettingsStore.voiceAssistantEnabled) {
                SettingsStore.voiceEngineStatus = AppStrings.tr(
                    "Микрофон активен — жду «${SettingsStore.voiceWakeWord}»",
                    "Mic active — waiting for \"${SettingsStore.voiceWakeWord}\""
                )
            }
        }
    }

    fun openClarificationWindow(contextPrefix: String, delayAfterSpeechMs: Long) {
        if (!isActive || !SettingsStore.voiceAssistantEnabled) return
        pendingClarificationPrefix = normalizePhrase(contextPrefix)
        clarificationAttemptCount++
        mainHandler.postDelayed({
            if (!isActive || !SettingsStore.voiceAssistantEnabled) return@postDelayed
            activeCommandWindowUntil = System.currentTimeMillis() + 8_000L
            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Жду уточнение (8 сек)...",
                "Waiting for clarification (8s)..."
            )
        }, delayAfterSpeechMs.coerceIn(400L, 6_000L))
    }

    fun onVoskHypothesis(
        rawText: String,
        isFinal: Boolean,
        minConfidence: Float = 1.0f,
        avgConfidence: Float = 1.0f,
        lowestConfidenceWord: String = "",
        confidentPrefix: String = ""
    ) {
        if (!isActive || !SettingsStore.voiceAssistantEnabled) return

        val cleaned = normalizePhrase(rawText)
        if (cleaned.isBlank()) return

        val now = System.currentTimeMillis()
        val wakeWord = normalizePhrase(SettingsStore.voiceWakeWord).ifBlank { "марчик" }
        val wakeMatch = matchWakeWordAnywhere(cleaned, wakeWord)

        // Режим скрытого диктофона: не приглушаем звук и реагируем ТОЛЬКО на "<Имя ассистента> + остановить запись"
        if (SettingsStore.isInspectorRecordingNow) {
            if (!isFinal) return

            if (wakeMatch.matched && wakeMatch.remainingCommand.isBlank()) {
                activeCommandWindowUntil = now + 5_000L
                return
            }

            val phraseToCheck = when {
                wakeMatch.matched -> "$wakeWord ${wakeMatch.remainingCommand}".trim()
                now <= activeCommandWindowUntil -> "$wakeWord $cleaned"
                else -> ""
            }

            if (phraseToCheck.isNotBlank() && isStopRecordingPhrase(phraseToCheck, wakeWord)) {
                activeCommandWindowUntil = 0L
                ProDriveFeaturesManager.stopInspectorRecording()
                SettingsStore.lastVoiceHeardText = "${SettingsStore.voiceWakeWord} → остановить запись"
                SettingsStore.voiceEngineStatus = AppStrings.tr(
                    "Микрофон активен — жду «${SettingsStore.voiceWakeWord}»",
                    "Mic active — waiting for \"${SettingsStore.voiceWakeWord}\""
                )
                ProDriveFeaturesManager.speakText(
                    appCtx,
                    AppStrings.tr("Запись остановлена и сохранена.", "Recording stopped and saved.")
                )
            }
            return
        }

        // Частичная (потоковая) гипотеза: как только слышим начало имени (включая фонетические искажения
        // при музыке вроде "жар", "ярв", "чар" для "джарвис"), мгновенно приглушаем музыку,
        // чтобы сама команда договорилась уже в тишине.
        if (!isFinal) {
            val tokens = cleaned.split(" ").take(3)
            val partialHasPrefix = tokens.any { tok ->
                isPartialPrefixMatch(tok, wakeWord)
            }
            if (partialHasPrefix || wakeMatch.matched || now <= activeCommandWindowUntil) {
                engageVoiceDucking(timeoutMs = 6_000L)
                if (wakeMatch.matched) {
                    partialWakeDetectedAtMs = now
                    activeCommandWindowUntil = now + 5_000L
                }
                SettingsStore.voiceEngineStatus = AppStrings.tr(
                    "Слушаю команду...",
                    "Listening for command..."
                )
            }
            return
        }

        val hadRecentPartialWake = (now - partialWakeDetectedAtMs) in 1..3_500L
        partialWakeDetectedAtMs = 0L

        val isFollowUpReply = !wakeMatch.matched && (now <= activeCommandWindowUntil || hadRecentPartialWake)

        val extractedCommand: String? = when {
            wakeMatch.matched -> {
                if (wakeMatch.remainingCommand.isBlank()) {
                    engageVoiceDucking(timeoutMs = 6_000L)
                    activeCommandWindowUntil = now + 5_000L
                    SettingsStore.lastVoiceHeardText = SettingsStore.voiceWakeWord
                    SettingsStore.voiceEngineStatus = AppStrings.tr(
                        "Слушаю команду (5 сек)...",
                        "Listening for command (5s)..."
                    )
                    AppLog.i("VOICE", "Активация по имени («$cleaned» -> «$wakeWord») — жду команду 5 сек")
                    return
                } else {
                    activeCommandWindowUntil = 0L
                    clarificationAttemptCount = 0
                    wakeMatch.remainingCommand
                }
            }
            isFollowUpReply -> {
                activeCommandWindowUntil = 0L
                val prefix = pendingClarificationPrefix
                pendingClarificationPrefix = ""
                if (prefix.isNotBlank() && !cleaned.startsWith(prefix)) {
                    "$prefix $cleaned".trim()
                } else {
                    cleaned
                }
            }
            else -> {
                pendingClarificationPrefix = ""
                clarificationAttemptCount = 0
                releaseVoiceDucking(restoreVolume = true)
                AppLog.i("VOICE", "Пропущено (нет имени «$wakeWord»): $cleaned")
                null
            }
        }

        if (extractedCommand.isNullOrBlank()) return

        if (extractedCommand == lastExecutedFingerprint && (now - lastExecutedAtMs) < 1_500L) {
            releaseVoiceDucking(restoreVolume = true)
            return
        }

        SettingsStore.lastVoiceHeardText = "${SettingsStore.voiceWakeWord} → $extractedCommand"
        SettingsStore.voiceEngineStatus = AppStrings.tr(
            "Микрофон активен — жду «${SettingsStore.voiceWakeWord}»",
            "Mic active — waiting for \"${SettingsStore.voiceWakeWord}\""
        )

        // 1. Локальные автокоманды
        val localResult = executeCommand(extractedCommand)
        lastExecutedFingerprint = extractedCommand
        lastExecutedAtMs = now

        if (localResult.handled) {
            pendingClarificationPrefix = ""
            clarificationAttemptCount = 0
            releaseVoiceDucking(restoreVolume = localResult.shouldRestoreVolume)
            return
        }

        // 2. Проверка действительно неполных запросов (где без объекта ответить невозможно)
        if (isIncompleteQuery(extractedCommand) && clarificationAttemptCount < 1) {
            engageVoiceDucking(timeoutMs = 15_000L)
            val question = AppStrings.tr(
                "Уточните, пожалуйста, о каком объекте или городе идёт речь?",
                "Could you please clarify which place or city you mean?"
            )
            AppLog.i("VOICE", "Неполный запрос («$extractedCommand»), запрашиваю уточнение")
            onSpeakClarification(question, extractedCommand)
            return
        }

        // 3. Проверка критического искажения слов при распознавании Vosk
        val isLowConfidence = (minConfidence < 0.45f && avgConfidence < 0.58f)
        if (isLowConfidence && clarificationAttemptCount < 1) {
            engageVoiceDucking(timeoutMs = 15_000L)
            val safePrefix = cleanPrefixFromWakeWord(confidentPrefix, wakeWord)
            val question = if (lowestConfidenceWord.length >= 3) {
                AppStrings.tr(
                    "Не совсем расслышал слово «$lowestConfidenceWord». Повторите, пожалуйста, чуть чётче.",
                    "I didn't quite catch the word \"$lowestConfidenceWord\". Please repeat it clearly."
                )
            } else {
                AppStrings.tr(
                    "Не удалось чётко разобрать фразу. Повторите, пожалуйста.",
                    "I couldn't hear that clearly. Please repeat."
                )
            }
            AppLog.i("VOICE", "Низкая уверенность Vosk (min=$minConfidence, word='$lowestConfidenceWord'), переспрашиваю")
            onSpeakClarification(question, safePrefix)
            return
        }

        // 4. Передача вопроса в онлайн-помощник (погода, курсы валют, достопримечательности, справка)
        if (SettingsStore.onlineAssistantEnabled || SettingsStore.isProActive) {
            engageVoiceDucking(timeoutMs = 20_000L)
            AppLog.i("VOICE", "Передаю запрос в онлайн-помощник: «$extractedCommand»")
            onOnlineQuery(extractedCommand)
        } else {
            AppLog.w(
                "VOICE",
                "Онлайн-помощник отключён (isProActive=${SettingsStore.isProActive}, onlineAssistantEnabled=${SettingsStore.onlineAssistantEnabled})"
            )
            releaseVoiceDucking(restoreVolume = true)
        }
    }

    private fun isStopRecordingPhrase(phrase: String, wakeWord: String): Boolean {
        val norm = normalizePhrase(phrase)
        val match = matchWakeWordAnywhere(norm, wakeWord)
        if (!match.matched) return false
        val cmd = match.remainingCommand
        return containsAny(
            cmd,
            "останови запись",
            "остановить запись",
            "стоп запись",
            "выключи запись",
            "выключи диктофон",
            "stop recording"
        )
    }

    private fun isIncompleteQuery(cmd: String): Boolean {
        val incompleteSet = setOf(
            "погода в",
            "прогноз в",
            "что такое",
            "кто такой",
            "кто такая",
            "расскажи про",
            "расскажи о",
            "поехали",
            "навигатор"
        )
        return cmd in incompleteSet
    }

    private fun cleanPrefixFromWakeWord(prefix: String, wakeWord: String): String {
        val norm = normalizePhrase(prefix)
        val match = matchWakeWordAnywhere(norm, wakeWord)
        return if (match.matched) match.remainingCommand else norm
    }

    private data class CommandExecResult(
        val handled: Boolean,
        val shouldRestoreVolume: Boolean = true
    )

    private fun executeCommand(cmd: String): CommandExecResult {
        when {
            containsAny(
                cmd,
                "включи музыку", "воспроизведи музыку", "воспроизвести музыку",
                "запусти музыку", "играй музыку", "включить музыку",
                "играй", "играть", "играю",
                "продолжи", "продолжить", "play", "resume", "start music"
            ) -> {
                MediaControlManager.play(appCtx)
                AppLog.i("VOICE", "Выполнено: Воспроизвести музыку")
                return CommandExecResult(handled = true, shouldRestoreVolume = true)
            }

            containsAny(
                cmd,
                "пауза", "поставь на паузу", "стоп", "останови", "остановить",
                "выключи музыку", "выключить музыку", "pause", "stop"
            ) || cmd == "сто" || cmd == "стол" || cmd == "стас" -> {
                MediaControlManager.pause(appCtx)
                AppLog.i("VOICE", "Выполнено: Пауза / Стоп")
                return CommandExecResult(handled = true, shouldRestoreVolume = true)
            }

            containsAny(
                cmd,
                "следующий", "дальше", "переключи трек", "следующая песня",
                "next", "skip"
            ) -> {
                MediaControlManager.nextTrack(appCtx)
                AppLog.i("VOICE", "Выполнено: Следующий трек")
                return CommandExecResult(handled = true, shouldRestoreVolume = true)
            }

            containsAny(
                cmd,
                "предыдущий", "назад", "верни трек", "предыдущая песня",
                "previous", "prev", "back"
            ) -> {
                MediaControlManager.previousTrack(appCtx)
                AppLog.i("VOICE", "Выполнено: Предыдущий трек")
                return CommandExecResult(handled = true, shouldRestoreVolume = true)
            }

            containsAny(
                cmd,
                "без звука", "выключи звук", "выключить звук", "убери звук",
                "заглуши", "тишина", "mute"
            ) -> {
                if (!SettingsStore.isMuted) {
                    VolumeController.toggleMute(appCtx)
                }
                AppLog.i("VOICE", "Выполнено: Без звука (Mute)")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }

            containsAny(
                cmd,
                "включи звук", "включить звук", "верни звук", "unmute"
            ) -> {
                if (SettingsStore.isMuted) {
                    VolumeController.toggleMute(appCtx)
                }
                AppLog.i("VOICE", "Выполнено: Включить звук (Unmute)")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }

            containsAny(
                cmd,
                "громче", "прибавь", "добавь звук", "увеличь громкость",
                "погромче", "volume up", "louder"
            ) -> {
                releaseVoiceDucking(restoreVolume = true)
                VolumeController.stepVolume(appCtx, 2, showUi = true)
                AppLog.i("VOICE", "Выполнено: Громче (+2)")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }

            containsAny(
                cmd,
                "тише", "убавь", "уменьши громкость", "потише",
                "сделай тише", "volume down", "quieter"
            ) -> {
                releaseVoiceDucking(restoreVolume = true)
                VolumeController.stepVolume(appCtx, -2, showUi = true)
                AppLog.i("VOICE", "Выполнено: Тише (-2)")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }

            containsAny(
                cmd,
                "найти автомобиль", "найди автомобиль", "где машина",
                "найти машину", "найди машину", "где автомобиль",
                "парковка", "find car", "find my car"
            ) -> {
                CarFinderHelper.findMyCar(appCtx)
                AppLog.i("VOICE", "Выполнено: Поиск автомобиля")
                return CommandExecResult(handled = true, shouldRestoreVolume = true)
            }

            containsAny(
                cmd,
                "точка доступа", "раздай интернет", "раздача интернета",
                "включи вай фай", "включи wi fi", "раздай вай фай",
                "hotspot", "tethering"
            ) -> {
                HotspotController.triggerHotspotToggle(appCtx)
                AppLog.i("VOICE", "Выполнено: Точка доступа Wi-Fi")
                return CommandExecResult(handled = true, shouldRestoreVolume = true)
            }
        }

        // --- PRO-команды ---
        if (cmd.contains("лимит") || cmd.startsWith("трасса ")) {
            if (!SettingsStore.isProActive) {
                AppLog.w("PRO", "Команда лимитатора доступна в PRO версии")
                return CommandExecResult(handled = true, shouldRestoreVolume = true)
            }
            if (cmd.contains("выключ") || cmd.contains("отключ") || cmd.contains("сброс")) {
                SettingsStore.speedLimiterEnabled = false
                SettingsStore.save(appCtx)
                AppLog.i("LIMITER", "Голосовой лимитатор выключен")
                return CommandExecResult(handled = true, shouldRestoreVolume = true)
            }
            val parsedSpeed = Regex("\\d+").find(cmd)?.value?.toIntOrNull()
            if (parsedSpeed != null && parsedSpeed in 20..180) {
                SettingsStore.speedLimiterEnabled = true
                SettingsStore.speedLimitKmh = parsedSpeed
                SettingsStore.save(appCtx)
                AppLog.i("LIMITER", "Установлен лимит скорости: $parsedSpeed км/ч (+20)")
                return CommandExecResult(handled = true, shouldRestoreVolume = true)
            }
        }

        if (cmd.startsWith("поехали ") || cmd.contains("ближайшая заправка") || cmd.startsWith("навигатор ")) {
            if (!SettingsStore.isProActive) {
                AppLog.w("PRO", "Навигация по якорям доступна в PRO версии")
                return CommandExecResult(handled = true, shouldRestoreVolume = true)
            }
            val target = cmd.removePrefix("поехали").removePrefix("навигатор").trim()
            if (ProDriveFeaturesManager.launchNavigationToAnchor(appCtx, target)) {
                return CommandExecResult(handled = true, shouldRestoreVolume = true)
            }
        }

        if (cmd.startsWith("заметка ") || cmd.startsWith("запомни точку ")) {
            if (!SettingsStore.isProActive) {
                AppLog.w("PRO", "Гео-заметки водителя доступны в PRO версии")
                return CommandExecResult(handled = true, shouldRestoreVolume = true)
            }
            val content = cmd.removePrefix("заметка").removePrefix("запомни точку").trim()
            ProDriveFeaturesManager.saveGeoNote(appCtx, content)
            return CommandExecResult(handled = true, shouldRestoreVolume = true)
        }

        if (cmd.contains("на радио") || cmd.contains("на музыку") || cmd.contains("карусель")) {
            if (!(SettingsStore.isProActive && SettingsStore.playerCarouselEnabled)) {
                AppLog.w("PRO", "Карусель плееров доступна в PRO версии")
                return CommandExecResult(handled = true, shouldRestoreVolume = true)
            }
            val toRadio = when {
                cmd.contains("на радио") -> true
                cmd.contains("на музыку") -> false
                else -> null
            }
            ProDriveFeaturesManager.switchPlayerCarousel(appCtx, toRadio)
            return CommandExecResult(handled = true, shouldRestoreVolume = true)
        }

        if (cmd.contains("включи запись") || cmd.contains("запиши разговор")) {
            if (!(SettingsStore.isProActive && SettingsStore.inspectorRecorderEnabled)) {
                AppLog.w("PRO", "Скрытый диктофон доступен в PRO версии")
                return CommandExecResult(handled = true, shouldRestoreVolume = true)
            }
            ProDriveFeaturesManager.startInspectorRecording(appCtx)
            return CommandExecResult(handled = true, shouldRestoreVolume = true)
        }
        if (cmd.contains("останови запись") || cmd.contains("остановить запись") || cmd.contains("стоп запись")) {
            ProDriveFeaturesManager.stopInspectorRecording()
            return CommandExecResult(handled = true, shouldRestoreVolume = true)
        }

        if (cmd.contains("запиши инцидент") || cmd.contains("черный ящик")) {
            if (!(SettingsStore.isProActive && SettingsStore.blackBoxEnabled)) {
                AppLog.w("PRO", "Чёрный ящик доступен в PRO версии")
                return CommandExecResult(handled = true, shouldRestoreVolume = true)
            }
            ProDriveFeaturesManager.exportBlackBoxIncident(
                appCtx,
                reason = "Голосовая команда водителя",
                shareImmediately = false
            )
            return CommandExecResult(handled = true, shouldRestoreVolume = true)
        }

        return CommandExecResult(handled = false)
    }

    private fun engageVoiceDucking(timeoutMs: Long = 6_000L) {
        synchronized(duckLock) {
            mainHandler.removeCallbacks(autoRestoreRunnable)
            mainHandler.postDelayed(autoRestoreRunnable, timeoutMs)

            if (isDucked) return

            try {
                requestDuckAudioFocus()

                val curStream = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                if (curStream > 0) {
                    savedMusicStreamVol = curStream
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
                } else {
                    savedMusicStreamVol = -1
                }

                if (SettingsStore.audioControlMethod.name.contains("MCU", ignoreCase = true)) {
                    val curDisplay = SettingsStore.currentDisplayVolume
                    if (curDisplay > 1) {
                        savedBaseVol = SettingsStore.baseVolume
                        savedDisplayVol = curDisplay
                        VolumeController.setExactVolume(appCtx, 1, showUi = false)
                    } else {
                        savedDisplayVol = -1
                    }
                }

                isDucked = true
                AppLog.i("VOICE", "Музыка приглушена на время приёма команды и ответа")
            } catch (t: Throwable) {
                AppLog.w("VOICE", "Не удалось приглушить звук: ${t.message}")
            }
        }
    }

    private fun releaseVoiceDucking(restoreVolume: Boolean) {
        synchronized(duckLock) {
            mainHandler.removeCallbacks(autoRestoreRunnable)
            if (!isDucked) return

            try {
                abandonDuckAudioFocus()

                if (restoreVolume && !SettingsStore.isMuted) {
                    if (savedMusicStreamVol >= 0) {
                        audioManager.setStreamVolume(
                            AudioManager.STREAM_MUSIC,
                            savedMusicStreamVol,
                            0
                        )
                    }
                    if (SettingsStore.audioControlMethod.name.contains("MCU", ignoreCase = true) && savedDisplayVol >= 0) {
                        SettingsStore.baseVolume = savedBaseVol
                        VolumeController.setExactVolume(appCtx, savedDisplayVol, showUi = false)
                    }
                }
            } catch (t: Throwable) {
                AppLog.w("VOICE", "Ошибка восстановления громкости: ${t.message}")
            } finally {
                savedMusicStreamVol = -1
                savedDisplayVol = -1
                isDucked = false
            }
        }
    }

    private fun requestDuckAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener { }
                .build()
            duckFocusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                null,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
            )
        }
    }

    private fun abandonDuckAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            duckFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            duckFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(null)
        }
    }

    private fun looksLikeKnownCommand(cmd: String): Boolean {
        if (cmd.isBlank()) return false
        return containsAny(
            cmd,
            "музык", "игра", "пауз", "стоп", "останов", "следующ", "предыдущ",
            "громч", "тиш", "звук", "автомобил", "машин", "точк", "интернет",
            "лимит", "трасс", "поехал", "заправк", "заметк", "радио", "запис", "инцидент",
            "погод", "курс", "сколько", "какой", "какая", "где", "что", "кто",
            "play", "pause", "stop", "next", "previous", "volume", "mute", "hotspot"
        ) || cmd == "сто" || cmd == "стол" || cmd == "стас"
    }

    private data class WakeMatch(
        val matched: Boolean,
        val remainingCommand: String
    )

    private fun isPartialPrefixMatch(token: String, wakeWord: String): Boolean {
        if (token.length < 2) return false
        val variants = resolveWakeVariants(wakeWord)
        return variants.any { variant ->
            val prefixLen = min(3, variant.length)
            prefixLen >= 2 && (
                token.startsWith(variant.take(prefixLen)) ||
                    phoneticSkeleton(token).startsWith(phoneticSkeleton(variant).take(2))
                )
        }
    }

    private fun resolveWakeVariants(wakeWord: String): List<String> {
        val compact = wakeWord.replace(" ", "")
        val base = mutableListOf(compact)
        when (compact) {
            "джарвис", "jarvis" -> base.addAll(
                listOf("ярви", "ярвис", "жарвис", "жарви", "чарвис", "шарвис", "сервис", "дарвис", "jarvis")
            )
            "марчик", "marchik" -> base.addAll(
                listOf("мальчик", "марсик", "марк", "марш", "арчик", "барсик", "marchik")
            )
            "кеша", "kesha" -> base.addAll(
                listOf("кеш", "теша", "пеша", "геша", "kesha")
            )
            "алиса", "alisa" -> base.addAll(
                listOf("лиса", "алис", "ариса", "alisa")
            )
        }
        return base.distinct()
    }

    /**
     * Ищет имя ассистента в начале фразы (0-й токен), допускает до 2 шумовых/вводных
     * слов перед именем, склеивание разбитого Vosk имени из 2-3 слогов и типичные фонетические
     * ослышки при фоновой музыке (например, "ярви" -> "джарвис").
     */
    private fun matchWakeWordAnywhere(phrase: String, wakeWord: String): WakeMatch {
        val tokens = phrase.split(" ").filter { it.isNotBlank() }
        if (tokens.isEmpty()) return WakeMatch(false, "")

        val wakeVariants = resolveWakeVariants(wakeWord)
        val maxStartIdx = min(2, tokens.size - 1)

        for (startIdx in 0..maxStartIdx) {
            val maxSpan = min(3, tokens.size - startIdx)
            for (count in maxSpan downTo 1) {
                val candidateCompact = tokens.subList(startIdx, startIdx + count).joinToString("")
                val rest = tokens.drop(startIdx + count).joinToString(" ").trim()
                val hasKnownTrailingCommand = looksLikeKnownCommand(rest)

                for (variant in wakeVariants) {
                    val variantSkeleton = phoneticSkeleton(variant)
                    if (isWakeWordMatch(candidateCompact, variant, variantSkeleton, hasKnownTrailingCommand)) {
                        return WakeMatch(true, rest)
                    }
                }
            }
        }
        return WakeMatch(false, phrase)
    }

    private fun isWakeWordMatch(
        candidate: String,
        wake: String,
        wakeSkeleton: String,
        relaxedByCommand: Boolean
    ): Boolean {
        if (candidate == wake) return true
        val maxLenDiff = if (relaxedByCommand) 3 else 2
        if (abs(candidate.length - wake.length) > maxLenDiff) return false

        val candSkeleton = phoneticSkeleton(candidate)
        if (candSkeleton.length >= 2 && candSkeleton == wakeSkeleton) {
            return true
        }

        // При музыке Vosk часто "съедает" первый и/или последний согласный звук ("джарвис" -> "ярви", "марчик" -> "арчи")
        if (wake.length >= 5 && candidate.length >= 4) {
            val wakeCore = wake.drop(1).dropLast(1)
            if (wakeCore.length >= 3 && (candidate.contains(wakeCore) || levenshtein(candidate, wakeCore) <= 1)) {
                return true
            }
        }

        val maxDist = when {
            relaxedByCommand && wake.length >= 5 -> 3
            relaxedByCommand && wake.length >= 3 -> 2
            wake.length >= 6 -> 2
            wake.length >= 4 -> 1
            else -> 0
        }
        return levenshtein(candidate, wake) <= maxDist
    }

    private fun phoneticSkeleton(word: String): String {
        val sb = StringBuilder()
        var prev = '\u0000'
        for (ch in word) {
            val mapped = when (ch) {
                'а', 'о', 'у', 'ы', 'э', 'е', 'ё', 'и', 'й', 'ю', 'я', 'ь', 'ъ' -> '\u0000'
                'х', 'к', 'г' -> 'к'
                'б', 'п' -> 'п'
                'в', 'ф' -> 'ф'
                'д', 'т', 'ч', 'ц' -> 'т'
                'з', 'с', 'ж', 'ш', 'щ' -> 'с'
                'л', 'р' -> 'р'
                'м', 'н' -> 'н'
                else -> ch
            }
            if (mapped != '\u0000' && mapped != prev) {
                sb.append(mapped)
                prev = mapped
            }
        }
        return sb.toString()
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)

        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost
                )
            }
            for (j in 0..b.length) {
                prev[j] = curr[j]
            }
        }
        return prev[b.length]
    }

    private fun containsAny(text: String, vararg patterns: String): Boolean {
        return patterns.any { text.contains(it) }
    }

    private fun normalizePhrase(text: String): String {
        return text
            .lowercase(Locale.ROOT)
            .replace('ё', 'е')
            .replace(Regex("[^a-zа-я0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
