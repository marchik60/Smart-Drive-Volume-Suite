package com.smartvolume.pro.data

import android.content.Context
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class ThemeScheduleMode {
    AUTO,
    BY_SUN,
    BY_TIME,
    MANUAL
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

enum class SplashVisualStyle {
    NEON,
    GOOGLE_3D
}

enum class OverlayOrientation {
    HORIZONTAL,
    VERTICAL
}

enum class SnapAnchor {
    LEFT,
    RIGHT,
    TOP,
    BOTTOM
}

enum class PresetMode {
    QUIET,
    CITY,
    HIGHWAY,
    CUSTOM
}

enum class ScreenOrientationMode {
    AUTO,
    LANDSCAPE,
    PORTRAIT
}

enum class SpeedSourceMode {
    HYBRID,
    GPS_ONLY,
    CAN_ONLY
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

enum class VehicleBodyType(
    val titleRu: String,
    val titleEn: String,
    val defaultSubtitle: String
) {
    SEDAN("Седан / Купе", "Sedan / Coupe", "Sport Executive"),
    SUV("Кроссовер / Внедорожник", "SUV / Crossover", "All-Wheel Drive"),
    HATCHBACK("Хэтчбек / Лифтбек", "Hatchback / Liftback", "Urban Dynamic"),
    WAGON("Универсал", "Station Wagon", "Touring Edition"),
    MINIVAN("Минивэн / Микроавтобус", "Minivan / MPV", "Family Lounge"),
    PICKUP("Пикап", "Pickup Truck", "Heavy Duty 4x4"),
    TRUCK("Грузовик / Фура", "Semi-Truck / Heavy", "Long Haul Tractor"),
    BUS("Автобус", "Coach / City Bus", "Passenger Liner"),
    MOTORCYCLE("Мотоцикл", "Motorcycle", "Sport Naked")
}

data class SavedVehicleProfile(
    val id: String,
    val name: String,
    val subtitle: String,
    val bodyType: VehicleBodyType,
    val colorHex: Long
)

data class SpeedCurvePoint(
    val speedKmh: Int,
    val boostSteps: Int
)

object AppStrings {
    fun tr(ru: String, en: String): String =
        if (SettingsStore.appLanguage == "en") en else ru
}

object AppLog {
    private const val MAX_ENTRIES_SHORT = 250
    private const val MAX_ENTRIES_FULL = 1200

    val entries = mutableStateListOf<String>()
    var fullLogMode by mutableStateOf(true)
    var logRevision by mutableIntStateOf(0)

    private val fmtShort = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private val fmtFull = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())

    fun d(tag: String, msg: String) {
        if (!fullLogMode) return
        add("DBG", tag, msg)
        Log.d("SmartVolumePro[$tag]", msg)
    }

    fun i(tag: String, msg: String) {
        add("INFO", tag, msg)
        Log.i("SmartVolumePro[$tag]", msg)
    }

    fun w(tag: String, msg: String) {
        add("WARN", tag, msg)
        Log.w("SmartVolumePro[$tag]", msg)
    }

    fun e(tag: String, msg: String, tr: Throwable? = null) {
        val full = if (tr != null) {
            if (fullLogMode) {
                "$msg (${tr.javaClass.simpleName}: ${tr.message} | cause=${tr.cause?.message ?: "none"})"
            } else {
                "$msg (${tr.javaClass.simpleName}: ${tr.message})"
            }
        } else {
            msg
        }
        add("ERR", tag, full)
        Log.e("SmartVolumePro[$tag]", full, tr)
    }

    private fun add(level: String, tag: String, msg: String) {
        val ts = if (fullLogMode) fmtFull.format(Date()) else fmtShort.format(Date())
        val threadSuffix = if (fullLogMode) " {${Thread.currentThread().name}}" else ""
        val line = "$ts [$level/$tag]$threadSuffix $msg"
        val limit = if (fullLogMode) MAX_ENTRIES_FULL else MAX_ENTRIES_SHORT
        synchronized(entries) {
            while (entries.size >= limit) {
                entries.removeAt(0)
            }
            entries.add(line)
        }
        logRevision++
    }

    fun clear() {
        synchronized(entries) { entries.clear() }
        logRevision++
    }

    fun exportText(): String = synchronized(entries) {
        val header = buildString {
            append("=== Smart Drive Suite Diagnostic Log ===\n")
            append("Mode: ${if (fullLogMode) "FULL (Detailed + ms)" else "SHORT"}\n")
            append("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Board=${Build.BOARD}, SDK=${Build.VERSION.SDK_INT})\n")
            append("HeadUnit=${HardwareInfo.isHeadUnit()}, Teyes/FYT=${HardwareInfo.isTeyesHeadUnit()}\n")
            append("Entries: ${entries.size}\n")
            append("========================================\n")
        }
        header + entries.joinToString("\n")
    }
}

object HardwareInfo {
    fun isHeadUnit(): Boolean {
        val brand = Build.BRAND.lowercase()
        val mfg = Build.MANUFACTURER.lowercase()
        val model = Build.MODEL.lowercase()
        val board = Build.BOARD.lowercase()
        val device = Build.DEVICE.lowercase()
        val product = Build.PRODUCT.lowercase()
        val hardware = Build.HARDWARE.lowercase()
        val fingerprint = Build.FINGERPRINT.lowercase()

        val huTokens = listOf(
            "fyt", "teyes", "syu", "uis7862", "ums512", "uis8581", "sp9853i",
            "topway", "ts10", "ts18", "ts7", "allwinner", "t3", "t5", "t8",
            "xyauto", "yt9216", "yt5760", "ac8227l", "ac8257", "mtk", "microntek",
            "rk3399", "rk3566", "rk3588", "px5", "px6", "px30", "car", "auto", "headunit", "dudu"
        )
        return huTokens.any { token ->
            brand.contains(token) ||
                mfg.contains(token) ||
                model.contains(token) ||
                board.contains(token) ||
                device.contains(token) ||
                product.contains(token) ||
                hardware.contains(token) ||
                fingerprint.contains(token)
        }
    }

    fun isTeyesHeadUnit(): Boolean {
        val all = "${Build.BRAND} ${Build.MANUFACTURER} ${Build.MODEL} ${Build.BOARD} ${Build.PRODUCT} ${Build.FINGERPRINT}".lowercase()
        return all.contains("teyes") || all.contains("fyt") || all.contains("syu") || all.contains("uis7862") || all.contains("dudu")
    }
}

object SettingsStore {
    private const val PREFS_NAME = "smart_volume_pro_prefs"

    var appLanguage by mutableStateOf("ru")
    var fullLogMode by mutableStateOf(true)
    var isEnabled by mutableStateOf(true)
    var isOverlayVisible by mutableStateOf(true)
    var overlayLocked by mutableStateOf(false)
    var showTrackTicker by mutableStateOf(true)
    var overlaySwipesEnabled by mutableStateOf(true)
    var overlayEdgeDrawerEnabled by mutableStateOf(true)
    var overlayAutoHideSeconds by mutableIntStateOf(5)

    var overlayOrientation by mutableStateOf(OverlayOrientation.HORIZONTAL)
    var overlaySnapAnchor by mutableStateOf<SnapAnchor?>(null)
    var overlayX by mutableIntStateOf(60)
    var overlayY by mutableIntStateOf(220)
    var overlayScale by mutableFloatStateOf(1.0f)
    var overlayAlpha by mutableFloatStateOf(0.92f)

    var activePreset by mutableStateOf(PresetMode.CITY)
    var screenOrientationMode by mutableStateOf(ScreenOrientationMode.AUTO)
    var speedSourceMode by mutableStateOf(SpeedSourceMode.HYBRID)
    var audioControlMethod by mutableStateOf(AudioControlMethod.NO_ROOT_AUTO)

    val resolvedAudioMethod: AudioControlMethod
        get() = when (audioControlMethod) {
            AudioControlMethod.NO_ROOT_AUTO,
            AudioControlMethod.AUTO,
            AudioControlMethod.UNIVERSAL_MULTI_PROBE -> {
                if (HardwareInfo.isTeyesHeadUnit()) AudioControlMethod.FYT_TEYES_MCU
                else if (HardwareInfo.isHeadUnit()) AudioControlMethod.ANDROID_ADJUST_STEP
                else AudioControlMethod.ANDROID_STREAM_MUSIC
            }
            else -> audioControlMethod
        }

    var learnedVolumeSource by mutableStateOf("")
    var learnedControlTransport by mutableStateOf("")
    var learnedFeedbackType by mutableStateOf("")
    var learnedFeedbackKey by mutableStateOf("")
    var learnedBroadcastExtra by mutableStateOf("")
    var learnedAndroidStream by mutableIntStateOf(3)
    var learnedScaleRatio by mutableFloatStateOf(1.0f)

    var baseVolume by mutableIntStateOf(10)
    var maxVolumeSteps by mutableIntStateOf(36)
    var currentDisplayVolume by mutableIntStateOf(10)
    var currentVolumeBoost by mutableIntStateOf(0)
    var isMuted by mutableStateOf(false)
    var smoothingSeconds by mutableIntStateOf(2)

    var safeStartEnabled by mutableStateOf(true)
    var safeStartVolume by mutableIntStateOf(12)
    var dynamicBassEnabled by mutableStateOf(false)
    var radarDuckingEnabled by mutableStateOf(false)

    val speedCurve = mutableStateListOf(
        SpeedCurvePoint(0, 0),
        SpeedCurvePoint(40, 2),
        SpeedCurvePoint(70, 5),
        SpeedCurvePoint(100, 8),
        SpeedCurvePoint(130, 11)
    )

    // Темы, обои и заставка
    var themeScheduleMode by mutableStateOf(ThemeScheduleMode.AUTO)
    var manualDarkTheme by mutableStateOf(true)
    var isNightTheme by mutableStateOf(true)
    var lastAmbientLux by mutableFloatStateOf(-1f)
    var hasAmbientLightSensor by mutableStateOf(false)

    var dashboardWallpaperMode by mutableStateOf(DashboardWallpaperMode.DEFAULT)
    var customWallpaperPath by mutableStateOf("")
    var liveWallpaperPreset by mutableStateOf(LiveWallpaperPreset.AURORA_WAVE)
    var wallpaperDimAlpha by mutableFloatStateOf(0.35f)

    var splashEnabled by mutableStateOf(true)
    var splashVisualStyle by mutableStateOf(SplashVisualStyle.NEON)

    // Гараж и автомобили
    val savedVehicles = mutableStateListOf(
        SavedVehicleProfile(
            id = "veh_default_1",
            name = "Smart Cruiser",
            subtitle = "Sport Sedan",
            bodyType = VehicleBodyType.SEDAN,
            colorHex = 0xFF38BDF8
        )
    )
    var activeVehicleId by mutableStateOf("veh_default_1")

    val activeVehicle: SavedVehicleProfile
        get() = savedVehicles.firstOrNull { it.id == activeVehicleId }
            ?: savedVehicles.firstOrNull()
            ?: SavedVehicleProfile(
                id = "veh_default_1",
                name = "Smart Cruiser",
                subtitle = "Sport Sedan",
                bodyType = VehicleBodyType.SEDAN,
                colorHex = 0xFF38BDF8
            )

    // Телеметрия, GPS, CAN, Wi-Fi и BT
    var currentSpeedKmh by mutableFloatStateOf(0f)
    var gpsSpeedKmh by mutableFloatStateOf(0f)
    var canSpeedKmh by mutableFloatStateOf(0f)
    var hasCanSpeedSignal by mutableStateOf(false)
    var lastCanUpdateMs by mutableLongStateOf(0L)
    var activeSpeedProvider by mutableStateOf("GPS")

    var lastLatitude by mutableFloatStateOf(0f)
    var lastLongitude by mutableFloatStateOf(0f)

    var isCarConnected by mutableStateOf(false)
    var autoParkingSaveEnabled by mutableStateOf(true)
    var carBluetoothName by mutableStateOf("")
    var targetCarBtAddress by mutableStateOf("")
    var parkedLat by mutableFloatStateOf(0f)
    var parkedLon by mutableFloatStateOf(0f)
    var parkedTimestampMs by mutableLongStateOf(0L)
    var parkedAddress by mutableStateOf("")

    var autoHotspotOnBt by mutableStateOf(false)
    var autoHotspotOnSpeed20 by mutableStateOf(false)
    var isHotspotActive by mutableStateOf(false)
    var splitAudioRoutingEnabled by mutableStateOf(false)
    var headUnitWatchdogEnabled by mutableStateOf(false)
    var autoStartOnBoot by mutableStateOf(true)

    // Голосовой ассистент и медиа
    var voiceAssistantEnabled by mutableStateOf(false)
    var voiceTtsFeedback by mutableStateOf(true)
    var voiceWakeWord by mutableStateOf("марчик")
    var isVoiceListeningActive by mutableStateOf(false)
    var currentTrackTitle by mutableStateOf("")
    var currentTrackArtist by mutableStateOf("")
    var isMediaPlaying by mutableStateOf(false)
    var playerCarouselEnabled by mutableStateOf(false)
    var playerCarouselPackages by mutableStateOf<List<String>>(emptyList())

    // PRO Безопасность и драйв-ассистенты
    var isProUnlocked by mutableStateOf(false)
    var testerForceProMode by mutableStateOf(false)
    var proPromoUntilMs by mutableLongStateOf(0L)
    var savedLicenseKey by mutableStateOf("")

    val isProActive: Boolean
        get() = testerForceProMode || isProUnlocked || (proPromoUntilMs > System.currentTimeMillis())

    var speedLimiterEnabled by mutableStateOf(false)
    var speedLimitKmh by mutableIntStateOf(60)
    var speedLimitOffsetKmh by mutableIntStateOf(15)

    var isValetModeActive by mutableStateOf(false)
    var valetPinCode by mutableStateOf("1234")
    var valetAnchorLat by mutableFloatStateOf(0f)
    var valetAnchorLon by mutableFloatStateOf(0f)

    var blackBoxEnabled by mutableStateOf(false)
    var inspectorRecorderEnabled by mutableStateOf(false)
    var isInspectorRecording by mutableStateOf(false)
    var antiSleepEnabled by mutableStateOf(false)
    var weatherIceAlertEnabled by mutableStateOf(false)
    var outdoorTempCelsius by mutableFloatStateOf(18f)
    var lastAlertBannerText by mutableStateOf("")

    // Якоря навигации
    var homeLat by mutableFloatStateOf(0f)
    var homeLon by mutableFloatStateOf(0f)
    var homeLabel by mutableStateOf("")
    var workLat by mutableFloatStateOf(0f)
    var workLon by mutableFloatStateOf(0f)
    var workLabel by mutableStateOf("")
    var navHudBannerText by mutableStateOf("")

    private var lightListenerRegistered = false

    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        appLanguage = p.getString("appLanguage", "ru") ?: "ru"
        fullLogMode = p.getBoolean("fullLogMode", true)
        AppLog.fullLogMode = fullLogMode

        isEnabled = p.getBoolean("isEnabled", true)
        isOverlayVisible = p.getBoolean("isOverlayVisible", true)
        overlayLocked = p.getBoolean("overlayLocked", false)
        showTrackTicker = p.getBoolean("showTrackTicker", true)
        overlaySwipesEnabled = p.getBoolean("overlaySwipesEnabled", true)
        overlayEdgeDrawerEnabled = p.getBoolean("overlayEdgeDrawerEnabled", true)
        overlayAutoHideSeconds = p.getInt("overlayAutoHideSeconds", 5).coerceIn(2, 30)

        overlayOrientation = runCatching {
            OverlayOrientation.valueOf(p.getString("overlayOrientation", "HORIZONTAL") ?: "HORIZONTAL")
        }.getOrDefault(OverlayOrientation.HORIZONTAL)

        val snapStr = p.getString("overlaySnapAnchor", null)
        overlaySnapAnchor = snapStr?.let { runCatching { SnapAnchor.valueOf(it) }.getOrNull() }
        overlayX = p.getInt("overlayX", 60)
        overlayY = p.getInt("overlayY", 220)
        overlayScale = p.getFloat("overlayScale", 1.0f).coerceIn(0.6f, 2.5f)
        overlayAlpha = p.getFloat("overlayAlpha", 0.92f).coerceIn(0.25f, 1.0f)

        activePreset = runCatching {
            PresetMode.valueOf(p.getString("activePreset", "CITY") ?: "CITY")
        }.getOrDefault(PresetMode.CITY)

        screenOrientationMode = runCatching {
            ScreenOrientationMode.valueOf(p.getString("screenOrientationMode", "AUTO") ?: "AUTO")
        }.getOrDefault(ScreenOrientationMode.AUTO)

        speedSourceMode = runCatching {
            SpeedSourceMode.valueOf(p.getString("speedSourceMode", "HYBRID") ?: "HYBRID")
        }.getOrDefault(SpeedSourceMode.HYBRID)

        audioControlMethod = runCatching {
            AudioControlMethod.valueOf(p.getString("audioControlMethod", "NO_ROOT_AUTO") ?: "NO_ROOT_AUTO")
        }.getOrDefault(AudioControlMethod.NO_ROOT_AUTO)

        learnedVolumeSource = p.getString("learnedVolumeSource", "") ?: ""
        learnedControlTransport = p.getString("learnedControlTransport", "") ?: ""
        learnedFeedbackType = p.getString("learnedFeedbackType", "") ?: ""
        learnedFeedbackKey = p.getString("learnedFeedbackKey", "") ?: ""
        learnedBroadcastExtra = p.getString("learnedBroadcastExtra", "") ?: ""
        learnedAndroidStream = p.getInt("learnedAndroidStream", 3)
        learnedScaleRatio = p.getFloat("learnedScaleRatio", 1.0f)

        maxVolumeSteps = p.getInt("maxVolumeSteps", if (HardwareInfo.isHeadUnit()) 36 else 15).coerceIn(10, 60)
        baseVolume = p.getInt("baseVolume", 10).coerceIn(0, maxVolumeSteps)
        currentDisplayVolume = p.getInt("currentDisplayVolume", baseVolume).coerceIn(0, maxVolumeSteps)
        smoothingSeconds = p.getInt("smoothingSeconds", 2).coerceIn(1, 6)

        safeStartEnabled = p.getBoolean("safeStartEnabled", true)
        safeStartVolume = p.getInt("safeStartVolume", 12).coerceIn(1, maxVolumeSteps)
        dynamicBassEnabled = p.getBoolean("dynamicBassEnabled", false)
        radarDuckingEnabled = p.getBoolean("radarDuckingEnabled", false)

        val curveJson = p.getString("speedCurveJson", null)
        if (!curveJson.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(curveJson)
                if (arr.length() >= 2) {
                    val loaded = mutableListOf<SpeedCurvePoint>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        loaded.add(
                            SpeedCurvePoint(
                                speedKmh = obj.getInt("s"),
                                boostSteps = obj.getInt("b")
                            )
                        )
                    }
                    speedCurve.clear()
                    speedCurve.addAll(loaded.sortedBy { it.speedKmh })
                }
            }
        }

        themeScheduleMode = runCatching {
            ThemeScheduleMode.valueOf(p.getString("themeScheduleMode", "AUTO") ?: "AUTO")
        }.getOrDefault(ThemeScheduleMode.AUTO)
        manualDarkTheme = p.getBoolean("manualDarkTheme", true)

        dashboardWallpaperMode = runCatching {
            DashboardWallpaperMode.valueOf(p.getString("dashboardWallpaperMode", "DEFAULT") ?: "DEFAULT")
        }.getOrDefault(DashboardWallpaperMode.DEFAULT)
        customWallpaperPath = p.getString("customWallpaperPath", "") ?: ""
        liveWallpaperPreset = runCatching {
            LiveWallpaperPreset.valueOf(p.getString("liveWallpaperPreset", "AURORA_WAVE") ?: "AURORA_WAVE")
        }.getOrDefault(LiveWallpaperPreset.AURORA_WAVE)
        wallpaperDimAlpha = p.getFloat("wallpaperDimAlpha", 0.35f).coerceIn(0f, 0.85f)

        splashEnabled = p.getBoolean("splashEnabled", true)
        val rawSplashStyle = p.getString("splashVisualStyle", "NEON") ?: "NEON"
        splashVisualStyle = if (rawSplashStyle == "GOOGLE_3D") {
            SplashVisualStyle.GOOGLE_3D
        } else {
            SplashVisualStyle.NEON
        }

        val vehiclesJson = p.getString("savedVehiclesJson", null)
        if (!vehiclesJson.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(vehiclesJson)
                if (arr.length() > 0) {
                    val list = mutableListOf<SavedVehicleProfile>()
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        list.add(
                            SavedVehicleProfile(
                                id = o.getString("id"),
                                name = o.getString("name"),
                                subtitle = o.optString("subtitle", ""),
                                bodyType = runCatching {
                                    VehicleBodyType.valueOf(o.getString("bodyType"))
                                }.getOrDefault(VehicleBodyType.SEDAN),
                                colorHex = o.optLong("colorHex", 0xFF38BDF8)
                            )
                        )
                    }
                    savedVehicles.clear()
                    savedVehicles.addAll(list)
                }
            }
        }
        activeVehicleId = p.getString("activeVehicleId", savedVehicles.firstOrNull()?.id ?: "veh_default_1")
            ?: "veh_default_1"

        autoParkingSaveEnabled = p.getBoolean("autoParkingSaveEnabled", true)
        carBluetoothName = p.getString("carBluetoothName", "") ?: ""
        targetCarBtAddress = p.getString("targetCarBtAddress", "") ?: ""
        parkedLat = p.getFloat("parkedLat", 0f)
        parkedLon = p.getFloat("parkedLon", 0f)
        parkedTimestampMs = p.getLong("parkedTimestampMs", 0L)
        parkedAddress = p.getString("parkedAddress", "") ?: ""

        autoHotspotOnBt = p.getBoolean("autoHotspotOnBt", false)
        autoHotspotOnSpeed20 = p.getBoolean("autoHotspotOnSpeed20", false)
        splitAudioRoutingEnabled = p.getBoolean("splitAudioRoutingEnabled", false)
        headUnitWatchdogEnabled = p.getBoolean("headUnitWatchdogEnabled", false)
        autoStartOnBoot = p.getBoolean("autoStartOnBoot", true)

        voiceAssistantEnabled = p.getBoolean("voiceAssistantEnabled", false)
        voiceTtsFeedback = p.getBoolean("voiceTtsFeedback", true)
        voiceWakeWord = p.getString("voiceWakeWord", "марчик") ?: "марчик"
        playerCarouselEnabled = p.getBoolean("playerCarouselEnabled", false)
        val pkgsRaw = p.getString("playerCarouselPackages", "") ?: ""
        playerCarouselPackages = if (pkgsRaw.isBlank()) emptyList() else pkgsRaw.split("|").filter { it.isNotBlank() }

        isProUnlocked = p.getBoolean("isProUnlocked", false)
        testerForceProMode = p.getBoolean("testerForceProMode", false)
        proPromoUntilMs = p.getLong("proPromoUntilMs", 0L)
        savedLicenseKey = p.getString("savedLicenseKey", "") ?: ""

        speedLimiterEnabled = p.getBoolean("speedLimiterEnabled", false)
        speedLimitKmh = p.getInt("speedLimitKmh", 60)
        speedLimitOffsetKmh = p.getInt("speedLimitOffsetKmh", 15).coerceIn(0, 40)

        isValetModeActive = p.getBoolean("isValetModeActive", false)
        valetPinCode = p.getString("valetPinCode", "1234") ?: "1234"
        valetAnchorLat = p.getFloat("valetAnchorLat", 0f)
        valetAnchorLon = p.getFloat("valetAnchorLon", 0f)

        blackBoxEnabled = p.getBoolean("blackBoxEnabled", false)
        inspectorRecorderEnabled = p.getBoolean("inspectorRecorderEnabled", false)
        antiSleepEnabled = p.getBoolean("antiSleepEnabled", false)
        weatherIceAlertEnabled = p.getBoolean("weatherIceAlertEnabled", false)

        homeLat = p.getFloat("homeLat", 0f)
        homeLon = p.getFloat("homeLon", 0f)
        homeLabel = p.getString("homeLabel", "") ?: ""
        workLat = p.getFloat("workLat", 0f)
        workLon = p.getFloat("workLon", 0f)
        workLabel = p.getString("workLabel", "") ?: ""

        resolveIsNight(context)
    }

    fun save(context: Context) {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val curveArr = JSONArray().apply {
            speedCurve.forEach { pt ->
                put(JSONObject().apply {
                    put("s", pt.speedKmh)
                    put("b", pt.boostSteps)
                })
            }
        }
        val vehArr = JSONArray().apply {
            savedVehicles.forEach { v ->
                put(JSONObject().apply {
                    put("id", v.id)
                    put("name", v.name)
                    put("subtitle", v.subtitle)
                    put("bodyType", v.bodyType.name)
                    put("colorHex", v.colorHex)
                })
            }
        }

        p.edit()
            .putString("appLanguage", appLanguage)
            .putBoolean("fullLogMode", fullLogMode)
            .putBoolean("isEnabled", isEnabled)
            .putBoolean("isOverlayVisible", isOverlayVisible)
            .putBoolean("overlayLocked", overlayLocked)
            .putBoolean("showTrackTicker", showTrackTicker)
            .putBoolean("overlaySwipesEnabled", overlaySwipesEnabled)
            .putBoolean("overlayEdgeDrawerEnabled", overlayEdgeDrawerEnabled)
            .putInt("overlayAutoHideSeconds", overlayAutoHideSeconds)
            .putString("overlayOrientation", overlayOrientation.name)
            .putString("overlaySnapAnchor", overlaySnapAnchor?.name)
            .putInt("overlayX", overlayX)
            .putInt("overlayY", overlayY)
            .putFloat("overlayScale", overlayScale)
            .putFloat("overlayAlpha", overlayAlpha)
            .putString("activePreset", activePreset.name)
            .putString("screenOrientationMode", screenOrientationMode.name)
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
            .putInt("maxVolumeSteps", maxVolumeSteps)
            .putInt("currentDisplayVolume", currentDisplayVolume)
            .putInt("smoothingSeconds", smoothingSeconds)
            .putBoolean("safeStartEnabled", safeStartEnabled)
            .putInt("safeStartVolume", safeStartVolume)
            .putBoolean("dynamicBassEnabled", dynamicBassEnabled)
            .putBoolean("radarDuckingEnabled", radarDuckingEnabled)
            .putString("speedCurveJson", curveArr.toString())
            .putString("themeScheduleMode", themeScheduleMode.name)
            .putBoolean("manualDarkTheme", manualDarkTheme)
            .putString("dashboardWallpaperMode", dashboardWallpaperMode.name)
            .putString("customWallpaperPath", customWallpaperPath)
            .putString("liveWallpaperPreset", liveWallpaperPreset.name)
            .putFloat("wallpaperDimAlpha", wallpaperDimAlpha)
            .putBoolean("splashEnabled", splashEnabled)
            .putString("splashVisualStyle", splashVisualStyle.name)
            .putString("savedVehiclesJson", vehArr.toString())
            .putString("activeVehicleId", activeVehicleId)
            .putBoolean("autoParkingSaveEnabled", autoParkingSaveEnabled)
            .putString("carBluetoothName", carBluetoothName)
            .putString("targetCarBtAddress", targetCarBtAddress)
            .putFloat("parkedLat", parkedLat)
            .putFloat("parkedLon", parkedLon)
            .putLong("parkedTimestampMs", parkedTimestampMs)
            .putString("parkedAddress", parkedAddress)
            .putBoolean("autoHotspotOnBt", autoHotspotOnBt)
            .putBoolean("autoHotspotOnSpeed20", autoHotspotOnSpeed20)
            .putBoolean("splitAudioRoutingEnabled", splitAudioRoutingEnabled)
            .putBoolean("headUnitWatchdogEnabled", headUnitWatchdogEnabled)
            .putBoolean("autoStartOnBoot", autoStartOnBoot)
            .putBoolean("voiceAssistantEnabled", voiceAssistantEnabled)
            .putBoolean("voiceTtsFeedback", voiceTtsFeedback)
            .putString("voiceWakeWord", voiceWakeWord)
            .putBoolean("playerCarouselEnabled", playerCarouselEnabled)
            .putString("playerCarouselPackages", playerCarouselPackages.joinToString("|"))
            .putBoolean("isProUnlocked", isProUnlocked)
            .putBoolean("testerForceProMode", testerForceProMode)
            .putLong("proPromoUntilMs", proPromoUntilMs)
            .putString("savedLicenseKey", savedLicenseKey)
            .putBoolean("speedLimiterEnabled", speedLimiterEnabled)
            .putInt("speedLimitKmh", speedLimitKmh)
            .putInt("speedLimitOffsetKmh", speedLimitOffsetKmh)
            .putBoolean("isValetModeActive", isValetModeActive)
            .putString("valetPinCode", valetPinCode)
            .putFloat("valetAnchorLat", valetAnchorLat)
            .putFloat("valetAnchorLon", valetAnchorLon)
            .putBoolean("blackBoxEnabled", blackBoxEnabled)
            .putBoolean("inspectorRecorderEnabled", inspectorRecorderEnabled)
            .putBoolean("antiSleepEnabled", antiSleepEnabled)
            .putBoolean("weatherIceAlertEnabled", weatherIceAlertEnabled)
            .putFloat("homeLat", homeLat)
            .putFloat("homeLon", homeLon)
            .putString("homeLabel", homeLabel)
            .putFloat("workLat", workLat)
            .putFloat("workLon", workLon)
            .putString("workLabel", workLabel)
            .apply()
    }

    fun applyPreset(mode: PresetMode) {
        activePreset = mode
        if (mode == PresetMode.CUSTOM) return
        val pts = when (mode) {
            PresetMode.QUIET -> listOf(
                SpeedCurvePoint(0, 0),
                SpeedCurvePoint(50, 1),
                SpeedCurvePoint(80, 3),
                SpeedCurvePoint(110, 5),
                SpeedCurvePoint(140, 7)
            )
            PresetMode.HIGHWAY -> listOf(
                SpeedCurvePoint(0, 0),
                SpeedCurvePoint(40, 3),
                SpeedCurvePoint(70, 7),
                SpeedCurvePoint(100, 11),
                SpeedCurvePoint(130, 15)
            )
            else -> listOf(
                SpeedCurvePoint(0, 0),
                SpeedCurvePoint(40, 2),
                SpeedCurvePoint(70, 5),
                SpeedCurvePoint(100, 8),
                SpeedCurvePoint(130, 11)
            )
        }
        speedCurve.clear()
        speedCurve.addAll(pts)
    }

    fun computeBoostForSpeed(speedKmh: Float): Int {
        if (speedCurve.isEmpty()) return 0
        val sorted = speedCurve.sortedBy { it.speedKmh }
        if (speedKmh <= sorted.first().speedKmh) return sorted.first().boostSteps
        if (speedKmh >= sorted.last().speedKmh) return sorted.last().boostSteps
        for (i in 0 until sorted.size - 1) {
            val a = sorted[i]
            val b = sorted[i + 1]
            if (speedKmh >= a.speedKmh && speedKmh <= b.speedKmh) {
                val span = (b.speedKmh - a.speedKmh).coerceAtLeast(1)
                val t = (speedKmh - a.speedKmh) / span.toFloat()
                return (a.boostSteps + (b.boostSteps - a.boostSteps) * t).toInt()
            }
        }
        return 0
    }

    fun resolveAssistantDisplayName(): String {
        val raw = voiceWakeWord.trim().ifEmpty { "марчик" }
        return raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
    }

    fun startAmbientLightSensor(context: Context) {
        if (lightListenerRegistered) return
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_LIGHT) ?: return
        hasAmbientLightSensor = true
        lightListenerRegistered = true
        sm.registerListener(
            object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent?) {
                    val lux = event?.values?.firstOrNull() ?: return
                    lastAmbientLux = lux
                    if (themeScheduleMode == ThemeScheduleMode.AUTO) {
                        isNightTheme = lux < 18f
                    }
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            },
            sensor,
            SensorManager.SENSOR_DELAY_NORMAL
        )
    }

    fun resolveIsNight(context: Context): Boolean {
        val result = when (themeScheduleMode) {
            ThemeScheduleMode.MANUAL -> manualDarkTheme
            ThemeScheduleMode.BY_TIME -> {
                val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                h < 7 || h >= 20
            }
            ThemeScheduleMode.BY_SUN -> {
                if (lastLatitude != 0f || lastLongitude != 0f) {
                    isNightBySun(lastLatitude.toDouble(), lastLongitude.toDouble())
                } else {
                    val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                    h < 7 || h >= 20
                }
            }
            ThemeScheduleMode.AUTO -> {
                when {
                    hasAmbientLightSensor && lastAmbientLux >= 0f -> lastAmbientLux < 18f
                    lastLatitude != 0f || lastLongitude != 0f -> isNightBySun(lastLatitude.toDouble(), lastLongitude.toDouble())
                    else -> {
                        val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                        if (uiMode == Configuration.UI_MODE_NIGHT_YES) true
                        else if (uiMode == Configuration.UI_MODE_NIGHT_NO) false
                        else {
                            val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                            h < 7 || h >= 20
                        }
                    }
                }
            }
        }
        isNightTheme = result
        return result
    }

    private fun isNightBySun(lat: Double, lon: Double): Boolean {
        return runCatching {
            val cal = Calendar.getInstance()
            val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
            val tzOffsetHours = cal.timeZone.getOffset(cal.timeInMillis) / 3600000.0
            val decl = 23.44 * sin((2.0 * PI / 365.0) * (dayOfYear - 81))
            val latRad = Math.toRadians(lat)
            val declRad = Math.toRadians(decl)
            val cosOmega = (cos(Math.toRadians(90.833)) - sin(latRad) * sin(declRad)) / (cos(latRad) * cos(declRad))
            if (cosOmega <= -1.0) return false
            if (cosOmega >= 1.0) return true
            val omegaHours = Math.toDegrees(acos(max(-1.0, min(1.0, cosOmega)))) / 15.0
            val solarNoon = 12.0 - (lon / 15.0) + tzOffsetHours
            val sunrise = solarNoon - omegaHours
            val sunset = solarNoon + omegaHours
            val nowHours = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0
            nowHours < sunrise || nowHours >= sunset
        }.getOrElse {
            val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            h < 7 || h >= 20
        }
    }
}
