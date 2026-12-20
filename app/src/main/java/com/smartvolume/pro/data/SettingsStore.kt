package com.smartvolume.pro.data

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import com.smartvolume.pro.projection.CarProjectionMode
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

enum class OverlayOrientation {
    HORIZONTAL,
    VERTICAL
}

enum class VehicleBodyType {
    MOTORCYCLE,
    SEDAN,
    COUPE,
    HATCHBACK_5D,
    HATCHBACK_3D,
    WAGON,
    CROSSOVER,
    SUV,
    PICKUP,
    MINIVAN,
    CAMPER,
    TRACTOR_TRUCK,
    CARGO_TRUCK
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
    AUTO,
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
        val combined = "${Build.BOARD} ${Build.MANUFACTURER} ${Build.BRAND}${Build.HARDWARE} ${Build.MODEL}${Build.DISPLAY}".lowercase()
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

    // Конструктор главного экрана (блоки, сетка, свободный холст и сторонние виджеты)
    @Volatile var dashboardLayoutMode: DashboardLayoutMode = DashboardLayoutMode.TWO_COLUMNS
    @Volatile var dashboardBlocksSerialized: String = ""
    @Volatile var preferredNavigatorPackage: String = "ru.yandex.yandexnavi"
    @Volatile var navigatorWindowOpenMode: String = "SPLIT" // SPLIT или OVERLAY_POPUP

    // Гараж, марка, модель, кузов и флаг однократной 3D-сборки при следующем запуске
    @Volatile var vehicleBodyType: VehicleBodyType = VehicleBodyType.SEDAN
    @Volatile var vehicleBrandId: String = ""
    @Volatile var vehicleModelId: String = ""
    @Volatile var vehicleIsCustomRare: Boolean = false
    @Volatile var vehicleCustomLabel: String = ""
    @Volatile var vehicleSetupCompleted: Boolean = false
    @Volatile var vehicleNeedsAssemblyAnimation: Boolean = true

    @Volatile var audioControlMethod: AudioControlMethod = AudioControlMethod.AUTO
    @Volatile var learnedVolumeSource: String = ""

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
    @Volatile var autoHotspotEnabledByApp: Boolean = false
    @Volatile var lastHotspotTriggerAttemptMs: Long = 0L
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
    @Volatile var themeScheduleMode: ThemeScheduleMode = ThemeScheduleMode.AUTO
    @Volatile var manualDarkTheme: Boolean = true
    @Volatile var isNightTheme: Boolean = true
    @Volatile var lastAmbientLux: Float? = null
    @Volatile var ambientSensorNight: Boolean? = null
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

    fun resolveAssistantDisplayName(): String {
        val raw = voiceWakeWord.trim()
        val clean = if (raw.isBlank()) "марчик" else raw
        return clean.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
        }
    }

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

    fun updateAmbientLightLux(lux: Float): Boolean {
        lastAmbientLux = lux
        val prev = ambientSensorNight
        val next = when {
            prev == null -> lux < 35f
            prev && lux > 75f -> false
            !prev && lux < 22f -> true
            else -> prev
        }
        ambientSensorNight = next
        return prev != next
    }

    fun isSystemNightMode(context: Context): Boolean {
        val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return uiMode == Configuration.UI_MODE_NIGHT_YES
    }

    fun resolveIsNight(context: Context): Boolean {
        val result = when (themeScheduleMode) {
            ThemeScheduleMode.MANUAL -> manualDarkTheme
            ThemeScheduleMode.BY_TIME -> {
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                hour < 7 || hour >= 19
            }
            ThemeScheduleMode.BY_SUN -> {
                resolveSunNightByGps() ?: run {
                    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                    hour < 7 || hour >= 19
                }
            }
            ThemeScheduleMode.AUTO -> {
                ambientSensorNight
                    ?: resolveSunNightByGps()
                    ?: isSystemNightMode(context)
            }
        }
        isNightTheme = result
        return result
    }

    private fun resolveSunNightByGps(): Boolean? {
        val lat = lastLatitude ?: return null
        val lon = lastLongitude ?: return null
        if (lat == 0.0 && lon == 0.0) return null

        val cal = Calendar.getInstance()
        val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
        val tzOffsetHours = TimeZone.getDefault().getOffset(cal.timeInMillis) / 3_600_000.0
        val nowHours = cal.get(Calendar.HOUR_OF_DAY) +
            cal.get(Calendar.MINUTE) / 60.0 +
            cal.get(Calendar.SECOND) / 3600.0

        val sunTimes = computeSunriseSunsetLocalHours(dayOfYear, lat, lon, tzOffsetHours) ?: return null
        val (sunrise, sunset) = sunTimes
        return nowHours < sunrise || nowHours >= sunset
    }

    private fun computeSunriseSunsetLocalHours(
        dayOfYear: Int,
        latitude: Double,
        longitude: Double,
        tzOffsetHours: Double
    ): Pair<Double, Double>? {
        val zenith = 90.833
        val lngHour = longitude / 15.0

        fun calcEvent(isSunrise: Boolean): Double? {
            val t = dayOfYear + ((if (isSunrise) 6.0 else 18.0) - lngHour) / 24.0
            val m = (0.9856 * t) - 3.289
            var l = m + (1.916 * sin(Math.toRadians(m))) + (0.020 * sin(Math.toRadians(2 * m))) + 282.634
            l = (l % 360.0 + 360.0) % 360.0

            var ra = Math.toDegrees(kotlin.math.atan(0.91764 * tan(Math.toRadians(l))))
            ra = (ra % 360.0 + 360.0) % 360.0
            val lQuad = floor(l / 90.0) * 90.0
            val raQuad = floor(ra / 90.0) * 90.0
            ra = (ra + (lQuad - raQuad)) / 15.0

            val sinDec = 0.39782 * sin(Math.toRadians(l))
            val cosDec = cos(asin(sinDec))
            val cosH = (cos(Math.toRadians(zenith)) - (sinDec * sin(Math.toRadians(latitude)))) /
                (cosDec * cos(Math.toRadians(latitude)))

            if (cosH > 1.0 || cosH < -1.0) return null

            val h = if (isSunrise) {
                (360.0 - Math.toDegrees(acos(cosH))) / 15.0
            } else {
                Math.toDegrees(acos(cosH)) / 15.0
            }

            val localMeanTime = h + ra - (0.06571 * t) - 6.622
            val ut = ((localMeanTime - lngHour) % 24.0 + 24.0) % 24.0
            return ((ut + tzOffsetHours) % 24.0 + 24.0) % 24.0
        }

        val sunrise = calcEvent(isSunrise = true) ?: return null
        val sunset = calcEvent(isSunrise = false) ?: return null
        return sunrise to sunset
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

        dashboardLayoutMode = runCatching {
            DashboardLayoutMode.valueOf(
                prefs.getString("dashboardLayoutMode", DashboardLayoutMode.TWO_COLUMNS.name)!!
            )
        }.getOrDefault(DashboardLayoutMode.TWO_COLUMNS)
        dashboardBlocksSerialized = prefs.getString("dashboardBlocksSerialized", "") ?: ""
        preferredNavigatorPackage = prefs.getString("preferredNavigatorPackage", "ru.yandex.yandexnavi") ?: "ru.yandex.yandexnavi"
        navigatorWindowOpenMode = prefs.getString("navigatorWindowOpenMode", "SPLIT") ?: "SPLIT"

        vehicleBodyType = runCatching {
            VehicleBodyType.valueOf(prefs.getString("vehicleBodyType", VehicleBodyType.SEDAN.name)!!)
        }.getOrDefault(VehicleBodyType.SEDAN)
        vehicleBrandId = prefs.getString("vehicleBrandId", "") ?: ""
        vehicleModelId = prefs.getString("vehicleModelId", "") ?: ""
        vehicleIsCustomRare = prefs.getBoolean("vehicleIsCustomRare", false)
        vehicleCustomLabel = prefs.getString("vehicleCustomLabel", "") ?: ""
        vehicleSetupCompleted = prefs.getBoolean("vehicleSetupCompleted", false)
        vehicleNeedsAssemblyAnimation = prefs.getBoolean("vehicleNeedsAssemblyAnimation", true)
        VehicleGarageCatalog.ensureLoaded(context)
        VehicleGarageCatalog.normalizeStoredSelection(context)

        audioControlMethod = runCatching {
            AudioControlMethod.valueOf(prefs.getString("audioControlMethod", AudioControlMethod.AUTO.name)!!)
        }.getOrDefault(AudioControlMethod.AUTO)
        learnedVolumeSource = prefs.getString("learnedVolumeSource", "") ?: ""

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
            ThemeScheduleMode.valueOf(prefs.getString("themeScheduleMode", ThemeScheduleMode.AUTO.name)!!)
        }.getOrDefault(ThemeScheduleMode.AUTO)
        manualDarkTheme = prefs.getBoolean("manualDarkTheme", true)
        screenOrientationMode = runCatching {
            ScreenOrientationMode.valueOf(prefs.getString("screenOrientationMode", ScreenOrientationMode.AUTO.name)!!)
        }.getOrDefault(ScreenOrientationMode.AUTO)
        autoStartOnBoot = prefs.getBoolean("autoStartOnBoot", true)

        showTrackTicker = prefs.getBoolean("showTrackTicker", true)
        keepScreenOnDriving = prefs.getBoolean("keepScreenOnDriving", true)
        showShadeNotification = prefs.getBoolean("showShadeNotification", true)
        lockScreenGesturesEnabled = prefs.getBoolean("lockScreenGesturesEnabled", true)

        DashboardLayoutManager.ensureLoaded()
        resolveIsNight(context)
    }

    fun save(context: Context) {
        dashboardBlocksSerialized = DashboardLayoutManager.serializeBlocks()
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
            .putString("dashboardLayoutMode", dashboardLayoutMode.name)
            .putString("dashboardBlocksSerialized", dashboardBlocksSerialized)
            .putString("preferredNavigatorPackage", preferredNavigatorPackage)
            .putString("navigatorWindowOpenMode", navigatorWindowOpenMode)
            .putString("vehicleBodyType", vehicleBodyType.name)
            .putString("vehicleBrandId", vehicleBrandId)
            .putString("vehicleModelId", vehicleModelId)
            .putBoolean("vehicleIsCustomRare", vehicleIsCustomRare)
            .putString("vehicleCustomLabel", vehicleCustomLabel)
            .putBoolean("vehicleSetupCompleted", vehicleSetupCompleted)
            .putBoolean("vehicleNeedsAssemblyAnimation", vehicleNeedsAssemblyAnimation)
            .putString("audioControlMethod", audioControlMethod.name)
            .putString("learnedVolumeSource", learnedVolumeSource)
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
