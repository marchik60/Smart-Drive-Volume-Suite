package com.smartvolume.pro.ui

import android.content.res.Configuration
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.smartvolume.pro.data.AppThemeMode
import com.smartvolume.pro.data.DayNightAutoMode
import com.smartvolume.pro.data.SettingsStore
import java.util.Calendar
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

data class SmartPalette(
    val bgPrimary: Color,
    val cardBg: Color,
    val cardBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val accentSecondary: Color,
    val isDark: Boolean
)

@Composable
fun getActivePalette(): SmartPalette {
    val config = LocalConfiguration.current
    val context = LocalContext.current

    val androidNight = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    val mcuIllNight = try {
        val sysKeys = listOf("car_ill_state", "ill_state", "fyt_night_mode", "night_mode_state")
        sysKeys.any { Settings.System.getInt(context.contentResolver, it, 0) == 1 } ||
                Settings.Global.getInt(context.contentResolver, "fyt_night_mode", 0) == 1
    } catch (_: Exception) { false }

    val lowBrightnessNight = try {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 180) in 1..85
    } catch (_: Exception) { false }

    val isSystemNight = androidNight || mcuIllNight || lowBrightnessNight || isNightBySunPosition()

    val resolvedMode = when (SettingsStore.dayNightAutoMode) {
        DayNightAutoMode.MANUAL -> SettingsStore.themeMode
        DayNightAutoMode.SYSTEM -> {
            if (isSystemNight) {
                if (SettingsStore.themeMode == AppThemeMode.AIR_3D) AppThemeMode.DUDU_OEM else SettingsStore.themeMode
            } else {
                AppThemeMode.AIR_3D
            }
        }
        DayNightAutoMode.SCHEDULE -> {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            if (hour >= 20 || hour < 7) {
                if (SettingsStore.themeMode == AppThemeMode.AIR_3D) AppThemeMode.DUDU_OEM else SettingsStore.themeMode
            } else {
                AppThemeMode.AIR_3D
            }
        }
    }

    return when (resolvedMode) {
        AppThemeMode.AIR_3D -> SmartPalette(
            bgPrimary = Color(0xFFEEF2F7),
            cardBg = Color(0xFFFFFFFF),
            cardBorder = Color(0xFFD9E2EC),
            textPrimary = Color(0xFF102A43),
            textSecondary = Color(0xFF627D98),
            accent = Color(0xFF2563EB),
            accentSecondary = Color(0xFF10B981),
            isDark = false
        )
        AppThemeMode.GRAPHITE -> SmartPalette(
            bgPrimary = Color(0xFF111318),
            cardBg = Color(0xFF1B1F27),
            cardBorder = Color(0xFF2C3340),
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFF94A3B8),
            accent = Color(0xFF3B82F6),
            accentSecondary = Color(0xFF22C55E),
            isDark = true
        )
        AppThemeMode.DUDU_OEM -> SmartPalette(
            bgPrimary = Color(0xFF0B1120),
            cardBg = Color(0xFF151E32),
            cardBorder = Color(0xFF243352),
            textPrimary = Color(0xFFF1F5F9),
            textSecondary = Color(0xFF94A3B8),
            accent = Color(0xFF38BDF8),
            accentSecondary = Color(0xFF34D399),
            isDark = true
        )
        AppThemeMode.WARM_AMBER -> SmartPalette(
            bgPrimary = Color(0xFF140D08),
            cardBg = Color(0xFF21160E),
            cardBorder = Color(0xFF3D2818),
            textPrimary = Color(0xFFFEF3C7),
            textSecondary = Color(0xFFD97706),
            accent = Color(0xFFF59E0B),
            accentSecondary = Color(0xFFFB923C),
            isDark = true
        )
        AppThemeMode.EMERALD_SPORT -> SmartPalette(
            bgPrimary = Color(0xFF071510),
            cardBg = Color(0xFF0E241C),
            cardBorder = Color(0xFF1B4335),
            textPrimary = Color(0xFFECFDF5),
            textSecondary = Color(0xFF6EE7B7),
            accent = Color(0xFF10B981),
            accentSecondary = Color(0xFF34D399),
            isDark = true
        )
    }
}

private fun isNightBySunPosition(): Boolean {
    val lat = SettingsStore.lastLatitude ?: return false
    val lon = SettingsStore.lastLongitude ?: return false
    val cal = Calendar.getInstance()
    val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
    val hourLocal = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0

    val declination = 23.44 * sin(Math.toRadians((360.0 / 365.0) * (dayOfYear - 81)))
    val tzOffset = cal.timeZone.getOffset(cal.timeInMillis) / 3600000.0
    val solarTime = hourLocal + (lon / 15.0 - tzOffset)
    val hourAngle = 15.0 * (solarTime - 12.0)

    val sinElevation = sin(Math.toRadians(lat)) * sin(Math.toRadians(declination)) +
            cos(Math.toRadians(lat)) * cos(Math.toRadians(declination)) * cos(Math.toRadians(hourAngle))
    return Math.toDegrees(asin(sinElevation.coerceIn(-1.0, 1.0))) < -2.0
}
