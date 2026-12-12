package com.smartvolume.pro.data

import android.content.Context
import android.os.Build

enum class OverlayOrientation {
    HORIZONTAL,
    VERTICAL
}

enum class AudioControlMethod {
    AUTO,
    FYT_TEYES_MCU,
    FYT_MCU_BROADCAST,
    FYT_ROOT_DIRECT,
    FYT_SERIAL_SYSFS_ROOT,
    TOPWAY_TW,
    QF_ALLWINNER,
    MTK_MICRONTEK,
    ANDROID_STREAM_MUSIC,
    ANDROID_ADJUST_STEP,
    ROOT_SERVICE_AUDIO
}

object HardwareInfo {
    fun isHeadUnit(): Boolean {
        val board = Build.BOARD.lowercase()
        val manufacturer = Build.MANUFACTURER.lowercase()
        val brand = Build.BRAND.lowercase()
        val hardware = Build.HARDWARE.lowercase()
        val model = Build.MODEL.lowercase()
        val device = Build.DEVICE.lowercase()
        val display = Build.DISPLAY.lowercase()

        val keywords = listOf(
            "fyt", "syu", "teyes", "dudu", "uis7862", "ums512", "uis8581", "sp9853",
            "topway", "ts10", "ts18", "ts9", "allwinner", "t3", "t5", "qf",
            "microntek", "mtce", "mtcd", "mtch", "hct", "px5", "px6", "rk3399",
            "ac8227", "ac8257", "car", "automotive"
        )
        val combined = "$board $manufacturer $brand $hardware $model $device $display"
        return keywords.any { combined.contains(it) }
    }

    fun detectRecommendedMethod(): AudioControlMethod {
        val combined = "${Build.BOARD} ${Build.MANUFACTURER} ${Build.BRAND} ${Build.HARDWARE} ${Build.MODEL} ${Build.DISPLAY}".lowercase()
        return when {
            combined.contains("fyt") || combined.contains("syu") || combined.contains("teyes") ||
                combined.contains("dudu") || combined.contains("uis7862") || combined.contains("ums512") ||
                combined.contains("uis8581") || combined.contains("sp9853") -> AudioControlMethod.FYT_TEYES_MCU
            combined.contains("topway") || combined.contains("ts10") || combined.contains("ts18") || combined.contains("ts9") -> AudioControlMethod.TOPWAY_TW
            combined.contains("allwinner") || combined.contains("qf") || combined.contains("t3") || combined.contains("t5") -> AudioControlMethod.QF_ALLWINNER
            combined.contains("microntek") || combined.contains("mtc") || combined.contains("hct") -> AudioControlMethod.MTK_MICRONTEK
            else -> AudioControlMethod.ANDROID_STREAM_MUSIC
        }
    }
}

object SettingsStore {

    private const val PREFS_NAME = "smartvolume_pro_prefs"

    @Volatile var isEnabled: Boolean = true
    @Volatile var isOverlayVisible: Boolean = true
    @Volatile var overlayLocked: Boolean = false
    @Volatile var overlayOrientation: OverlayOrientation = OverlayOrientation.HORIZONTAL
    @Volatile var overlayAlpha: Float = 0.88f
    @Volatile var overlayScale: Float = 1.0f
    @Volatile var overlayButtonSpacingDp: Int = 8
    @Volatile var overlayX: Int = 60
    @Volatile var overlayY: Int = 220

    @Volatile var audioControlMethod: AudioControlMethod = AudioControlMethod.AUTO

    val resolvedAudioMethod: AudioControlMethod
        get() = if (audioControlMethod == AudioControlMethod.AUTO) {
            HardwareInfo.detectRecommendedMethod()
        } else {
            audioControlMethod
        }

    // Расширенные слоты настроек
    @Volatile var safeStartVolume: Int = 10
    @Volatile var isSafeStartActive: Boolean = false
    @Volatile var maxVolumeSteps: Int = 36
    @Volatile var baseVolume: Int = 10
    @Volatile var currentVolumeBoost: Int = 0
    @Volatile var isMuted: Boolean = false

    // Пороги скорости
    @Volatile var speedThreshold1: Int = 60
    @Volatile var speedBoost1: Int = 1
    @Volatile var speedThreshold2: Int = 80
    @Volatile var speedBoost2: Int = 2
    @Volatile var speedThreshold3: Int = 100
    @Volatile var speedBoost3: Int = 3

    // PRO & Голосовой ассистент «Марчик»
    @Volatile var isProUnlocked: Boolean = false
    @Volatile var proPromoUntilMs: Long = 0L

    val isProActive: Boolean
        get() = isProUnlocked || System.currentTimeMillis() < proPromoUntilMs

    @Volatile var voiceAssistantEnabled: Boolean = false
    @Volatile var voiceWakeWord: String = "марчик"
    @Volatile var voiceWakeWordRequired: Boolean = true
    @Volatile var voiceTtsFeedback: Boolean = true

    // PRO: Озвучивание уведомлений Telegram и мессенджеров
    @Volatile var messengerTtsEnabled: Boolean = false
    @Volatile var messengerTtsReadText: Boolean = false
    @Volatile var messengerTtsLastAlertMs: Long = 0L

    // PRO: Детектор парковки и видеорегистратор-инспектор
    @Volatile var parkingGuardEnabled: Boolean = false
    @Volatile var parkingGuardAlertSent: Boolean = false
    @Volatile var parkingGuardLastMoveMs: Long = 0L
    @Volatile var dashcamGuardEnabled: Boolean = false

    // PRO: Бортовой вольтметр
    @Volatile var voltmeterEnabled: Boolean = false
    @Volatile var lowVoltageAlertThreshold: Float = 11.8f
    @Volatile var currentVehicleVoltage: Float? = null
    @Volatile var voltageSourceTag: String = ""
    @Volatile var lastLowVoltageAlertMs: Long = 0L

    // PRO: Режим «Парковщик / Мойка» (Valet Mode)
    @Volatile var isValetModeActive: Boolean = false
    @Volatile var valetPinCode: String = "0000"

    // Язык интерфейса: "ru" или "en"
    @Volatile var appLanguage: String = "ru"

    // Позиция оверлея GPS спидометра
    @Volatile var speedOverlayX: Int = 24
    @Volatile var speedOverlayY: Int = 24
    @Volatile var isSpeedOverlayVisible: Boolean = true

    // Бегущая строка текущего трека в оверлее
    @Volatile var showTrackTicker: Boolean = true
    @Volatile var currentTrackTitle: String = ""
    @Volatile var isTrackPlaying: Boolean = false

    // Умный экран (не гасить при движении)
    @Volatile var keepScreenOnDriving: Boolean = true

    // Отображение в шторке уведомлений
    @Volatile var showShadeNotification: Boolean = true

    // Управление свайпами на экране блокировки
    @Volatile var lockScreenGesturesEnabled: Boolean = true

    // Живые данные телеметрии
    @Volatile var currentSpeedKmh: Int = 0
    @Volatile var hasGpsFix: Boolean = false
    @Volatile var currentDisplayVolume: Int = 10
    @Volatile var isVoiceListening: Boolean = false
    @Volatile var lastVoiceHeardText: String = ""
    @Volatile var isInspectorRecordingNow: Boolean = false
    @Volatile var lastInspectorVideoName: String = ""

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        isEnabled = prefs.getBoolean("isEnabled", true)
        isOverlayVisible = prefs.getBoolean("isOverlayVisible", true)
        overlayLocked = prefs.getBoolean("overlayLocked", false)
        overlayOrientation = runCatching {
            OverlayOrientation.valueOf(prefs.getString("overlayOrientation", OverlayOrientation.HORIZONTAL.name)!!)
        }.getOrDefault(OverlayOrientation.HORIZONTAL)
        overlayAlpha = prefs.getFloat("overlayAlpha", 0.88f).coerceIn(0.25f, 1.0f)
        overlayScale = prefs.getFloat("overlayScale", 1.0f).coerceIn(0.6f, 2.5f)
        overlayButtonSpacingDp = prefs.getInt("overlayButtonSpacingDp", 8).coerceIn(0, 24)
        overlayX = prefs.getInt("overlayX", 60)
        overlayY = prefs.getInt("overlayY", 220)

        audioControlMethod = runCatching {
            AudioControlMethod.valueOf(prefs.getString("audioControlMethod", AudioControlMethod.AUTO.name)!!)
        }.getOrDefault(AudioControlMethod.AUTO)

        safeStartVolume = prefs.getInt("safeStartVolume", 10).coerceIn(1, 36)
        isSafeStartActive = prefs.getBoolean("isSafeStartActive", false)
        maxVolumeSteps = prefs.getInt("maxVolumeSteps", 36).coerceIn(15, 40)
        baseVolume = prefs.getInt("baseVolume", 10).coerceIn(0, 40)
        isMuted = prefs.getBoolean("isMuted", false)

        speedThreshold1 = prefs.getInt("speedThreshold1", 60).coerceIn(20, 180)
        speedBoost1 = prefs.getInt("speedBoost1", 1).coerceIn(0, 12)
        speedThreshold2 = prefs.getInt("speedThreshold2", 80).coerceIn(25, 200)
        speedBoost2 = prefs.getInt("speedBoost2", 2).coerceIn(0, 12)
        speedThreshold3 = prefs.getInt("speedThreshold3", 100).coerceIn(30, 220)
        speedBoost3 = prefs.getInt("speedBoost3", 3).coerceIn(0, 12)

        isProUnlocked = prefs.getBoolean("isProUnlocked", false)
        proPromoUntilMs = prefs.getLong("proPromoUntilMs", 0L)
        voiceAssistantEnabled = prefs.getBoolean("voiceAssistantEnabled", false)
        voiceWakeWord = prefs.getString("voiceWakeWord", "марчик")?.trim()?.lowercase().takeIf { !it.isNullOrBlank() } ?: "марчик"
        voiceWakeWordRequired = prefs.getBoolean("voiceWakeWordRequired", true)
        voiceTtsFeedback = prefs.getBoolean("voiceTtsFeedback", true)

        messengerTtsEnabled = prefs.getBoolean("messengerTtsEnabled", false)
        messengerTtsReadText = prefs.getBoolean("messengerTtsReadText", false)

        parkingGuardEnabled = prefs.getBoolean("parkingGuardEnabled", false)
        dashcamGuardEnabled = prefs.getBoolean("dashcamGuardEnabled", false)

        voltmeterEnabled = prefs.getBoolean("voltmeterEnabled", false)
        lowVoltageAlertThreshold = prefs.getFloat("lowVoltageAlertThreshold", 11.8f).coerceIn(10.5f, 13.0f)

        isValetModeActive = prefs.getBoolean("isValetModeActive", false)
        valetPinCode = prefs.getString("valetPinCode", "0000")?.takeIf { it.length == 4 } ?: "0000"

        appLanguage = prefs.getString("appLanguage", "ru")?.takeIf { it == "ru" || it == "en" } ?: "ru"

        speedOverlayX = prefs.getInt("speedOverlayX", 24)
        speedOverlayY = prefs.getInt("speedOverlayY", 24)
        isSpeedOverlayVisible = prefs.getBoolean("isSpeedOverlayVisible", true)

        showTrackTicker = prefs.getBoolean("showTrackTicker", true)
        keepScreenOnDriving = prefs.getBoolean("keepScreenOnDriving", true)
        showShadeNotification = prefs.getBoolean("showShadeNotification", true)
        lockScreenGesturesEnabled = prefs.getBoolean("lockScreenGesturesEnabled", true)
    }

    fun save(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean("isEnabled", isEnabled)
            .putBoolean("isOverlayVisible", isOverlayVisible)
            .putBoolean("overlayLocked", overlayLocked)
            .putString("overlayOrientation", overlayOrientation.name)
            .putFloat("overlayAlpha", overlayAlpha)
            .putFloat("overlayScale", overlayScale)
            .putInt("overlayButtonSpacingDp", overlayButtonSpacingDp)
            .putInt("overlayX", overlayX)
            .putInt("overlayY", overlayY)
            .putString("audioControlMethod", audioControlMethod.name)
            .putInt("safeStartVolume", safeStartVolume)
            .putBoolean("isSafeStartActive", isSafeStartActive)
            .putInt("maxVolumeSteps", maxVolumeSteps)
            .putInt("baseVolume", baseVolume)
            .putBoolean("isMuted", isMuted)
            .putInt("speedThreshold1", speedThreshold1)
            .putInt("speedBoost1", speedBoost1)
            .putInt("speedThreshold2", speedThreshold2)
            .putInt("speedBoost2", speedBoost2)
            .putInt("speedThreshold3", speedThreshold3)
            .putInt("speedBoost3", speedBoost3)
            .putBoolean("isProUnlocked", isProUnlocked)
            .putLong("proPromoUntilMs", proPromoUntilMs)
            .putBoolean("voiceAssistantEnabled", voiceAssistantEnabled)
            .putString("voiceWakeWord", voiceWakeWord)
            .putBoolean("voiceWakeWordRequired", voiceWakeWordRequired)
            .putBoolean("voiceTtsFeedback", voiceTtsFeedback)
            .putBoolean("messengerTtsEnabled", messengerTtsEnabled)
            .putBoolean("messengerTtsReadText", messengerTtsReadText)
            .putBoolean("parkingGuardEnabled", parkingGuardEnabled)
            .putBoolean("dashcamGuardEnabled", dashcamGuardEnabled)
            .putBoolean("voltmeterEnabled", voltmeterEnabled)
            .putFloat("lowVoltageAlertThreshold", lowVoltageAlertThreshold)
            .putBoolean("isValetModeActive", isValetModeActive)
            .putString("valetPinCode", valetPinCode)
            .putString("appLanguage", appLanguage)
            .putInt("speedOverlayX", speedOverlayX)
            .putInt("speedOverlayY", speedOverlayY)
            .putBoolean("isSpeedOverlayVisible", isSpeedOverlayVisible)
            .putBoolean("showTrackTicker", showTrackTicker)
            .putBoolean("keepScreenOnDriving", keepScreenOnDriving)
            .putBoolean("showShadeNotification", showShadeNotification)
            .putBoolean("lockScreenGesturesEnabled", lockScreenGesturesEnabled)
            .apply()
    }
}
