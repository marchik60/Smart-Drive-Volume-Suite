package com.smartvolume.pro.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import java.util.Locale

@Composable
fun Weather3DCard(
    liveTick: Int,
    isNight: Boolean,
    cardBg: Color,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color,
    accentAmber: Color,
    onRefreshClick: () -> Unit
) {
    DashboardCard(cardBg = cardBg, cardBorder = cardBorder) {
        val tempVal = when {
            liveTick >= 0 && !SettingsStore.canOutsideTempC.isNaN() -> SettingsStore.canOutsideTempC
            !SettingsStore.weatherTempC.isNaN() -> SettingsStore.weatherTempC
            !SettingsStore.lastOutdoorTempC.isNaN() -> SettingsStore.lastOutdoorTempC
            else -> Float.NaN
        }
        val hasTemp = !tempVal.isNaN()
        val isIceRisk = SettingsStore.isWeatherIceAlertActive || (hasTemp && tempVal <= 1.5f)
        val tempStr = if (hasTemp) String.format(Locale.US, "%+.1f°C", tempVal) else "--°C"

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = when {
                        isIceRisk -> Icons.Default.AcUnit
                        isNight -> Icons.Default.Cloud
                        else -> Icons.Default.WbSunny
                    },
                    contentDescription = "Weather",
                    tint = when {
                        isIceRisk -> accentAmber
                        isNight -> accentBlue
                        else -> accentGreen
                    },
                    modifier = Modifier.size(24.dp)
                )
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = tempStr,
                            color = if (isIceRisk) accentAmber else textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black
                        )
                        if (!SettingsStore.canOutsideTempC.isNaN()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = accentGreen.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "CAN",
                                    color = accentGreen,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = SettingsStore.weatherConditionText.ifBlank {
                            AppStrings.tr(
                                "Погодный мониторинг и контроль гололёда",
                                "Weather telemetry & ice alert monitor"
                            )
                        },
                        color = textSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            IconButton(onClick = onRefreshClick) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh Weather",
                    tint = textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (isIceRisk && SettingsStore.weatherIceAlertEnabled) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = accentAmber.copy(alpha = 0.15f),
                border = BorderStroke(1.dp, accentAmber.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = SettingsStore.weatherWarningText.ifBlank {
                        AppStrings.tr(
                            "⚠️ Осторожно: возможен гололёд на дороге!",
                            "⚠️ Caution: possible black ice on the road!"
                        )
                    },
                    color = textPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}
