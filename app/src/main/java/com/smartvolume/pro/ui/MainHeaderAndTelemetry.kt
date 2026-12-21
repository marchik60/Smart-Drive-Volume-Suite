package com.smartvolume.pro.ui

import android.content.Context
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.AudioControlMethod
import com.smartvolume.pro.data.PresetMode
import com.smartvolume.pro.data.SettingsStore
import java.util.Locale

fun applyAudioControlMethod(context: Context, method: AudioControlMethod) {
    SettingsStore.audioControlMethod = method
    VolumeController.resetLearnedAudioSync(context)
    SettingsStore.maxVolumeSteps = VolumeController.getMaxVolumeSteps(context)
    SettingsStore.currentDisplayVolume = VolumeController.getDisplayVolume(context)
    SettingsStore.save(context)

    if (method == AudioControlMethod.AUTO || method == AudioControlMethod.UNIVERSAL_MULTI_PROBE) {
        VolumeController.runAutoCalibrationProbe(context)
    }
}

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
    val isPro = SettingsStore.isProActive || revisionTick < 0
    val appVersionLabel = remember(context) { resolveAppVersionLabel(context) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(accentBlue, Color(0xFF0284C7))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "SMART DRIVE",
                            color = textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.6.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isPro) accentAmber.copy(alpha = 0.22f) else cardBorder,
                            border = BorderStroke(
                                1.dp,
                                if (isPro) accentAmber.copy(alpha = 0.55f) else Color.Transparent
                            ),
                            modifier = Modifier.clickable { onOpenProTab() }
                        ) {
                            Text(
                                text = if (isPro) "PRO" else "FREE",
                                color = if (isPro) accentAmber else textSecondary,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Text(
                        text = appVersionLabel,
                        color = textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            // В правом углу оставляем только компактные кнопки: Язык, Шестерёнка настроек и Выход
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = cardBorder.copy(alpha = 0.45f),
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
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accentBlue,
                    modifier = Modifier.clickable { onOpenSettings() }
                ) {
                    Box(
                        modifier = Modifier.padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accentRed.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accentRed.copy(alpha = 0.40f)),
                    modifier = Modifier.clickable { onExitApp() }
                ) {
                    Box(
                        modifier = Modifier.padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                            contentDescription = "Exit",
                            tint = accentRed,
                            modifier = Modifier.size(18.dp)
                        )
                    }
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
    onOpenSafetyLimiter: () -> Unit = {},
    onStateChanged: () -> Unit
) {
    var audioModelMenuOpen by remember { mutableStateOf(false) }

    val currentSpeed = if (liveTick >= 0) SettingsStore.currentSpeedKmh else 0
    val activeSrc = if (liveTick >= 0) SettingsStore.activeSpeedSource else "GPS"
    val sats = if (liveTick >= 0) SettingsStore.connectedSatellites else 0
    val hasFix = if (liveTick >= 0) SettingsStore.hasGpsFix else false
    val displayVol = if (liveTick >= 0) VolumeController.getDisplayVolume(context) else 0
    val maxVol = VolumeController.getMaxSteps(context).coerceAtLeast(1)
    val isCalibrating = VolumeController.isCalibratingNow

    Card3D(
        isNight = isNight,
        cornerRadius = 24.dp,
        elevation = 12.dp,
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
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val satBadgeColor = when {
                    sats <= 0 -> textSecondary
                    hasFix -> accentGreen
                    else -> accentAmber
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = satBadgeColor.copy(alpha = 0.15f),
                    border = BorderStroke(1.dp, satBadgeColor.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(satBadgeColor)
                        )
                        Text(
                            text = "$activeSrc • $sats SAT",
                            color = satBadgeColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                val limiterOn = SettingsStore.speedLimiterEnabled
                val badgeTint = if (limiterOn) accentAmber else textSecondary
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = badgeTint.copy(alpha = if (limiterOn) 0.18f else 0.10f),
                    border = BorderStroke(1.dp, badgeTint.copy(alpha = 0.42f)),
                    modifier = Modifier.clickable { onOpenSafetyLimiter() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = null,
                            tint = badgeTint,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "${SettingsStore.speedLimitKmh}+${SettingsStore.speedLimitOffsetKmh}",
                            color = badgeTint,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = AppStrings.tr("Автозвук", "Auto Vol"),
                    color = if (SettingsStore.isEnabled) accentBlue else textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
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

        // Явный селектор модели звука прямо на карточке громкости
        Box(modifier = Modifier.fillMaxWidth()) {
            val currentMethodTitle = VolumeController.getAudioMethodFullLabel(SettingsStore.audioControlMethod)
            val syncedHint = SettingsStore.learnedVolumeSource.ifBlank {
                AppStrings.tr("Шкала: 0..$maxVol", "Scale: 0..$maxVol")
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isCalibrating) accentAmber.copy(alpha = 0.16f) else accentBlue.copy(alpha = 0.10f),
                border = BorderStroke(
                    1.dp,
                    if (isCalibrating) accentAmber.copy(alpha = 0.65f) else accentBlue.copy(alpha = 0.35f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { audioModelMenuOpen = true }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            tint = if (isCalibrating) accentAmber else accentBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = AppStrings.tr(
                                    "Модель звука: $currentMethodTitle",
                                    "Sound Model: $currentMethodTitle"
                                ),
                                color = textPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isCalibrating) {
                                    VolumeController.calibrationStatusText.ifBlank {
                                        AppStrings.tr("Идёт автотест +1 / −1...", "Running +1 / −1 probe...")
                                    }
                                } else {
                                    syncedHint
                                },
                                color = if (isCalibrating) accentAmber else textSecondary,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = accentBlue.copy(alpha = 0.18f),
                            modifier = Modifier.clickable {
                                VolumeController.runAutoCalibrationProbe(context) { _, _ ->
                                    onStateChanged()
                                }
                                onStateChanged()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Calibrate",
                                tint = accentBlue,
                                modifier = Modifier
                                    .padding(5.dp)
                                    .size(14.dp)
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = "Select Audio Model",
                            tint = textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            DropdownMenu(
                expanded = audioModelMenuOpen,
                onDismissRequest = { audioModelMenuOpen = false },
                modifier = Modifier.background(if (isNight) Color(0xFF0F172A) else Color.White)
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = AppStrings.tr(
                                "🔄 Автотест прошивки (+1 / −1 и сверка)",
                                "🔄 Auto-Probe Firmware (+1 / −1 sync)"
                            ),
                            color = accentGreen,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    },
                    onClick = {
                        audioModelMenuOpen = false
                        applyAudioControlMethod(context, AudioControlMethod.AUTO)
                        onStateChanged()
                    }
                )
                HorizontalDivider(color = cardBorder)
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
                            audioModelMenuOpen = false
                            applyAudioControlMethod(context, method)
                            onStateChanged()
                        }
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Speedometer3DGauge(
                speedKmh = currentSpeed,
                unitLabel = AppStrings.tr("км/ч", "km/h"),
                isNight = isNight,
                accentBlue = accentBlue,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                modifier = Modifier.size(146.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (SettingsStore.isMuted || displayVol == 0) "MUTE" else "$displayVol",
                        color = if (SettingsStore.isMuted) accentAmber else textPrimary,
                        fontSize = 40.sp,
                        fontWeight = FontWeight.Black,
                        lineHeight = 40.sp
                    )
                    if (!SettingsStore.isMuted && displayVol > 0) {
                        Text(
                            text = "/ $maxVol",
                            color = textSecondary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 5.dp)
                        )
                    }
                }

                val volFraction = if (SettingsStore.isMuted) 0f else (displayVol.toFloat() / maxVol).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(if (isNight) Color(0xFF1E293B) else Color(0xFFE2E8F0))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(volFraction)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(Color(0xFF0284C7), accentBlue, accentGreen)
                                )
                            )
                    )
                }

                val boostSign = if (SettingsStore.currentVolumeBoost >= 0) "+" else ""
                Text(
                    text = AppStrings.tr(
                        "База: ${SettingsStore.baseVolume}  •  Прирост: $boostSign${SettingsStore.currentVolumeBoost}",
                        "Base: ${SettingsStore.baseVolume}  •  Boost: $boostSign${SettingsStore.currentVolumeBoost}"
                    ),
                    color = accentBlue,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TactileButton3D(
                        onClick = {
                            VolumeController.stepVolume(context, -1, showUi = true)
                            onStateChanged()
                        },
                        isNight = isNight,
                        cornerRadius = 14.dp,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                    ) {
                        Text(
                            text = "−",
                            color = accentBlue,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Black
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
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                    ) {
                        Text(
                            text = "+",
                            color = accentBlue,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Black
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
                text = AppStrings.tr("Кривая скорости:", "Speed Curve:"),
                color = textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Surface(
                shape = RoundedCornerShape(7.dp),
                color = accentBlue.copy(alpha = 0.14f),
                modifier = Modifier.clickable { onOpenCustomCurve() }
            ) {
                Text(
                    text = "${SettingsStore.speedThreshold1}→+${SettingsStore.speedBoost1}  •  ${SettingsStore.speedThreshold2}→+${SettingsStore.speedBoost2}  •  ${SettingsStore.speedThreshold3}→+${SettingsStore.speedBoost3}",
                    color = accentBlue,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        Spacer(Modifier.height(8.dp))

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
                    shape = RoundedCornerShape(11.dp),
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
        if (ver.isNotEmpty()) "v. $ver" else "v. 3.0"
    }.getOrDefault("v. 3.0")
}
