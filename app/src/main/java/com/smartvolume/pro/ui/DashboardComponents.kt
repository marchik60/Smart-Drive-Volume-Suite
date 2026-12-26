package com.smartvolume.pro.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.smartvolume.pro.audio.MediaControlHelper
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.CarFinderHelper
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.network.HotspotController
import com.smartvolume.pro.pro.ProDriveFeaturesManager
import com.smartvolume.pro.service.VoiceAssistantManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun VolumeAndMediaCard(
    context: Context,
    isNight: Boolean,
    cardBg: Color,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color,
    onShowToast: (String) -> Unit,
    onUiChanged: () -> Unit,
    modifier: Modifier = Modifier
) {
    val maxSteps = VolumeController.getMaxVolumeSteps(context).coerceAtLeast(15)
    val displayVol = VolumeController.getDisplayVolume(context).coerceIn(0, maxSteps)
    val effectiveBase = SettingsStore.baseVolume.coerceIn(0, maxSteps)
    val boost = SettingsStore.currentVolumeBoost
    val isMuted = SettingsStore.isMuted

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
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
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isMuted) Color(0xFFEF4444).copy(alpha = 0.18f) else accentBlue.copy(alpha = 0.16f),
                        modifier = Modifier
                            .size(34.dp)
                            .clickable {
                                VolumeController.toggleMute(context)
                                onUiChanged()
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "Mute",
                                tint = if (isMuted) Color(0xFFEF4444) else accentBlue,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Column {
                        Text(
                            text = AppStrings.tr("ГРОМКОСТЬ ГУ", "HEAD UNIT VOLUME"),
                            color = textSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp
                        )
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (isMuted) "MUTE" else "$displayVol",
                                color = if (isMuted) Color(0xFFEF4444) else textPrimary,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Black
                            )
                            Text(
                                text = "/ $maxSteps",
                                color = textSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(bottom = 3.dp)
                            )
                            if (boost > 0 && !isMuted) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = accentGreen.copy(alpha = 0.18f),
                                    modifier = Modifier.padding(bottom = 3.dp)
                                ) {
                                    Text(
                                        text = "+$boost авто",
                                        color = accentGreen,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isNight) Color(0xFF1E293B) else Color(0xFFE2E8F0),
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier
                            .size(40.dp)
                            .clickable {
                                VolumeController.stepVolume(context, -1, showUi = true)
                                val nextBase = (VolumeController.getDisplayVolume(context) - SettingsStore.currentVolumeBoost)
                                    .coerceIn(0, maxSteps)
                                SettingsStore.baseVolume = nextBase
                                SettingsStore.save(context)
                                onUiChanged()
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Remove,
                                contentDescription = "-1",
                                tint = textPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accentBlue,
                        modifier = Modifier
                            .size(40.dp)
                            .clickable {
                                VolumeController.stepVolume(context, 1, showUi = true)
                                val nextBase = (VolumeController.getDisplayVolume(context) - SettingsStore.currentVolumeBoost)
                                    .coerceIn(0, maxSteps)
                                SettingsStore.baseVolume = nextBase
                                SettingsStore.save(context)
                                onUiChanged()
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "+1",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Slider(
                    value = displayVol.toFloat().coerceIn(0f, maxSteps.toFloat()),
                    onValueChange = { raw ->
                        val target = raw.roundToInt().coerceIn(0, maxSteps)
                        val newBase = (target - SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
                        SettingsStore.baseVolume = newBase
                        VolumeController.setExactVolume(context, target, showUi = true)
                        onUiChanged()
                    },
                    onValueChangeFinished = {
                        SettingsStore.save(context)
                        onUiChanged()
                    },
                    valueRange = 0f..maxSteps.toFloat(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = AppStrings.tr("Базовая (стоянка): $effectiveBase", "Base (stopped): $effectiveBase"),
                        color = textSecondary,
                        fontSize = 10.5.sp
                    )
                    Text(
                        text = AppStrings.tr("Шкала ГУ: 0..$maxSteps", "HU Scale: 0..$maxSteps"),
                        color = accentBlue,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Блок мультимедиа
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (isNight) Color(0xFF0B1324) else Color(0xFFF1F5F9),
                border = BorderStroke(1.dp, cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val title = SettingsStore.currentTrackTitle.ifBlank {
                            AppStrings.tr("Мультимедиа не воспроизводится", "No active media track")
                        }
                        val artist = SettingsStore.currentTrackArtist.ifBlank {
                            AppStrings.tr("Управление плеером и радио", "Player & radio transport")
                        }
                        Text(
                            text = title,
                            color = textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = artist,
                            color = textSecondary,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    MediaRoundButton(
                        icon = Icons.Default.SkipPrevious,
                        contentDesc = "Prev",
                        isNight = isNight,
                        tint = textPrimary
                    ) {
                        MediaControlHelper.previousTrack(context)
                        onUiChanged()
                    }

                    MediaRoundButton(
                        icon = if (SettingsStore.isMediaPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDesc = "PlayPause",
                        isNight = isNight,
                        tint = Color.White,
                        bgOverride = accentBlue
                    ) {
                        MediaControlHelper.playPause(context)
                        onUiChanged()
                    }

                    MediaRoundButton(
                        icon = Icons.Default.SkipNext,
                        contentDesc = "Next",
                        isNight = isNight,
                        tint = textPrimary
                    ) {
                        MediaControlHelper.nextTrack(context)
                        onUiChanged()
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaRoundButton(
    icon: ImageVector,
    contentDesc: String,
    isNight: Boolean,
    tint: Color,
    bgOverride: Color? = null,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = bgOverride ?: if (isNight) Color(0xFF1E293B) else Color(0xFFE2E8F0),
        modifier = Modifier
            .size(34.dp)
            .clickable { onClick() }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDesc,
                tint = tint,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
fun QuickControlDockCard(
    context: Context,
    isPro: Boolean,
    isNight: Boolean,
    cardBg: Color,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color,
    accentAmber: Color,
    onOpenSettings: () -> Unit,
    onOpenCarPlay: () -> Unit,
    onOpenProModal: () -> Unit,
    onShowToast: (String) -> Unit,
    onUiChanged: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = AppStrings.tr("БЫСТРЫЙ ДОСТУП И СЕРВИСЫ", "QUICK DOCK & SERVICES"),
                    color = textSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp
                )

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isPro) accentGreen.copy(alpha = 0.16f) else accentAmber.copy(alpha = 0.16f),
                    modifier = Modifier.clickable {
                        if (!isPro) onOpenProModal() else onOpenSettings()
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = if (isPro) accentGreen else accentAmber,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = if (isPro) "PRO ACTIVE" else "UNLOCK PRO",
                            color = if (isPro) accentGreen else accentAmber,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            // Верхний ряд быстрых плиток
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickDockTile(
                    icon = Icons.Default.Mic,
                    title = SettingsStore.resolveAssistantDisplayName(),
                    subtitle = if (SettingsStore.isVoiceListeningActive) {
                        AppStrings.tr("Слушаю", "Listening")
                    } else if (SettingsStore.voiceAssistantEnabled) {
                        AppStrings.tr("Активен", "Ready")
                    } else {
                        AppStrings.tr("Нажать", "Tap")
                    },
                    isActive = SettingsStore.voiceAssistantEnabled || SettingsStore.isVoiceListeningActive,
                    activeColor = accentBlue,
                    isNight = isNight,
                    cardBorder = cardBorder,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    modifier = Modifier.weight(1f)
                ) {
                    VoiceAssistantManager.triggerManualCommand(context)
                    onUiChanged()
                }

                QuickDockTile(
                    icon = Icons.Default.WifiTethering,
                    title = AppStrings.tr("Wi-Fi Точка", "Hotspot"),
                    subtitle = if (SettingsStore.isHotspotActive) {
                        AppStrings.tr("Раздаёт", "Active")
                    } else {
                        AppStrings.tr("Выкл", "Off")
                    },
                    isActive = SettingsStore.isHotspotActive,
                    activeColor = accentGreen,
                    isNight = isNight,
                    cardBorder = cardBorder,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    modifier = Modifier.weight(1f)
                ) {
                    HotspotController.toggleHotspot(context)
                    onUiChanged()
                }

                QuickDockTile(
                    icon = Icons.Default.DirectionsCar,
                    title = "CarPlay / AA",
                    subtitle = AppStrings.tr("Ресивер", "Receiver"),
                    isActive = isPro,
                    activeColor = accentAmber,
                    isNight = isNight,
                    cardBorder = cardBorder,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    modifier = Modifier.weight(1f)
                ) {
                    onOpenCarPlay()
                }
            }

            // Нижний ряд: парковка, навигация и настройки
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val parkedTimeStr = if (SettingsStore.parkedTimestampMs > 0L) {
                    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(SettingsStore.parkedTimestampMs))
                } else {
                    AppStrings.tr("Запомнить", "Save spot")
                }

                QuickDockTile(
                    icon = Icons.Default.LocalParking,
                    title = AppStrings.tr("Парковка", "Parking"),
                    subtitle = parkedTimeStr,
                    isActive = SettingsStore.parkedLat != 0f || SettingsStore.parkedLon != 0f,
                    activeColor = accentBlue,
                    isNight = isNight,
                    cardBorder = cardBorder,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    modifier = Modifier.weight(1f)
                ) {
                    if (SettingsStore.parkedLat != 0f || SettingsStore.parkedLon != 0f) {
                        CarFinderHelper.findMyCar(context)
                    } else {
                        CarFinderHelper.saveCurrentLocationAsParked(context)
                        onShowToast(AppStrings.tr("Точка парковки сохранена", "Parking spot saved"))
                    }
                    onUiChanged()
                }

                QuickDockTile(
                    icon = Icons.Default.Home,
                    title = AppStrings.tr("Домой", "Go Home"),
                    subtitle = if (SettingsStore.homeLat != 0f) {
                        AppStrings.tr("Маршрут", "Navigate")
                    } else {
                        AppStrings.tr("Якорь", "Set anchor")
                    },
                    isActive = SettingsStore.homeLat != 0f,
                    activeColor = accentGreen,
                    isNight = isNight,
                    cardBorder = cardBorder,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    modifier = Modifier.weight(1f)
                ) {
                    if (!isPro) {
                        onOpenProModal()
                    } else if (SettingsStore.homeLat != 0f) {
                        ProDriveFeaturesManager.navigateToAnchor(context, isHome = true)
                    } else {
                        ProDriveFeaturesManager.saveCurrentAnchor(context, isHome = true)
                        onShowToast(AppStrings.tr("Текущая точка сохранена как «Дом»", "Current spot saved as Home"))
                    }
                    onUiChanged()
                }

                QuickDockTile(
                    icon = Icons.Default.Settings,
                    title = AppStrings.tr("Настройки", "Settings"),
                    subtitle = AppStrings.tr("Все модули", "All modules"),
                    isActive = false,
                    activeColor = accentBlue,
                    isNight = isNight,
                    cardBorder = cardBorder,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    modifier = Modifier.weight(1f)
                ) {
                    onOpenSettings()
                }
            }
        }
    }
}

@Composable
private fun QuickDockTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isActive: Boolean,
    activeColor: Color,
    isNight: Boolean,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isActive) {
            activeColor.copy(alpha = if (isNight) 0.18f else 0.12f)
        } else {
            if (isNight) Color(0xFF0D1629) else Color(0xFFF1F5F9)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) activeColor.copy(alpha = 0.55f) else cardBorder
        ),
        modifier = modifier
            .height(64.dp)
            .clickable { onClick() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (isActive) activeColor else textPrimary,
                    modifier = Modifier.size(16.dp)
                )
                if (isActive) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(activeColor)
                    )
                }
            }
            Column {
                Text(
                    text = title,
                    color = textPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = if (isActive) activeColor else textSecondary,
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun OverlayCompactBar(
    context: Context,
    isNight: Boolean,
    accentBlue: Color,
    accentGreen: Color,
    onOpenFullScreen: () -> Unit,
    onUiChanged: () -> Unit
) {
    val maxSteps = VolumeController.getMaxVolumeSteps(context).coerceAtLeast(15)
    val vol = VolumeController.getDisplayVolume(context).coerceIn(0, maxSteps)
    val textPrimary = if (isNight) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textSecondary = if (isNight) Color(0xFF94A3B8) else Color(0xFF475569)
    val bg = if (isNight) Color(0xF00B1324) else Color(0xF5FFFFFF)
    val border = if (isNight) Color(0xFF1E293B) else Color(0xFFCBD5E1)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = Modifier
            .fillMaxSize()
            .padding(6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.clickable { onOpenFullScreen() }
            ) {
                Surface(
                    shape = CircleShape,
                    color = accentBlue.copy(alpha = 0.18f),
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.DirectionsCar,
                            contentDescription = null,
                            tint = accentBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = "${SettingsStore.currentSpeedKmh.roundToInt()} км/ч",
                        color = textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = AppStrings.tr("Нажмите для открытия", "Tap to expand"),
                        color = textSecondary,
                        fontSize = 10.sp
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isNight) Color(0xFF1E293B) else Color(0xFFE2E8F0),
                    modifier = Modifier
                        .size(34.dp)
                        .clickable {
                            VolumeController.stepVolume(context, -1, showUi = false)
                            onUiChanged()
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Remove,
                            contentDescription = "-1",
                            tint = textPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Text(
                    text = if (SettingsStore.isMuted) "MUTE" else "$vol/$maxSteps",
                    color = if (SettingsStore.isMuted) Color(0xFFEF4444) else accentGreen,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.clickable {
                        VolumeController.toggleMute(context)
                        onUiChanged()
                    }
                )

                Surface(
                    shape = CircleShape,
                    color = accentBlue,
                    modifier = Modifier
                        .size(34.dp)
                        .clickable {
                            VolumeController.stepVolume(context, 1, showUi = false)
                            onUiChanged()
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "+1",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = if (isNight) Color(0xFF1E293B) else Color(0xFFE2E8F0),
                    modifier = Modifier
                        .size(34.dp)
                        .clickable {
                            MediaControlHelper.playPause(context)
                            onUiChanged()
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (SettingsStore.isMediaPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = textPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CarPlayReceiverDialog(
    context: Context,
    isNight: Boolean,
    accentBlue: Color,
    accentGreen: Color,
    accentAmber: Color,
    onDismiss: () -> Unit
) {
    val bg = if (isNight) Color(0xFF0A1120) else Color(0xFFF8FAFC)
    val cardBg = if (isNight) Color(0xFF111C33) else Color.White
    val border = if (isNight) Color(0xFF1E293B) else Color(0xFFCBD5E1)
    val textPrimary = if (isNight) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textSecondary = if (isNight) Color(0xFF94A3B8) else Color(0xFF475569)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = bg,
            border = BorderStroke(1.dp, border),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .padding(12.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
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
                        Icon(
                            imageVector = Icons.Default.DirectionsCar,
                            contentDescription = null,
                            tint = accentBlue,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = AppStrings.tr(
                                "Ресивер Android Auto / Apple CarPlay",
                                "Android Auto / Apple CarPlay Receiver"
                            ),
                            color = textPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = border.copy(alpha = 0.45f),
                        modifier = Modifier
                            .size(32.dp)
                            .clickable { onDismiss() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = textPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = AppStrings.tr(
                                "Автоматическое переключение звука, навигации и звонков при подключении смартфона по USB-кабелю или Wi-Fi / Bluetooth.",
                                "Automatic audio, navigation & call routing when connecting smartphone via USB cable or Wi-Fi / Bluetooth."
                            ),
                            color = textSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatusPillBadge(
                                icon = Icons.Default.BluetoothConnected,
                                text = if (SettingsStore.isCarConnected) "BT: Connected" else "BT: Standby",
                                color = if (SettingsStore.isCarConnected) accentGreen else textSecondary
                            )
                            StatusPillBadge(
                                icon = Icons.Default.WifiTethering,
                                text = if (SettingsStore.isHotspotActive) "Wi-Fi Bridge: ON" else "Wi-Fi Bridge: Ready",
                                color = if (SettingsStore.isHotspotActive) accentGreen else accentBlue
                            )
                            StatusPillBadge(
                                icon = Icons.Default.Navigation,
                                text = "HUD Sync: ON",
                                color = accentAmber
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            if (!SettingsStore.isHotspotActive) {
                                HotspotController.toggleHotspot(context)
                            }
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accentBlue),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = AppStrings.tr("Запустить беспроводной мост", "Start Wireless Bridge"),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_WIFI_SETTINGS).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            }
                            onDismiss()
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = AppStrings.tr("Wi-Fi ГУ", "HU Wi-Fi"),
                            color = accentBlue,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPillBadge(
    icon: ImageVector,
    text: String,
    color: Color
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = text,
                color = color,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
