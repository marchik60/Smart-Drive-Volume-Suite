package com.smartvolume.pro.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Calendar
import kotlin.math.*

enum class AudioControlMethod {
    AUTO,
    ANDROID_STANDARD,
    FYT_DUDU_MCU,
    ACCESSIBILITY_KEY,
    BROADCAST_UNIVERSAL
}

enum class SpeedSourceMode {
    HYBRID,
    GPS_ONLY,
    CAN_ONLY
}

enum class PresetMode {
    QUIET,
    CITY,
    HIGHWAY,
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

enum class AppLanguage {
    AUTO,
    RU,
    EN
}

object SettingsStore {
    private const val PREFS_NAME = "smart_drive_suite_prefs"

    // Основные настройки автогромкости
    var isEnabled by mutableStateOf(true)
    var autoStartOnBoot by mutableStateOf(true)
    var activePreset by mutableStateOf(PresetMode.CITY)
    var speedStep1 by mutableIntStateOf(30)
    var boostStep1 by mutableIntStateOf(1)
    var speedStep2 by mutableIntStateOf(60)
    var boostStep2 by mutableIntStateOf(3)
    var speedStep3 by mutableIntStateOf(90)
    var boostStep3 by mutableIntStateOf(5)
    var smoothingSeconds by mutableIntStateOf(2)
    var speedCalibrationPercent by mutableIntStateOf(0)

    // Текущее состояние звука и скорости
    var baseVolume by mutableIntStateOf(6)
    var currentVolumeBoost by mutableIntStateOf(0)
    var maxVolumeSteps by mutableIntStateOf(36)
    var isMuted by mutableStateOf(false)
    var volumeBeforeMute by mutableIntStateOf(6)

    var currentSpeedKmh by mutableFloatStateOf(0f)
    var activeSpeedSource by mutableStateOf("ПОИСК")
    var speedSourceMode by mutableStateOf(SpeedSourceMode.HYBRID)
    var audioControlMethod by mutableStateOf(AudioControlMethod.AUTO)

    // Безопасность и светофор
    var safeStartEnabled by mutableStateOf(true)
    var safeStartVolume by mutableIntStateOf(10)
    var trafficLightMuteEnabled by mutableStateOf(false)

    // Окно управления (оверлей)
    var overlayEnabled by mutableStateOf(false)
    var overlayOrientation by mutableStateOf(OverlayOrientation.VERTICAL)
    var overlayScale by mutableFloatStateOf(1.0f)
    var overlayAlpha by mutableFloatStateOf(0.92f)
    var overlaySwipesEnabled by mutableStateOf(true)
    var overlayPinned by mutableStateOf(false)
    var overlaySnapAnchor by mutableStateOf<SnapAnchor?>(null)
    var overlayX by mutableIntStateOf(40)
    var overlayY by mutableIntStateOf(180)

    // Голосовой помощник
    var voiceAssistantEnabled by mutableStateOf(false)
    var wakeWord by mutableStateOf("марчик")
    var voiceRequireWakeWord by mutableStateOf(true)
    var voiceEngineStatus by mutableStateOf("Выключен")
    var lastVoiceHeard by mutableStateOf("")

    // Смартфон и Bluetooth
    var autoHotspotOnBt by mutableStateOf(false)
    var autoHotspotOnSpeed20 by mutableStateOf(false)
    var splitAudioRoutingEnabled by mutableStateOf(false)
    var carBluetoothName by mutableStateOf("")
    var isCarConnected by mutableStateOf(false)
    var isHotspotActive by mutableStateOf(false)

    // GPS и парковка
    var lastLatitude by mutableStateOf<Double?>(null)
    var lastLongitude by mutableStateOf<Double?>(null)
    var connectedSatellites by mutableIntStateOf(0)
    var parkedLat by mutableStateOf<Double?>(null)
    var parkedLon by mutableStateOf<Double?>(null)
    var parkedTime by mutableStateOf("")

    // Тема, экран и язык
    var themeScheduleMode by mutableStateOf(ThemeScheduleMode.BY_TIME)
    var manualDarkTheme by mutableStateOf(true)
    var isNightActive by mutableStateOf(true)
    var screenOrientationMode by mutableStateOf(ScreenOrientationMode.AUTO)
    var appLanguage by mutableStateOf(AppLanguage.AUTO)

    fun applyPreset(preset: PresetMode) {
        activePreset = preset
        when (preset) {
            PresetMode.QUIET -> {
                speedStep1 = 40; boostStep1 = 1
                speedStep2 = 70; boostStep2 = 2
                speedStep3 = 100; boostStep3 = 3
            }
            PresetMode.CITY -> {
                speedStep1 = 30; boostStep1 = 1
                speedStep2 = 60; boostStep2 = 3
                speedStep3 = 90; boostStep3 = 5
            }
            PresetMode.HIGHWAY -> {
                speedStep1 = 30; boostStep1 = 2
                speedStep2 = 60; boostStep2 = 4
                speedStep3 = 90; boostStep3 = 7
            }
            PresetMode.CUSTOM -> { }
        }
    }

    fun calculateTargetBoost(speedKmh: Float): Int {
        return when {
            speedKmh < speedStep1 -> 0
            speedKmh < speedStep2 -> boostStep1
            speedKmh < speedStep3 -> boostStep2
            else -> boostStep3
        }
    }

    fun resolveIsNight(context: Context): Boolean {
        return when (themeScheduleMode) {
            ThemeScheduleMode.MANUAL -> manualDarkTheme
            ThemeScheduleMode.BY_TIME -> {
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                hour < 7 || hour >= 20
            }
            ThemeScheduleMode.BY_SUN -> {
                val lat = lastLatitude
                val lon = lastLongitude
                if (lat == null || lon == null) {
                    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                    hour < 7 || hour >= 20
                } else {
                    isSunBelowHorizon(lat, lon)
                }
            }
        }
    }

    private fun isSunBelowHorizon(lat: Double, lon: Double): Boolean {
        val cal = Calendar.getInstance()
        val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
        val hourDecimal = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0
        val declination = 23.44 * sin(Math.toRadians((360.0 / 365.0) * (dayOfYear - 81)))
        val latRad = Math.toRadians(lat)
        val decRad = Math.toRadians(declination)
        val cosOmega = (-tan(latRad) * tan(decRad)).coerceIn(-1.0, 1.0)
        val omegaHours = Math.toDegrees(acos(cosOmega)) / 15.0
        val tzOffset = cal.timeZone.getOffset(cal.timeInMillis) / 3600000.0
        val solarNoon = 12.0 + tzOffset - (lon / 15.0)
        val sunrise = solarNoon - omegaHours
        val sunset = solarNoon + omegaHours
        return hourDecimal < sunrise || hourDecimal >= sunset
    }

    fun save(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            putBoolean("isEnabled", isEnabled)
            putBoolean("autoStartOnBoot", autoStartOnBoot)
            putString("activePreset", activePreset.name)
            putInt("speedStep1", speedStep1)
            putInt("boostStep1", boostStep1)
            putInt("speedStep2", speedStep2)
            putInt("boostStep2", boostStep2)
            putInt("speedStep3", speedStep3)
            putInt("boostStep3", boostStep3)
            putInt("smoothingSeconds", smoothingSeconds)
            putInt("speedCalibrationPercent", speedCalibrationPercent)
            putInt("baseVolume", baseVolume)
            putInt("maxVolumeSteps", maxVolumeSteps)
            putBoolean("isMuted", isMuted)
            putInt("volumeBeforeMute", volumeBeforeMute)
            putString("speedSourceMode", speedSourceMode.name)
            putString("audioControlMethod", audioControlMethod.name)
            putBoolean("safeStartEnabled", safeStartEnabled)
            putInt("safeStartVolume", safeStartVolume)
            putBoolean("trafficLightMuteEnabled", trafficLightMuteEnabled)
            putBoolean("overlayEnabled", overlayEnabled)
            putString("overlayOrientation", overlayOrientation.name)
            putFloat("overlayScale", overlayScale)
            putFloat("overlayAlpha", overlayAlpha)
            putBoolean("overlaySwipesEnabled", overlaySwipesEnabled)
            putBoolean("overlayPinned", overlayPinned)
            putString("overlaySnapAnchor", overlaySnapAnchor?.name ?: "")
            putInt("overlayX", overlayX)
            putInt("overlayY", overlayY)
            putBoolean("voiceAssistantEnabled", voiceAssistantEnabled)
            putString("wakeWord", wakeWord)
            putBoolean("voiceRequireWakeWord", voiceRequireWakeWord)
            putBoolean("autoHotspotOnBt", autoHotspotOnBt)
            putBoolean("autoHotspotOnSpeed20", autoHotspotOnSpeed20)
            putBoolean("splitAudioRoutingEnabled", splitAudioRoutingEnabled)
            putString("carBluetoothName", carBluetoothName)
            putString("parkedLat", parkedLat?.toString() ?: "")
            putString("parkedLon", parkedLon?.toString() ?: "")
            putString("parkedTime", parkedTime)
            putString("themeScheduleMode", themeScheduleMode.name)
            putBoolean("manualDarkTheme", manualDarkTheme)
            putString("screenOrientationMode", screenOrientationMode.name)
            putString("appLanguage", appLanguage.name)
            apply()
        }
    }

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        isEnabled = prefs.getBoolean("isEnabled", true)
        autoStartOnBoot = prefs.getBoolean("autoStartOnBoot", true)
        activePreset = runCatching { PresetMode.valueOf(prefs.getString("activePreset", PresetMode.CITY.name)!!) }.getOrDefault(PresetMode.CITY)
        speedStep1 = prefs.getInt("speedStep1", 30)
        boostStep1 = prefs.getInt("boostStep1", 1)
        speedStep2 = prefs.getInt("speedStep2", 60)
        boostStep2 = prefs.getInt("boostStep2", 3)
        speedStep3 = prefs.getInt("speedStep3", 90)
        boostStep3 = prefs.getInt("boostStep3", 5)
        smoothingSeconds = prefs.getInt("smoothingSeconds", 2)
        speedCalibrationPercent = prefs.getInt("speedCalibrationPercent", 0)
        baseVolume = prefs.getInt("baseVolume", 6)
        maxVolumeSteps = prefs.getInt("maxVolumeSteps", 36)
        isMuted = prefs.getBoolean("isMuted", false)
        volumeBeforeMute = prefs.getInt("volumeBeforeMute", 6)
        speedSourceMode = runCatching { SpeedSourceMode.valueOf(prefs.getString("speedSourceMode", SpeedSourceMode.HYBRID.name)!!) }.getOrDefault(SpeedSourceMode.HYBRID)
        audioControlMethod = runCatching { AudioControlMethod.valueOf(prefs.getString("audioControlMethod", AudioControlMethod.AUTO.name)!!) }.getOrDefault(AudioControlMethod.AUTO)
        safeStartEnabled = prefs.getBoolean("safeStartEnabled", true)
        safeStartVolume = prefs.getInt("safeStartVolume", 10)
        trafficLightMuteEnabled = prefs.getBoolean("trafficLightMuteEnabled", false)
        overlayEnabled = prefs.getBoolean("overlayEnabled", false)
        overlayOrientation = runCatching { OverlayOrientation.valueOf(prefs.getString("overlayOrientation", OverlayOrientation.VERTICAL.name)!!) }.getOrDefault(OverlayOrientation.VERTICAL)
        overlayScale = prefs.getFloat("overlayScale", 1.0f)
        overlayAlpha = prefs.getFloat("overlayAlpha", 0.92f)
        overlaySwipesEnabled = prefs.getBoolean("overlaySwipesEnabled", true)
        overlayPinned = prefs.getBoolean("overlayPinned", false)
        val anchorStr = prefs.getString("overlaySnapAnchor", "") ?: ""
        overlaySnapAnchor = if (anchorStr.isNotEmpty()) runCatching { SnapAnchor.valueOf(anchorStr) }.getOrNull() else null
        overlayX = prefs.getInt("overlayX", 40)
        overlayY = prefs.getInt("overlayY", 180)
        voiceAssistantEnabled = prefs.getBoolean("voiceAssistantEnabled", false)
        wakeWord = prefs.getString("wakeWord", "марчик") ?: "марчик"
        voiceRequireWakeWord = prefs.getBoolean("voiceRequireWakeWord", true)
        autoHotspotOnBt = prefs.getBoolean("autoHotspotOnBt", false)
        autoHotspotOnSpeed20 = prefs.getBoolean("autoHotspotOnSpeed20", false)
        splitAudioRoutingEnabled = prefs.getBoolean("splitAudioRoutingEnabled", false)
        carBluetoothName = prefs.getString("carBluetoothName", "") ?: ""
        parkedLat = prefs.getString("parkedLat", "")?.toDoubleOrNull()
        parkedLon = prefs.getString("parkedLon", "")?.toDoubleOrNull()
        parkedTime = prefs.getString("parkedTime", "") ?: ""
        themeScheduleMode = runCatching { ThemeScheduleMode.valueOf(prefs.getString("themeScheduleMode", ThemeScheduleMode.BY_TIME.name)!!) }.getOrDefault(ThemeScheduleMode.BY_TIME)
        manualDarkTheme = prefs.getBoolean("manualDarkTheme", true)
        screenOrientationMode = runCatching { ScreenOrientationMode.valueOf(prefs.getString("screenOrientationMode", ScreenOrientationMode.AUTO.name)!!) }.getOrDefault(ScreenOrientationMode.AUTO)
        appLanguage = runCatching { AppLanguage.valueOf(prefs.getString("appLanguage", AppLanguage.AUTO.name)!!) }.getOrDefault(AppLanguage.AUTO)
        isNightActive = resolveIsNight(context)
    }
}
