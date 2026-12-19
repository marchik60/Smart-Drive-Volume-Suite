package com.smartvolume.pro.ui

import android.content.Context
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.AudioControlMethod
import com.smartvolume.pro.data.PresetMode
import com.smartvolume.pro.data.SettingsStore
import java.util.Locale

@Composable
fun MainTopHeader(
    context: Context,
    revisionTick: Int,
    cardBg: Color,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentAmber: Color,
    accentRed: Color,
    onOpenProTab: () -> Unit,
    onOpenSettings: () -> Unit,
    onStateChanged: () -> Unit,
    onExitApp: () -> Unit
) {
    var audioMenuExpanded by remember { mutableStateOf(false) }
    val isPro = SettingsStore.isProActive || revisionTick < 0

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Smart Drive Suite",
                    color = textPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    softWrap = false
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (isPro) accentAmber.copy(alpha = 0.22f) else cardBorder,
                    modifier = Modifier.clickable { onOpenProTab() }
                ) {
                    Text(
                        text = if (isPro) "PRO" else "FREE",
                        color = if (isPro) accentAmber else textSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, cardBorder),
                    modifier = Modifier.clickable {
                        SettingsStore.appLanguage = if (SettingsStore.appLanguage == "ru") "en" else "ru"
                        SettingsStore.save(context)
                        onStateChanged()
                    }
                ) {
                    Text(
                        text = SettingsStore.appLanguage.uppercase(Locale.US),
                        color = textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accentRed.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accentRed.copy(alpha = 0.45f)),
                    modifier = Modifier.clickable { onExitApp() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                            contentDescription = "Exit",
                            tint = accentRed,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = AppStrings.tr("Выход", "Exit"),
                            color = accentRed,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val modePrefix = VolumeController.getAudioMethodShortLabel(SettingsStore.audioControlMethod)
            val audioModeLabel = "$modePrefix • 0..${SettingsStore.maxVolumeSteps}"

            androidx.compose.foundation.layout.Box {
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = accentBlue.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, accentBlue.copy(alpha = 0.35f)),
                    modifier = Modifier.clickable { audioMenuExpanded = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = audioModeLabel,
                            color = accentBlue,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = "Select Audio Stream",
                            tint = accentBlue,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                DropdownMenu(
                    expanded = audioMenuExpanded,
                    onDismissRequest = { audioMenuExpanded = false },
                    modifier = Modifier.background(cardBg)
                ) {
                    AudioControlMethod.entries.forEach { method ->
                        val title = VolumeController.getAudioMethodFullLabel(method)
                        val isSelected = SettingsStore.audioControlMethod == method
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isSelected) "✓ $title" else title,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) accentBlue else textPrimary,
                                    fontSize = 13.sp
                                )
                            },
                            onClick = {
                                audioMenuExpanded = false
                                applyAudioControlMethod(context, method)
                                onStateChanged()
                            }
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = accentBlue.copy(alpha = 0.15f),
                border = BorderStroke(1.dp, accentBlue.copy(alpha = 0.45f)),
                modifier = Modifier.clickable { onOpenSettings() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Settings",
                        tint = accentBlue,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = AppStrings.tr("Настройки", "Settings"),
                        color = accentBlue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun TelemetryAndVolumeCard(
    context: Context,
    liveTick: Int,
    isNight: Boolean,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color,
    accentAmber: Color,
    onOpenCustomCurve: () -> Unit,
    onStateChanged: () -> Unit
) {
    val appVersionLabel = remember(context) { resolveAppVersionLabel(context) }

    val currentSpeed = if (liveTick >= 0) SettingsStore.currentSpeedKmh else 0
    val activeSrc = if (liveTick >= 0) SettingsStore.activeSpeedSource else "GPS"
    val sats = if (liveTick >= 0) SettingsStore.connectedSatellites else 0
    val hasFix = if (liveTick >= 0) SettingsStore.hasGpsFix else false
    val displayVol = if (liveTick >= 0) SettingsStore.currentDisplayVolume else 0

    Card3D(
        isNight = isNight,
        cornerRadius = 22.dp,
        elevation = 10.dp,
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val satBadgeColor = when {
                    sats <= 0 -> textSecondary
                    hasFix -> accentGreen
                    else -> accentAmber
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = satBadgeColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "$activeSrc • $sats SAT",
                        color = satBadgeColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accentBlue.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accentBlue.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = appVersionLabel,
                        color = accentBlue,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = AppStrings.tr("Автогромкость", "Auto Volume"),
                    color = textSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(end = 6.dp)
                )
                Switch(
                    checked = SettingsStore.isEnabled,
                    onCheckedChange = {
                        SettingsStore.isEnabled = it
                        SettingsStore.save(context)
                        onStateChanged()
                    }
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Speedometer3DGauge(
                speedKmh = currentSpeed,
                unitLabel = AppStrings.tr("км/ч", "km/h"),
                isNight = isNight,
                accentBlue = accentBlue,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                modifier = Modifier.size(144.dp)
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (SettingsStore.isMuted || displayVol == 0) "MUTE" else "$displayVol",
                    color = if (SettingsStore.isMuted) accentAmber else textPrimary,
                    fontSize = 38.sp,
                    fontWeight = FontWeight.ExtraBold
                )

                val boostSign = if (SettingsStore.currentVolumeBoost >= 0) "+" else ""
                Text(
                    text = AppStrings.tr(
                        "База: ${SettingsStore.baseVolume}  ($boostSign${SettingsStore.currentVolumeBoost})",
                        "Base: ${SettingsStore.baseVolume}  ($boostSign${SettingsStore.currentVolumeBoost})"
                    ),
                    color = accentBlue,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TactileButton3D(
                        onClick = {
                            VolumeController.stepVolume(context, -1, showUi = true)
                            onStateChanged()
                        },
                        isNight = isNight,
                        cornerRadius = 14.dp,
                        modifier = Modifier.size(46.dp)
                    ) {
                        Text(
                            text = "−",
                            color = accentBlue,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    TactileButton3D(
                        onClick = {
                            VolumeController.toggleMute(context)
                            onStateChanged()
                        },
                        isNight = isNight,
                        accentColor = if (SettingsStore.isMuted) accentAmber else null,
                        cornerRadius = 14.dp,
                        modifier = Modifier.size(46.dp)
                    ) {
                        Icon(
                            imageVector = if (SettingsStore.isMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                            contentDescription = "Mute",
                            tint = if (SettingsStore.isMuted) Color.Black else textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    TactileButton3D(
                        onClick = {
                            VolumeController.stepVolume(context, 1, showUi = true)
                            onStateChanged()
                        },
                        isNight = isNight,
                        cornerRadius = 14.dp,
                        modifier = Modifier.size(46.dp)
                    ) {
                        Text(
                            text = "+",
                            color = accentBlue,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        DividerLine(cardBorder)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = AppStrings.tr("Профиль звука:", "Sound Profile:"),
                color = textSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "${SettingsStore.speedThreshold1}→+${SettingsStore.speedBoost1} | ${SettingsStore.speedThreshold2}→+${SettingsStore.speedBoost2} | ${SettingsStore.speedThreshold3}→+${SettingsStore.speedBoost3}",
                color = accentBlue,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                PresetMode.CITY to AppStrings.tr("Город", "City"),
                PresetMode.HIGHWAY to AppStrings.tr("Трасса", "Highway"),
                PresetMode.QUIET to AppStrings.tr("Комфорт", "Quiet"),
                PresetMode.CUSTOM to AppStrings.tr("Свой (PRO)", "Custom (PRO)")
            ).forEach { (mode, label) ->
                val selected = SettingsStore.activePreset == mode
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) accentBlue else cardBorder.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, if (selected) accentBlue else cardBorder),
                    modifier = Modifier.clickable {
                        if (mode == PresetMode.CUSTOM) {
                            onOpenCustomCurve()
                        } else {
                            SettingsStore.applyPreset(mode)
                            SettingsStore.save(context)
                            onStateChanged()
                        }
                    }
                ) {
                    Text(
                        text = label,
                        color = if (selected) Color.White else textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }
}

private fun resolveAppVersionLabel(context: Context): String {
    return runCatching {
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                android.content.pm.PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        val ver = pkgInfo.versionName?.trim().orEmpty()
        if (ver.isNotEmpty()) "v. $ver" else "v. 2.0"
    }.getOrDefault("v. 2.0")
}
