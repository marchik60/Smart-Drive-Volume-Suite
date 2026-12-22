package com.smartvolume.pro.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ToneGenerator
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
import com.smartvolume.pro.projection.CarProjectionManager
import com.smartvolume.pro.service.MediaNotificationListener
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

class VoiceAudioArbiter(
    private val context: Context,
    private val onPauseVosk: (Boolean) -> Unit = {},
    private val onOnlineQuery: (String) -> Unit = {},
    private val onSpeakClarification: (String, String) -> Unit = { question, _ ->
        ProDriveFeaturesManager.speakText(context, question, forceSpeak = true)
    }
) {
    private enum class MessageDialogStage {
        NONE,
        AWAITING_READ_OR_REPLY,
        DICTATING_REPLY,
        CONFIRMING_SEND
    }

    private val appCtx = context.applicationContext
    private val audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val duckLock = Any()
    private val hdSpeechHelper by lazy { OnlineSpeechFallbackHelper(appCtx) }

    @Volatile
    private var isActive = false

    @Volatile
    private var activeCommandWindowUntil = 0L

    @Volatile
    private var partialWakeDetectedAtMs = 0L

    @Volatile
    private var ignoreEchoUntilMs = 0L

    @Volatile
    private var isHdListeningActive = false

    @Volatile
    private var pendingClarificationPrefix: String = ""

    @Volatile
    private var clarificationAttemptCount: Int = 0

    @Volatile
    private var messageDialogStage: MessageDialogStage = MessageDialogStage.NONE

    @Volatile
    private var pendingReplyDraft: String = ""

    @Volatile
    private var lastExecutedFingerprint = ""

    @Volatile
    private var lastExecutedAtMs = 0L

    @Volatile
    private var lastChimeAtMs = 0L

    @Volatile
    private var isDucked = false

    @Volatile
    private var savedMusicStreamVol = -1

    @Volatile
    private var savedBaseVol = -1

    @Volatile
    private var savedDisplayVol = -1

    @Volatile
    private var savedAutoSpeedEnabled = false

    private var duckFocusRequest: AudioFocusRequest? = null

    private val autoRestoreRunnable = Runnable {
        if (!VoiceSessionBridge.isSpeaking && !VoiceSessionBridge.isBusy && !isHdListeningActive) {
            messageDialogStage = MessageDialogStage.NONE
            pendingReplyDraft = ""
            releaseVoiceDucking(restoreVolume = true)
            if (isActive && SettingsStore.voiceAssistantEnabled) {
                SettingsStore.voiceEngineStatus = AppStrings.tr(
                    "Микрофон активен — жду «${SettingsStore.voiceWakeWord}»",
                    "Mic active — waiting for \"${SettingsStore.voiceWakeWord}\""
                )
            }
        }
    }

    fun start() {
        isActive = true
        activeCommandWindowUntil = 0L
        partialWakeDetectedAtMs = 0L
        ignoreEchoUntilMs = 0L
        isHdListeningActive = false
        pendingClarificationPrefix = ""
        clarificationAttemptCount = 0
        messageDialogStage = MessageDialogStage.NONE
        pendingReplyDraft = ""

        ProDriveFeaturesManager.setIncomingMessagePromptSpokenListener { delayMs ->
            if (!isActive || !SettingsStore.voiceAssistantEnabled) return@setIncomingMessagePromptSpokenListener
            val session = MediaNotificationListener.lastMessengerSession ?: return@setIncomingMessagePromptSpokenListener
            if (System.currentTimeMillis() - session.receivedAtMs > 25_000L) return@setIncomingMessagePromptSpokenListener
            mainHandler.postDelayed({
                if (isActive && SettingsStore.voiceAssistantEnabled && !VoiceSessionBridge.isSpeaking) {
                    messageDialogStage = MessageDialogStage.AWAITING_READ_OR_REPLY
                    ignoreEchoUntilMs = System.currentTimeMillis() + 250L
                    activeCommandWindowUntil = System.currentTimeMillis() + 7_500L
                    engageVoiceDucking(timeoutMs = 8_000L)
                    SettingsStore.voiceEngineStatus = AppStrings.tr(
                        "Жду «Прочитай» или «Ответь» (7 сек)...",
                        "Waiting for \"Read\" or \"Reply\" (7s)..."
                    )
                }
            }, delayMs.coerceIn(150L, 1_500L))
        }
    }

    fun stop() {
        isActive = false
        activeCommandWindowUntil = 0L
        partialWakeDetectedAtMs = 0L
        isHdListeningActive = false
        pendingClarificationPrefix = ""
        clarificationAttemptCount = 0
        messageDialogStage = MessageDialogStage.NONE
        pendingReplyDraft = ""
        ProDriveFeaturesManager.setIncomingMessagePromptSpokenListener(null)
        hdSpeechHelper.cancel()
        releaseVoiceDucking(restoreVolume = true)
    }

    fun setPaused(paused: Boolean) {
        onPauseVosk(paused)
        if (!paused &&
            !VoiceSessionBridge.isSpeaking &&
            !VoiceSessionBridge.isBusy &&
            !isHdListeningActive &&
            activeCommandWindowUntil <= System.currentTimeMillis()
        ) {
            releaseVoiceDucking(restoreVolume = true)
        }
    }

    fun onAssistantCycleFinished() {
        ignoreEchoUntilMs = System.currentTimeMillis() + 1_100L
        if (!VoiceSessionBridge.isSpeaking &&
            !VoiceSessionBridge.isBusy &&
            !isHdListeningActive &&
            activeCommandWindowUntil <= System.currentTimeMillis()
        ) {
            releaseVoiceDucking(restoreVolume = true)
            if (isActive && SettingsStore.voiceAssistantEnabled) {
                SettingsStore.voiceEngineStatus = AppStrings.tr(
                    "Микрофон активен — жду «${SettingsStore.voiceWakeWord}»",
                    "Mic active — waiting for \"${SettingsStore.voiceWakeWord}\""
                )
            }
        }
    }

    fun onFastVoiceActivityHint() {
        if (!isActive || !SettingsStore.voiceAssistantEnabled || SettingsStore.isInspectorRecordingNow) return
        val now = System.currentTimeMillis()
        if (now < ignoreEchoUntilMs || VoiceSessionBridge.isSpeaking) return

        if (isDucked && (isHdListeningActive || now <= activeCommandWindowUntil)) {
            mainHandler.post {
                if (isDucked && isActive) {
                    extendVoiceDucking(3_000L)
                }
            }
        }
    }

    fun prepareSpeechVolume() {
        synchronized(duckLock) {
            if (!isDucked) {
                engageVoiceDucking(timeoutMs = 14_000L)
            } else {
                extendVoiceDucking(14_000L)
            }
        }
    }

    fun restoreDuckAfterSpeech() {
        synchronized(duckLock) {
            if (!isDucked) return
            if (pendingClarificationPrefix.isBlank() &&
                messageDialogStage == MessageDialogStage.NONE &&
                !isHdListeningActive &&
                activeCommandWindowUntil <= System.currentTimeMillis()
            ) {
                releaseVoiceDucking(restoreVolume = true)
            }
        }
    }

    fun openClarificationWindow(contextPrefix: String, delayAfterSpeechMs: Long = 0L) {
        if (!isActive || !SettingsStore.voiceAssistantEnabled) return
        pendingClarificationPrefix = normalizePhrase(contextPrefix)
        clarificationAttemptCount++
        engageVoiceDucking(timeoutMs = delayAfterSpeechMs + 9_500L)

        val launchClarification = {
            if (isActive && SettingsStore.voiceAssistantEnabled) {
                ignoreEchoUntilMs = System.currentTimeMillis() + 300L
                if (hdSpeechHelper.isAvailable()) {
                    startHdCommandListening(prefixToPrepend = pendingClarificationPrefix)
                } else {
                    activeCommandWindowUntil = System.currentTimeMillis() + 8_000L
                    SettingsStore.voiceEngineStatus = AppStrings.tr(
                        "Жду уточнение (8 сек)...",
                        "Waiting for clarification (8s)..."
                    )
                }
            }
        }

        if (delayAfterSpeechMs <= 0L) {
            launchClarification()
        } else {
            mainHandler.postDelayed({ launchClarification() }, delayAfterSpeechMs.coerceIn(100L, 6_000L))
        }
    }

    fun openFollowUpConversationWindow(delayAfterSpeechMs: Long = 0L) {
        if (!isActive || !SettingsStore.voiceAssistantEnabled) return
        val openWindow = {
            if (isActive && SettingsStore.voiceAssistantEnabled) {
                ignoreEchoUntilMs = System.currentTimeMillis() + 800L
                activeCommandWindowUntil = System.currentTimeMillis() + 5_000L
                SettingsStore.voiceEngineStatus = AppStrings.tr(
                    "Слушаю продолжение (4 сек)...",
                    "Listening for follow-up (4s)..."
                )
            }
        }
        if (delayAfterSpeechMs <= 0L) {
            openWindow()
        } else {
            mainHandler.postDelayed({ openWindow() }, delayAfterSpeechMs.coerceIn(200L, 8_000L))
        }
    }

    private fun playWakeAckBeep() {
        val now = System.currentTimeMillis()
        if (now - lastChimeAtMs < 1_500L) return
        lastChimeAtMs = now
        runCatching {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 110)
            mainHandler.postDelayed({ runCatching { tg.release() } }, 180L)
        }
    }

    private fun beginMessengerReplyDictation(immediateText: String = "") {
        val session = MediaNotificationListener.lastMessengerSession
        if (session == null || !session.canReplyDirectly) {
            messageDialogStage = MessageDialogStage.NONE
            pendingReplyDraft = ""
            ProDriveFeaturesManager.speakText(
                appCtx,
                AppStrings.tr(
                    "Нет активного сообщения с возможностью быстрого ответа.",
                    "No recent message supports direct reply."
                ),
                forceSpeak = true
            )
            releaseVoiceDucking(restoreVolume = true)
            return
        }

        if (immediateText.isNotBlank()) {
            askConfirmationForReplyDraft(immediateText)
            return
        }

        messageDialogStage = MessageDialogStage.DICTATING_REPLY
        engageVoiceDucking(timeoutMs = 15_000L)
        ProDriveFeaturesManager.speakText(
            appCtx,
            AppStrings.tr("Диктуйте текст ответа.", "Dictate your reply."),
            forceSpeak = true,
            utteranceId = "msg_dictate_prompt_${System.currentTimeMillis()}"
        )

        mainHandler.postDelayed({
            if (!isActive || messageDialogStage != MessageDialogStage.DICTATING_REPLY) return@postDelayed
            ignoreEchoUntilMs = System.currentTimeMillis() + 250L
            if (hdSpeechHelper.isAvailable()) {
                isHdListeningActive = true
                hdSpeechHelper.listenSingleCommand(maxDurationMs = 9_500L) { dictatedRaw ->
                    isHdListeningActive = false
                    val text = dictatedRaw?.trim().orEmpty()
                    if (text.isBlank()) {
                        messageDialogStage = MessageDialogStage.NONE
                        pendingReplyDraft = ""
                        ProDriveFeaturesManager.speakText(
                            appCtx,
                            AppStrings.tr("Текст не распознан, отмена.", "No speech recognized, cancelled."),
                            forceSpeak = true
                        )
                        releaseVoiceDucking(restoreVolume = true)
                    } else {
                        askConfirmationForReplyDraft(text)
                    }
                }
            } else {
                activeCommandWindowUntil = System.currentTimeMillis() + 9_000L
                SettingsStore.voiceEngineStatus = AppStrings.tr(
                    "Диктуйте ответ (9 сек)...",
                    "Dictate reply (9s)..."
                )
            }
        }, 1_650L)
    }

    private fun askConfirmationForReplyDraft(draftText: String) {
        val clean = draftText.trim()
        if (clean.isBlank()) {
            messageDialogStage = MessageDialogStage.NONE
            releaseVoiceDucking(restoreVolume = true)
            return
        }
        pendingReplyDraft = clean
        messageDialogStage = MessageDialogStage.CONFIRMING_SEND
        engageVoiceDucking(timeoutMs = 14_000L)
        ProDriveFeaturesManager.speakText(
            appCtx,
            AppStrings.tr(
                "Отправляю: $clean. Скажите «да» или «отмена».",
                "Sending: $clean. Say \"yes\" or \"cancel\"."
            ),
            forceSpeak = true,
            utteranceId = "msg_confirm_prompt_${System.currentTimeMillis()}"
        )
        mainHandler.postDelayed({
            if (isActive && messageDialogStage == MessageDialogStage.CONFIRMING_SEND) {
                ignoreEchoUntilMs = System.currentTimeMillis() + 250L
                activeCommandWindowUntil = System.currentTimeMillis() + 7_000L
                SettingsStore.voiceEngineStatus = AppStrings.tr(
                    "Подтвердите отправку: «Да» / «Отмена»...",
                    "Confirm send: \"Yes\" / \"Cancel\"..."
                )
            }
        }, 2_600L)
    }

    private fun handleMessengerDialogInput(rawPhrase: String): Boolean {
        val norm = normalizePhrase(rawPhrase)
        if (norm.isBlank()) return false

        when (messageDialogStage) {
            MessageDialogStage.DICTATING_REPLY -> {
                if (containsAny(norm, "отмена", "отмени", "стоп", "не надо", "cancel")) {
                    messageDialogStage = MessageDialogStage.NONE
                    pendingReplyDraft = ""
                    ProDriveFeaturesManager.speakText(
                        appCtx,
                        AppStrings.tr("Отправка отменена.", "Reply cancelled."),
                        forceSpeak = true
                    )
                    releaseVoiceDucking(restoreVolume = true)
                    return true
                }
                askConfirmationForReplyDraft(rawPhrase.trim())
                return true
            }

            MessageDialogStage.CONFIRMING_SEND -> {
                if (containsAny(norm, "отмена", "отмени", "нет", "не надо", "стоп", "cancel", "no")) {
                    messageDialogStage = MessageDialogStage.NONE
                    pendingReplyDraft = ""
                    ProDriveFeaturesManager.speakText(
                        appCtx,
                        AppStrings.tr("Отправка отменена.", "Reply cancelled."),
                        forceSpeak = true
                    )
                    releaseVoiceDucking(restoreVolume = true)
                    return true
                }
                if (containsAny(norm, "да", "отправляй", "отправь", "отправить", "подтверждаю", "хорошо", "ок", "окей", "yes", "send")) {
                    val draft = pendingReplyDraft
                    messageDialogStage = MessageDialogStage.NONE
                    pendingReplyDraft = ""
                    val sent = MediaNotificationListener.sendDirectReply(appCtx, draft)
                    ProDriveFeaturesManager.speakText(
                        appCtx,
                        if (sent) {
                            AppStrings.tr("Сообщение отправлено.", "Message sent.")
                        } else {
                            AppStrings.tr("Не удалось отправить сообщение.", "Failed to send message.")
                        },
                        forceSpeak = true
                    )
                    releaseVoiceDucking(restoreVolume = true)
                    return true
                }
                if (norm.startsWith("ответь ") || norm.startsWith("напиши ")) {
                    val newText = rawPhrase.trim().substringAfter(" ").trim()
                    if (newText.isNotBlank()) {
                        askConfirmationForReplyDraft(newText)
                        return true
                    }
                }
                return false
            }

            MessageDialogStage.AWAITING_READ_OR_REPLY -> {
                if (containsAny(norm, "прочитай", "прочти", "читай", "что там", "что написали", "read")) {
                    messageDialogStage = MessageDialogStage.NONE
                    ProDriveFeaturesManager.readLastMessengerMessage(appCtx, askToReplyAfter = true)
                    return true
                }
                if (norm == "ответь" || norm == "ответить" || norm == "reply") {
                    beginMessengerReplyDictation()
                    return true
                }
                if (norm.startsWith("ответь ") || norm.startsWith("ответить ") || norm.startsWith("напиши ")) {
                    val inlineText = rawPhrase.trim().substringAfter(" ").trim()
                    beginMessengerReplyDictation(immediateText = inlineText)
                    return true
                }
                if (containsAny(norm, "не надо", "отмена", "забудь", "игнорируй", "ignore", "cancel")) {
                    messageDialogStage = MessageDialogStage.NONE
                    releaseVoiceDucking(restoreVolume = true)
                    return true
                }
                messageDialogStage = MessageDialogStage.NONE
                return false
            }

            MessageDialogStage.NONE -> return false
        }
    }

    private fun startHdCommandListening(prefixToPrepend: String = "") {
        if (isHdListeningActive || !hdSpeechHelper.isAvailable()) return
        isHdListeningActive = true
        engageVoiceDucking(timeoutMs = 10_000L)

        hdSpeechHelper.listenSingleCommand(maxDurationMs = 7_500L) { hdText ->
            isHdListeningActive = false
            if (!isActive || !SettingsStore.voiceAssistantEnabled) {
                releaseVoiceDucking(restoreVolume = true)
                return@listenSingleCommand
            }

            val rawTrimmed = hdText?.trim().orEmpty()
            val norm = normalizePhrase(rawTrimmed)
            if (norm.isBlank()) {
                activeCommandWindowUntil = System.currentTimeMillis() + 4_500L
                SettingsStore.voiceEngineStatus = AppStrings.tr(
                    "Слушаю команду (4 сек)...",
                    "Listening for command (4s)..."
                )
                return@listenSingleCommand
            }

            val wakeWord = normalizePhrase(SettingsStore.voiceWakeWord).ifBlank { "марчик" }
            val wakeMatch = matchWakeWordAnywhere(norm, wakeWord)
            val pureCmd = if (wakeMatch.matched && wakeMatch.remainingCommand.isNotBlank()) {
                wakeMatch.remainingCommand
            } else {
                norm
            }

            if (messageDialogStage != MessageDialogStage.NONE && handleMessengerDialogInput(rawTrimmed)) {
                activeCommandWindowUntil = 0L
                return@listenSingleCommand
            }

            val finalQuery = if (prefixToPrepend.isNotBlank() && !pureCmd.startsWith(prefixToPrepend)) {
                "$prefixToPrepend $pureCmd".trim()
            } else {
                pureCmd
            }

            pendingClarificationPrefix = ""
            activeCommandWindowUntil = 0L
            processRecognizedCommand(
                extractedCommand = finalQuery,
                rawOriginalText = rawTrimmed,
                isFollowUpReply = true,
                minConfidence = 0.96f,
                avgConfidence = 0.96f,
                lowestConfidenceWord = "",
                confidentPrefix = finalQuery
            )
        }
    }

    fun onVoskHypothesis(
        rawText: String,
        isFinal: Boolean,
        minConfidence: Float = 1.0f,
        avgConfidence: Float = 1.0f,
        lowestConfidenceWord: String = "",
        confidentPrefix: String = ""
    ) {
        if (!isActive || !SettingsStore.voiceAssistantEnabled || isHdListeningActive) return

        val now = System.currentTimeMillis()
        if (now < ignoreEchoUntilMs) return

        val cleaned = normalizePhrase(rawText)
        if (cleaned.isBlank()) return

        val wakeWord = normalizePhrase(SettingsStore.voiceWakeWord).ifBlank { "марчик" }
        val wakeMatch = matchWakeWordAnywhere(cleaned, wakeWord)

        // Режим скрытого диктофона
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

        // Потоковая гипотеза: мгновенно приглушаем музыку при упоминании имени
        if (!isFinal) {
            if (wakeMatch.matched || now <= activeCommandWindowUntil) {
                if (wakeMatch.matched && partialWakeDetectedAtMs == 0L) {
                    playWakeAckBeep()
                }
                engageVoiceDucking(timeoutMs = 7_500L)
                if (wakeMatch.matched) {
                    partialWakeDetectedAtMs = now
                    activeCommandWindowUntil = now + 6_500L
                }
                SettingsStore.voiceEngineStatus = AppStrings.tr(
                    "Слушаю команду...",
                    "Listening for command..."
                )
            }
            return
        }

        val hadRecentPartialWake = (now - partialWakeDetectedAtMs) in 1..4_200L
        partialWakeDetectedAtMs = 0L

        val isFollowUpReply = !wakeMatch.matched && (now <= activeCommandWindowUntil || hadRecentPartialWake)

        // Перехват активного диалога по входящему сообщению (Прочитай / Ответь / Да / Отмена)
        if (messageDialogStage != MessageDialogStage.NONE && (wakeMatch.matched || isFollowUpReply)) {
            val payload = if (wakeMatch.matched && wakeMatch.remainingCommand.isNotBlank()) {
                wakeMatch.remainingCommand
            } else if (!wakeMatch.matched) {
                rawText.trim()
            } else {
                ""
            }
            if (payload.isNotBlank() && handleMessengerDialogInput(payload)) {
                activeCommandWindowUntil = 0L
                return
            }
        }

        val extractedCommand: String? = when {
            wakeMatch.matched -> {
                if (wakeMatch.remainingCommand.isBlank()) {
                    playWakeAckBeep()
                    engageVoiceDucking(timeoutMs = 8_000L)
                    SettingsStore.lastVoiceHeardText = SettingsStore.voiceWakeWord
                    if (hdSpeechHelper.isAvailable() && (SettingsStore.onlineAssistantEnabled || SettingsStore.isProActive)) {
                        AppLog.i("VOICE", "Активация по имени «$wakeWord» → переключаюсь на HD-распознавание вопроса")
                        startHdCommandListening()
                    } else {
                        activeCommandWindowUntil = now + 6_000L
                        SettingsStore.voiceEngineStatus = AppStrings.tr(
                            "Слушаю команду (6 сек)...",
                            "Listening for command (6s)..."
                        )
                        AppLog.i("VOICE", "Активация по имени («$cleaned» -> «$wakeWord») — жду команду 6 сек")
                    }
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
                messageDialogStage = MessageDialogStage.NONE
                releaseVoiceDucking(restoreVolume = true)
                null
            }
        }

        if (extractedCommand.isNullOrBlank()) return

        processRecognizedCommand(
            extractedCommand = extractedCommand,
            rawOriginalText = rawText.trim(),
            isFollowUpReply = isFollowUpReply,
            minConfidence = minConfidence,
            avgConfidence = avgConfidence,
            lowestConfidenceWord = lowestConfidenceWord,
            confidentPrefix = confidentPrefix
        )
    }

    private fun processRecognizedCommand(
        extractedCommand: String,
        rawOriginalText: String,
        isFollowUpReply: Boolean,
        minConfidence: Float,
        avgConfidence: Float,
        lowestConfidenceWord: String,
        confidentPrefix: String
    ) {
        val now = System.currentTimeMillis()
        val wakeWord = normalizePhrase(SettingsStore.voiceWakeWord).ifBlank { "марчик" }

        if (extractedCommand == lastExecutedFingerprint && (now - lastExecutedAtMs) < 1_500L) {
            releaseVoiceDucking(restoreVolume = true)
            return
        }

        SettingsStore.lastVoiceHeardText = "${SettingsStore.voiceWakeWord} → $extractedCommand"
        SettingsStore.voiceEngineStatus = AppStrings.tr(
            "Микрофон активен — жду «${SettingsStore.voiceWakeWord}»",
            "Mic active — waiting for \"${SettingsStore.voiceWakeWord}\""
        )

        // 1. Мгновенные локальные команды
        val localResult = executeCommand(
            cmd = extractedCommand,
            rawOriginalText = rawOriginalText,
            allowShortAliases = isFollowUpReply
        )
        lastExecutedFingerprint = extractedCommand
        lastExecutedAtMs = now

        if (localResult.handled) {
            pendingClarificationPrefix = ""
            clarificationAttemptCount = 0
            if (localResult.shouldRestoreVolume) {
                releaseVoiceDucking(restoreVolume = true)
            }
            return
        }

        // 2. Неполный запрос («погода в», «что такое»)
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

        // 3. Низкая уверенность Vosk — переспрашиваем через HD-распознаватель
        val isLowConfidence = (minConfidence < 0.52f && avgConfidence < 0.64f)
        if (isLowConfidence && clarificationAttemptCount < 1) {
            engageVoiceDucking(timeoutMs = 15_000L)
            val safePrefix = cleanPrefixFromWakeWord(confidentPrefix, wakeWord)
            val question = if (lowestConfidenceWord.length >= 3) {
                AppStrings.tr(
                    "Не совсем расслышал слово «$lowestConfidenceWord». Повторите, пожалуйста.",
                    "I didn't quite catch the word \"$lowestConfidenceWord\". Please repeat it."
                )
            } else {
                AppStrings.tr(
                    "Повторите, пожалуйста, вопрос чуть чётче.",
                    "Please repeat your question a bit more clearly."
                )
            }
            AppLog.i("VOICE", "Низкая уверенность Vosk (min=$minConfidence, word='$lowestConfidenceWord'), переспрашиваю")
            onSpeakClarification(question, safePrefix)
            return
        }

        // 4. Передача вопроса в онлайн-помощник (оставляем музыку приглушённой до окончания речи!)
        if (SettingsStore.onlineAssistantEnabled || SettingsStore.isProActive) {
            engageVoiceDucking(timeoutMs = 25_000L)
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

    private fun executeCommand(
        cmd: String,
        rawOriginalText: String,
        allowShortAliases: Boolean
    ): CommandExecResult {
        when {
            containsAny(
                cmd,
                "включи музыку", "воспроизведи музыку", "воспроизвести музыку",
                "запусти музыку", "играй музыку", "включить музыку",
                "играй", "играть", "играю",
                "продолжи", "продолжить", "play", "resume", "start music"
            ) -> {
                releaseVoiceDucking(restoreVolume = true)
                MediaControlManager.play(appCtx)
                AppLog.i("VOICE", "Выполнено: Воспроизвести музыку")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }

            containsAny(
                cmd,
                "пауза", "поставь на паузу", "стоп", "останови", "остановить",
                "выключи музыку", "выключить музыку", "pause", "stop"
            ) || (allowShortAliases && (cmd == "сто" || cmd == "стол" || cmd == "стас")) -> {
                releaseVoiceDucking(restoreVolume = true)
                MediaControlManager.pause(appCtx)
                AppLog.i("VOICE", "Выполнено: Пауза / Стоп")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }

            containsAny(
                cmd,
                "следующий плеер", "переключи плеер", "смени плеер", "другой плеер",
                "на радио", "включи радио", "запусти радио",
                "на музыку", "карусель", "next player"
            ) -> {
                releaseVoiceDucking(restoreVolume = true)
                if (!(SettingsStore.isProActive && SettingsStore.playerCarouselEnabled)) {
                    AppLog.w("PRO", "Карусель плееров доступна в PRO версии")
                    return CommandExecResult(handled = true, shouldRestoreVolume = false)
                }
                val toRadio = when {
                    cmd.contains("радио") -> true
                    cmd.contains("на музыку") -> false
                    else -> null
                }
                ProDriveFeaturesManager.switchPlayerCarousel(appCtx, toRadio)
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }

            containsAny(
                cmd,
                "следующий", "дальше", "переключи трек", "следующая песня",
                "next", "skip"
            ) -> {
                releaseVoiceDucking(restoreVolume = true)
                MediaControlManager.nextTrack(appCtx)
                AppLog.i("VOICE", "Выполнено: Следующий трек")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }

            containsAny(
                cmd,
                "предыдущий", "назад", "верни трек", "предыдущая песня",
                "previous", "prev", "back"
            ) -> {
                releaseVoiceDucking(restoreVolume = true)
                MediaControlManager.previousTrack(appCtx)
                AppLog.i("VOICE", "Выполнено: Предыдущий трек")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }

            containsAny(
                cmd,
                "без звука", "выключи звук", "выключить звук", "убери звук",
                "заглуши", "тишина", "mute"
            ) -> {
                releaseVoiceDucking(restoreVolume = false)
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
                releaseVoiceDucking(restoreVolume = true)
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
                releaseVoiceDucking(restoreVolume = true)
                CarFinderHelper.findMyCar(appCtx)
                AppLog.i("VOICE", "Выполнено: Поиск автомобиля")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }

            containsAny(
                cmd,
                "точка доступа", "раздай интернет", "раздача интернета",
                "включи вай фай", "включи wi fi", "раздай вай фай",
                "hotspot", "tethering"
            ) -> {
                releaseVoiceDucking(restoreVolume = true)
                HotspotController.triggerHotspotToggle(appCtx)
                AppLog.i("VOICE", "Выполнено: Точка доступа Wi-Fi")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }

            containsAny(
                cmd,
                "зеркало айфона", "экран айфона", "включи зеркало", "запусти зеркало",
                "зеркало экрана", "трансляция айфона", "повтор экрана",
                "airplay", "эйрплей", "аирплей", "айрплей",
                "iphone mirror", "screen mirror", "mirroring"
            ) -> {
                releaseVoiceDucking(restoreVolume = true)
                CarProjectionManager.connectIphoneMirror(appCtx, isAuto = false)
                AppLog.i("VOICE", "Выполнено: Зеркало экрана iPhone (AirPlay)")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }

            containsAny(
                cmd,
                "андроид авто", "включи андроид авто", "запусти андроид авто",
                "android auto"
            ) -> {
                releaseVoiceDucking(restoreVolume = true)
                CarProjectionManager.connectAndroidAuto(appCtx, isAuto = false)
                AppLog.i("VOICE", "Выполнено: Android Auto")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }

            containsAny(
                cmd,
                "карплей", "кар плей", "включи карплей", "запусти карплей",
                "carplay", "car play"
            ) -> {
                releaseVoiceDucking(restoreVolume = true)
                CarProjectionManager.connectCarPlay(appCtx, isAuto = false)
                AppLog.i("VOICE", "Выполнено: Apple CarPlay")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }
        }

        // --- PRO-команды: чтение и голосовой ответ в мессенджерах ---
        if (containsAny(cmd, "прочитай сообщение", "прочти сообщение", "прочитай", "прочти", "что написали", "read message")) {
            if (!SettingsStore.isProActive) {
                releaseVoiceDucking(restoreVolume = true)
                AppLog.w("PRO", "Чтение сообщений доступно в PRO версии")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }
            ProDriveFeaturesManager.readLastMessengerMessage(appCtx, askToReplyAfter = true)
            return CommandExecResult(handled = true, shouldRestoreVolume = false)
        }

        if (cmd == "ответь" || cmd == "ответить" || cmd == "ответить на сообщение" || cmd == "reply" ||
            cmd.startsWith("ответь ") || cmd.startsWith("ответить ")
        ) {
            if (!SettingsStore.isProActive) {
                releaseVoiceDucking(restoreVolume = true)
                AppLog.w("PRO", "Голосовой ответ в мессенджерах доступен в PRO версии")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }
            val inlineReply = if (cmd.startsWith("ответь ") || cmd.startsWith("ответить ")) {
                val lowerOrig = rawOriginalText.lowercase(Locale.ROOT)
                val idx = lowerOrig.indexOf("ответь").takeIf { it >= 0 } ?: lowerOrig.indexOf("ответить")
                if (idx >= 0) {
                    rawOriginalText.substring(idx).substringAfter(" ", "").trim()
                } else {
                    cmd.substringAfter(" ", "").trim()
                }
            } else {
                ""
            }
            beginMessengerReplyDictation(immediateText = inlineReply)
            return CommandExecResult(handled = true, shouldRestoreVolume = false)
        }

        // --- PRO-команды ---
        if (cmd.contains("лимит") || cmd.startsWith("трасса ")) {
            releaseVoiceDucking(restoreVolume = true)
            if (!SettingsStore.isProActive) {
                AppLog.w("PRO", "Команда лимитатора доступна в PRO версии")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }
            if (cmd.contains("выключ") || cmd.contains("отключ") || cmd.contains("сброс")) {
                SettingsStore.speedLimiterEnabled = false
                SettingsStore.save(appCtx)
                AppLog.i("LIMITER", "Голосовой лимитатор выключен")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }
            val parsedSpeed = Regex("\\d+").find(cmd)?.value?.toIntOrNull()
            if (parsedSpeed != null && parsedSpeed in 20..180) {
                SettingsStore.speedLimiterEnabled = true
                SettingsStore.speedLimitKmh = parsedSpeed
                SettingsStore.save(appCtx)
                AppLog.i("LIMITER", "Установлен лимит скорости: $parsedSpeed км/ч (+${SettingsStore.speedLimitOffsetKmh})")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }
        }

        if (cmd.startsWith("поехали ") || cmd.contains("ближайшая заправка") || cmd.startsWith("навигатор ")) {
            releaseVoiceDucking(restoreVolume = true)
            if (!SettingsStore.isProActive) {
                AppLog.w("PRO", "Навигация по якорям доступна в PRO версии")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }
            val target = cmd.removePrefix("поехали").removePrefix("навигатор").trim()
            if (ProDriveFeaturesManager.launchNavigationToAnchor(appCtx, target)) {
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }
        }

        if (cmd.startsWith("заметка ") || cmd.startsWith("запомни точку ")) {
            releaseVoiceDucking(restoreVolume = true)
            if (!SettingsStore.isProActive) {
                AppLog.w("PRO", "Гео-заметки водителя доступны в PRO версии")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }
            val content = cmd.removePrefix("заметка").removePrefix("запомни точку").trim()
            ProDriveFeaturesManager.saveGeoNote(appCtx, content)
            return CommandExecResult(handled = true, shouldRestoreVolume = false)
        }

        if (cmd.contains("включи запись") || cmd.contains("запиши разговор")) {
            releaseVoiceDucking(restoreVolume = true)
            if (!(SettingsStore.isProActive && SettingsStore.inspectorRecorderEnabled)) {
                AppLog.w("PRO", "Скрытый диктофон доступен в PRO версии")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }
            ProDriveFeaturesManager.startInspectorRecording(appCtx)
            return CommandExecResult(handled = true, shouldRestoreVolume = false)
        }
        if (cmd.contains("останови запись") || cmd.contains("остановить запись") || cmd.contains("стоп запись")) {
            releaseVoiceDucking(restoreVolume = true)
            ProDriveFeaturesManager.stopInspectorRecording()
            return CommandExecResult(handled = true, shouldRestoreVolume = false)
        }

        if (cmd.contains("запиши инцидент") || cmd.contains("черный ящик")) {
            releaseVoiceDucking(restoreVolume = true)
            if (!(SettingsStore.isProActive && SettingsStore.blackBoxEnabled)) {
                AppLog.w("PRO", "Чёрный ящик доступен в PRO версии")
                return CommandExecResult(handled = true, shouldRestoreVolume = false)
            }
            ProDriveFeaturesManager.exportBlackBoxIncident(
                appCtx,
                reason = "Голосовая команда водителя",
                shareImmediately = false
            )
            return CommandExecResult(handled = true, shouldRestoreVolume = false)
        }

        return CommandExecResult(handled = false)
    }

    private fun extendVoiceDucking(extraMs: Long) {
        synchronized(duckLock) {
            if (!isDucked) return
            mainHandler.removeCallbacks(autoRestoreRunnable)
            mainHandler.postDelayed(autoRestoreRunnable, extraMs)
        }
    }

    private fun setSystemVolumeSafely(targetDisplayVol: Int) {
        val currentDisplay = VolumeController.readCurrentSystemVolume(appCtx)
        val delta = targetDisplayVol - currentDisplay
        if (delta != 0) {
            VolumeController.stepVolume(appCtx, delta, showUi = false)
        }
    }

    private fun engageVoiceDucking(timeoutMs: Long = 6_500L) {
        synchronized(duckLock) {
            mainHandler.removeCallbacks(autoRestoreRunnable)
            mainHandler.postDelayed(autoRestoreRunnable, timeoutMs)

            if (isDucked) return

            try {
                requestDuckAudioFocus()

                savedAutoSpeedEnabled = SettingsStore.isEnabled
                if (savedAutoSpeedEnabled) {
                    SettingsStore.isEnabled = false
                }

                val curDisplay = VolumeController.readCurrentSystemVolume(appCtx)
                val curStream = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

                savedBaseVol = SettingsStore.baseVolume
                savedDisplayVol = if (curDisplay > 2) curDisplay else -1
                savedMusicStreamVol = if (curStream > 2) curStream else -1

                // Приглушаем музыку до ~20%, сохраняя исходный уровень громкости
                if (curDisplay > 2) {
                    val duckTarget = (curDisplay * 0.20f).roundToInt().coerceAtLeast(2)
                    setSystemVolumeSafely(duckTarget)
                    SettingsStore.baseVolume = savedBaseVol.coerceAtLeast(1)
                } else if (curStream > 2) {
                    val duckStream = (curStream * 0.20f).roundToInt().coerceAtLeast(2)
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, duckStream, 0)
                }

                isDucked = true
                AppLog.i("VOICE", "Музыка приглушена (исходная: display=$savedDisplayVol, stream=$savedMusicStreamVol)")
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

                if (savedAutoSpeedEnabled) {
                    SettingsStore.isEnabled = true
                }

                if (restoreVolume && !SettingsStore.isMuted) {
                    if (savedDisplayVol > 2) {
                        setSystemVolumeSafely(savedDisplayVol)
                        SettingsStore.baseVolume = savedBaseVol.coerceAtLeast(1)
                    } else if (savedMusicStreamVol > 2) {
                        audioManager.setStreamVolume(
                            AudioManager.STREAM_MUSIC,
                            savedMusicStreamVol,
                            0
                        )
                    }
                    AppLog.i("VOICE", "Громкость музыки восстановлена: display=$savedDisplayVol, stream=$savedMusicStreamVol")
                }
            } catch (t: Throwable) {
                AppLog.w("VOICE", "Ошибка восстановления громкости: ${t.message}")
            } finally {
                savedMusicStreamVol = -1
                savedDisplayVol = -1
                savedAutoSpeedEnabled = false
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
            "музык", "игра", "пауз", "стоп", "останов", "следующ", "предыдущ", "плеер", "карусел",
            "громч", "тиш", "звук", "автомобил", "машин", "точк", "интернет",
            "зеркал", "айфон", "airplay", "эйрплей", "аирплей", "карплей", "carplay", "андроид авто", "android auto",
            "прочита", "прочт", "ответ", "напиш", "сообщен",
            "лимит", "трасс", "поехал", "заправк", "заметк", "радио", "запис", "инцидент",
            "погод", "курс", "сколько", "какой", "какая", "какое", "какие", "где", "что", "кто", "как", "почему", "зачем", "когда",
            "расскаж", "объясн", "подскаж", "перевед", "посчита",
            "play", "pause", "stop", "next", "previous", "volume", "mute", "hotspot", "mirror", "read", "reply"
        )
    }

    private data class WakeMatch(
        val matched: Boolean,
        val remainingCommand: String
    )

    private fun resolveWakeVariants(wakeWord: String): List<String> {
        val compact = wakeWord.replace(" ", "")
        val base = mutableListOf(compact)
        when (compact) {
            "джарвис", "jarvis" -> base.addAll(
                listOf("ярви", "ярвис", "жарвис", "жарви", "чарвис", "шарвис", "сервис", "дарвис", "jarvis")
            )
            "марчик", "marchik" -> base.addAll(
                listOf(
                    "мальчик", "марсик", "марк", "марш", "марч", "арчик", "барсик", "барчик",
                    "парчик", "карчик", "матч", "мячик", "майчик", "нарчик", "моржик", "марчик", "marchik"
                )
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

    private fun matchWakeWordAnywhere(phrase: String, wakeWord: String): WakeMatch {
        val tokens = phrase.split(" ").filter { it.isNotBlank() }
        if (tokens.isEmpty()) return WakeMatch(false, "")

        val wakeVariants = resolveWakeVariants(wakeWord)
        val maxStartIdx = min(3, tokens.size - 1)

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
