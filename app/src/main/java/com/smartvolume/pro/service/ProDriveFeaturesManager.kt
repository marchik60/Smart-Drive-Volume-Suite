package com.smartvolume.pro.pro

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.service.SmartDriveService
import com.smartvolume.pro.voice.VoiceSessionBridge
import java.util.Locale

object ProDriveFeaturesManager {

    private var tts: TextToSpeech? = null
    private var ttsReady: Boolean = false
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var lastAlertSignature: String = ""

    @Volatile
    private var lastAlertElapsedMs: Long = 0L

    @Volatile
    private var duckedStepsApplied: Int = 0

    @Volatile
    private var duckRestoreToken: Int = 0

    fun initTts(context: Context) {
        if (tts != null) return
        val appCtx = context.applicationContext
        tts = TextToSpeech(appCtx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = tts?.setLanguage(Locale("ru", "RU"))
                ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
                tts?.setSpeechRate(1.04f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        VoiceSessionBridge.setSpeaking(true)
                    }

                    override fun onDone(utteranceId: String?) {
                        VoiceSessionBridge.setSpeaking(false)
                        if (utteranceId?.startsWith("msg_") == true) {
                            restoreVolumeAfterDuck(appCtx)
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        VoiceSessionBridge.setSpeaking(false)
                        if (utteranceId?.startsWith("msg_") == true) {
                            restoreVolumeAfterDuck(appCtx)
                        }
                    }
                })
                AppLog.i("PRO", "Голосовой движок TTS готов (ru=$ttsReady)")
            } else {
                AppLog.w("PRO", "Ошибка инициализации TTS: $status")
            }
        }
    }

    fun shutdown() {
        VoiceSessionBridge.setSpeaking(false)
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        ttsReady = false
    }

    fun speakText(context: Context, text: String, forceSpeak: Boolean = false, utteranceId: String = "sv_${System.currentTimeMillis()}") {
        if (!forceSpeak && !SettingsStore.voiceTtsFeedback) return
        if (tts == null) initTts(context)
        if (ttsReady) {
            VoiceSessionBridge.setSpeaking(true)
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            mainHandler.removeCallbacksAndMessages("tts_safety")
            mainHandler.postDelayed({
                VoiceSessionBridge.setSpeaking(false)
            }, 9000L)
        }
    }

    fun onMessengerNotificationDetected(
        context: Context,
        packageName: String,
        sender: String,
        messageText: String
    ) {
        if (!SettingsStore.isProActive || !SettingsStore.messengerTtsEnabled) return
        if (SettingsStore.isInspectorRecordingNow) return

        val cleanSender = sanitizeSpeechText(sender, maxLen = 60)
        val cleanBody = sanitizeSpeechText(messageText, maxLen = 140)
        if (cleanSender.isBlank() && cleanBody.isBlank()) return

        val nowElapsed = SystemClock.elapsedRealtime()
        val signature = "$packageName|$cleanSender|$cleanBody"
        if (signature == lastAlertSignature && (nowElapsed - lastAlertElapsedMs) < 10_000L) {
            return
        }
        if ((nowElapsed - lastAlertElapsedMs) < 2_500L) {
            return
        }

        lastAlertSignature = signature
        lastAlertElapsedMs = nowElapsed
        SettingsStore.messengerTtsLastAlertMs = System.currentTimeMillis()

        val messengerName = resolveMessengerSpeechName(packageName)
        val phrase = if (SettingsStore.messengerTtsReadText && cleanBody.isNotBlank()) {
            if (cleanSender.isNotBlank()) {
                AppStrings.tr(
                    "Новое сообщение в $messengerName от $cleanSender. Текст: $cleanBody",
                    "New message in $messengerName from $cleanSender. Text: $cleanBody"
                )
            } else {
                AppStrings.tr(
                    "Новое сообщение в $messengerName. Текст: $cleanBody",
                    "New message in $messengerName. Text: $cleanBody"
                )
            }
        } else {
            if (cleanSender.isNotBlank()) {
                AppStrings.tr(
                    "Новое сообщение в $messengerName от $cleanSender",
                    "New message in $messengerName from $cleanSender"
                )
            } else {
                AppStrings.tr(
                    "Новое сообщение в $messengerName",
                    "New message in $messengerName"
                )
            }
        }

        AppLog.i("PRO-MSG", "Озвучивание уведомления: $phrase")
        duckVolumeForAnnouncement(context)
        speakText(
            context = context,
            text = phrase,
            forceSpeak = true,
            utteranceId = "msg_${System.currentTimeMillis()}"
        )
    }

    private fun duckVolumeForAnnouncement(context: Context) {
        if (SettingsStore.isMuted) return
        if (duckedStepsApplied > 0) return
        val current = VolumeController.readCurrentSystemVolume(context)
        if (current <= 3) return
        val drop = minOf(3, current - 2)
        if (drop > 0) {
            duckedStepsApplied = drop
            VolumeController.stepVolume(context, -drop, showUi = false)
            val token = ++duckRestoreToken
            mainHandler.postDelayed({
                if (duckRestoreToken == token && duckedStepsApplied > 0) {
                    restoreVolumeAfterDuck(context)
                }
            }, 9500L)
        }
    }

    private fun restoreVolumeAfterDuck(context: Context) {
        val stepsToRestore = duckedStepsApplied
        duckedStepsApplied = 0
        if (stepsToRestore > 0 && !SettingsStore.isMuted) {
            VolumeController.stepVolume(context, stepsToRestore, showUi = false)
        }
    }

    private fun resolveMessengerSpeechName(packageName: String): String {
        val pkg = packageName.lowercase()
        return when {
            pkg.contains("telegram") || pkg.contains("challegram") || pkg.contains("ayugram") || pkg.contains("kgram") ->
                AppStrings.tr("Телеграм", "Telegram")
            pkg.contains("whatsapp") ->
                AppStrings.tr("Ватсап", "WhatsApp")
            pkg.contains("vkontakte") ->
                AppStrings.tr("ВКонтакте", "VK")
            pkg.contains("viber") ->
                AppStrings.tr("Вайбер", "Viber")
            pkg.contains("bluetooth") || pkg.contains("syu.bt") ->
                AppStrings.tr("телефоне по Блютуз", "Bluetooth phone")
            else ->
                AppStrings.tr("мессенджере", "messenger")
        }
    }

    private fun sanitizeSpeechText(raw: String, maxLen: Int): String {
        val noUrls = raw.replace(Regex("https?://\\S+"), AppStrings.tr("ссылка", "link"))
        val cleaned = noUrls
            .replace(Regex("[\\r\\n\\t]+"), " ")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
        return if (cleaned.length <= maxLen) cleaned else cleaned.take(maxLen).trimEnd() + "..."
    }

    fun onSpeedUpdated(context: Context, speedKmh: Int) {
        val now = System.currentTimeMillis()
        if (!SettingsStore.isProActive || !SettingsStore.parkingGuardEnabled) {
            SettingsStore.parkingGuardLastMoveMs = now
            SettingsStore.parkingGuardAlertSent = false
            return
        }

        if (speedKmh >= 4) {
            SettingsStore.parkingGuardLastMoveMs = now
            SettingsStore.parkingGuardAlertSent = false
            return
        }

        if (SettingsStore.parkingGuardLastMoveMs == 0L) {
            SettingsStore.parkingGuardLastMoveMs = now
            return
        }

        val idleMs = now - SettingsStore.parkingGuardLastMoveMs
        if (idleMs >= 45_000L && !SettingsStore.parkingGuardAlertSent) {
            SettingsStore.parkingGuardAlertSent = true
            AppLog.w("PRO-GUARD", "Обнаружена длительная стоянка (45+ сек) при включённом Детекторе парковки")
            speakText(
                context,
                AppStrings.tr(
                    "Внимание! Машина стоит на месте. Проверьте ручной тормоз и выключение фар.",
                    "Attention! Vehicle is stationary. Check handbrake and headlights."
                ),
                forceSpeak = true
            )
        }
    }

    fun pollVoltmeter(context: Context) {
        if (!SettingsStore.isProActive || !SettingsStore.voltmeterEnabled) {
            SettingsStore.currentVehicleVoltage = null
            SettingsStore.voltageSourceTag = ""
            return
        }
        val reading = VolumeController.readVehicleVoltage(context)
        SettingsStore.currentVehicleVoltage = reading?.first
        SettingsStore.voltageSourceTag = reading?.second ?: ""
        val volts = reading?.first
        if (volts != null && volts < SettingsStore.lowVoltageAlertThreshold) {
            val now = System.currentTimeMillis()
            if (now - SettingsStore.lastLowVoltageAlertMs > 120_000L) {
                SettingsStore.lastLowVoltageAlertMs = now
                AppLog.w("PRO-VOLT", "Критически низкое напряжение бортсети: ${volts}V (${reading.second})")
                speakText(
                    context,
                    AppStrings.tr(
                        "Внимание! Низкое напряжение аккумулятора: $volts вольт. Заведите двигатель.",
                        "Warning! Low battery voltage: $volts volts. Start the engine."
                    ),
                    forceSpeak = true
                )
            }
        }
    }

    fun triggerEmergencyDashcamRecord(context: Context, reason: String) {
        if (!SettingsStore.isProActive) {
            AppLog.w("PRO-CAM", "Попытка запуска Инспектора без активного PRO-статуса")
            return
        }
        AppLog.w("PRO-CAM", "Экстренный запуск видеофиксации-инспектора: $reason")
        speakText(
            context,
            AppStrings.tr(
                "Включаю экстренную запись инспектора.",
                "Starting emergency inspector recording."
            ),
            forceSpeak = true
        )
        val intent = Intent(context, SmartDriveService::class.java).apply {
            action = SmartDriveService.ACTION_START_INSPECTOR_RECORD
            putExtra("reason", reason)
        }
        runCatching { context.startService(intent) }
    }
}
