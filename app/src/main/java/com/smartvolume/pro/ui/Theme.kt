package com.smartvolume.pro.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.smartvolume.pro.data.SettingsStore

data class SmartPalette(
    val bgPrimary: Color,
    val cardBg: Color,
    val cardBorder: Color,
    val accent: Color,
    val accentSecondary: Color,
    val textPrimary: Color,
    val textSecondary: Color
)

@Composable
fun getActivePalette(): SmartPalette {
    val context = LocalContext.current
    val isNight = SettingsStore.resolveIsNight(context)
    return if (isNight) {
        SmartPalette(
            bgPrimary = Color(0xFF0A0F1D),
            cardBg = Color(0xFF131B2E),
            cardBorder = Color(0xFF24324D),
            accent = Color(0xFF38BDF8),
            accentSecondary = Color(0xFF10B981),
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFF94A3B8)
        )
    } else {
        SmartPalette(
            bgPrimary = Color(0xFFF1F5F9),
            cardBg = Color(0xFFFFFFFF),
            cardBorder = Color(0xFFCBD5E1),
            accent = Color(0xFF2563EB),
            accentSecondary = Color(0xFF059669),
            textPrimary = Color(0xFF0F172A),
            textSecondary = Color(0xFF475569)
        )
    }
}
