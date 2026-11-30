package com.smartvolume.pro.data

import android.content.Context
import android.content.res.Configuration
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Calendar

enum class DayNightAutoMode(val title: String) {
    MANUAL("Вручную"),
    SYSTEM("По фарам / Яркости / GPS"),
    SCHEDULE("По времени (07:00 / 20:00)")
}

enum class SpeedSourceMode(val title: String) {
    HYBRID("Гибрид (GPS + CAN)"),
    GPS_ONLY("Только GPS"),
    CAN_ONLY("Только CAN (FYT/DUDU)")
}

enum class ScreenOverrideMode(val title: String) {
    AUTO("Авто (по системе)"),
    FORCE_LANDSCAPE("Принудительно Горизонтальный"),
    FORCE_PORTRAIT("Принудительно Вертикальный (Tesla)")
}

enum class OverlayOrientation(val title: String) {
    VERTICAL("Вертикальная"),
    HORIZONTAL("Горизонтальная")
}

enum class SnapAnchor(val title: String) {
    LEFT("Влево"),
    CENTER_V("Центр"),
    RIGHT("Вправо"),
    TOP("Вверх"),
    CENTER_H("Центр"),
    BOTTOM("Вниз")
}

enum class AudioControlMethod(val id: String, val titleRu: String, val titleEn: String) {
    AUTO("AUTO", "Автоподбор при старте", "Auto-detect on start"),
    ANDROID_STANDARD("ANDROID_STANDARD", "Стандартный Android AudioManager", "Standard Android AudioManager"),
    FYT_DUDU_MCU("FYT_DUDU_MCU", "FYT / DUDU / Teyes MCU + Settings", "FYT / DUDU / Teyes MCU + Settings"),
    ACCESSIBILITY_KEY("ACCESSIBILITY_KEY", "Системные кнопки (Accessibility)", "System Volume Keys (Accessibility)"),
    BROADCAST_UNIVERSAL("BROADCAST_UNIVERSAL", "Универсальный гибрид (Все шины)", "Universal Hybrid (All Buses)")
}

object SettingsStore {
    var appLanguage by mutableStateOf(AppLanguage.AUTO)
    var firstScanCompleted by mutableStateOf(false)
    var splashScreenEnabled by mutableStateOf(true)
    var openSettingsRequested by mutableStateOf(false)
    var detectedHardwareProfile by mutableStateOf("Универсальный профиль")
    var detectedAudioBackend by mutableStateOf("Android AudioManager")
    var audioControlMethod by mutableStateOf(AudioControlMethod.AUTO)

    var isEnabled by mutableStateOf(true)
    var baseVolume by mutableIntStateOf(12)
    var maxVolumeSteps by mutableIntStateOf(30)
    var currentSpeedKmh by mutableFloatStateOf(0f)
    var currentVolumeBoost by mutableIntStateOf(0)
    var activeSpeedSource by mutableStateOf("ПОИСК")
    var connectedSatellites by mutableIntStateOf(0)
    var isMuted by mutableStateOf(false)
    var volumeBeforeMute by mutableIntStateOf(10)

    var lastLatitude by mutableStateOf<Double?>(null)
    var lastLongitude by mutableStateOf<Double?>(null)
    var parkedLat by mutableStateOf<Double?>(null)
    var parkedLon by mutableStateOf<Double?>(null)
    var parkedTime by mutableStateOf("")

    val curvePoints = mutableStateListOf(0, 1, 3, 5, 7)
    var activePreset by mutableStateOf("Город")
    var smoothingSeconds by mutableIntStateOf(3)
    var safeStartEnabled by mutableStateOf(true)
    var safeStartVolume by mutableIntStateOf(10)
    var trafficLightMuteEnabled by mutableStateOf(false)

    var overlayEnabled by mutableStateOf(false)
    var overlayScale by mutableFloatStateOf(1.0f)
    var overlayAlpha by mutableFloatStateOf(0.94f)
    var overlaySwipesEnabled by mutableStateOf(true)
    var overlayOrientation by mutableStateOf(OverlayOrientation.VERTICAL)
    var overlaySnapAnchor by mutableStateOf<SnapAnchor?>(null)
    var overlayPinned by mutableStateOf(false)
    var overlayX by mutableIntStateOf(24)
    var overlayY by mutableIntStateOf(200)

    var dayNightAutoMode by mutableStateOf(DayNightAutoMode.SYSTEM)
    var manualNightTheme by mutableStateOf(true)
    var isNightActive by mutableStateOf(true)

    var voiceAssistantEnabled by mutableStateOf(false)
    var wakeWord by mutableStateOf("марчик")
    var voiceRequireWakeWord by mutableStateOf(true)
    var voiceEngineStatus by mutableStateOf("Выключен")
    var lastVoiceHeard by mutableStateOf("—")

    var carBluetoothName by mutableStateOf("")
    var headsetBluetoothName by mutableStateOf("")
    var isCarConnected by mutableStateOf(false)
    var autoHotspotOnBt by mutableStateOf(false)
    var autoHotspotOnSpeed20 by mutableStateOf(false)
    var isHotspotActive by mutableStateOf(false)
    var splitAudioRoutingEnabled by mutableStateOf(true)

    var speedSourceMode by mutableStateOf(SpeedSourceMode.HYBRID)
    var speedCalibrationPercent by mutableIntStateOf(0)
    var screenOverrideMode by mutableStateOf(ScreenOverrideMode.AUTO)
    var uiScale by mutableFloatStateOf(1.0f)

    fun resolveIsNight(context: Context? = null): Boolean {
        return when (dayNightAutoMode) {
            DayNightAutoMode.MANUAL -> manualNightTheme
            DayNightAutoMode.SCHEDULE -> {
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                hour < 7 || hour >= 20
            }
            DayNightAutoMode.SYSTEM -> {
                if (context != null) {
                    val uiNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                        Configuration.UI_MODE_NIGHT_YES
                    val brightness = try {
                        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1)
                    } catch (_: Exception) { -1 }

                    when {
                        uiNight -> true
                        brightness in 0..45 -> true
                        brightness in 150..255 -> false
                        else -> {
                            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                            hour < 7 || hour >= 20
                        }
                    }
                } else {
                    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                    hour < 7 || hour >= 20
                }
            }
        }
    }

    fun load(context: Context) {
        val prefs = context.getSharedPreferences("smart_drive_prefs", Context.MODE_PRIVATE)
        appLanguage = AppLanguage.entries.getOrElse(prefs.getInt("appLanguage", 0)) { AppLanguage.AUTO }
        firstScanCompleted = prefs.getBoolean("firstScanCompleted", false)
        splashScreenEnabled = prefs.getBoolean("splashScreenEnabled", true)
        detectedHardwareProfile = prefs.getString("detectedHardwareProfile", "Универсальный профиль") ?: "Универсальный профиль"
        detectedAudioBackend = prefs.getString("detectedAudioBackend", "Android AudioManager") ?: "Android AudioManager"
        val savedMethodId = prefs.getString("audioControlMethod", AudioControlMethod.AUTO.id)
        audioControlMethod = AudioControlMethod.entries.firstOrNull { it.id == savedMethodId } ?: AudioControlMethod.AUTO

        isEnabled = prefs.getBoolean("isEnabled", true)
        baseVolume = prefs.getInt("baseVolume", 12)
        maxVolumeSteps = prefs.getInt("maxVolumeSteps", 30)
        smoothingSeconds = prefs.getInt("smoothingSeconds", 3)
        safeStartEnabled = prefs.getBoolean("safeStartEnabled", true)
        safeStartVolume = prefs.getInt("safeStartVolume", 10)
        trafficLightMuteEnabled = prefs.getBoolean("trafficLightMuteEnabled", false)

        overlayEnabled = prefs.getBoolean("overlayEnabled", false)
        overlayScale = prefs.getFloat("overlayScale", 1.0f)
        overlayAlpha = prefs.getFloat("overlayAlpha", 0.94f)
        overlaySwipesEnabled = prefs.getBoolean("overlaySwipesEnabled", true)
        overlayOrientation = OverlayOrientation.entries.getOrElse(prefs.getInt("overlayOrientation", 0)) { OverlayOrientation.VERTICAL }
        val anchorIdx = prefs.getInt("overlaySnapAnchor", -1)
        overlaySnapAnchor = if (anchorIdx in SnapAnchor.entries.indices) {
            SnapAnchor.entries[anchorIdx]
        } else {
            null
        }
        overlayPinned = prefs.getBoolean("overlayPinned", false)
        overlayX = prefs.getInt("overlayX", 24)
        overlayY = prefs.getInt("overlayY", 200)

        dayNightAutoMode = DayNightAutoMode.entries.getOrElse(prefs.getInt("dayNightAutoMode", DayNightAutoMode.SYSTEM.ordinal)) { DayNightAutoMode.SYSTEM }
        manualNightTheme = prefs.getBoolean("manualNightTheme", true)

        voiceAssistantEnabled = prefs.getBoolean("voiceAssistantEnabled", false)
        wakeWord = prefs.getString("wakeWord", "марчик") ?: "марчик"
        voiceRequireWakeWord = prefs.getBoolean("voiceRequireWakeWord", true)

        carBluetoothName = prefs.getString("carBluetoothName", "") ?: ""
        headsetBluetoothName = prefs.getString("headsetBluetoothName", "") ?: ""
        autoHotspotOnBt = prefs.getBoolean("autoHotspotOnBt", false)
        autoHotspotOnSpeed20 = prefs.getBoolean("autoHotspotOnSpeed20", false)
        splitAudioRoutingEnabled = prefs.getBoolean("splitAudioRoutingEnabled", true)

        val pLat = prefs.getFloat("parkedLat", 0f)
        val pLon = prefs.getFloat("parkedLon", 0f)
        if (pLat != 0f && pLon != 0f) {
            parkedLat = pLat.toDouble()
            parkedLon = pLon.toDouble()
        }
        parkedTime = prefs.getString("parkedTime", "") ?: ""

        speedCalibrationPercent = prefs.getInt("speedCalibrationPercent", 0)
        uiScale = prefs.getFloat("uiScale", 1.0f)

        val savedCurve = prefs.getString("curvePoints", "0,1,3,5,7") ?: "0,1,3,5,7"
        val parsed = savedCurve.split(",").mapNotNull { it.toIntOrNull() }
        if (parsed.size == 5) {
            for (i in 0..4) curvePoints[i] = parsed[i]
        }
        activePreset = prefs.getString("activePreset", "Город") ?: "Город"
        speedSourceMode = SpeedSourceMode.entries.getOrElse(prefs.getInt("speedSourceMode", 0)) { SpeedSourceMode.HYBRID }
        screenOverrideMode = ScreenOverrideMode.entries.getOrElse(prefs.getInt("screenOverrideMode", 0)) { ScreenOverrideMode.AUTO }
        isNightActive = resolveIsNight(context)
    }

    fun save(context: Context) {
        isNightActive = resolveIsNight(context)
        val prefs = context.getSharedPreferences("smart_drive_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putInt("appLanguage", appLanguage.ordinal)
            .putBoolean("firstScanCompleted", firstScanCompleted)
            .putBoolean("splashScreenEnabled", splashScreenEnabled)
            .putString("detectedHardwareProfile", detectedHardwareProfile)
            .putString("detectedAudioBackend", detectedAudioBackend)
            .putString("audioControlMethod", audioControlMethod.id)
            .putBoolean("isEnabled", isEnabled)
            .putInt("baseVolume", baseVolume)
            .putInt("maxVolumeSteps", maxVolumeSteps)
            .putInt("smoothingSeconds", smoothingSeconds)
            .putBoolean("safeStartEnabled", safeStartEnabled)
            .putInt("safeStartVolume", safeStartVolume)
            .putBoolean("trafficLightMuteEnabled", trafficLightMuteEnabled)
            .putBoolean("overlayEnabled", overlayEnabled)
            .putFloat("overlayScale", overlayScale)
            .putFloat("overlayAlpha", overlayAlpha)
            .putBoolean("overlaySwipesEnabled", overlaySwipesEnabled)
            .putInt("overlayOrientation", overlayOrientation.ordinal)
            .putInt("overlaySnapAnchor", overlaySnapAnchor?.ordinal ?: -1)
            .putBoolean("overlayPinned", overlayPinned)
            .putInt("overlayX", overlayX)
            .putInt("overlayY", overlayY)
            .putInt("dayNightAutoMode", dayNightAutoMode.ordinal)
            .putBoolean("manualNightTheme", manualNightTheme)
            .putBoolean("voiceAssistantEnabled", voiceAssistantEnabled)
            .putString("wakeWord", wakeWord.trim().lowercase().ifEmpty { "марчик" })
            .putBoolean("voiceRequireWakeWord", voiceRequireWakeWord)
            .putString("carBluetoothName", carBluetoothName)
            .putString("headsetBluetoothName", headsetBluetoothName)
            .putBoolean("autoHotspotOnBt", autoHotspotOnBt)
            .putBoolean("autoHotspotOnSpeed20", autoHotspotOnSpeed20)
            .putBoolean("splitAudioRoutingEnabled", splitAudioRoutingEnabled)
            .putFloat("parkedLat", parkedLat?.toFloat() ?: 0f)
            .putFloat("parkedLon", parkedLon?.toFloat() ?: 0f)
            .putString("parkedTime", parkedTime)
            .putInt("speedCalibrationPercent", speedCalibrationPercent)
            .putFloat("uiScale", uiScale)
            .putString("curvePoints", curvePoints.joinToString(","))
            .putString("activePreset", activePreset)
            .putInt("speedSourceMode", speedSourceMode.ordinal)
            .putInt("screenOverrideMode", screenOverrideMode.ordinal)
            .apply()
    }

    fun applyPreset(name: String, context: Context) {
        activePreset = name
        val vals = when (name) {
            "Тихий" -> listOf(0, 1, 2, 3, 4)
            "Город" -> listOf(0, 1, 3, 5, 7)
            "Трасса" -> listOf(0, 2, 4, 7, 10)
            else -> curvePoints.toList()
        }
        for (i in 0..4) curvePoints[i] = vals[i]
        save(context)
    }

    fun calculateTargetBoost(speedKmh: Float): Int {
        val anchors = listOf(0f, 40f, 80f, 120f, 150f)
        if (speedKmh <= 0f) return curvePoints[0]
        if (speedKmh >= 150f) return curvePoints[4]
        for (i in 0 until 4) {
            if (speedKmh in anchors[i]..anchors[i + 1]) {
                val ratio = (speedKmh - anchors[i]) / (anchors[i + 1] - anchors[i])
                val interpolated = curvePoints[i] + ratio * (curvePoints[i + 1] - curvePoints[i])
                return kotlin.math.round(interpolated).toInt()
            }
        }
        return curvePoints[0]
    }
}
