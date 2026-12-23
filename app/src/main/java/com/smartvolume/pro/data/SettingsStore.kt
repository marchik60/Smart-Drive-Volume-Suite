package com.smartvolume.pro.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Calendar
import java.util.Locale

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

enum class SplashVisualStyle {
    AUTO,
    NEON,
    GOOGLE_3D
}

enum class ThemeMode {
    AUTO_TIME,
    ALWAYS_DARK,
    ALWAYS_LIGHT
}

object SettingsStore {
    private const val PREFS_NAME = "smart_drive_volume_prefs"

    // --- Подписка / PRO статус ---
    var isProActive by mutableStateOf(false)

    // --- Язык и тема ---
    var appLanguage by mutableStateOf("ru") // "ru" | "en"
    var themeMode by mutableStateOf(ThemeMode.AUTO_TIME)
    var nightStartHour by mutableIntStateOf(20)
    var nightEndHour by mutableIntStateOf(7)

    val isNightThemeActive: Boolean
        get() = when (themeMode) {
            ThemeMode.ALWAYS_DARK -> true
            ThemeMode.ALWAYS_LIGHT -> false
            ThemeMode.AUTO_TIME -> {
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                if (nightStartHour > nightEndHour) {
                    hour >= nightStartHour || hour < nightEndHour
                } else {
                    hour in nightStartHour until nightEndHour
                }
            }
        }

    // --- Заставка и 3D-гараж ---
    var splashEnabled by mutableStateOf(true)
    var splashDurationMs by mutableIntStateOf(2700)
    var splashVisualStyle by mutableStateOf(SplashVisualStyle.AUTO)

    var vehicleSetupCompleted by mutableStateOf(false)
    var vehicleNeedsAssemblyAnimation by mutableStateOf(true)
    var vehicleBodyType by mutableStateOf(VehicleBodyType.SEDAN)
    var vehicleBrandId by mutableStateOf("")
    var vehicleModelId by mutableStateOf("")
    var vehicleIsCustomRare by mutableStateOf(false)
    var vehicleCustomLabel by mutableStateOf("")

    // --- Голосовой ассистент ---
    var voiceControlEnabled by mutableStateOf(true)
    var voiceWakeWord by mutableStateOf("Марчик")
    var voiceAckSoundEnabled by mutableStateOf(true)
    var voiceMicSensitivity by mutableFloatStateOf(0.65f)

    // --- Плавающая панель громкости (Overlay) ---
    var overlayEnabled by mutableStateOf(true)
    var overlayAutoSyncEnabled by mutableStateOf(true)
    var overlaySideRight by mutableStateOf(true)
    var overlayOpacity by mutableFloatStateOf(0.92f)
    var overlayScale by mutableFloatStateOf(1.0f)
    var overlayAutoHideSec by mutableIntStateOf(4)
    var speedVolumeBoostEnabled by mutableStateOf(true)
    var speedBoostSensitivity by mutableFloatStateOf(0.50f)

    // --- Системные параметры ---
    var autostartOnBoot by mutableStateOf(true)
    var keepAliveForeground by mutableStateOf(true)
    var pipMusicWindowEnabled by mutableStateOf(true)
    var preferredMusicPackage by mutableStateOf("ru.yandex.music")

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val systemLang = if (Locale.getDefault().language.lowercase() == "ru") "ru" else "en"

        isProActive = prefs.getBoolean("isProActive", false)
        appLanguage = prefs.getString("appLanguage", systemLang) ?: systemLang
        themeMode = runCatching {
            ThemeMode.valueOf(prefs.getString("themeMode", ThemeMode.AUTO_TIME.name)!!)
        }.getOrDefault(ThemeMode.AUTO_TIME)
        nightStartHour = prefs.getInt("nightStartHour", 20)
        nightEndHour = prefs.getInt("nightEndHour", 7)

        splashEnabled = prefs.getBoolean("splashEnabled", true)
        splashDurationMs = prefs.getInt("splashDurationMs", 2700)
        splashVisualStyle = runCatching {
            SplashVisualStyle.valueOf(prefs.getString("splashVisualStyle", SplashVisualStyle.AUTO.name)!!)
        }.getOrDefault(SplashVisualStyle.AUTO)

        vehicleSetupCompleted = prefs.getBoolean("vehicleSetupCompleted", false)
        vehicleNeedsAssemblyAnimation = prefs.getBoolean("vehicleNeedsAssemblyAnimation", true)
        vehicleBodyType = runCatching {
            VehicleBodyType.valueOf(prefs.getString("vehicleBodyType", VehicleBodyType.SEDAN.name)!!)
        }.getOrDefault(VehicleBodyType.SEDAN)
        vehicleBrandId = prefs.getString("vehicleBrandId", "") ?: ""
        vehicleModelId = prefs.getString("vehicleModelId", "") ?: ""
        vehicleIsCustomRare = prefs.getBoolean("vehicleIsCustomRare", false)
        vehicleCustomLabel = prefs.getString("vehicleCustomLabel", "") ?: ""

        voiceControlEnabled = prefs.getBoolean("voiceControlEnabled", true)
        voiceWakeWord = prefs.getString("voiceWakeWord", "Марчик") ?: "Марчик"
        voiceAckSoundEnabled = prefs.getBoolean("voiceAckSoundEnabled", true)
        voiceMicSensitivity = prefs.getFloat("voiceMicSensitivity", 0.65f)

        overlayEnabled = prefs.getBoolean("overlayEnabled", true)
        overlayAutoSyncEnabled = prefs.getBoolean("overlayAutoSyncEnabled", true)
        overlaySideRight = prefs.getBoolean("overlaySideRight", true)
        overlayOpacity = prefs.getFloat("overlayOpacity", 0.92f)
        overlayScale = prefs.getFloat("overlayScale", 1.0f)
        overlayAutoHideSec = prefs.getInt("overlayAutoHideSec", 4)
        speedVolumeBoostEnabled = prefs.getBoolean("speedVolumeBoostEnabled", true)
        speedBoostSensitivity = prefs.getFloat("speedBoostSensitivity", 0.50f)

        autostartOnBoot = prefs.getBoolean("autostartOnBoot", true)
        keepAliveForeground = prefs.getBoolean("keepAliveForeground", true)
        pipMusicWindowEnabled = prefs.getBoolean("pipMusicWindowEnabled", true)
        preferredMusicPackage = prefs.getString("preferredMusicPackage", "ru.yandex.music") ?: "ru.yandex.music"
    }

    fun save(context: Context) {
        val editor: SharedPreferences.Editor =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()

        editor.putBoolean("isProActive", isProActive)
        editor.putString("appLanguage", appLanguage)
        editor.putString("themeMode", themeMode.name)
        editor.putInt("nightStartHour", nightStartHour)
        editor.putInt("nightEndHour", nightEndHour)

        editor.putBoolean("splashEnabled", splashEnabled)
        editor.putInt("splashDurationMs", splashDurationMs)
        editor.putString("splashVisualStyle", splashVisualStyle.name)

        editor.putBoolean("vehicleSetupCompleted", vehicleSetupCompleted)
        editor.putBoolean("vehicleNeedsAssemblyAnimation", vehicleNeedsAssemblyAnimation)
        editor.putString("vehicleBodyType", vehicleBodyType.name)
        editor.putString("vehicleBrandId", vehicleBrandId)
        editor.putString("vehicleModelId", vehicleModelId)
        editor.putBoolean("vehicleIsCustomRare", vehicleIsCustomRare)
        editor.putString("vehicleCustomLabel", vehicleCustomLabel)

        editor.putBoolean("voiceControlEnabled", voiceControlEnabled)
        editor.putString("voiceWakeWord", voiceWakeWord)
        editor.putBoolean("voiceAckSoundEnabled", voiceAckSoundEnabled)
        editor.putFloat("voiceMicSensitivity", voiceMicSensitivity)

        editor.putBoolean("overlayEnabled", overlayEnabled)
        editor.putBoolean("overlayAutoSyncEnabled", overlayAutoSyncEnabled)
        editor.putBoolean("overlaySideRight", overlaySideRight)
        editor.putFloat("overlayOpacity", overlayOpacity)
        editor.putFloat("overlayScale", overlayScale)
        editor.putInt("overlayAutoHideSec", overlayAutoHideSec)
        editor.putBoolean("speedVolumeBoostEnabled", speedVolumeBoostEnabled)
        editor.putFloat("speedBoostSensitivity", speedBoostSensitivity)

        editor.putBoolean("autostartOnBoot", autostartOnBoot)
        editor.putBoolean("keepAliveForeground", keepAliveForeground)
        editor.putBoolean("pipMusicWindowEnabled", pipMusicWindowEnabled)
        editor.putString("preferredMusicPackage", preferredMusicPackage)

        editor.apply()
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
        return if (raw.isNotEmpty()) raw else "Марчик"
    }

    fun resetToDefaults(context: Context) {
        splashEnabled = true
        splashDurationMs = 2700
        splashVisualStyle = SplashVisualStyle.AUTO
        themeMode = ThemeMode.AUTO_TIME
        voiceControlEnabled = true
        voiceWakeWord = "Марчик"
        voiceAckSoundEnabled = true
        voiceMicSensitivity = 0.65f
        overlayEnabled = true
        overlayAutoSyncEnabled = true
        overlaySideRight = true
        overlayOpacity = 0.92f
        overlayScale = 1.0f
        overlayAutoHideSec = 4
        speedVolumeBoostEnabled = true
        speedBoostSensitivity = 0.50f
        autostartOnBoot = true
        keepAliveForeground = true
        pipMusicWindowEnabled = true
        vehicleNeedsAssemblyAnimation = true
        save(context)
    }
}
