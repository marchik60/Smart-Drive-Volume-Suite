package com.smartvolume.pro.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Calendar
import java.util.Locale
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class PresetMode {
    CITY,
    HIGHWAY,
    QUIET,
    CUSTOM
}

enum class OverlayOrientation {
    VERTICAL,
    HORIZONTAL
}

enum class SnapAnchor {
    LEFT,
    CENTER_V,
    RIGHT,
    TOP,
    CENTER_H,
    BOTTOM
}

enum class AppLanguage {
    AUTO,
    RU,
    EN
}

enum class VoiceLanguage {
    SYSTEM,
    RU,
    EN
}

enum class SpeedSourceMode {
    HYBRID,
    GPS_ONLY,
    CAN_ONLY
}

enum class ThemeScheduleMode {
    MANUAL,
    BY_TIME,
    BY_SUN
}

enum class ScreenOrientationMode {
    AUTO,
    LANDSCAPE,
    PORTRAIT
}

enum class AudioControlMethod {
    AUTO,
    STREAM_MUSIC,
    FYT_MCU,
    HEAD_UNIT_HYBRID,
    ANDROID_STREAM
}

object SettingsStore {

    private const val PREFS_NAME = "smart_drive_suite_prefs"

    // Основные параметры громкости
    var isEnabled by mutableStateOf(true)
    var autoStartOnBoot by mutableStateOf(true)
    var baseVolume by mutableIntStateOf(8)
    var currentVolumeBoost by mutableIntStateOf(0)
    var maxVolumeSteps by mutableIntStateOf(36)
    var isMuted by mutableStateOf(false)
    var audioControlMethod by mutableStateOf(AudioControlMethod.AUTO)

    // Кривая зависимости громкости от скорости
    var activePreset by mutableStateOf(PresetMode.CITY)
    var speedStep1 by mutableIntStateOf(40)
    var boostStep1 by mutableIntStateOf(2)
    var speedStep2 by mutableIntStateOf(80)
    var boostStep2 by mutableIntStateOf(5)
    var speedStep3 by mutableIntStateOf(120)
    var boostStep3 by mutableIntStateOf(8)
    var smoothingSeconds by mutableIntStateOf(2)
    var speedCalibrationPercent by mutableIntStateOf(0)
    var safeStartEnabled by mutableStateOf(true)
    var safeStartVolume by mutableIntStateOf(10)
    var trafficLightMuteEnabled by mutableStateOf(false)

    // Телеметрия, GPS и парковка
    var currentSpeedKmh by mutableFloatStateOf(0f)
    var activeSpeedSource by mutableStateOf("GPS")
    var speedSourceMode by mutableStateOf(SpeedSourceMode.HYBRID)
    var connectedSatellites by mutableIntStateOf(0)
    var lastLatitude by mutableStateOf<Double?>(null)
    var lastLongitude by mutableStateOf<Double?>(null)
    var parkedLat by mutableStateOf<Double?>(null)
    var parkedLon by mutableStateOf<Double?>(null)
    var parkedTime by mutableStateOf("")
    var lastParkingStatusText by mutableStateOf("")

    // Плавающее окно управления (оверлей)
    var overlayEnabled by mutableStateOf(true)
    var overlayOrientation by mutableStateOf(OverlayOrientation.VERTICAL)
    var overlayScale by mutableFloatStateOf(1.0f)
    var overlayAlpha by mutableFloatStateOf(0.92f)
    var overlaySwipesEnabled by mutableStateOf(true)
    var overlaySnapAnchor by mutableStateOf<SnapAnchor?>(SnapAnchor.LEFT)
    var overlayPinned by mutableStateOf(false)
    var overlayX by mutableIntStateOf(0)
    var overlayY by mutableIntStateOf(200)

    // Голосовой помощник
    var voiceAssistantEnabled by mutableStateOf(true)
    var voiceLanguage by mutableStateOf(VoiceLanguage.SYSTEM)
    var wakeWord by mutableStateOf("марчик")
    var voiceRequireWakeWord by mutableStateOf(true)
    var voiceEngineStatus by mutableStateOf("Инициализация...")
    var lastVoiceHeard by mutableStateOf("")

    // Автоматизация смартфона и раздача Wi-Fi
    var autoHotspotOnBt by mutableStateOf(false)
    var autoHotspotOnSpeed20 by mutableStateOf(false)
    var splitAudioRoutingEnabled by mutableStateOf(false)
    var hotspotStatusText by mutableStateOf("Ожидание Bluetooth")
    var targetCarBtAddress by mutableStateOf("")
    var carBluetoothName by mutableStateOf("")
    var isCarConnected by mutableStateOf(false)
    var isHotspotActive by mutableStateOf(false)
    var triggerHotspotToggle by mutableStateOf(false)

    // Интерфейс, язык, тема и ориентация
    var appLanguage by mutableStateOf(AppLanguage.AUTO)
    var themeScheduleMode by mutableStateOf(ThemeScheduleMode.BY_TIME)
    var manualDarkTheme by mutableStateOf(true)
    var screenOrientationMode by mutableStateOf(ScreenOrientationMode.AUTO)

    val isNightActive: Boolean
        get() = resolveIsNight()

    fun resolveVoiceLocaleTag(): String {
        return when (voiceLanguage) {
            VoiceLanguage.SYSTEM -> {
                val sysTag = Locale.getDefault().toLanguageTag()
                if (sysTag.isNullOrBlank() || sysTag == "und") "ru-RU" else sysTag
            }
            VoiceLanguage.RU -> "ru-RU"
            VoiceLanguage.EN -> "en-US"
        }
    }

    fun resolveIsNight(): Boolean {
        return when (themeScheduleMode) {
            ThemeScheduleMode.MANUAL -> manualDarkTheme
            ThemeScheduleMode.BY_TIME -> {
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                hour < 7 || hour >= 20
            }
            ThemeScheduleMode.BY_SUN -> isSunBelowHorizon()
        }
    }

    fun resolveIsNight(ignoredParam: Any?): Boolean = resolveIsNight()

    fun applyPreset(mode: PresetMode) {
        activePreset = mode
        when (mode) {
            PresetMode.CITY -> {
                speedStep1 = 35; boostStep1 = 2
                speedStep2 = 65; boostStep2 = 4
                speedStep3 = 95; boostStep3 = 6
            }
            PresetMode.HIGHWAY -> {
                speedStep1 = 50; boostStep1 = 2
                speedStep2 = 90; boostStep2 = 5
                speedStep3 = 130; boostStep3 = 9
            }
            PresetMode.QUIET -> {
                speedStep1 = 45; boostStep1 = 1
                speedStep2 = 85; boostStep2 = 3
                speedStep3 = 125; boostStep3 = 5
            }
            PresetMode.CUSTOM -> Unit
        }
    }

    fun calculateTargetBoost(speedKmh: Float): Int {
        if (!isEnabled || speedKmh <= 2f) return 0

        val s1 = speedStep1.toFloat().coerceAtLeast(5f)
        val s2 = speedStep2.toFloat().coerceAtLeast(s1 + 5f)
        val s3 = speedStep3.toFloat().coerceAtLeast(s2 + 5f)

        val boostFloat = when {
            speedKmh <= s1 -> (speedKmh / s1) * boostStep1
            speedKmh <= s2 -> boostStep1 + ((speedKmh - s1) / (s2 - s1)) * (boostStep2 - boostStep1)
            speedKmh <= s3 -> boostStep2 + ((speedKmh - s2) / (s3 - s2)) * (boostStep3 - boostStep2)
            else -> boostStep3.toFloat()
        }
        return boostFloat.roundToInt()
    }

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        isEnabled = prefs.getBoolean("isEnabled", true)
        autoStartOnBoot = prefs.getBoolean("autoStartOnBoot", true)
        baseVolume = prefs.getInt("baseVolume", 8)
        maxVolumeSteps = prefs.getInt("maxVolumeSteps", 36)
        isMuted = prefs.getBoolean("isMuted", false)

        activePreset = runCatching {
            PresetMode.valueOf(prefs.getString("activePreset", PresetMode.CITY.name)!!)
        }.getOrDefault(PresetMode.CITY)

        speedStep1 = prefs.getInt("speedStep1", 40)
        boostStep1 = prefs.getInt("boostStep1", 2)
        speedStep2 = prefs.getInt("speedStep2", 80)
        boostStep2 = prefs.getInt("boostStep2", 5)
        speedStep3 = prefs.getInt("speedStep3", 120)
        boostStep3 = prefs.getInt("boostStep3", 8)
        smoothingSeconds = prefs.getInt("smoothingSeconds", 2)
        speedCalibrationPercent = prefs.getInt("speedCalibrationPercent", 0)
        safeStartEnabled = prefs.getBoolean("safeStartEnabled", true)
        safeStartVolume = prefs.getInt("safeStartVolume", 10)
        trafficLightMuteEnabled = prefs.getBoolean("trafficLightMuteEnabled", false)

        speedSourceMode = runCatching {
            SpeedSourceMode.valueOf(prefs.getString("speedSourceMode", SpeedSourceMode.HYBRID.name)!!)
        }.getOrDefault(SpeedSourceMode.HYBRID)

        if (prefs.contains("parkedLat") && prefs.contains("parkedLon")) {
            parkedLat = Double.fromBits(prefs.getLong("parkedLat", 0L))
            parkedLon = Double.fromBits(prefs.getLong("parkedLon", 0L))
            parkedTime = prefs.getString("parkedTime", "") ?: ""
        }

        overlayEnabled = prefs.getBoolean("overlayEnabled", true)
        overlayOrientation = runCatching {
            OverlayOrientation.valueOf(prefs.getString("overlayOrientation", OverlayOrientation.VERTICAL.name)!!)
        }.getOrDefault(OverlayOrientation.VERTICAL)
        overlayScale = prefs.getFloat("overlayScale", 1.0f)
        overlayAlpha = prefs.getFloat("overlayAlpha", 0.92f)
        overlaySwipesEnabled = prefs.getBoolean("overlaySwipesEnabled", true)
        overlayPinned = prefs.getBoolean("overlayPinned", false)
        overlayX = prefs.getInt("overlayX", 0)
        overlayY = prefs.getInt("overlayY", 200)
        val anchorStr = prefs.getString("overlaySnapAnchor", SnapAnchor.LEFT.name)
        overlaySnapAnchor = if (anchorStr.isNullOrBlank()) null else runCatching {
            SnapAnchor.valueOf(anchorStr)
        }.getOrNull()

        voiceAssistantEnabled = prefs.getBoolean("voiceAssistantEnabled", true)
        voiceLanguage = runCatching {
            VoiceLanguage.valueOf(prefs.getString("voiceLanguage", VoiceLanguage.SYSTEM.name)!!)
        }.getOrDefault(VoiceLanguage.SYSTEM)
        wakeWord = prefs.getString("wakeWord", "марчик") ?: "марчик"
        voiceRequireWakeWord = prefs.getBoolean("voiceRequireWakeWord", true)

        autoHotspotOnBt = prefs.getBoolean("autoHotspotOnBt", false)
        autoHotspotOnSpeed20 = prefs.getBoolean("autoHotspotOnSpeed20", false)
        splitAudioRoutingEnabled = prefs.getBoolean("splitAudioRoutingEnabled", false)
        targetCarBtAddress = prefs.getString("targetCarBtAddress", "") ?: ""
        carBluetoothName = prefs.getString("carBluetoothName", "") ?: ""

        appLanguage = runCatching {
            AppLanguage.valueOf(prefs.getString("appLanguage", AppLanguage.AUTO.name)!!)
        }.getOrDefault(AppLanguage.AUTO)

        themeScheduleMode = runCatching {
            ThemeScheduleMode.valueOf(prefs.getString("themeScheduleMode", ThemeScheduleMode.BY_TIME.name)!!)
        }.getOrDefault(ThemeScheduleMode.BY_TIME)

        manualDarkTheme = prefs.getBoolean("manualDarkTheme", true)

        screenOrientationMode = runCatching {
            ScreenOrientationMode.valueOf(prefs.getString("screenOrientationMode", ScreenOrientationMode.AUTO.name)!!)
        }.getOrDefault(ScreenOrientationMode.AUTO)
    }

    fun save(context: Context) {
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        editor.putBoolean("isEnabled", isEnabled)
        editor.putBoolean("autoStartOnBoot", autoStartOnBoot)
        editor.putInt("baseVolume", baseVolume)
        editor.putInt("maxVolumeSteps", maxVolumeSteps)
        editor.putBoolean("isMuted", isMuted)
        editor.putString("activePreset", activePreset.name)

        editor.putInt("speedStep1", speedStep1)
        editor.putInt("boostStep1", boostStep1)
        editor.putInt("speedStep2", speedStep2)
        editor.putInt("boostStep2", boostStep2)
        editor.putInt("speedStep3", speedStep3)
        editor.putInt("boostStep3", boostStep3)
        editor.putInt("smoothingSeconds", smoothingSeconds)
        editor.putInt("speedCalibrationPercent", speedCalibrationPercent)
        editor.putBoolean("safeStartEnabled", safeStartEnabled)
        editor.putInt("safeStartVolume", safeStartVolume)
        editor.putBoolean("trafficLightMuteEnabled", trafficLightMuteEnabled)

        editor.putString("speedSourceMode", speedSourceMode.name)
        val pLat = parkedLat
        val pLon = parkedLon
        if (pLat != null && pLon != null) {
            editor.putLong("parkedLat", pLat.toBits())
            editor.putLong("parkedLon", pLon.toBits())
            editor.putString("parkedTime", parkedTime)
        }

        editor.putBoolean("overlayEnabled", overlayEnabled)
        editor.putString("overlayOrientation", overlayOrientation.name)
        editor.putFloat("overlayScale", overlayScale)
        editor.putFloat("overlayAlpha", overlayAlpha)
        editor.putBoolean("overlaySwipesEnabled", overlaySwipesEnabled)
        editor.putBoolean("overlayPinned", overlayPinned)
        editor.putInt("overlayX", overlayX)
        editor.putInt("overlayY", overlayY)
        editor.putString("overlaySnapAnchor", overlaySnapAnchor?.name ?: "")

        editor.putBoolean("voiceAssistantEnabled", voiceAssistantEnabled)
        editor.putString("voiceLanguage", voiceLanguage.name)
        editor.putString("wakeWord", wakeWord)
        editor.putBoolean("voiceRequireWakeWord", voiceRequireWakeWord)

        editor.putBoolean("autoHotspotOnBt", autoHotspotOnBt)
        editor.putBoolean("autoHotspotOnSpeed20", autoHotspotOnSpeed20)
        editor.putBoolean("splitAudioRoutingEnabled", splitAudioRoutingEnabled)
        editor.putString("targetCarBtAddress", targetCarBtAddress)
        editor.putString("carBluetoothName", carBluetoothName)

        editor.putString("appLanguage", appLanguage.name)
        editor.putString("themeScheduleMode", themeScheduleMode.name)
        editor.putBoolean("manualDarkTheme", manualDarkTheme)
        editor.putString("screenOrientationMode", screenOrientationMode.name)
        editor.apply()
    }

    private fun isSunBelowHorizon(): Boolean {
        val lat = lastLatitude
        val lon = lastLongitude
        val cal = Calendar.getInstance()
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        if (lat == null || lon == null) {
            return hour < 7 || hour >= 20
        }
        return try {
            val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
            val decl = Math.toRadians(23.44 * sin(Math.toRadians((360.0 / 365.0) * (dayOfYear - 81))))
            val latRad = Math.toRadians(lat)
            val cosH = (cos(Math.toRadians(90.833)) - sin(latRad) * sin(decl)) / (cos(latRad) * cos(decl))
            if (cosH > 1.0) return true
            if (cosH < -1.0) return false
            val haHours = Math.toDegrees(acos(cosH)) / 15.0
            val tzOffsetHours = cal.timeZone.getOffset(cal.timeInMillis) / 3_600_000.0
            val solarNoon = 12.0 + tzOffsetHours - (lon / 15.0)
            val sunrise = solarNoon - haHours
            val sunset = solarNoon + haHours
            val currentDecimalHour = hour + cal.get(Calendar.MINUTE) / 60.0
            currentDecimalHour < sunrise || currentDecimalHour >= sunset
        } catch (_: Exception) {
            hour < 7 || hour >= 20
        }
    }
}
