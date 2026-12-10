package com.smartvolume.pro.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.sin
import kotlin.math.tan

enum class AppLanguage { AUTO, RU, EN }
enum class VoiceLanguage { SYSTEM, RU, EN }
enum class PresetMode { CITY, HIGHWAY, QUIET, CUSTOM }
enum class SpeedSourceMode { HYBRID, GPS_ONLY, CAN_ONLY }
enum class OverlayOrientation { VERTICAL, HORIZONTAL }
enum class SnapAnchor { LEFT, CENTER_V, RIGHT, TOP, CENTER_H, BOTTOM }
enum class ThemeScheduleMode { BY_TIME, BY_SUN, MANUAL }
enum class ScreenOrientationMode { AUTO, LANDSCAPE, PORTRAIT }
enum class AudioControlMethod {
    AUTO,
    FYT_TEYES_MCU,
    TOPWAY_TW,
    QF_ALLWINNER,
    MTK_MICRONTEK,
    ANDROID_STREAM_MUSIC,
    ANDROID_ADJUST_STEP,
    ROOT_SERVICE_AUDIO
}

data class NavAnchorPoint(
    val name: String,
    val lat: Double,
    val lon: Double
)

data class DriverGeoNote(
    val text: String,
    val timestamp: String,
    val lat: Double?,
    val lon: Double?
)

object SettingsStore {
    private const val PREFS_NAME = "smart_drive_suite_prefs"
    private val diskWriter = Executors.newSingleThreadExecutor()

    // --- Статус лицензии и режим тестировщика ---
    var licensedPlan by mutableStateOf(LicensePlan.FREE)
    var savedLicenseKey by mutableStateOf("")
    var testerForceProMode by mutableStateOf(false)

    val isProActive: Boolean
        get() = testerForceProMode || licensedPlan != LicensePlan.FREE

    // --- Звук (FREE) ---
    var isEnabled by mutableStateOf(true)
    var appLanguage by mutableStateOf(AppLanguage.AUTO)
    var audioControlMethod by mutableStateOf(AudioControlMethod.AUTO)

    val resolvedAudioMethod: AudioControlMethod
        get() = if (audioControlMethod == AudioControlMethod.AUTO) {
            if (HardwareInfo.isHeadUnit()) AudioControlMethod.FYT_TEYES_MCU else AudioControlMethod.ANDROID_STREAM_MUSIC
        } else {
            audioControlMethod
        }

    val resolvedUseMcuAudio: Boolean
        get() = when (resolvedAudioMethod) {
            AudioControlMethod.FYT_TEYES_MCU,
            AudioControlMethod.TOPWAY_TW,
            AudioControlMethod.QF_ALLWINNER,
            AudioControlMethod.MTK_MICRONTEK -> true
            AudioControlMethod.AUTO,
            AudioControlMethod.ANDROID_STREAM_MUSIC,
            AudioControlMethod.ANDROID_ADJUST_STEP,
            AudioControlMethod.ROOT_SERVICE_AUDIO -> false
        }

    var baseVolume by mutableIntStateOf(12)
    var currentDisplayVolume by mutableIntStateOf(12)
    var currentVolumeBoost by mutableIntStateOf(0)
    var maxVolumeSteps by mutableIntStateOf(36)
    var isMuted by mutableStateOf(false)

    var currentSpeedKmh by mutableFloatStateOf(0f)
    var activeSpeedSource by mutableStateOf("ПОИСК")
    var connectedSatellites by mutableIntStateOf(0)
    var speedSourceMode by mutableStateOf(SpeedSourceMode.HYBRID)

    var activePreset by mutableStateOf(PresetMode.CITY)
    var speedStep1 by mutableIntStateOf(40)
    var boostStep1 by mutableIntStateOf(2)
    var speedStep2 by mutableIntStateOf(75)
    var boostStep2 by mutableIntStateOf(5)
    var speedStep3 by mutableIntStateOf(110)
    var boostStep3 by mutableIntStateOf(8)

    // --- Звук (PRO) ---
    var smoothingSeconds by mutableIntStateOf(2)
    var speedCalibrationPercent by mutableIntStateOf(0)
    var safeStartEnabled by mutableStateOf(true)
    var safeStartVolume by mutableIntStateOf(10)
    var dynamicBassEnabled by mutableStateOf(false)
    var radarDuckingEnabled by mutableStateOf(false)

    val isSafeStartActive: Boolean get() = isProActive && safeStartEnabled
    val isDynamicBassActive: Boolean get() = isProActive && dynamicBassEnabled
    val isRadarDuckingActive: Boolean get() = isProActive && radarDuckingEnabled

    // --- Окно управления (FREE + PRO) ---
    var overlayEnabled by mutableStateOf(false)
    var overlayOrientation by mutableStateOf(OverlayOrientation.VERTICAL)
    var overlayScale by mutableFloatStateOf(1.0f)
    var overlayAlpha by mutableFloatStateOf(0.92f)
    var overlayIconSizeDp by mutableIntStateOf(34)
    var overlayIconSpacingDp by mutableIntStateOf(4)
    var overlaySwipesEnabled by mutableStateOf(true)
    var overlayPinned by mutableStateOf(false)
    var overlaySnapAnchor by mutableStateOf<SnapAnchor?>(SnapAnchor.RIGHT)
    var overlayX by mutableIntStateOf(24)
    var overlayY by mutableIntStateOf(220)
    var overlayTrackMarqueeEnabled by mutableStateOf(true)
    var currentTrackMarqueeText by mutableStateOf("")

    val isOverlaySwipesActive: Boolean get() = isProActive && overlaySwipesEnabled
    val isOverlayTrackMarqueeActive: Boolean get() = isProActive && overlayTrackMarqueeEnabled

    // --- Голосовой помощник ---
    var voiceAssistantEnabled by mutableStateOf(true)
    var voiceLanguage by mutableStateOf(VoiceLanguage.SYSTEM)
    val voiceRequireWakeWord: Boolean get() = true
    var wakeWord by mutableStateOf("марчик")
    var voiceEngineStatus by mutableStateOf("Инициализация...")
    var lastVoiceHeard by mutableStateOf("")
    var onlineAssistantEnabled by mutableStateOf(false)
    var playerCarouselEnabled by mutableStateOf(false)

    val isOnlineAssistantActive: Boolean get() = isProActive && onlineAssistantEnabled
    val isPlayerCarouselActive: Boolean get() = isProActive && playerCarouselEnabled

    val navAnchors = mutableStateListOf<NavAnchorPoint>()
    val geoNotes = mutableStateListOf<DriverGeoNote>()

    // --- Вольтаж бортовой сети ---
    var voltageMonitorEnabled by mutableStateOf(true)
    var currentVoltageVolts by mutableFloatStateOf(0f)
    var activeVoltageSource by mutableStateOf("")

    // --- Авто и Wi-Fi ---
    var autoParkingSaveEnabled by mutableStateOf(true)
    var autoHotspotOnBt by mutableStateOf(false)
    var autoHotspotOnSpeed20 by mutableStateOf(false)
    var splitAudioRoutingEnabled by mutableStateOf(false)
    var headUnitWatchdogEnabled by mutableStateOf(false)
    var carBluetoothName by mutableStateOf("")
    var targetCarBtAddress by mutableStateOf("")
    var isCarConnected by mutableStateOf(false)
    var isHotspotActive by mutableStateOf(false)
    var hotspotStatusText by mutableStateOf("Готов к управлению")

    val isAutoHotspotOnBtActive: Boolean get() = isProActive && autoHotspotOnBt
    val isAutoHotspotOnSpeed20Active: Boolean get() = isProActive && autoHotspotOnSpeed20
    val isSplitAudioRoutingActive: Boolean get() = isProActive && splitAudioRoutingEnabled
    val isHeadUnitWatchdogActive: Boolean get() = isProActive && headUnitWatchdogEnabled

    // --- Безопасность и контроль (PRO) ---
    var speedLimiterEnabled by mutableStateOf(false)
    var speedLimitKmh by mutableIntStateOf(60)
    var blackBoxEnabled by mutableStateOf(false)
    var antiSleepEnabled by mutableStateOf(false)
    var weatherIceAlertEnabled by mutableStateOf(false)
    var isWeatherIceAlertActive by mutableStateOf(false)
    var weatherWarningText by mutableStateOf("")

    var valetModeEnabled by mutableStateOf(false)
    var valetPinCode by mutableStateOf("1234")
    var valetAnchorLat by mutableStateOf<Double?>(null)
    var valetAnchorLon by mutableStateOf<Double?>(null)

    var inspectorRecorderEnabled by mutableStateOf(false)
    var isInspectorRecordingNow by mutableStateOf(false)
    var playingInspectorRecordPath by mutableStateOf<String?>(null)
    var inspectorRecordsVersion by mutableIntStateOf(0)
    var lastInspectorRecordPath by mutableStateOf("")

    val isSpeedLimiterActive: Boolean get() = isProActive && speedLimiterEnabled
    val isBlackBoxActive: Boolean get() = isProActive && blackBoxEnabled
    val isAntiSleepActive: Boolean get() = isProActive && antiSleepEnabled
    val isValetModeActive: Boolean get() = isProActive && valetModeEnabled
    val isInspectorRecorderActive: Boolean get() = isProActive && inspectorRecorderEnabled

    // --- Парковка и система ---
    var lastLatitude by mutableStateOf<Double?>(null)
    var lastLongitude by mutableStateOf<Double?>(null)
    var parkedLat by mutableStateOf<Double?>(null)
    var parkedLon by mutableStateOf<Double?>(null)
    var parkedTime by mutableStateOf("")
    var lastParkingStatusText by mutableStateOf("")

    var themeScheduleMode by mutableStateOf(ThemeScheduleMode.BY_TIME)
    var manualDarkTheme by mutableStateOf(true)
    var isNightActive by mutableStateOf(true)
    var screenOrientationMode by mutableStateOf(ScreenOrientationMode.AUTO)
    var autoStartOnBoot by mutableStateOf(true)

    fun parseAudioControlMethod(raw: String?): AudioControlMethod {
        return when (raw?.trim()) {
            "FYT_MCU" -> AudioControlMethod.FYT_TEYES_MCU
            "STANDARD_STREAM" -> AudioControlMethod.ANDROID_STREAM_MUSIC
            null, "" -> AudioControlMethod.AUTO
            else -> runCatching { AudioControlMethod.valueOf(raw.trim()) }.getOrDefault(AudioControlMethod.AUTO)
        }
    }

    fun applyPreset(mode: PresetMode) {
        activePreset = mode
        when (mode) {
            PresetMode.CITY -> {
                speedStep1 = 35; boostStep1 = 2
                speedStep2 = 65; boostStep2 = 4
                speedStep3 = 95; boostStep3 = 7
            }
            PresetMode.HIGHWAY -> {
                speedStep1 = 50; boostStep1 = 2
                speedStep2 = 90; boostStep2 = 6
                speedStep3 = 130; boostStep3 = 10
            }
            PresetMode.QUIET -> {
                speedStep1 = 45; boostStep1 = 1
                speedStep2 = 80; boostStep2 = 3
                speedStep3 = 120; boostStep3 = 5
            }
            PresetMode.CUSTOM -> Unit
        }
    }

    fun calculateTargetBoost(speedKmh: Float): Int {
        return when {
            speedKmh >= speedStep3 -> boostStep3
            speedKmh >= speedStep2 -> boostStep2
            speedKmh >= speedStep1 -> boostStep1
            else -> 0
        }
    }

    fun resolveVoiceLocaleTag(): String {
        return when (voiceLanguage) {
            VoiceLanguage.RU -> "ru-RU"
            VoiceLanguage.EN -> "en-US"
            VoiceLanguage.SYSTEM -> {
                val lang = Locale.getDefault().language.lowercase(Locale.ROOT)
                if (lang == "ru") "ru-RU" else "en-US"
            }
        }
    }

    fun resolveIsNight(context: Context): Boolean {
        val result = when (themeScheduleMode) {
            ThemeScheduleMode.MANUAL -> manualDarkTheme
            ThemeScheduleMode.BY_TIME -> {
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                hour >= 20 || hour < 7
            }
            ThemeScheduleMode.BY_SUN -> {
                val lat = lastLatitude
                val lon = lastLongitude
                if (lat != null && lon != null) {
                    isSunBelowHorizon(lat, lon)
                } else {
                    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                    hour >= 20 || hour < 7
                }
            }
        }
        isNightActive = result
        return result
    }

    private fun isSunBelowHorizon(lat: Double, lon: Double): Boolean {
        return try {
            val cal = Calendar.getInstance()
            val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
            val hourDecimal = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0
            val decl = 23.44 * sin((2.0 * PI / 365.0) * (dayOfYear - 81))
            val latRad = Math.toRadians(lat)
            val declRad = Math.toRadians(decl)
            val cosH = -tan(latRad) * tan(declRad)
            if (cosH > 1.0) return true
            if (cosH < -1.0) return false
            val halfDayHours = Math.toDegrees(acos(cosH)) / 15.0
            val tzOffset = cal.timeZone.getOffset(cal.timeInMillis) / 3_600_000.0
            val solarNoon = 12.0 + tzOffset - (lon / 15.0)
            val sunrise = solarNoon - halfDayHours
            val sunset = solarNoon + halfDayHours
            hourDecimal < sunrise || hourDecimal > sunset
        } catch (_: Exception) {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            hour >= 20 || hour < 7
        }
    }

    fun load(context: Context) {
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        ProLicenseManager.loadLicenseState(context)

        audioControlMethod = parseAudioControlMethod(sp.getString("audioControlMethod", "AUTO"))

        isEnabled = sp.getBoolean("isEnabled", true)
        appLanguage = runCatching { AppLanguage.valueOf(sp.getString("appLanguage", "AUTO")!!) }.getOrDefault(AppLanguage.AUTO)
        baseVolume = sp.getInt("baseVolume", 12)
        currentDisplayVolume = baseVolume
        speedSourceMode = runCatching { SpeedSourceMode.valueOf(sp.getString("speedSourceMode", "HYBRID")!!) }.getOrDefault(SpeedSourceMode.HYBRID)
        activePreset = runCatching { PresetMode.valueOf(sp.getString("activePreset", "CITY")!!) }.getOrDefault(PresetMode.CITY)

        speedStep1 = sp.getInt("speedStep1", 40)
        boostStep1 = sp.getInt("boostStep1", 2)
        speedStep2 = sp.getInt("speedStep2", 75)
        boostStep2 = sp.getInt("boostStep2", 5)
        speedStep3 = sp.getInt("speedStep3", 110)
        boostStep3 = sp.getInt("boostStep3", 8)

        smoothingSeconds = sp.getInt("smoothingSeconds", 2)
        speedCalibrationPercent = sp.getInt("speedCalibrationPercent", 0)
        safeStartEnabled = sp.getBoolean("safeStartEnabled", true)
        safeStartVolume = sp.getInt("safeStartVolume", 10)
        dynamicBassEnabled = sp.getBoolean("dynamicBassEnabled", false)
        radarDuckingEnabled = sp.getBoolean("radarDuckingEnabled", false)

        overlayEnabled = sp.getBoolean("overlayEnabled", false)
        overlayOrientation = runCatching { OverlayOrientation.valueOf(sp.getString("overlayOrientation", "VERTICAL")!!) }.getOrDefault(OverlayOrientation.VERTICAL)
        overlayScale = sp.getFloat("overlayScale", 1.0f)
        overlayAlpha = sp.getFloat("overlayAlpha", 0.92f)
        overlayIconSizeDp = sp.getInt("overlayIconSizeDp", 34).coerceIn(22, 64)
        overlayIconSpacingDp = sp.getInt("overlayIconSpacingDp", 4).coerceIn(0, 24)
        overlaySwipesEnabled = sp.getBoolean("overlaySwipesEnabled", true)
        overlayPinned = sp.getBoolean("overlayPinned", false)
        val anchorStr = sp.getString("overlaySnapAnchor", "RIGHT")
        overlaySnapAnchor = if (anchorStr.isNullOrBlank()) null else runCatching { SnapAnchor.valueOf(anchorStr) }.getOrNull()
        overlayX = sp.getInt("overlayX", 24)
        overlayY = sp.getInt("overlayY", 220)
        overlayTrackMarqueeEnabled = sp.getBoolean("overlayTrackMarqueeEnabled", true)

        voiceAssistantEnabled = sp.getBoolean("voiceAssistantEnabled", true)
        voiceLanguage = runCatching { VoiceLanguage.valueOf(sp.getString("voiceLanguage", "SYSTEM")!!) }.getOrDefault(VoiceLanguage.SYSTEM)
        wakeWord = sp.getString("wakeWord", "марчик")?.ifBlank { "марчик" } ?: "марчик"
        onlineAssistantEnabled = sp.getBoolean("onlineAssistantEnabled", false)
        playerCarouselEnabled = sp.getBoolean("playerCarouselEnabled", false)

        voltageMonitorEnabled = sp.getBoolean("voltageMonitorEnabled", true)

        autoParkingSaveEnabled = sp.getBoolean("autoParkingSaveEnabled", true)
        autoHotspotOnBt = sp.getBoolean("autoHotspotOnBt", false)
        autoHotspotOnSpeed20 = sp.getBoolean("autoHotspotOnSpeed20", false)
        splitAudioRoutingEnabled = sp.getBoolean("splitAudioRoutingEnabled", false)
        headUnitWatchdogEnabled = sp.getBoolean("headUnitWatchdogEnabled", false)
        carBluetoothName = sp.getString("carBluetoothName", "") ?: ""
        targetCarBtAddress = sp.getString("targetCarBtAddress", "") ?: ""

        speedLimiterEnabled = sp.getBoolean("speedLimiterEnabled", false)
        speedLimitKmh = sp.getInt("speedLimitKmh", 60)
        blackBoxEnabled = sp.getBoolean("blackBoxEnabled", false)
        antiSleepEnabled = sp.getBoolean("antiSleepEnabled", false)
        weatherIceAlertEnabled = sp.getBoolean("weatherIceAlertEnabled", false)
        valetPinCode = sp.getString("valetPinCode", "1234") ?: "1234"
        inspectorRecorderEnabled = sp.getBoolean("inspectorRecorderEnabled", false)

        if (sp.contains("parkedLat") && sp.contains("parkedLon")) {
            parkedLat = Double.fromBits(sp.getLong("parkedLat", 0L))
            parkedLon = Double.fromBits(sp.getLong("parkedLon", 0L))
            parkedTime = sp.getString("parkedTime", "") ?: ""
        } else {
            parkedLat = null
            parkedLon = null
            parkedTime = ""
        }

        navAnchors.clear()
        runCatching {
            val arr = JSONArray(sp.getString("navAnchorsJson", "[]"))
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                navAnchors.add(NavAnchorPoint(obj.getString("name"), obj.getDouble("lat"), obj.getDouble("lon")))
            }
        }

        geoNotes.clear()
        runCatching {
            val arr = JSONArray(sp.getString("geoNotesJson", "[]"))
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val lat = if (obj.has("lat")) obj.getDouble("lat") else null
                val lon = if (obj.has("lon")) obj.getDouble("lon") else null
                geoNotes.add(DriverGeoNote(obj.getString("text"), obj.getString("timestamp"), lat, lon))
            }
        }

        themeScheduleMode = runCatching { ThemeScheduleMode.valueOf(sp.getString("themeScheduleMode", "BY_TIME")!!) }.getOrDefault(ThemeScheduleMode.BY_TIME)
        manualDarkTheme = sp.getBoolean("manualDarkTheme", true)
        screenOrientationMode = runCatching { ScreenOrientationMode.valueOf(sp.getString("screenOrientationMode", "AUTO")!!) }.getOrDefault(ScreenOrientationMode.AUTO)
        autoStartOnBoot = sp.getBoolean("autoStartOnBoot", true)
        resolveIsNight(context)
    }

    fun save(context: Context) {
        val appCtx = context.applicationContext
        resolveIsNight(appCtx)

        val snapEnabled = isEnabled
        val snapLang = appLanguage.name
        val snapAudioMethod = audioControlMethod.name
        val snapBaseVol = baseVolume
        val snapSrcMode = speedSourceMode.name
        val snapPreset = activePreset.name
        val s1 = speedStep1; val b1 = boostStep1
        val s2 = speedStep2; val b2 = boostStep2
        val s3 = speedStep3; val b3 = boostStep3
        val snapSmooth = smoothingSeconds
        val snapCalib = speedCalibrationPercent
        val snapSafeEn = safeStartEnabled
        val snapSafeVol = safeStartVolume
        val snapBass = dynamicBassEnabled
        val snapRadar = radarDuckingEnabled

        val snapOvEn = overlayEnabled
        val snapOvOri = overlayOrientation.name
        val snapOvScale = overlayScale
        val snapOvAlpha = overlayAlpha
        val snapOvIconSize = overlayIconSizeDp
        val snapOvIconSpacing = overlayIconSpacingDp
        val snapOvSwipes = overlaySwipesEnabled
        val snapOvPinned = overlayPinned
        val snapOvAnchor = overlaySnapAnchor?.name ?: ""
        val snapOvX = overlayX
        val snapOvY = overlayY
        val snapMarquee = overlayTrackMarqueeEnabled

        val snapVoiceEn = voiceAssistantEnabled
        val snapVoiceLang = voiceLanguage.name
        val snapWakeWord = wakeWord.ifBlank { "марчик" }
        val snapOnline = onlineAssistantEnabled
        val snapCarousel = playerCarouselEnabled

        val snapVoltageEn = voltageMonitorEnabled

        val snapAutoPark = autoParkingSaveEnabled
        val snapHsBt = autoHotspotOnBt
        val snapHs20 = autoHotspotOnSpeed20
        val snapSplit = splitAudioRoutingEnabled
        val snapWatchdog = headUnitWatchdogEnabled
        val snapBtName = carBluetoothName
        val snapBtAddr = targetCarBtAddress

        val snapLimiter = speedLimiterEnabled
        val snapLimitKmh = speedLimitKmh
        val snapBlackBox = blackBoxEnabled
        val snapAntiSleep = antiSleepEnabled
        val snapWeather = weatherIceAlertEnabled
        val snapValetPin = valetPinCode
        val snapRecorder = inspectorRecorderEnabled

        val snapPLat = parkedLat
        val snapPLon = parkedLon
        val snapPTime = parkedTime
        val snapTheme = themeScheduleMode.name
        val snapDark = manualDarkTheme
        val snapScreenOri = screenOrientationMode.name
        val snapBoot = autoStartOnBoot

        val anchorsSnapshot = JSONArray().apply {
            navAnchors.forEach { a ->
                put(JSONObject().apply {
                    put("name", a.name); put("lat", a.lat); put("lon", a.lon)
                })
            }
        }.toString()

        val notesSnapshot = JSONArray().apply {
            geoNotes.forEach { n ->
                put(JSONObject().apply {
                    put("text", n.text); put("timestamp", n.timestamp)
                    if (n.lat != null) put("lat", n.lat)
                    if (n.lon != null) put("lon", n.lon)
                })
            }
        }.toString()

        diskWriter.execute {
            runCatching {
                val sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                sp.edit().apply {
                    putBoolean("isEnabled", snapEnabled)
                    putString("appLanguage", snapLang)
                    putString("audioControlMethod", snapAudioMethod)
                    putInt("baseVolume", snapBaseVol)
                    putString("speedSourceMode", snapSrcMode)
                    putString("activePreset", snapPreset)
                    putInt("speedStep1", s1)
                    putInt("boostStep1", b1)
                    putInt("speedStep2", s2)
                    putInt("boostStep2", b2)
                    putInt("speedStep3", s3)
                    putInt("boostStep3", b3)
                    putInt("smoothingSeconds", snapSmooth)
                    putInt("speedCalibrationPercent", snapCalib)
                    putBoolean("safeStartEnabled", snapSafeEn)
                    putInt("safeStartVolume", snapSafeVol)
                    putBoolean("dynamicBassEnabled", snapBass)
                    putBoolean("radarDuckingEnabled", snapRadar)

                    putBoolean("overlayEnabled", snapOvEn)
                    putString("overlayOrientation", snapOvOri)
                    putFloat("overlayScale", snapOvScale)
                    putFloat("overlayAlpha", snapOvAlpha)
                    putInt("overlayIconSizeDp", snapOvIconSize)
                    putInt("overlayIconSpacingDp", snapOvIconSpacing)
                    putBoolean("overlaySwipesEnabled", snapOvSwipes)
                    putBoolean("overlayPinned", snapOvPinned)
                    putString("overlaySnapAnchor", snapOvAnchor)
                    putInt("overlayX", snapOvX)
                    putInt("overlayY", snapOvY)
                    putBoolean("overlayTrackMarqueeEnabled", snapMarquee)

                    putBoolean("voiceAssistantEnabled", snapVoiceEn)
                    putString("voiceLanguage", snapVoiceLang)
                    putString("wakeWord", snapWakeWord)
                    putBoolean("onlineAssistantEnabled", snapOnline)
                    putBoolean("playerCarouselEnabled", snapCarousel)

                    putBoolean("voltageMonitorEnabled", snapVoltageEn)

                    putBoolean("autoParkingSaveEnabled", snapAutoPark)
                    putBoolean("autoHotspotOnBt", snapHsBt)
                    putBoolean("autoHotspotOnSpeed20", snapHs20)
                    putBoolean("splitAudioRoutingEnabled", snapSplit)
                    putBoolean("headUnitWatchdogEnabled", snapWatchdog)
                    putString("carBluetoothName", snapBtName)
                    putString("targetCarBtAddress", snapBtAddr)

                    putBoolean("speedLimiterEnabled", snapLimiter)
                    putInt("speedLimitKmh", snapLimitKmh)
                    putBoolean("blackBoxEnabled", snapBlackBox)
                    putBoolean("antiSleepEnabled", snapAntiSleep)
                    putBoolean("weatherIceAlertEnabled", snapWeather)
                    putString("valetPinCode", snapValetPin)
                    putBoolean("inspectorRecorderEnabled", snapRecorder)

                    if (snapPLat != null && snapPLon != null) {
                        putLong("parkedLat", snapPLat.toBits())
                        putLong("parkedLon", snapPLon.toBits())
                        putString("parkedTime", snapPTime)
                    } else {
                        remove("parkedLat")
                        remove("parkedLon")
                        remove("parkedTime")
                    }

                    putString("navAnchorsJson", anchorsSnapshot)
                    putString("geoNotesJson", notesSnapshot)
                    putString("themeScheduleMode", snapTheme)
                    putBoolean("manualDarkTheme", snapDark)
                    putString("screenOrientationMode", snapScreenOri)
                    putBoolean("autoStartOnBoot", snapBoot)
                }.commit()
            }
        }
    }
}
