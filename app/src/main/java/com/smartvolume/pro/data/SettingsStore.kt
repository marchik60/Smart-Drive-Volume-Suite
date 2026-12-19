package com.smartvolume.pro.data

import android.content.Context
import android.os.Build
import com.smartvolume.pro.projection.CarProjectionMode
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.roundToInt

enum class OverlayOrientation {
    HORIZONTAL,
    VERTICAL
}

enum class AudioControlMethod {
    AUTO,
    UNIVERSAL_MULTI_PROBE,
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

enum class PresetMode {
    CITY,
    HIGHWAY,
    QUIET,
    CUSTOM
}

enum class SpeedSourceMode {
    HYBRID,
    GPS_ONLY,
    CAN_ONLY
}

enum class VoiceLanguage {
    SYSTEM,
    RU,
    EN
}

enum class SnapAnchor {
    LEFT,
    RIGHT,
    TOP,
    BOTTOM
}

enum class ThemeScheduleMode {
    BY_SUN,
    BY_TIME,
    MANUAL
}

enum class ScreenOrientationMode {
    AUTO,
    LANDSCAPE,
    PORTRAIT
}

data class NavAnchorPoint(
    val name: String,
    val lat: Double,
    val lon: Double
)

data class GeoNoteItem(
    val text: String,
    val lat: Double?,
    val lon: Double?,
    val timestampMs: Long = System.currentTimeMillis()
)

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

    fun getPlatformSummary(context: Context): String {
        val kind = if (isHeadUnit()) {
            AppStrings.tr("Автомагнитола Android", "Android Car Head Unit")
        } else {
            AppStrings.tr("Смартфон / Планшет", "Smartphone / Tablet")
        }
        val method = SettingsStore.resolvedAudioMethod.name
        return "$kind • ${Build.MODEL} ($method)"
    }
}

object SettingsStore {

    private const val PREFS_NAME = "smartvolume_pro_prefs"

    @Volatile var isEnabled: Boolean = true
    @Volatile var isOverlayVisible: Boolean = false
    @Volatile var overlayLocked: Boolean = false
    @Volatile var overlayOrientation: OverlayOrientation = OverlayOrientation.HORIZONTAL
    @Volatile var overlayAlpha: Float = 0.88f
    @Volatile var overlayScale: Float = 1.0f
    @Volatile var overlayButtonSpacingDp: Int = 8
    @Volatile var overlayIconSizeDp: Int = 38
    @Volatile var overlayX: Int = 60
    @Volatile var overlayY: Int = 220
    @Volatile var overlaySwipesEnabled: Boolean = true
    @Volatile var overlaySnapAnchor: SnapAnchor? = null

    @Volatile var audioControlMethod: AudioControlMethod = AudioControlMethod.AUTO

    val resolvedAudioMethod: AudioControlMethod
        get() = if (audioControlMethod == AudioControlMethod.AUTO) {
            HardwareInfo.detectRecommendedMethod()
        } else {
            audioControlMethod
        }

    // Расширенные слоты настроек громкости
    @Volatile var safeStartEnabled: Boolean = false
    @Volatile var safeStartVolume: Int = 10
    @Volatile var isSafeStartActive: Boolean = false
    @Volatile var maxVolumeSteps: Int = 36
    @Volatile var baseVolume: Int = 10
    @Volatile var currentVolumeBoost: Int = 0
    @Volatile var isMuted: Boolean = false

    // Профили и пороги скорости
    @Volatile var activePreset: PresetMode = PresetMode.CITY
    @Volatile var speedThreshold1: Int = 60
    @Volatile var speedBoost1: Int = 1
    @Volatile var speedThreshold2: Int = 80
    @Volatile var speedBoost2: Int = 2
    @Volatile var speedThreshold3: Int = 100
    @Volatile var speedBoost3: Int = 3

    @Volatile var smoothingSeconds: Int = 2
    @Volatile var speedCalibrationPercent: Int = 0
    @Volatile var dynamicBassEnabled: Boolean = false
    @Volatile var radarDuckingEnabled: Boolean = false
    @Volatile var speedSourceMode: SpeedSourceMode = SpeedSourceMode.HYBRID

    // PRO & Голосовой ассистент «Марчик»
    @Volatile var isProUnlocked: Boolean = true
    @Volatile var licensedPlan: LicensePlan = LicensePlan.FREE
    @Volatile var proPromoUntilMs: Long = 0L
    @Volatile var testerForceProMode: Boolean = true
    @Volatile var savedLicenseKey: String = ""

    val isProActive: Boolean
        get() = isProUnlocked || testerForceProMode || licensedPlan != LicensePlan.FREE || System.currentTimeMillis() < proPromoUntilMs

    @Volatile var voiceAssistantEnabled: Boolean = false
    @Volatile var voiceWakeWord: String = "марчик"
    @Volatile var voiceWakeWordRequired: Boolean = true
    @Volatile var voiceTtsFeedback: Boolean = true
    @Volatile var voiceLanguage: VoiceLanguage = VoiceLanguage.SYSTEM
    @Volatile var onlineAssistantEnabled: Boolean = true
    @Volatile var playerCarouselEnabled: Boolean = false

    // Усиление и шумоподавление микрофона
    @Volatile var micGain: Float = 1.8f
    @Volatile var micNoiseSuppression: Boolean = true
    @Volatile var micEchoCanceler: Boolean = true
    @Volatile var currentMicLevel: Float = 0f

    // PRO: Озвучивание уведомлений Telegram и мессенджеров
    @Volatile var messengerTtsEnabled: Boolean = false
    @Volatile var messengerTtsReadText: Boolean = false
    @Volatile var messengerTtsLastAlertMs: Long = 0L
    @Volatile var voiceNotificationsReadMode: Int = 0
    @Volatile var voiceNotificationPackages: Set<String> = emptySet()

    // PRO: Детектор парковки и видеорегистратор/диктофон-инспектор
    @Volatile var parkingGuardEnabled: Boolean = false
    @Volatile var parkingGuardAlertSent: Boolean = false
    @Volatile var parkingGuardLastMoveMs: Long = 0L
    @Volatile var dashcamGuardEnabled: Boolean = false
    @Volatile var inspectorRecorderEnabled: Boolean = false
    @Volatile var inspectorRecordsVersion: Int = 0
    @Volatile var playingInspectorRecordPath: String = ""

    // PRO: Режим «Парковщик / Мойка» (Valet Mode)
    @Volatile var isValetModeActive: Boolean = false
    @Volatile var valetPinCode: String = "0000"

    // PRO: Безопасность, антисон, гололёд, чёрный ящик
    @Volatile var speedLimiterEnabled: Boolean = false
    @Volatile var speedLimitKmh: Int = 60
    @Volatile var speedLimitOffsetKmh: Int = 20
    @Volatile var blackBoxEnabled: Boolean = false
    @Volatile var antiSleepEnabled: Boolean = false
    @Volatile var weatherIceAlertEnabled: Boolean = false
    @Volatile var isWeatherIceAlertActive: Boolean = false
    @Volatile var weatherWarningText: String = ""

    // Погода (интернет) + датчик температуры CAN-шины
    @Volatile var hasInternetConnection: Boolean = false
    @Volatile var hasInternetWeather: Boolean = false
    @Volatile var weatherTempC: Float = 0f
    @Volatile var weatherFeelsLikeC: Float = 0f
    @Volatile var weatherWindKmh: Int = 0
    @Volatile var weatherCode: Int = 0
    @Volatile var weatherIsDay: Boolean = true
    @Volatile var weatherConditionText: String = ""
    @Volatile var weatherUpdatedAtMs: Long = 0L
    @Volatile var canOutsideTempC: Float? = null
    @Volatile var canTempUpdatedAtMs: Long = 0L

    // Авто, Wi-Fi и Android Auto / CarPlay
    @Volatile var autoParkingSaveEnabled: Boolean = true
    @Volatile var carBluetoothName: String = ""
    @Volatile var targetCarBtAddress: String = ""
    @Volatile var autoHotspotOnBt: Boolean = false
    @Volatile var autoHotspotOnSpeed20: Boolean = false
    @Volatile var isHotspotActive: Boolean = false
    @Volatile var splitAudioRoutingEnabled: Boolean = false
    @Volatile var headUnitWatchdogEnabled: Boolean = false
    @Volatile var isCarConnected: Boolean = false
    @Volatile var parkedLat: Double? = null
    @Volatile var parkedLon: Double? = null
    @Volatile var parkedTime: String = ""
    @Volatile var lastParkingStatusText: String = ""
    @Volatile var hotspotStatusText: String = ""

    // Android Auto & Apple CarPlay
    @Volatile var autoConnectCarProjection: Boolean = false
    @Volatile var preferredProjectionMode: CarProjectionMode = CarProjectionMode.AUTO
    @Volatile var isCarProjectionConnected: Boolean = false
    @Volatile var carProjectionStatusText: String = ""
    @Volatile var lastHuIp: String = "192.168.43.1"

    // Якоря навигации и гео-заметки
    val navAnchors: CopyOnWriteArrayList<NavAnchorPoint> = CopyOnWriteArrayList()
    val geoNotes: CopyOnWriteArrayList<GeoNoteItem> = CopyOnWriteArrayList()

    // Тема и система
    @Volatile var appLanguage: String = "ru"
    @Volatile var themeScheduleMode: ThemeScheduleMode = ThemeScheduleMode.BY_TIME
    @Volatile var manualDarkTheme: Boolean = true
    @Volatile var screenOrientationMode: ScreenOrientationMode = ScreenOrientationMode.AUTO
    @Volatile var autoStartOnBoot: Boolean = true

    // Бегущая строка текущего трека в оверлее
    @Volatile var showTrackTicker: Boolean = true
    @Volatile var currentTrackTitle: String = ""
    @Volatile var isTrackPlaying: Boolean = false

    // Умный экран и шторка
    @Volatile var keepScreenOnDriving: Boolean = true
    @Volatile var showShadeNotification: Boolean = true
    @Volatile var lockScreenGesturesEnabled: Boolean = true

    // Живые данные телеметрии
    @Volatile var currentSpeedKmh: Int = 0
    @Volatile var hasGpsFix: Boolean = false
    @Volatile var connectedSatellites: Int = 0
    @Volatile var activeSpeedSource: String = "GPS"
    @Volatile var lastLatitude: Double? = null
    @Volatile var lastLongitude: Double? = null
    @Volatile var currentDisplayVolume: Int = 10
    @Volatile var isVoiceListening: Boolean = false
    @Volatile var voiceEngineStatus: String = "Готов"
    @Volatile var lastVoiceHeardText: String = ""
    @Volatile var isInspectorRecordingNow: Boolean = false
    @Volatile var lastInspectorVideoName: String = ""

    fun resolveVoiceLocaleTag(): String {
        return when (voiceLanguage) {
            VoiceLanguage.RU -> "ru-RU"
            VoiceLanguage.EN -> "en-US"
            VoiceLanguage.SYSTEM -> {
                val lang = Locale.getDefault().language.lowercase(Locale.US)
                if (lang.startsWith("ru")) "ru-RU" else "en-US"
            }
        }
    }

    fun calculateTargetBoost(speedKmh: Float): Int {
        val spd = speedKmh.roundToInt()
        val boost = when {
            spd >= speedThreshold3 -> speedBoost3
            spd >= speedThreshold2 -> speedBoost2
            spd >= speedThreshold1 -> speedBoost1
            else -> 0
        }
        currentVolumeBoost = boost
        return boost
    }

    fun applyPreset(mode: PresetMode) {
        activePreset = mode
        when (mode) {
            PresetMode.CITY -> {
                speedThreshold1 = 50; speedBoost1 = 1
                speedThreshold2 = 75; speedBoost2 = 2
                speedThreshold3 = 95; speedBoost3 = 3
            }
            PresetMode.HIGHWAY -> {
                speedThreshold1 = 60; speedBoost1 = 2
                speedThreshold2 = 90; speedBoost2 = 4
                speedThreshold3 = 115; speedBoost3 = 6
            }
            PresetMode.QUIET -> {
                speedThreshold1 = 65; speedBoost1 = 1
                speedThreshold2 = 90; speedBoost2 = 1
                speedThreshold3 = 120; speedBoost3 = 2
            }
            PresetMode.CUSTOM -> Unit
        }
    }

    fun resolveIsNight(context: Context): Boolean {
        return when (themeScheduleMode) {
            ThemeScheduleMode.MANUAL -> manualDarkTheme
            ThemeScheduleMode.BY_TIME, ThemeScheduleMode.BY_SUN -> {
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                hour < 7 || hour >= 19
            }
        }
    }

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        isEnabled = prefs.getBoolean("isEnabled", true)
        isOverlayVisible = prefs.getBoolean("isOverlayVisible", false)
        overlayLocked = prefs.getBoolean("overlayLocked", false)
        overlayOrientation = runCatching {
            OverlayOrientation.valueOf(prefs.getString("overlayOrientation", OverlayOrientation.HORIZONTAL.name)!!)
        }.getOrDefault(OverlayOrientation.HORIZONTAL)
        overlayAlpha = prefs.getFloat("overlayAlpha", 0.88f).coerceIn(0.25f, 1.0f)
        overlayScale = prefs.getFloat("overlayScale", 1.0f).coerceIn(0.6f, 2.5f)
        overlayButtonSpacingDp = prefs.getInt("overlayButtonSpacingDp", 8).coerceIn(0, 24)
        overlayIconSizeDp = prefs.getInt("overlayIconSizeDp", 38).coerceIn(22, 64)
        overlayX = prefs.getInt("overlayX", 60)
        overlayY = prefs.getInt("overlayY", 220)
        overlaySwipesEnabled = prefs.getBoolean("overlaySwipesEnabled", true)
        overlaySnapAnchor = prefs.getString("overlaySnapAnchor", null)?.let {
            runCatching { SnapAnchor.valueOf(it) }.getOrNull()
        }

        audioControlMethod = runCatching {
            AudioControlMethod.valueOf(prefs.getString("audioControlMethod", AudioControlMethod.AUTO.name)!!)
        }.getOrDefault(AudioControlMethod.AUTO)

        safeStartEnabled = prefs.getBoolean("safeStartEnabled", false)
        safeStartVolume = prefs.getInt("safeStartVolume", 10).coerceIn(1, 36)
        isSafeStartActive = prefs.getBoolean("isSafeStartActive", false)
        maxVolumeSteps = prefs.getInt("maxVolumeSteps", 36).coerceIn(15, 40)
        baseVolume = prefs.getInt("baseVolume", 10).coerceIn(0, 40)
        isMuted = prefs.getBoolean("isMuted", false)

        activePreset = runCatching {
            PresetMode.valueOf(prefs.getString("activePreset", PresetMode.CITY.name)!!)
        }.getOrDefault(PresetMode.CITY)

        speedThreshold1 = prefs.getInt("speedThreshold1", 60).coerceIn(15, 180)
        speedBoost1 = prefs.getInt("speedBoost1", 1).coerceIn(0, 14)
        speedThreshold2 = prefs.getInt("speedThreshold2", 80).coerceIn(25, 200)
        speedBoost2 = prefs.getInt("speedBoost2", 2).coerceIn(0, 15)
        speedThreshold3 = prefs.getInt("speedThreshold3", 100).coerceIn(30, 220)
        speedBoost3 = prefs.getInt("speedBoost3", 3).coerceIn(0, 16)

        smoothingSeconds = prefs.getInt("smoothingSeconds", 2).coerceIn(1, 6)
        speedCalibrationPercent = prefs.getInt("speedCalibrationPercent", 0).coerceIn(-20, 20)
        dynamicBassEnabled = prefs.getBoolean("dynamicBassEnabled", false)
        radarDuckingEnabled = prefs.getBoolean("radarDuckingEnabled", false)
        speedSourceMode = runCatching {
            SpeedSourceMode.valueOf(prefs.getString("speedSourceMode", SpeedSourceMode.HYBRID.name)!!)
        }.getOrDefault(SpeedSourceMode.HYBRID)

        testerForceProMode = prefs.getBoolean("testerForceProMode", true)
        isProUnlocked = prefs.getBoolean("isProUnlocked", testerForceProMode)
        licensedPlan = runCatching {
            LicensePlan.valueOf(prefs.getString("licensedPlan", LicensePlan.FREE.name)!!)
        }.getOrDefault(LicensePlan.FREE)
        proPromoUntilMs = prefs.getLong("proPromoUntilMs", 0L)
        savedLicenseKey = prefs.getString("savedLicenseKey", "") ?: ""

        voiceAssistantEnabled = prefs.getBoolean("voiceAssistantEnabled", false)
        voiceWakeWord = prefs.getString("voiceWakeWord", "марчик")?.trim()?.lowercase().takeIf { !it.isNullOrBlank() } ?: "марчик"
        voiceWakeWordRequired = prefs.getBoolean("voiceWakeWordRequired", true)
        voiceTtsFeedback = prefs.getBoolean("voiceTtsFeedback", true)
        voiceLanguage = runCatching {
            VoiceLanguage.valueOf(prefs.getString("voiceLanguage", VoiceLanguage.SYSTEM.name)!!)
        }.getOrDefault(VoiceLanguage.SYSTEM)
        onlineAssistantEnabled = prefs.getBoolean("onlineAssistantEnabled", true)
        playerCarouselEnabled = prefs.getBoolean("playerCarouselEnabled", false)

        micGain = prefs.getFloat("micGain", 1.8f).coerceIn(1.0f, 4.0f)
        micNoiseSuppression = prefs.getBoolean("micNoiseSuppression", true)
        micEchoCanceler = prefs.getBoolean("micEchoCanceler", true)

        messengerTtsEnabled = prefs.getBoolean("messengerTtsEnabled", false)
        messengerTtsReadText = prefs.getBoolean("messengerTtsReadText", false)
        voiceNotificationsReadMode = prefs.getInt("voiceNotificationsReadMode", 0)
        voiceNotificationPackages = prefs.getStringSet("voiceNotificationPackages", emptySet()) ?: emptySet()

        parkingGuardEnabled = prefs.getBoolean("parkingGuardEnabled", false)
        dashcamGuardEnabled = prefs.getBoolean("dashcamGuardEnabled", false)
        inspectorRecorderEnabled = prefs.getBoolean("inspectorRecorderEnabled", false)

        isValetModeActive = prefs.getBoolean("isValetModeActive", false)
        valetPinCode = prefs.getString("valetPinCode", "0000")?.takeIf { it.length in 4..6 } ?: "0000"

        speedLimiterEnabled = prefs.getBoolean("speedLimiterEnabled", false)
        speedLimitKmh = prefs.getInt("speedLimitKmh", 60).coerceIn(20, 180)
        speedLimitOffsetKmh = prefs.getInt("speedLimitOffsetKmh", 20).coerceIn(0, 40)
        blackBoxEnabled = prefs.getBoolean("blackBoxEnabled", false)
        antiSleepEnabled = prefs.getBoolean("antiSleepEnabled", false)
        weatherIceAlertEnabled = prefs.getBoolean("weatherIceAlertEnabled", false)

        autoParkingSaveEnabled = prefs.getBoolean("autoParkingSaveEnabled", true)
        carBluetoothName = prefs.getString("carBluetoothName", "") ?: ""
        targetCarBtAddress = prefs.getString("targetCarBtAddress", "") ?: ""
        autoHotspotOnBt = prefs.getBoolean("autoHotspotOnBt", false)
        autoHotspotOnSpeed20 = prefs.getBoolean("autoHotspotOnSpeed20", false)
        splitAudioRoutingEnabled = prefs.getBoolean("splitAudioRoutingEnabled", false)
        headUnitWatchdogEnabled = prefs.getBoolean("headUnitWatchdogEnabled", false)

        autoConnectCarProjection = prefs.getBoolean("autoConnectCarProjection", false)
        preferredProjectionMode = runCatching {
            CarProjectionMode.valueOf(prefs.getString("preferredProjectionMode", CarProjectionMode.AUTO.name)!!)
        }.getOrDefault(CarProjectionMode.AUTO)
        lastHuIp = prefs.getString("lastHuIp", "192.168.43.1") ?: "192.168.43.1"

        if (prefs.contains("parkedLat") && prefs.contains("parkedLon")) {
            parkedLat = Double.fromBits(prefs.getLong("parkedLat", 0L))
            parkedLon = Double.fromBits(prefs.getLong("parkedLon", 0L))
            parkedTime = prefs.getString("parkedTime", "") ?: ""
        }

        val anchorsRaw = prefs.getString("navAnchorsRaw", "") ?: ""
        navAnchors.clear()
        anchorsRaw.split(";").filter { it.isNotBlank() }.forEach { item ->
            val parts = item.split("|")
            if (parts.size == 3) {
                val lat = parts[1].toDoubleOrNull()
                val lon = parts[2].toDoubleOrNull()
                if (lat != null && lon != null) {
                    navAnchors.add(NavAnchorPoint(parts[0], lat, lon))
                }
            }
        }

        appLanguage = prefs.getString("appLanguage", "ru")?.takeIf { it == "ru" || it == "en" } ?: "ru"
        themeScheduleMode = runCatching {
            ThemeScheduleMode.valueOf(prefs.getString("themeScheduleMode", ThemeScheduleMode.BY_TIME.name)!!)
        }.getOrDefault(ThemeScheduleMode.BY_TIME)
        manualDarkTheme = prefs.getBoolean("manualDarkTheme", true)
        screenOrientationMode = runCatching {
            ScreenOrientationMode.valueOf(prefs.getString("screenOrientationMode", ScreenOrientationMode.AUTO.name)!!)
        }.getOrDefault(ScreenOrientationMode.AUTO)
        autoStartOnBoot = prefs.getBoolean("autoStartOnBoot", true)

        showTrackTicker = prefs.getBoolean("showTrackTicker", true)
        keepScreenOnDriving = prefs.getBoolean("keepScreenOnDriving", true)
        showShadeNotification = prefs.getBoolean("showShadeNotification", true)
        lockScreenGesturesEnabled = prefs.getBoolean("lockScreenGesturesEnabled", true)
    }

    fun save(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val anchorsSerialized = navAnchors.joinToString(";") { "${it.name}|${it.lat}|${it.lon}" }
        val editor = prefs.edit()
            .putBoolean("isEnabled", isEnabled)
            .putBoolean("isOverlayVisible", isOverlayVisible)
            .putBoolean("overlayLocked", overlayLocked)
            .putString("overlayOrientation", overlayOrientation.name)
            .putFloat("overlayAlpha", overlayAlpha)
            .putFloat("overlayScale", overlayScale)
            .putInt("overlayButtonSpacingDp", overlayButtonSpacingDp)
            .putInt("overlayIconSizeDp", overlayIconSizeDp)
            .putInt("overlayX", overlayX)
            .putInt("overlayY", overlayY)
            .putBoolean("overlaySwipesEnabled", overlaySwipesEnabled)
            .putString("overlaySnapAnchor", overlaySnapAnchor?.name)
            .putString("audioControlMethod", audioControlMethod.name)
            .putBoolean("safeStartEnabled", safeStartEnabled)
            .putInt("safeStartVolume", safeStartVolume)
            .putBoolean("isSafeStartActive", isSafeStartActive)
            .putInt("maxVolumeSteps", maxVolumeSteps)
            .putInt("baseVolume", baseVolume)
            .putBoolean("isMuted", isMuted)
            .putString("activePreset", activePreset.name)
            .putInt("speedThreshold1", speedThreshold1)
            .putInt("speedBoost1", speedBoost1)
            .putInt("speedThreshold2", speedThreshold2)
            .putInt("speedBoost2", speedBoost2)
            .putInt("speedThreshold3", speedThreshold3)
            .putInt("speedBoost3", speedBoost3)
            .putInt("smoothingSeconds", smoothingSeconds)
            .putInt("speedCalibrationPercent", speedCalibrationPercent)
            .putBoolean("dynamicBassEnabled", dynamicBassEnabled)
            .putBoolean("radarDuckingEnabled", radarDuckingEnabled)
            .putString("speedSourceMode", speedSourceMode.name)
            .putBoolean("isProUnlocked", isProUnlocked)
            .putString("licensedPlan", licensedPlan.name)
            .putLong("proPromoUntilMs", proPromoUntilMs)
            .putBoolean("testerForceProMode", testerForceProMode)
            .putString("savedLicenseKey", savedLicenseKey)
            .putBoolean("voiceAssistantEnabled", voiceAssistantEnabled)
            .putString("voiceWakeWord", voiceWakeWord)
            .putBoolean("voiceWakeWordRequired", voiceWakeWordRequired)
            .putBoolean("voiceTtsFeedback", voiceTtsFeedback)
            .putString("voiceLanguage", voiceLanguage.name)
            .putBoolean("onlineAssistantEnabled", onlineAssistantEnabled)
            .putBoolean("playerCarouselEnabled", playerCarouselEnabled)
            .putFloat("micGain", micGain)
            .putBoolean("micNoiseSuppression", micNoiseSuppression)
            .putBoolean("micEchoCanceler", micEchoCanceler)
            .putBoolean("messengerTtsEnabled", messengerTtsEnabled)
            .putBoolean("messengerTtsReadText", messengerTtsReadText)
            .putInt("voiceNotificationsReadMode", voiceNotificationsReadMode)
            .putStringSet("voiceNotificationPackages", voiceNotificationPackages)
            .putBoolean("parkingGuardEnabled", parkingGuardEnabled)
            .putBoolean("dashcamGuardEnabled", dashcamGuardEnabled)
            .putBoolean("inspectorRecorderEnabled", inspectorRecorderEnabled)
            .putBoolean("isValetModeActive", isValetModeActive)
            .putString("valetPinCode", valetPinCode)
            .putBoolean("speedLimiterEnabled", speedLimiterEnabled)
            .putInt("speedLimitKmh", speedLimitKmh)
            .putInt("speedLimitOffsetKmh", speedLimitOffsetKmh)
            .putBoolean("blackBoxEnabled", blackBoxEnabled)
            .putBoolean("antiSleepEnabled", antiSleepEnabled)
            .putBoolean("weatherIceAlertEnabled", weatherIceAlertEnabled)
            .putBoolean("autoParkingSaveEnabled", autoParkingSaveEnabled)
            .putString("carBluetoothName", carBluetoothName)
            .putString("targetCarBtAddress", targetCarBtAddress)
            .putBoolean("autoHotspotOnBt", autoHotspotOnBt)
            .putBoolean("autoHotspotOnSpeed20", autoHotspotOnSpeed20)
            .putBoolean("splitAudioRoutingEnabled", splitAudioRoutingEnabled)
            .putBoolean("headUnitWatchdogEnabled", headUnitWatchdogEnabled)
            .putBoolean("autoConnectCarProjection", autoConnectCarProjection)
            .putString("preferredProjectionMode", preferredProjectionMode.name)
            .putString("lastHuIp", lastHuIp)
            .putString("navAnchorsRaw", anchorsSerialized)
            .putString("appLanguage", appLanguage)
            .putString("themeScheduleMode", themeScheduleMode.name)
            .putBoolean("manualDarkTheme", manualDarkTheme)
            .putString("screenOrientationMode", screenOrientationMode.name)
            .putBoolean("autoStartOnBoot", autoStartOnBoot)
            .putBoolean("showTrackTicker", showTrackTicker)
            .putBoolean("keepScreenOnDriving", keepScreenOnDriving)
            .putBoolean("showShadeNotification", showShadeNotification)
            .putBoolean("lockScreenGesturesEnabled", lockScreenGesturesEnabled)

        val lat = parkedLat
        val lon = parkedLon
        if (lat != null && lon != null) {
            editor.putLong("parkedLat", lat.toRawBits())
                .putLong("parkedLon", lon.toRawBits())
                .putString("parkedTime", parkedTime)
        }
        editor.apply()
    }
}
```[cite: 28]

---

### 2. `OnlineAssistantHelper.kt` (полный файл)

```kotlin
package com.smartvolume.pro.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

class OnlineAssistantHelper(private val context: Context) {

    private val appCtx = context.applicationContext
    private val audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var tts: TextToSpeech? = null

    @Volatile
    private var ttsReady = false

    @Volatile
    private var ttsLangCode = ""

    @Volatile
    private var pendingSpeechText: String? = null

    @Volatile
    private var pendingClarificationPrefix: String? = null

    private val speechStream = AudioManager.STREAM_MUSIC

    private val speechTimeoutRunnable = Runnable {
        AppLog.w("ONLINE", "Таймаут озвучивания ответа — принудительно возвращаю управление")
        pendingClarificationPrefix = null
        VoiceSessionBridge.arbiter?.restoreDuckAfterSpeech()
        VoiceSessionBridge.setSpeaking(false)
        VoiceSessionBridge.setBusy(false)
    }

    init {
        initTts()
    }

    private fun initTts() {
        try {
            val onInit = TextToSpeech.OnInitListener { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true
                    configureTtsLanguage()
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            VoiceSessionBridge.setSpeaking(true)
                        }

                        override fun onDone(utteranceId: String?) {
                            mainHandler.removeCallbacks(speechTimeoutRunnable)
                            val clarPrefix = pendingClarificationPrefix
                            pendingClarificationPrefix = null

                            if (!clarPrefix.isNullOrBlank()) {
                                VoiceSessionBridge.arbiter?.restoreDuckAfterSpeech()
                                VoiceSessionBridge.openClarificationWindow(clarPrefix, 0L)
                                VoiceSessionBridge.setSpeaking(false)
                                VoiceSessionBridge.setBusy(false)
                            } else {
                                VoiceSessionBridge.setSpeaking(false)
                                VoiceSessionBridge.setBusy(false)
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            mainHandler.removeCallbacks(speechTimeoutRunnable)
                            pendingClarificationPrefix = null
                            VoiceSessionBridge.arbiter?.restoreDuckAfterSpeech()
                            VoiceSessionBridge.setSpeaking(false)
                            VoiceSessionBridge.setBusy(false)
                        }
                    })

                    val queued = pendingSpeechText
                    pendingSpeechText = null
                    if (!queued.isNullOrBlank()) {
                        speak(queued)
                    }
                } else {
                    ttsReady = false
                    AppLog.w("ONLINE", "Ошибка инициализации TTS: $status")
                }
            }

            tts = runCatching {
                TextToSpeech(appCtx, onInit, "com.google.android.tts")
            }.getOrElse {
                TextToSpeech(appCtx, onInit)
            }
        } catch (t: Throwable) {
            AppLog.w("ONLINE", "Не удалось запустить TTS: ${t.message}")
        }
    }

    private fun configureTtsLanguage() {
        val engine = tts ?: return
        val tag = SettingsStore.resolveVoiceLocaleTag()
        if (ttsLangCode == tag) return

        val locale = if (tag.startsWith("ru", ignoreCase = true)) {
            Locale("ru", "RU")
        } else {
            Locale.US
        }
        val res = engine.setLanguage(locale)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            AppLog.w("ONLINE", "Язык озвучивания $tag не поддерживается TTS")
        } else {
            ttsLangCode = tag
            engine.setSpeechRate(1.02f)
            engine.setPitch(1.0f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                engine.setAudioAttributes(attrs)
            }
        }
    }

    fun handleQuery(rawQuery: String) {
        val query = rawQuery.trim()
        if (query.isBlank()) return

        if (!SettingsStore.onlineAssistantEnabled && !SettingsStore.isProActive) {
            AppLog.w("ONLINE", "Онлайн-помощник отключён (isProActive=${SettingsStore.isProActive}, enabled=${SettingsStore.onlineAssistantEnabled})")
            VoiceSessionBridge.setBusy(false)
            return
        }

        VoiceSessionBridge.setBusy(true)
        SettingsStore.voiceEngineStatus = AppStrings.tr(
            "Ищу ответ в интернете...",
            "Searching online..."
        )

        executor.execute {
            try {
                val answer = resolveAnswer(query)
                val finalAnswer = answer.ifBlank {
                    AppStrings.tr(
                        "Извините, по этому запросу не удалось найти точный ответ.",
                        "Sorry, I couldn't find an exact answer for that query."
                    )
                }

                SettingsStore.lastVoiceHeardText = "${SettingsStore.voiceWakeWord}: $query → $finalAnswer"
                AppLog.i("ONLINE", "Ответ на «$query»: $finalAnswer")

                if (SettingsStore.voiceTtsFeedback) {
                    speak(finalAnswer)
                } else {
                    VoiceSessionBridge.setBusy(false)
                }
            } catch (t: Throwable) {
                AppLog.e("ONLINE", "Ошибка онлайн-поиска: ${t.message}")
                val errText = AppStrings.tr(
                    "Нет связи с интернетом для поиска ответа.",
                    "No internet connection to search for an answer."
                )
                if (SettingsStore.voiceTtsFeedback) {
                    speak(errText)
                } else {
                    VoiceSessionBridge.setBusy(false)
                }
            } finally {
                SettingsStore.voiceEngineStatus = AppStrings.tr(
                    "Микрофон активен — жду «${SettingsStore.voiceWakeWord}»",
                    "Mic active — waiting for \"${SettingsStore.voiceWakeWord}\""
                )
            }
        }
    }

    fun speakClarification(question: String, contextPrefix: String) {
        pendingClarificationPrefix = contextPrefix
        VoiceSessionBridge.setBusy(true)
        speak(question)
    }

    private fun speak(text: String) {
        val cleanForSpeech = sanitizeForSpeech(text)
        if (cleanForSpeech.isBlank()) {
            pendingClarificationPrefix = null
            VoiceSessionBridge.setSpeaking(false)
            VoiceSessionBridge.setBusy(false)
            return
        }

        mainHandler.post {
            val engine = tts
            if (engine == null || !ttsReady) {
                pendingSpeechText = cleanForSpeech
                initTts()
                mainHandler.postDelayed({
                    if (pendingSpeechText != null) {
                        pendingSpeechText = null
                        pendingClarificationPrefix = null
                        VoiceSessionBridge.setSpeaking(false)
                        VoiceSessionBridge.setBusy(false)
                    }
                }, 4_000L)
                return@post
            }

            configureTtsLanguage()
            VoiceSessionBridge.arbiter?.prepareSpeechVolume()
            VoiceSessionBridge.setSpeaking(true)

            val estimatedMs = (cleanForSpeech.length * 85L + 3_500L).coerceIn(5_000L, 28_000L)
            mainHandler.removeCallbacks(speechTimeoutRunnable)
            mainHandler.postDelayed(speechTimeoutRunnable, estimatedMs)

            val params = Bundle().apply {
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, speechStream)
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            }
            val utteranceId = "smartdrive_ans_${System.currentTimeMillis()}"
            val res = engine.speak(cleanForSpeech, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            if (res == TextToSpeech.ERROR) {
                mainHandler.removeCallbacks(speechTimeoutRunnable)
                pendingClarificationPrefix = null
                VoiceSessionBridge.arbiter?.restoreDuckAfterSpeech()
                VoiceSessionBridge.setSpeaking(false)
                VoiceSessionBridge.setBusy(false)
                AppLog.w("ONLINE", "TTS вернул ошибку при запуске речи")
            }
        }
    }

    fun stopSpeaking() {
        mainHandler.removeCallbacks(speechTimeoutRunnable)
        pendingSpeechText = null
        pendingClarificationPrefix = null
        runCatching { tts?.stop() }
        VoiceSessionBridge.setSpeaking(false)
        VoiceSessionBridge.setBusy(false)
    }

    fun shutdown() {
        stopSpeaking()
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
        runCatching { executor.shutdownNow() }
    }

    private fun resolveAnswer(query: String): String {
        val low = query.lowercase(Locale.ROOT)
        val isRu = SettingsStore.resolveVoiceLocaleTag().startsWith("ru", ignoreCase = true)

        if (containsAny(low, "погод", "температур", "дожд", "снег", "прогноз", "weather", "forecast", "temperature")) {
            fetchWeatherAnswer(query, isRu)?.let { return it }
        }

        if (containsAny(low, "курс", "доллар", "евро", "юан", "валют", "биткоин", "bitcoin", "dollar", "euro", "exchange rate")) {
            fetchCurrencyAnswer(low, isRu)?.let { return it }
        }

        fetchWikipediaSummary(query, isRu)?.let { return it }
        fetchDuckDuckGoInstant(query, isRu)?.let { return it }

        if (!isRu) {
            fetchWikipediaSummary(query, true)?.let { return it }
        }

        return ""
    }

    private fun fetchWeatherAnswer(query: String, isRu: Boolean): String? {
        val city = extractCityFromWeatherQuery(query)
        var lat = SettingsStore.lastLatitude
        var lon = SettingsStore.lastLongitude
        var resolvedPlace = ""

        if (city.isNotBlank()) {
            val geo = geocodeCity(city, isRu)
            if (geo != null) {
                lat = geo.first
                lon = geo.second
                resolvedPlace = geo.third
            }
        }

        if (lat == null || lon == null || (abs(lat) < 0.001 && abs(lon) < 0.001)) {
            if (city.isBlank()) {
                return if (isRu) {
                    "Не удалось определить текущие координаты. Назовите город, например: погода в Москве."
                } else {
                    "Current GPS location is unavailable. Please specify a city, for example: weather in London."
                }
            }
            return null
        }

        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m&wind_speed_unit=ms&timezone=auto"
        val body = httpGet(url) ?: return null
        val json = JSONObject(body)
        val current = json.optJSONObject("current") ?: return null

        val temp = current.optDouble("temperature_2m", Double.NaN)
        val feels = current.optDouble("apparent_temperature", Double.NaN)
        val wind = current.optDouble("wind_speed_10m", Double.NaN)
        val code = current.optInt("weather_code", -1)
        if (temp.isNaN()) return null

        val tempInt = temp.roundToInt()
        val feelsInt = if (!feels.isNaN()) feels.roundToInt() else tempInt
        val windInt = if (!wind.isNaN()) wind.roundToInt() else 0
        val desc = decodeWeatherCode(code, isRu)

        val placeLabel = when {
            resolvedPlace.isNotBlank() -> if (isRu) "в городе $resolvedPlace" else "in $resolvedPlace"
            city.isNotBlank() -> if (isRu) "в городе $city" else "in $city"
            else -> if (isRu) "по текущему местоположению" else "at your current location"
        }

        return if (isRu) {
            "Сейчас $placeLabel $desc, температура ${formatSignedTemp(tempInt)} градусов, ощущается как ${formatSignedTemp(feelsInt)}, ветер $windInt метров в секунду."
        } else {
            "Currently $placeLabel it is $desc, temperature $tempInt degrees Celsius, feels like $feelsInt, wind $windInt meters per second."
        }
    }

    private fun extractCityFromWeatherQuery(query: String): String {
        val cleaned = query
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-zа-яё0-9\\s-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        val regexRu = Regex("(?:погода|прогноз|температура)\\s+(?:в|во|на)\\s+([а-яёa-z\\s-]{2,35})")
        regexRu.find(cleaned)?.groupValues?.getOrNull(1)?.let { candidate ->
            val trimmed = candidate
                .replace(Regex("\\b(сегодня|сейчас|завтра|на завтра|утром|вечером)\\b"), "")
                .trim()
            if (trimmed.length >= 2) return trimmed
        }

        val regexEn = Regex("(?:weather|forecast|temperature)\\s+(?:in|for|at)\\s+([a-z\\s-]{2,35})")
        regexEn.find(cleaned)?.groupValues?.getOrNull(1)?.let { candidate ->
            val trimmed = candidate
                .replace(Regex("\\b(today|now|tomorrow)\\b"), "")
                .trim()
            if (trimmed.length >= 2) return trimmed
        }

        return ""
    }

    private fun geocodeCity(city: String, isRu: Boolean): Triple<Double, Double, String>? {
        val encoded = URLEncoder.encode(city, "UTF-8")
        val lang = if (isRu) "ru" else "en"
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=$lang&format=json"
        val body = httpGet(url) ?: return null
        val results = JSONObject(body).optJSONArray("results") ?: return null
        if (results.length() == 0) return null
        val first = results.getJSONObject(0)
        val lat = first.optDouble("latitude", Double.NaN)
        val lon = first.optDouble("longitude", Double.NaN)
        val name = first.optString("name", city)
        if (lat.isNaN() || lon.isNaN()) return null
        return Triple(lat, lon, name)
    }

    private fun fetchCurrencyAnswer(lowQuery: String, isRu: Boolean): String? {
        val body = httpGet("https://www.cbr-xml-daily.ru/daily_json.js") ?: return null
        val valute = JSONObject(body).optJSONObject("Valute") ?: return null

        val usd = valute.optJSONObject("USD")?.optDouble("Value", Double.NaN) ?: Double.NaN
        val eur = valute.optJSONObject("EUR")?.optDouble("Value", Double.NaN) ?: Double.NaN
        val cny = valute.optJSONObject("CNY")?.optDouble("Value", Double.NaN) ?: Double.NaN

        if (usd.isNaN() && eur.isNaN()) return null

        return when {
            lowQuery.contains("евро") || lowQuery.contains("euro") -> {
                if (eur.isNaN()) return null
                val fmt = String.format(Locale.US, "%.2f", eur)
                if (isRu) "Официальный курс евро составляет $fmt рубля." else "The official Euro rate is $fmt Russian rubles."
            }
            lowQuery.contains("юан") || lowQuery.contains("yuan") -> {
                if (cny.isNaN()) return null
                val fmt = String.format(Locale.US, "%.2f", cny)
                if (isRu) "Официальный курс китайского юаня составляет $fmt рубля." else "The official Chinese Yuan rate is $fmt Russian rubles."
            }
            else -> {
                val usdFmt = String.format(Locale.US, "%.2f", usd)
                val eurFmt = if (!eur.isNaN()) String.format(Locale.US, "%.2f", eur) else ""
                if (isRu) {
                    if (eurFmt.isNotEmpty()) {
                        "Курс доллара США — $usdFmt рубля, курс евро — $eurFmt рубля."
                    } else {
                        "Официальный курс доллара США — $usdFmt рубля."
                    }
                } else {
                    "The US Dollar rate is $usdFmt rubles, and the Euro rate is $eurFmt rubles."
                }
            }
        }
    }

    private fun fetchWikipediaSummary(query: String, isRu: Boolean): String? {
        val lang = if (isRu) "ru" else "en"
        val cleanTopic = stripQuestionPrefix(query)
        if (cleanTopic.length < 2) return null

        val encodedSearch = URLEncoder.encode(cleanTopic, "UTF-8")
        val searchUrl = "https://$lang.wikipedia.org/w/api.php?action=opensearch&search=$encodedSearch&limit=1&namespace=0&format=json"
        val searchBody = httpGet(searchUrl) ?: return null
        val arr = JSONArray(searchBody)
        val titles = arr.optJSONArray(1) ?: return null
        if (titles.length() == 0) return null

        val bestTitle = titles.optString(0, "").trim()
        if (bestTitle.isBlank()) return null

        val encodedTitle = URLEncoder.encode(bestTitle.replace(' ', '_'), "UTF-8")
        val summaryUrl = "https://$lang.wikipedia.org/api/rest_v1/page/summary/$encodedTitle"
        val summaryBody = httpGet(summaryUrl) ?: return null
        val extract = JSONObject(summaryBody).optString("extract", "").trim()
        if (extract.isBlank()) return null

        return shortenToTwoSentences(extract, maxChars = 280)
    }

    private fun fetchDuckDuckGoInstant(query: String, isRu: Boolean): String? {
        val cleanTopic = stripQuestionPrefix(query)
        val encoded = URLEncoder.encode(cleanTopic, "UTF-8")
        val kl = if (isRu) "ru-ru" else "us-en"
        val url = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1&kl=$kl"
        val body = httpGet(url) ?: return null
        val json = JSONObject(body)

        val abstractText = json.optString("AbstractText", "").trim()
        if (abstractText.isNotBlank()) {
            return shortenToTwoSentences(abstractText, maxChars = 280)
        }

        val answer = json.optString("Answer", "").trim()
        if (answer.isNotBlank()) {
            return shortenToTwoSentences(answer, maxChars = 240)
        }

        return null
    }

    private fun stripQuestionPrefix(query: String): String {
        return query
            .lowercase(Locale.ROOT)
            .replace(
                Regex("^(скажи|подскажи|расскажи|что такое|кто такой|кто такая|где находится|сколько|когда|почему|зачем|что за|найди|поищи|what is|who is|where is|tell me about|search for)\\s+"),
                ""
            )
            .trim()
    }

    private fun shortenToTwoSentences(text: String, maxChars: Int): String {
        val noParens = text.replace(Regex("\\s*\\([^)]*\\)"), "")
        val normalized = noParens.replace(Regex("\\s+"), " ").trim()
        val sentences = normalized.split(Regex("(?<=[.!?])\\s+"))
        val sb = StringBuilder()
        for (s in sentences) {
            if (s.isBlank()) continue
            if (sb.isNotEmpty() && sb.length + s.length + 1 > maxChars) break
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(s)
            if (sb.length >= 110) break
        }
        val res = sb.toString().trim()
        return if (res.isNotBlank()) res else normalized.take(maxChars).trimEnd() + "..."
    }

    private fun sanitizeForSpeech(text: String): String {
        return text
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("[*_#`~\\[\\]<>]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun formatSignedTemp(t: Int): String {
        return when {
            t > 0 -> "плюс $t"
            t < 0 -> "минус ${abs(t)}"
            else -> "ноль"
        }
    }

    private fun decodeWeatherCode(code: Int, isRu: Boolean): String {
        return if (isRu) {
            when (code) {
                0 -> "ясно"
                1, 2 -> "малооблачно"
                3 -> "пасмурно"
                45, 48 -> "туман"
                51, 53, 55 -> "морось"
                61, 63, 65 -> "дождь"
                66, 67 -> "ледяной дождь"
                71, 73, 75, 77 -> "снег"
                80, 81, 82 -> "ливень"
                85, 86 -> "снегопад"
                95, 96, 99 -> "гроза"
                else -> "переменная облачность"
            }
        } else {
            when (code) {
                0 -> "clear sky"
                1, 2 -> "partly cloudy"
                3 -> "overcast"
                45, 48 -> "foggy"
                51, 53, 55 -> "drizzle"
                61, 63, 65 -> "rain"
                71, 73, 75, 77 -> "snow"
                80, 81, 82 -> "rain showers"
                95, 96, 99 -> "thunderstorm"
                else -> "variable clouds"
            }
        }
    }

    private fun httpGet(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            var currentUrl = urlStr
            var redirects = 0
            while (redirects < 4) {
                val c = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 10_000
                    instanceFollowRedirects = true
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "SmartDriveAssistant/2.0 (Android)")
                }
                val code = c.responseCode
                if (code in 300..399) {
                    val location = c.getHeaderField("Location")
                    c.disconnect()
                    if (location.isNullOrBlank()) return null
                    currentUrl = location
                    redirects++
                } else {
                    conn = c
                    break
                }
            }

            val activeConn = conn ?: return null
            val code = activeConn.responseCode
            if (code !in 200..299) {
                AppLog.w("ONLINE", "HTTP $code для $urlStr")
                return null
            }

            BufferedReader(InputStreamReader(activeConn.inputStream, Charsets.UTF_8)).use { reader ->
                reader.readText()
            }
        } catch (t: Throwable) {
            AppLog.w("ONLINE", "Сбой запроса $urlStr: ${t.message}")
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun containsAny(text: String, vararg keys: String): Boolean {
        return keys.any { text.contains(it) }
    }
}
```[cite: 23]

Напиши «дальше», и я выведу полные файлы **Части 2** (`OfflineVoiceEngine.kt` и `ProDriveFeaturesManager.kt`)[cite: 22, 27].
