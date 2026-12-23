package com.smartvolume.pro.data

import android.content.Context
import android.location.Location
import android.media.AudioManager
import android.os.Build
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.projection.CarProjectionMode
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

enum class PresetMode { QUIET, CITY, HIGHWAY, CUSTOM }
enum class SpeedSourceMode { HYBRID, GPS_ONLY, CAN_ONLY }
enum class OverlayOrientation { HORIZONTAL, VERTICAL }
enum class SnapAnchor { LEFT, RIGHT, TOP, BOTTOM }
enum class ThemeScheduleMode { AUTO, BY_SUN, BY_TIME, MANUAL }
enum class ScreenOrientationMode { AUTO, LANDSCAPE, PORTRAIT }
enum class VoiceLanguage { AUTO, RU, EN }

enum class SplashVisualStyle {
    AUTO,
    NEON,
    GOOGLE_3D
}

enum class DashboardWallpaperMode {
    DEFAULT,
    CUSTOM_IMAGE,
    BUILT_IN_LIVE,
    SYSTEM_LIVE
}

enum class LiveWallpaperPreset {
    AURORA_WAVE,
    CYBER_HORIZON,
    STARFIELD_DRIVE
}

enum class AudioControlMethod {
    NO_ROOT_AUTO,
    ROOT_FULL_SCAN,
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

enum class VehicleBodyType {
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
    CARGO_TRUCK,
    MOTORCYCLE
}

enum class DashboardCardId {
    CAR_HOLOGRAM,
    MEDIA_PLAYER,
    NAV_ANCHORS,
    HOTSPOT_STATUS,
    PRO_COCKPIT_STRIP,
    PHONE_LINK_RECEIVER
}

data class SpeedCurvePoint(
    val speedKmh: Int,
    val boostSteps: Int
)

data class GeoNoteItem(
    val id: String = System.currentTimeMillis().toString(),
    val title: String = "",
    val text: String = "",
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val radiusMeters: Float = 150f,
    val triggerOnce: Boolean = false,
    var triggered: Boolean = false
)

data class NavAnchorPoint(
    val name: String,
    val lat: Double,
    val lon: Double,
    val id: String = System.currentTimeMillis().toString(),
    val address: String = ""
) {
    val label: String get() = name
}

object HardwareInfo {
    fun isHeadUnit(): Boolean {
        val brand = Build.BRAND.lowercase(Locale.ROOT)
        val manu = Build.MANUFACTURER.lowercase(Locale.ROOT)
        val model = Build.MODEL.lowercase(Locale.ROOT)
        val board = Build.BOARD.lowercase(Locale.ROOT)
        val hardware = Build.HARDWARE.lowercase(Locale.ROOT)
        val combined = "$brand $manu $model $board $hardware"
        val huKeywords = listOf(
            "fyt", "teyes", "dudu", "syu", "topway", "ts10", "ts18", "ts7",
            "uis7862", "uis8581", "sc9853", "ac8227", "ac8257", "mtk8227",
            "microntek", "allwinner", "t3l", "t5", "qf", "xyauto", "mekede", "navifly"
        )
        return huKeywords.any { combined.contains(it) }
    }

    fun isTeyesHeadUnit(): Boolean {
        val combined = "${Build.BRAND} ${Build.MANUFACTURER} ${Build.MODEL} ${Build.BOARD}".lowercase(Locale.ROOT)
        return combined.contains("teyes") || combined.contains("fyt") || combined.contains("dudu") || combined.contains("syu")
    }

    fun getDeviceSummary(): String = "${Build.MANUFACTURER} ${Build.MODEL} (${Build.BOARD})"
}

object SettingsStore {
    private const val PREFS_NAME = "smart_volume_pro_prefs"

    var appLanguage: String = "ru"
    var isEnabled: Boolean = true
    var activePreset: PresetMode = PresetMode.CITY
    var speedSourceMode: SpeedSourceMode = SpeedSourceMode.HYBRID
    var audioControlMethod: AudioControlMethod = AudioControlMethod.NO_ROOT_AUTO

    val resolvedAudioMethod: AudioControlMethod
        get() = when (audioControlMethod) {
            AudioControlMethod.AUTO ->
                if (HardwareInfo.isHeadUnit()) AudioControlMethod.UNIVERSAL_MULTI_PROBE
                else AudioControlMethod.ANDROID_STREAM_MUSIC
            else -> audioControlMethod
        }

    // Обучаемый профиль универсального движка громкости ГУ
    var learnedVolumeSource: String = ""
    var learnedControlTransport: String = ""
    var learnedFeedbackType: String = ""
    var learnedFeedbackKey: String = ""
    var learnedBroadcastExtra: String = ""
    var learnedAndroidStream: Int = AudioManager.STREAM_MUSIC
    var learnedScaleRatio: Float = 1.0f

    var baseVolume: Int = 8
    var maxVolumeSteps: Int = 15

    var speedThreshold1: Int = 40
    var speedBoost1: Int = 2
    var speedThreshold2: Int = 80
    var speedBoost2: Int = 5
    var speedThreshold3: Int = 110
    var speedBoost3: Int = 8
    var speedCalibrationPercent: Int = 0

    var customSpeedCurve: List<SpeedCurvePoint> = listOf(
        SpeedCurvePoint(40, 2),
        SpeedCurvePoint(80, 5),
        SpeedCurvePoint(110, 8)
    )

    var smoothingSeconds: Int = 2

    var safeStartEnabled: Boolean = true
    var safeStartVolume: Int = 8
    var isSafeStartActive: Boolean = false
    var dynamicBassEnabled: Boolean = true
    var radarDuckingEnabled: Boolean = true

    // Карусель плееров и радио
    var playerCarouselEnabled: Boolean = true
    var playerCarouselPackages: List<String> = emptyList()
    var playerCarouselLastPkg: String = ""

    var favoriteMediaPackages: List<String> = listOf(
        "ru.yandex.music",
        "com.spotify.music",
        "com.google.android.apps.youtube.music",
        "com.maxmpz.audioplayer",
        "com.aimp.player"
    )
    var favoriteRadioPackages: List<String> = listOf(
        "com.android.fmradio",
        "com.qf.fmradio",
        "com.tw.radio",
        "com.syu.radio",
        "com.microntek.radio",
        "com.my.radio",
        "com.navimods.radio",
        "com.pcradio",
        "tunein.player"
    )

    // Авто, Wi-Fi и проекция
    var autoHotspotOnBt: Boolean = false
    var autoHotspotOnSpeed20: Boolean = false
    var autoHotspotEnabledByApp: Boolean = false
    var lastHotspotTriggerAttemptMs: Long = 0L
    var autoParkingSaveEnabled: Boolean = true
    var carBluetoothName: String = ""
    var targetCarBtAddress: String = ""
    var splitAudioRoutingEnabled: Boolean = false
    var headUnitWatchdogEnabled: Boolean = true
    var autoConnectCarProjection: Boolean = false
    var preferredProjectionMode: CarProjectionMode = CarProjectionMode.AUTO
    var isCarProjectionConnected: Boolean = false
    var carProjectionStatusText: String = ""
    var hotspotStatusText: String = "Ожидание"
    var lastHuIp: String = ""

    // Безопасность, охранный режим и диктофон инспектора
    var speedLimiterEnabled: Boolean = false
    var speedLimitKmh: Int = 80
    var speedLimitOffsetKmh: Int = 10

    var isValetModeActive: Boolean = false
    var valetPinCode: String = "0000"
    var valetParkLat: Double = 0.0
    var valetParkLon: Double = 0.0

    var parkingGuardEnabled: Boolean = false
    var parkingGuardLastMoveMs: Long = 0L
    var parkingGuardAlertSent: Boolean = false

    var blackBoxEnabled: Boolean = true
    var inspectorRecorderEnabled: Boolean = true
    var isInspectorRecordingNow: Boolean = false
    var lastInspectorVideoName: String = ""
    var inspectorRecordsVersion: Int = 0
    var playingInspectorRecordPath: String = ""
    var antiSleepEnabled: Boolean = true
    var weatherIceAlertEnabled: Boolean = true

    // Навигация, якоря и гео-заметки
    var homeAddress: String = ""
    var workAddress: String = ""
    var preferredNavigatorPackage: String = "ru.yandex.yandexnavi"
    var navigatorWindowOpenMode: String = "SPLIT"
    val navAnchors: CopyOnWriteArrayList<NavAnchorPoint> = CopyOnWriteArrayList()
    val geoNotes: CopyOnWriteArrayList<GeoNoteItem> = CopyOnWriteArrayList()
    val geoNotesList: MutableList<GeoNoteItem>
        get() = geoNotes

    // Голосовой помощник и аудио-движок
    var voiceAssistantEnabled: Boolean = true
    var voiceTtsFeedback: Boolean = true
    var voiceWakeWord: String = "марчик"
    var voiceWakeWordRequired: Boolean = true
    var voiceLanguage: VoiceLanguage = VoiceLanguage.AUTO
    var onlineAssistantEnabled: Boolean = true
    var micGain: Float = 1.4f
    var micNoiseSuppression: Boolean = true
    var micEchoCanceler: Boolean = true
    var messengerTtsEnabled: Boolean = false
    var messengerTtsReadText: Boolean = false
    var voiceNotificationsReadMode: Int = 1
    var messengerTtsLastAlertMs: Long = 0L
    var voiceNotificationPackages: Set<String> = setOf(
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "com.whatsapp",
        "com.whatsapp.w4b",
        "com.viber.voip",
        "ru.oneme.app"
    )
    var voiceEngineStatus: String = "Ожидание запуска"
    var lastVoiceHeardText: String = ""
    var isVoiceListening: Boolean = false
    var currentMicLevel: Float = 0f

    // Оверлей
    var isOverlayVisible: Boolean = true
    var overlayOrientation: OverlayOrientation = OverlayOrientation.HORIZONTAL
    var overlaySnapAnchor: SnapAnchor? = null
    var overlayX: Int = 60
    var overlayY: Int = 220
    var overlayScale: Float = 1.0f
    var overlayAlpha: Float = 0.90f
    var overlayLocked: Boolean = false
    var showTrackTicker: Boolean = true
    var overlaySwipesEnabled: Boolean = true
    var overlayIconSizeDp: Int = 38
    var overlayButtonSpacingDp: Int = 8

    // Заставка при запуске
    var splashEnabled: Boolean = true
    var splashDurationMs: Int = 2700
    var splashVisualStyle: SplashVisualStyle = SplashVisualStyle.AUTO

    // Обои и живые обои главного экрана
    var dashboardWallpaperMode: DashboardWallpaperMode = DashboardWallpaperMode.DEFAULT
    var customWallpaperPath: String = ""
    var liveWallpaperPreset: LiveWallpaperPreset = LiveWallpaperPreset.AURORA_WAVE
    var wallpaperDimAlpha: Float = 0.35f

    // Тема и система
    var themeScheduleMode: ThemeScheduleMode = ThemeScheduleMode.AUTO
    var manualDarkTheme: Boolean = true
    var dayStartHour: Int = 7
    var nightStartHour: Int = 20
    var screenOrientationMode: ScreenOrientationMode = ScreenOrientationMode.AUTO
    var autoStartOnBoot: Boolean = true
    var keepScreenOnDriving: Boolean = true
    var showShadeNotification: Boolean = true
    var lockScreenGesturesEnabled: Boolean = false

    // Автомобиль и дашборд
    var vehicleBodyType: VehicleBodyType = VehicleBodyType.SEDAN
    var vehicleBrandId: String = ""
    var vehicleModelId: String = ""
    var vehicleIsCustomRare: Boolean = false
    var vehicleCustomLabel: String = ""
    var vehicleSetupCompleted: Boolean = false
    var vehicleNeedsAssemblyAnimation: Boolean = true

    var dashboardLayoutMode: DashboardLayoutMode = DashboardLayoutMode.ONE_COLUMN
    var dashboardGridColumns: Int = 0
    var dashboardBlocksSerialized: String = ""
    var dashboardLayoutOrder: List<DashboardCardId> = DashboardCardId.entries.toList()
    var hiddenDashboardCards: Set<DashboardCardId> = emptySet()

    // PRO лицензия
    var isProUnlocked: Boolean = false
    var testerForceProMode: Boolean = false
    var savedLicenseKey: String = ""
    var licensedPlan: LicensePlan = LicensePlan.FREE
    var proPromoUntilMs: Long = 0L

    val isProActive: Boolean
        get() = isProUnlocked || testerForceProMode || System.currentTimeMillis() < proPromoUntilMs

    // Живая телеметрия
    var currentSpeedKmh: Int = 0
    var activeSpeedSource: String = "GPS"
    var connectedSatellites: Int = 0
    var hasGpsFix: Boolean = false
    var currentDisplayVolume: Int = 8
    var currentVolumeBoost: Int = 0
    var isMuted: Boolean = false
    var isHotspotActive: Boolean = false
    var isCarConnected: Boolean = false

    var activeTrackTitle: String = ""
    var activeTrackArtist: String = ""
    var isMusicPlaying: Boolean = false

    var currentTrackTitle: String
        get() = if (activeTrackArtist.isNotBlank() && activeTrackTitle.isNotBlank()) {
            "$activeTrackArtist — $activeTrackTitle"
        } else {
            activeTrackTitle
        }
        set(value) {
            activeTrackTitle = value
        }

    var isTrackPlaying: Boolean
        get() = isMusicPlaying
        set(value) {
            isMusicPlaying = value
        }

    var lastStatusMessage: String = "Готов к работе"
    var isNightThemeActive: Boolean = true
    var isNightTheme: Boolean
        get() = isNightThemeActive
        set(value) {
            isNightThemeActive = value
        }

    var activeNavInstruction: String = ""
    var activeNavDistance: String = ""
    var hasActiveNavigation: Boolean = false

    // Погода, CAN и гололёд
    var lastLatitude: Double? = null
    var lastLongitude: Double? = null
    var lastLightLux: Float = -1f
    var lastOutdoorTempC: Float = Float.NaN
    var canOutsideTempC: Float = Float.NaN
    var canTempUpdatedAtMs: Long = 0L
    var weatherConditionText: String = ""
    var hasInternetConnection: Boolean = true
    var hasInternetWeather: Boolean = false
    var weatherTempC: Float = Float.NaN
    var weatherFeelsLikeC: Float = Float.NaN
    var weatherWindKmh: Float = Float.NaN
    var weatherCode: Int = -1
    var weatherIsDay: Boolean = true
    var weatherUpdatedAtMs: Long = 0L
    var isWeatherIceAlertActive: Boolean = false
    var weatherWarningText: String = ""

    // Стоянка автомобиля
    var parkedLatitude: Double = 0.0
    var parkedLongitude: Double = 0.0
    var parkedTimestampMs: Long = 0L
    var parkedTime: String = ""
    var lastParkingStatusText: String = ""

    var parkedLat: Double?
        get() = parkedLatitude.takeIf { it != 0.0 }
        set(value) {
            parkedLatitude = value ?: 0.0
        }

    var parkedLon: Double?
        get() = parkedLongitude.takeIf { it != 0.0 }
        set(value) {
            parkedLongitude = value ?: 0.0
        }

    fun resolveEffectiveSplashStyle(): SplashVisualStyle {
        return when (splashVisualStyle) {
            SplashVisualStyle.NEON -> SplashVisualStyle.NEON
            SplashVisualStyle.GOOGLE_3D -> SplashVisualStyle.GOOGLE_3D
            SplashVisualStyle.AUTO -> {
                if (isNightThemeActive) SplashVisualStyle.NEON else SplashVisualStyle.GOOGLE_3D
            }
        }
    }

    fun resolveAssistantDisplayName(): String {
        val raw = voiceWakeWord.trim()
        if (raw.isEmpty()) return if (appLanguage == "en") "Marchik" else "Марчик"
        return raw.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
        }
    }

    fun resolveVoiceLocaleTag(): String = when (voiceLanguage) {
        VoiceLanguage.RU -> "ru-RU"
        VoiceLanguage.EN -> "en-US"
        VoiceLanguage.AUTO -> if (appLanguage == "en") "en-US" else "ru-RU"
    }

    /**
     * Обновляет значение датчика освещённости (в люксах) с гистерезисом 30..45 lx,
     * чтобы экран плавно переключал день/ночь в тоннелях и в сумерках без мерцания.
     */
    fun updateAmbientLightLux(lux: Float): Boolean {
        val prev = lastLightLux
        lastLightLux = lux
        if (prev < 0f) return true
        val wasNight = isNightThemeActive
        val nowNight = when {
            lux < 30f -> true
            lux > 45f -> false
            else -> wasNight
        }
        return wasNight != nowNight
    }

    fun getOrderedVisibleCards(isHeadUnit: Boolean): List<DashboardCardId> {
        val all = DashboardCardId.entries.toList()
        val normalized = ArrayList<DashboardCardId>(all.size)
        dashboardLayoutOrder.forEach { id ->
            if (id in all && id !in normalized) normalized.add(id)
        }
        all.forEach { id ->
            if (id !in normalized) normalized.add(id)
        }
        return normalized.filter { id ->
            id !in hiddenDashboardCards && (isHeadUnit || id != DashboardCardId.PHONE_LINK_RECEIVER)
        }
    }

    fun setSpeedCurvePoints(points: List<SpeedCurvePoint>) {
        val normalized = points
            .map { SpeedCurvePoint(it.speedKmh.coerceIn(5, 240), it.boostSteps.coerceIn(-15, 20)) }
            .sortedBy { it.speedKmh }
            .fold(mutableListOf<SpeedCurvePoint>()) { acc, pt ->
                val last = acc.lastOrNull()
                if (last != null && abs(last.speedKmh - pt.speedKmh) < 5) {
                    acc[acc.lastIndex] = pt
                } else {
                    acc.add(pt)
                }
                acc
            }
        customSpeedCurve = if (normalized.isEmpty()) {
            listOf(SpeedCurvePoint(40, 2), SpeedCurvePoint(80, 5), SpeedCurvePoint(110, 8))
        } else {
            normalized
        }
        syncLegacyThresholdsFromCurve()
    }

    private fun syncLegacyThresholdsFromCurve() {
        val pts = customSpeedCurve
        if (pts.isEmpty()) return
        val p1 = pts.first()
        val p2 = pts[pts.size / 2]
        val p3 = pts.last()
        speedThreshold1 = p1.speedKmh
        speedBoost1 = p1.boostSteps
        speedThreshold2 = p2.speedKmh
        speedBoost2 = p2.boostSteps
        speedThreshold3 = p3.speedKmh
        speedBoost3 = p3.boostSteps
    }

    private fun serializeSpeedCurve(points: List<SpeedCurvePoint>): String =
        points.joinToString(";") { "${it.speedKmh}:${it.boostSteps}" }

    private fun parseSpeedCurve(raw: String?): List<SpeedCurvePoint>? {
        if (raw.isNullOrBlank()) return null
        val parsed = raw.split(";").mapNotNull { token ->
            val parts = token.split(":")
            if (parts.size != 2) return@mapNotNull null
            val spd = parts[0].trim().toIntOrNull() ?: return@mapNotNull null
            val bst = parts[1].trim().toIntOrNull() ?: return@mapNotNull null
            SpeedCurvePoint(spd.coerceIn(5, 240), bst.coerceIn(-15, 20))
        }.sortedBy { it.speedKmh }
        return parsed.takeIf { it.isNotEmpty() }
    }

    fun applyPreset(mode: PresetMode) {
        activePreset = mode
        when (mode) {
            PresetMode.QUIET -> {
                setSpeedCurvePoints(
                    listOf(
                        SpeedCurvePoint(50, 1),
                        SpeedCurvePoint(90, 2),
                        SpeedCurvePoint(120, 4)
                    )
                )
            }
            PresetMode.CITY -> {
                setSpeedCurvePoints(
                    listOf(
                        SpeedCurvePoint(40, 2),
                        SpeedCurvePoint(75, 5),
                        SpeedCurvePoint(105, 8)
                    )
                )
            }
            PresetMode.HIGHWAY -> {
                setSpeedCurvePoints(
                    listOf(
                        SpeedCurvePoint(50, 3),
                        SpeedCurvePoint(85, 7),
                        SpeedCurvePoint(115, 11)
                    )
                )
            }
            PresetMode.CUSTOM -> {
                if (customSpeedCurve.isEmpty()) {
                    setSpeedCurvePoints(
                        listOf(
                            SpeedCurvePoint(speedThreshold1, speedBoost1),
                            SpeedCurvePoint(speedThreshold2, speedBoost2),
                            SpeedCurvePoint(speedThreshold3, speedBoost3)
                        )
                    )
                }
            }
        }
    }

    fun calculateTargetBoost(speedKmh: Float): Int = calculateTargetBoost(speedKmh.roundToInt())

    fun calculateTargetBoost(speedKmh: Int): Int {
        if (!isEnabled || speedKmh < 10) return 0
        val pts = if (customSpeedCurve.isNotEmpty()) {
            customSpeedCurve
        } else {
            listOf(
                SpeedCurvePoint(speedThreshold1, speedBoost1),
                SpeedCurvePoint(speedThreshold2, speedBoost2),
                SpeedCurvePoint(speedThreshold3, speedBoost3)
            ).sortedBy { it.speedKmh }
        }

        val first = pts.first()
        if (speedKmh <= first.speedKmh) {
            val denom = max(1, first.speedKmh - 10)
            val ratio = (speedKmh - 10).toFloat() / denom
            return (first.boostSteps * ratio).roundToInt()
        }

        for (i in 0 until pts.lastIndex) {
            val a = pts[i]
            val b = pts[i + 1]
            if (speedKmh <= b.speedKmh) {
                val denom = max(1, b.speedKmh - a.speedKmh)
                val ratio = (speedKmh - a.speedKmh).toFloat() / denom
                return (a.boostSteps + (b.boostSteps - a.boostSteps) * ratio).roundToInt()
            }
        }

        return pts.last().boostSteps
    }

    fun resolveIsNight(context: Context): Boolean {
        val cal = Calendar.getInstance()
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val minute = cal.get(Calendar.MINUTE)
        val nowMinutes = hour * 60 + minute
        val lat = lastLatitude ?: 0.0
        val lon = lastLongitude ?: 0.0

        val result = when (themeScheduleMode) {
            ThemeScheduleMode.MANUAL -> manualDarkTheme
            ThemeScheduleMode.BY_TIME -> isTimeNight(hour)
            ThemeScheduleMode.BY_SUN -> {
                if (lat != 0.0 || lon != 0.0) {
                    isSunNight(cal, lat, lon, nowMinutes)
                } else {
                    isTimeNight(hour)
                }
            }
            ThemeScheduleMode.AUTO -> {
                val uiMode = context.resources.configuration.uiMode and
                    android.content.res.Configuration.UI_MODE_NIGHT_MASK
                when {
                    lastLightLux >= 0f -> when {
                        lastLightLux < 30f -> true
                        lastLightLux > 45f -> false
                        else -> isNightThemeActive
                    }
                    uiMode == android.content.res.Configuration.UI_MODE_NIGHT_YES -> true
                    uiMode == android.content.res.Configuration.UI_MODE_NIGHT_NO -> false
                    lat != 0.0 || lon != 0.0 -> isSunNight(cal, lat, lon, nowMinutes)
                    else -> isTimeNight(hour)
                }
            }
        }
        isNightThemeActive = result
        return result
    }

    private fun isTimeNight(hour: Int): Boolean {
        return if (dayStartHour < nightStartHour) {
            hour < dayStartHour || hour >= nightStartHour
        } else {
            hour in nightStartHour until dayStartHour
        }
    }

    private fun isSunNight(cal: Calendar, lat: Double, lon: Double, nowMinutes: Int): Boolean {
        val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
        val tzOffsetHours = cal.timeZone.getOffset(cal.timeInMillis) / 3600000.0
        val decl = Math.toRadians(23.44 * sin(Math.toRadians((360.0 / 365.0) * (dayOfYear - 81))))
        val latRad = Math.toRadians(lat.coerceIn(-65.0, 65.0))
        val cosH = (cos(Math.toRadians(90.833)) - sin(latRad) * sin(decl)) / (cos(latRad) * cos(decl))
        val clampedCosH = cosH.coerceIn(-1.0, 1.0)
        val hourAngleDeg = Math.toDegrees(acos(clampedCosH))
        val solarNoonMin = ((12.0 - lon / 15.0 + tzOffsetHours) * 60.0).toInt()
        val deltaMin = (hourAngleDeg * 4.0).toInt()
        val sunriseMin = solarNoonMin - deltaMin
        val sunsetMin = solarNoonMin + deltaMin
        return nowMinutes < sunriseMin || nowMinutes >= sunsetMin
    }

    fun calculateDistanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        if (lat1 == 0.0 || lon1 == 0.0 || lat2 == 0.0 || lon2 == 0.0) return 0f
        val results = FloatArray(1)
        Location.distanceBetween(lat1, lon1, lat2, lon2, results)
        return results[0]
    }

    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        appLanguage = p.getString("appLanguage", "ru") ?: "ru"
        isEnabled = p.getBoolean("isEnabled", true)
        activePreset = runCatching {
            PresetMode.valueOf(p.getString("activePreset", PresetMode.CITY.name) ?: PresetMode.CITY.name)
        }.getOrDefault(PresetMode.CITY)
        speedSourceMode = runCatching {
            SpeedSourceMode.valueOf(p.getString("speedSourceMode", SpeedSourceMode.HYBRID.name) ?: SpeedSourceMode.HYBRID.name)
        }.getOrDefault(SpeedSourceMode.HYBRID)

        val savedMethodRaw = p.getString("audioControlMethod", AudioControlMethod.NO_ROOT_AUTO.name)
            ?: AudioControlMethod.NO_ROOT_AUTO.name
        audioControlMethod = when (savedMethodRaw) {
            "AUTO" -> AudioControlMethod.NO_ROOT_AUTO
            "STANDARD_MEDIA" -> AudioControlMethod.ANDROID_STREAM_MUSIC
            "TYES_MCU_DIRECT" -> AudioControlMethod.FYT_TEYES_MCU
            "ROOT_CMD_MEDIA" -> AudioControlMethod.ROOT_FULL_SCAN
            else -> runCatching { AudioControlMethod.valueOf(savedMethodRaw) }
                .getOrDefault(AudioControlMethod.NO_ROOT_AUTO)
        }

        learnedVolumeSource = p.getString("learnedVolumeSource", "") ?: ""
        learnedControlTransport = p.getString("learnedControlTransport", "") ?: ""
        learnedFeedbackType = p.getString("learnedFeedbackType", "") ?: ""
        learnedFeedbackKey = p.getString("learnedFeedbackKey", "") ?: ""
        learnedBroadcastExtra = p.getString("learnedBroadcastExtra", "") ?: ""
        learnedAndroidStream = p.getInt("learnedAndroidStream", AudioManager.STREAM_MUSIC)
        learnedScaleRatio = p.getFloat("learnedScaleRatio", 1.0f).coerceIn(0.1f, 10.0f)

        maxVolumeSteps = VolumeController.getMaxVolumeSteps(context)
        baseVolume = p.getInt("baseVolume", 8).coerceIn(0, maxVolumeSteps)
        currentDisplayVolume = baseVolume

        speedThreshold1 = p.getInt("speedThreshold1", 40)
        speedBoost1 = p.getInt("speedBoost1", 2)
        speedThreshold2 = p.getInt("speedThreshold2", 80)
        speedBoost2 = p.getInt("speedBoost2", 5)
        speedThreshold3 = p.getInt("speedThreshold3", 110)
        speedBoost3 = p.getInt("speedBoost3", 8)
        speedCalibrationPercent = p.getInt("speedCalibrationPercent", 0).coerceIn(-20, 20)

        val loadedCurve = parseSpeedCurve(p.getString("customSpeedCurve", null))
        if (loadedCurve != null) {
            setSpeedCurvePoints(loadedCurve)
        } else {
            setSpeedCurvePoints(
                listOf(
                    SpeedCurvePoint(speedThreshold1, speedBoost1),
                    SpeedCurvePoint(speedThreshold2, speedBoost2),
                    SpeedCurvePoint(speedThreshold3, speedBoost3)
                )
            )
        }

        smoothingSeconds = p.getInt("smoothingSeconds", 2).coerceIn(1, 6)

        safeStartEnabled = p.getBoolean("safeStartEnabled", true)
        safeStartVolume = p.getInt("safeStartVolume", 8).coerceIn(1, maxVolumeSteps)
        dynamicBassEnabled = p.getBoolean("dynamicBassEnabled", true)
        radarDuckingEnabled = p.getBoolean("radarDuckingEnabled", true)

        playerCarouselEnabled = p.getBoolean("playerCarouselEnabled", true)
        val carouselRaw = p.getString("playerCarouselPackages", "") ?: ""
        playerCarouselPackages = if (carouselRaw.isBlank()) {
            emptyList()
        } else {
            carouselRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        }
        playerCarouselLastPkg = p.getString("playerCarouselLastPkg", "") ?: ""

        autoHotspotOnBt = p.getBoolean("autoHotspotOnBt", false)
        autoHotspotOnSpeed20 = p.getBoolean("autoHotspotOnSpeed20", false)
        autoParkingSaveEnabled = p.getBoolean("autoParkingSaveEnabled", true)
        carBluetoothName = p.getString("carBluetoothName", "") ?: ""
        targetCarBtAddress = p.getString("targetCarBtAddress", "") ?: ""
        splitAudioRoutingEnabled = p.getBoolean("splitAudioRoutingEnabled", false)
        headUnitWatchdogEnabled = p.getBoolean("headUnitWatchdogEnabled", true)
        autoConnectCarProjection = p.getBoolean("autoConnectCarProjection", false)
        preferredProjectionMode = runCatching {
            CarProjectionMode.valueOf(p.getString("preferredProjectionMode", CarProjectionMode.AUTO.name) ?: CarProjectionMode.AUTO.name)
        }.getOrDefault(CarProjectionMode.AUTO)
        lastHuIp = p.getString("lastHuIp", "") ?: ""

        speedLimiterEnabled = p.getBoolean("speedLimiterEnabled", false)
        speedLimitKmh = p.getInt("speedLimitKmh", 80)
        speedLimitOffsetKmh = p.getInt("speedLimitOffsetKmh", 10).coerceIn(0, 40)

        isValetModeActive = p.getBoolean("isValetModeActive", false)
        valetPinCode = p.getString("valetPinCode", "0000") ?: "0000"
        valetParkLat = p.getFloat("valetParkLat", 0f).toDouble()
        valetParkLon = p.getFloat("valetParkLon", 0f).toDouble()
        parkingGuardEnabled = p.getBoolean("parkingGuardEnabled", false)

        blackBoxEnabled = p.getBoolean("blackBoxEnabled", true)
        inspectorRecorderEnabled = p.getBoolean("inspectorRecorderEnabled", true)
        antiSleepEnabled = p.getBoolean("antiSleepEnabled", true)
        weatherIceAlertEnabled = p.getBoolean("weatherIceAlertEnabled", true)

        homeAddress = p.getString("homeAddress", "") ?: ""
        workAddress = p.getString("workAddress", "") ?: ""
        preferredNavigatorPackage = p.getString("preferredNavigatorPackage", "ru.yandex.yandexnavi") ?: "ru.yandex.yandexnavi"
        navigatorWindowOpenMode = p.getString("navigatorWindowOpenMode", "SPLIT") ?: "SPLIT"

        voiceAssistantEnabled = p.getBoolean("voiceAssistantEnabled", true)
        voiceTtsFeedback = p.getBoolean("voiceTtsFeedback", true)
        voiceWakeWord = (p.getString("voiceWakeWord", "марчик") ?: "марчик").trim().ifEmpty { "марчик" }
        voiceWakeWordRequired = p.getBoolean("voiceWakeWordRequired", true)
        voiceLanguage = runCatching {
            VoiceLanguage.valueOf(p.getString("voiceLanguage", VoiceLanguage.AUTO.name) ?: VoiceLanguage.AUTO.name)
        }.getOrDefault(VoiceLanguage.AUTO)
        onlineAssistantEnabled = p.getBoolean("onlineAssistantEnabled", true)
        micGain = p.getFloat("micGain", 1.4f).coerceIn(1.0f, 4.0f)
        micNoiseSuppression = p.getBoolean("micNoiseSuppression", true)
        micEchoCanceler = p.getBoolean("micEchoCanceler", true)
        messengerTtsEnabled = p.getBoolean("messengerTtsEnabled", false)
        messengerTtsReadText = p.getBoolean("messengerTtsReadText", false)
        voiceNotificationsReadMode = p.getInt("voiceNotificationsReadMode", 1)
        val savedNotifPkgs = p.getStringSet("voiceNotificationPackages", null)
        if (savedNotifPkgs != null) {
            voiceNotificationPackages = savedNotifPkgs.toSet()
        }

        isOverlayVisible = p.getBoolean("isOverlayVisible", true)
        overlayOrientation = runCatching {
            OverlayOrientation.valueOf(p.getString("overlayOrientation", OverlayOrientation.HORIZONTAL.name) ?: OverlayOrientation.HORIZONTAL.name)
        }.getOrDefault(OverlayOrientation.HORIZONTAL)
        val anchorStr = p.getString("overlaySnapAnchor", null)
        overlaySnapAnchor = anchorStr?.let { runCatching { SnapAnchor.valueOf(it) }.getOrNull() }
        overlayX = p.getInt("overlayX", 60)
        overlayY = p.getInt("overlayY", 220)
        overlayScale = p.getFloat("overlayScale", 1.0f).coerceIn(0.6f, 2.5f)
        overlayAlpha = p.getFloat("overlayAlpha", 0.90f).coerceIn(0.25f, 1.0f)
        overlayLocked = p.getBoolean("overlayLocked", false)
        showTrackTicker = p.getBoolean("showTrackTicker", true)
        overlaySwipesEnabled = p.getBoolean("overlaySwipesEnabled", true)
        overlayIconSizeDp = p.getInt("overlayIconSizeDp", 38).coerceIn(28, 64)
        overlayButtonSpacingDp = p.getInt("overlayButtonSpacingDp", 8).coerceIn(2, 24)

        splashEnabled = p.getBoolean("splashEnabled", true)
        splashDurationMs = p.getInt("splashDurationMs", 2700).coerceIn(1000, 6000)
        splashVisualStyle = runCatching {
            SplashVisualStyle.valueOf(p.getString("splashVisualStyle", SplashVisualStyle.AUTO.name) ?: SplashVisualStyle.AUTO.name)
        }.getOrDefault(SplashVisualStyle.AUTO)

        dashboardWallpaperMode = runCatching {
            DashboardWallpaperMode.valueOf(
                p.getString("dashboardWallpaperMode", DashboardWallpaperMode.DEFAULT.name)
                    ?: DashboardWallpaperMode.DEFAULT.name
            )
        }.getOrDefault(DashboardWallpaperMode.DEFAULT)
        customWallpaperPath = p.getString("customWallpaperPath", "") ?: ""
        liveWallpaperPreset = runCatching {
            LiveWallpaperPreset.valueOf(
                p.getString("liveWallpaperPreset", LiveWallpaperPreset.AURORA_WAVE.name)
                    ?: LiveWallpaperPreset.AURORA_WAVE.name
            )
        }.getOrDefault(LiveWallpaperPreset.AURORA_WAVE)
        wallpaperDimAlpha = p.getFloat("wallpaperDimAlpha", 0.35f).coerceIn(0f, 0.85f)

        themeScheduleMode = runCatching {
            ThemeScheduleMode.valueOf(p.getString("themeScheduleMode", ThemeScheduleMode.AUTO.name) ?: ThemeScheduleMode.AUTO.name)
        }.getOrDefault(ThemeScheduleMode.AUTO)
        manualDarkTheme = p.getBoolean("manualDarkTheme", true)
        dayStartHour = p.getInt("dayStartHour", 7)
        nightStartHour = p.getInt("nightStartHour", 20)
        screenOrientationMode = runCatching {
            ScreenOrientationMode.valueOf(p.getString("screenOrientationMode", ScreenOrientationMode.AUTO.name) ?: ScreenOrientationMode.AUTO.name)
        }.getOrDefault(ScreenOrientationMode.AUTO)
        autoStartOnBoot = p.getBoolean("autoStartOnBoot", true)
        keepScreenOnDriving = p.getBoolean("keepScreenOnDriving", true)
        showShadeNotification = p.getBoolean("showShadeNotification", true)
        lockScreenGesturesEnabled = p.getBoolean("lockScreenGesturesEnabled", false)

        vehicleBodyType = runCatching {
            VehicleBodyType.valueOf(p.getString("vehicleBodyType", VehicleBodyType.SEDAN.name) ?: VehicleBodyType.SEDAN.name)
        }.getOrDefault(VehicleBodyType.SEDAN)
        vehicleBrandId = p.getString("vehicleBrandId", "") ?: ""
        vehicleModelId = p.getString("vehicleModelId", "") ?: ""
        vehicleIsCustomRare = p.getBoolean("vehicleIsCustomRare", false)
        vehicleCustomLabel = p.getString("vehicleCustomLabel", "") ?: ""
        vehicleSetupCompleted = p.getBoolean("vehicleSetupCompleted", false)
        vehicleNeedsAssemblyAnimation = p.getBoolean("vehicleNeedsAssemblyAnimation", !vehicleSetupCompleted)

        dashboardLayoutMode = runCatching {
            DashboardLayoutMode.valueOf(p.getString("dashboardLayoutMode", DashboardLayoutMode.ONE_COLUMN.name) ?: DashboardLayoutMode.ONE_COLUMN.name)
        }.getOrDefault(DashboardLayoutMode.ONE_COLUMN)
        dashboardGridColumns = p.getInt("dashboardGridColumns", 0).coerceIn(0, 2)
        dashboardBlocksSerialized = p.getString("dashboardBlocksSerialized", "") ?: ""
        val orderRaw = p.getString("dashboardLayoutOrder", null)
        if (!orderRaw.isNullOrBlank()) {
            dashboardLayoutOrder = orderRaw.split(",")
                .mapNotNull { token -> runCatching { DashboardCardId.valueOf(token.trim()) }.getOrNull() }
        }
        val hiddenRaw = p.getString("hiddenDashboardCards", null)
        if (hiddenRaw != null) {
            hiddenDashboardCards = hiddenRaw.split(",")
                .mapNotNull { token -> runCatching { DashboardCardId.valueOf(token.trim()) }.getOrNull() }
                .toSet()
        }

        isProUnlocked = p.getBoolean("isProUnlocked", false)
        testerForceProMode = p.getBoolean("testerForceProMode", false)
        savedLicenseKey = p.getString("savedLicenseKey", "") ?: ""
        proPromoUntilMs = p.getLong("proPromoUntilMs", 0L)

        parkedLatitude = p.getFloat("parkedLatitude", 0f).toDouble()
        parkedLongitude = p.getFloat("parkedLongitude", 0f).toDouble()
        parkedTimestampMs = p.getLong("parkedTimestampMs", 0L)
        parkedTime = p.getString("parkedTime", "") ?: ""

        VehicleGarageCatalog.normalizeStoredSelection(context)
        resolveIsNight(context)
    }

    fun save(context: Context) {
        if (DashboardLayoutManager.blocks.isNotEmpty()) {
            dashboardBlocksSerialized = DashboardLayoutManager.serializeBlocks()
        }
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        p.edit()
            .putString("appLanguage", appLanguage)
            .putBoolean("isEnabled", isEnabled)
            .putString("activePreset", activePreset.name)
            .putString("speedSourceMode", speedSourceMode.name)
            .putString("audioControlMethod", audioControlMethod.name)
            .putString("learnedVolumeSource", learnedVolumeSource)
            .putString("learnedControlTransport", learnedControlTransport)
            .putString("learnedFeedbackType", learnedFeedbackType)
            .putString("learnedFeedbackKey", learnedFeedbackKey)
            .putString("learnedBroadcastExtra", learnedBroadcastExtra)
            .putInt("learnedAndroidStream", learnedAndroidStream)
            .putFloat("learnedScaleRatio", learnedScaleRatio)
            .putInt("baseVolume", baseVolume)
            .putInt("speedThreshold1", speedThreshold1)
            .putInt("speedBoost1", speedBoost1)
            .putInt("speedThreshold2", speedThreshold2)
            .putInt("speedBoost2", speedBoost2)
            .putInt("speedThreshold3", speedThreshold3)
            .putInt("speedBoost3", speedBoost3)
            .putInt("speedCalibrationPercent", speedCalibrationPercent)
            .putString("customSpeedCurve", serializeSpeedCurve(customSpeedCurve))
            .putInt("smoothingSeconds", smoothingSeconds)
            .putBoolean("safeStartEnabled", safeStartEnabled)
            .putInt("safeStartVolume", safeStartVolume)
            .putBoolean("dynamicBassEnabled", dynamicBassEnabled)
            .putBoolean("radarDuckingEnabled", radarDuckingEnabled)
            .putBoolean("playerCarouselEnabled", playerCarouselEnabled)
            .putString("playerCarouselPackages", playerCarouselPackages.joinToString(","))
            .putString("playerCarouselLastPkg", playerCarouselLastPkg)
            .putBoolean("autoHotspotOnBt", autoHotspotOnBt)
            .putBoolean("autoHotspotOnSpeed20", autoHotspotOnSpeed20)
            .putBoolean("autoParkingSaveEnabled", autoParkingSaveEnabled)
            .putString("carBluetoothName", carBluetoothName)
            .putString("targetCarBtAddress", targetCarBtAddress)
            .putBoolean("splitAudioRoutingEnabled", splitAudioRoutingEnabled)
            .putBoolean("headUnitWatchdogEnabled", headUnitWatchdogEnabled)
            .putBoolean("autoConnectCarProjection", autoConnectCarProjection)
            .putString("preferredProjectionMode", preferredProjectionMode.name)
            .putString("lastHuIp", lastHuIp)
            .putBoolean("speedLimiterEnabled", speedLimiterEnabled)
            .putInt("speedLimitKmh", speedLimitKmh)
            .putInt("speedLimitOffsetKmh", speedLimitOffsetKmh)
            .putBoolean("isValetModeActive", isValetModeActive)
            .putString("valetPinCode", valetPinCode)
            .putFloat("valetParkLat", valetParkLat.toFloat())
            .putFloat("valetParkLon", valetParkLon.toFloat())
            .putBoolean("parkingGuardEnabled", parkingGuardEnabled)
            .putBoolean("blackBoxEnabled", blackBoxEnabled)
            .putBoolean("inspectorRecorderEnabled", inspectorRecorderEnabled)
            .putBoolean("antiSleepEnabled", antiSleepEnabled)
            .putBoolean("weatherIceAlertEnabled", weatherIceAlertEnabled)
            .putString("homeAddress", homeAddress)
            .putString("workAddress", workAddress)
            .putString("preferredNavigatorPackage", preferredNavigatorPackage)
            .putString("navigatorWindowOpenMode", navigatorWindowOpenMode)
            .putBoolean("voiceAssistantEnabled", voiceAssistantEnabled)
            .putBoolean("voiceTtsFeedback", voiceTtsFeedback)
            .putString("voiceWakeWord", voiceWakeWord)
            .putBoolean("voiceWakeWordRequired", voiceWakeWordRequired)
            .putString("voiceLanguage", voiceLanguage.name)
            .putBoolean("onlineAssistantEnabled", onlineAssistantEnabled)
            .putFloat("micGain", micGain)
            .putBoolean("micNoiseSuppression", micNoiseSuppression)
            .putBoolean("micEchoCanceler", micEchoCanceler)
            .putBoolean("messengerTtsEnabled", messengerTtsEnabled)
            .putBoolean("messengerTtsReadText", messengerTtsReadText)
            .putInt("voiceNotificationsReadMode", voiceNotificationsReadMode)
            .putStringSet("voiceNotificationPackages", voiceNotificationPackages.toSet())
            .putBoolean("isOverlayVisible", isOverlayVisible)
            .putString("overlayOrientation", overlayOrientation.name)
            .putString("overlaySnapAnchor", overlaySnapAnchor?.name)
            .putInt("overlayX", overlayX)
            .putInt("overlayY", overlayY)
            .putFloat("overlayScale", overlayScale)
            .putFloat("overlayAlpha", overlayAlpha)
            .putBoolean("overlayLocked", overlayLocked)
            .putBoolean("showTrackTicker", showTrackTicker)
            .putBoolean("overlaySwipesEnabled", overlaySwipesEnabled)
            .putInt("overlayIconSizeDp", overlayIconSizeDp)
            .putInt("overlayButtonSpacingDp", overlayButtonSpacingDp)
            .putBoolean("splashEnabled", splashEnabled)
            .putInt("splashDurationMs", splashDurationMs)
            .putString("splashVisualStyle", splashVisualStyle.name)
            .putString("dashboardWallpaperMode", dashboardWallpaperMode.name)
            .putString("customWallpaperPath", customWallpaperPath)
            .putString("liveWallpaperPreset", liveWallpaperPreset.name)
            .putFloat("wallpaperDimAlpha", wallpaperDimAlpha)
            .putString("themeScheduleMode", themeScheduleMode.name)
            .putBoolean("manualDarkTheme", manualDarkTheme)
            .putInt("dayStartHour", dayStartHour)
            .putInt("nightStartHour", nightStartHour)
            .putString("screenOrientationMode", screenOrientationMode.name)
            .putBoolean("autoStartOnBoot", autoStartOnBoot)
            .putBoolean("keepScreenOnDriving", keepScreenOnDriving)
            .putBoolean("showShadeNotification", showShadeNotification)
            .putBoolean("lockScreenGesturesEnabled", lockScreenGesturesEnabled)
            .putString("vehicleBodyType", vehicleBodyType.name)
            .putString("vehicleBrandId", vehicleBrandId)
            .putString("vehicleModelId", vehicleModelId)
            .putBoolean("vehicleIsCustomRare", vehicleIsCustomRare)
            .putString("vehicleCustomLabel", vehicleCustomLabel)
            .putBoolean("vehicleSetupCompleted", vehicleSetupCompleted)
            .putBoolean("vehicleNeedsAssemblyAnimation", vehicleNeedsAssemblyAnimation)
            .putString("dashboardLayoutMode", dashboardLayoutMode.name)
            .putInt("dashboardGridColumns", dashboardGridColumns)
            .putString("dashboardBlocksSerialized", dashboardBlocksSerialized)
            .putString("dashboardLayoutOrder", dashboardLayoutOrder.joinToString(",") { it.name })
            .putString("hiddenDashboardCards", hiddenDashboardCards.joinToString(",") { it.name })
            .putBoolean("isProUnlocked", isProUnlocked)
            .putBoolean("testerForceProMode", testerForceProMode)
            .putString("savedLicenseKey", savedLicenseKey)
            .putLong("proPromoUntilMs", proPromoUntilMs)
            .putFloat("parkedLatitude", parkedLatitude.toFloat())
            .putFloat("parkedLongitude", parkedLongitude.toFloat())
            .putLong("parkedTimestampMs", parkedTimestampMs)
            .putString("parkedTime", parkedTime)
            .apply()
    }
}
