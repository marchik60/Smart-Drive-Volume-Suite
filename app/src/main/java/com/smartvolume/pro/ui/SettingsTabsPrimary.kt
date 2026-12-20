package com.smartvolume.pro.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.CustomCurvePoint
import com.smartvolume.pro.data.OverlayPositionMode
import com.smartvolume.pro.data.OverlayWidgetLayout
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.SpeedUnit
import com.smartvolume.pro.data.VolumeProfilePreset
import com.smartvolume.pro.data.VolumeEngine
import com.smartvolume.pro.service.MediaNotificationListener
import kotlin.math.roundToInt

data class SettingsTabStyle(
    val isNight: Boolean,
    val cardBg: Color,
    val cardBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accentBlue: Color,
    val accentGreen: Color,
    val accentAmber: Color
) {
    @Composable
    fun chipColors(): SelectableChipColors = FilterChipDefaults.filterChipColors(
        containerColor = if (isNight) Color(0xFF132038) else Color(0xFFE2E8F0),
        labelColor = textPrimary,
        selectedContainerColor = accentBlue,
        selectedLabelColor = Color.White
    )

    @Composable
    fun textFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = textPrimary,
        unfocusedTextColor = textPrimary,
        disabledTextColor = textSecondary,
        focusedBorderColor = accentBlue,
        unfocusedBorderColor = cardBorder,
        disabledBorderColor = cardBorder.copy(alpha = 0.5f),
        focusedLabelColor = accentBlue,
        unfocusedLabelColor = textSecondary,
        disabledLabelColor = textSecondary,
        cursorColor = accentBlue
    )
}

@Composable
fun ProSectionDivider(accentAmber: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Star,
            contentDescription = null,
            tint = accentAmber,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = AppStrings.tr("МОДУЛИ SMART DRIVE PRO", "SMART DRIVE PRO MODULES"),
            color = accentAmber,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp
        )
    }
}

@Composable
fun ProSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    isPro: Boolean,
    textPrimary: Color,
    textSecondary: Color,
    accentAmber: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    color = textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    shape = RoundedCornerShape(5.dp),
                    color = accentAmber.copy(alpha = 0.22f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (!isPro) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = accentAmber,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                        Text(
                            text = "PRO",
                            color = accentAmber,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
            Text(
                text = subtitle,
                color = textSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
fun AudioSettingsTab(
    context: Context,
    isPro: Boolean,
    style: SettingsTabStyle,
    requireProOrWarn: (() -> Unit) -> Unit,
    onThemeUpdated: () -> Unit,
    onUiChanged: () -> Unit
) {
    val chipColors = style.chipColors()
    var localTick by remember { mutableIntStateOf(0) }

    var minVol by remember(SettingsStore.minVolume) { mutableIntStateOf(SettingsStore.minVolume) }
    var maxVol by remember(SettingsStore.maxVolume) { mutableIntStateOf(SettingsStore.maxVolume) }
    var thr1 by remember(SettingsStore.speedThreshold1) { mutableIntStateOf(SettingsStore.speedThreshold1) }
    var thr2 by remember(SettingsStore.speedThreshold2) { mutableIntStateOf(SettingsStore.speedThreshold2) }
    var thr3 by remember(SettingsStore.speedThreshold3) { mutableIntStateOf(SettingsStore.speedThreshold3) }
    var safeStartMax by remember(SettingsStore.safeStartMaxVolume) {
        mutableIntStateOf(SettingsStore.safeStartMaxVolume)
    }
    var bassBoostLevel by remember(SettingsStore.adaptiveBassBoostPercent) {
        mutableIntStateOf(SettingsStore.adaptiveBassBoostPercent)
    }
    var selectedCurveIdx by remember { mutableIntStateOf(0) }

    val maxSystemVol = remember { VolumeEngine.getMaxSystemVolume(context).coerceAtLeast(15) }

    Text(
        text = AppStrings.tr("Язык интерфейса и единицы скорости", "Language & Speed Units"),
        color = style.textPrimary,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = SettingsStore.appLanguage == "ru" && localTick >= 0,
            onClick = {
                SettingsStore.appLanguage = "ru"
                SettingsStore.save(context)
                onThemeUpdated()
                localTick++
                onUiChanged()
            },
            colors = chipColors,
            label = { Text("Русский") }
        )
        FilterChip(
            selected = SettingsStore.appLanguage == "en" && localTick >= 0,
            onClick = {
                SettingsStore.appLanguage = "en"
                SettingsStore.save(context)
                onThemeUpdated()
                localTick++
                onUiChanged()
            },
            colors = chipColors,
            label = { Text("English") }
        )
        FilterChip(
            selected = SettingsStore.speedUnit == SpeedUnit.KMH && localTick >= 0,
            onClick = {
                SettingsStore.speedUnit = SpeedUnit.KMH
                SettingsStore.save(context)
                localTick++
                onUiChanged()
            },
            colors = chipColors,
            label = { Text("км/ч (km/h)") }
        )
        FilterChip(
            selected = SettingsStore.speedUnit == SpeedUnit.MPH && localTick >= 0,
            onClick = {
                SettingsStore.speedUnit = SpeedUnit.MPH
                SettingsStore.save(context)
                localTick++
                onUiChanged()
            },
            colors = chipColors,
            label = { Text("мили/ч (mph)") }
        )
    }

    SettingSwitchRow(
        title = AppStrings.tr("Автогромкость от скорости (GPS)", "Auto Speed Volume (GPS)"),
        subtitle = AppStrings.tr(
            "Плавное повышение и снижение громкости мультимедиа при разгоне и торможении",
            "Smoothly adjust media volume based on driving speed"
        ),
        checked = SettingsStore.autoVolumeEnabled && localTick >= 0,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary
    ) {
        SettingsStore.autoVolumeEnabled = it
        SettingsStore.save(context)
        localTick++
        onUiChanged()
    }

    Text(
        text = AppStrings.tr("Профиль кривой громкости", "Volume Curve Preset"),
        color = style.textPrimary,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(
            VolumeProfilePreset.SMOOTH to AppStrings.tr("Плавный", "Smooth"),
            VolumeProfilePreset.CITY to AppStrings.tr("Город", "City"),
            VolumeProfilePreset.HIGHWAY to AppStrings.tr("Трасса", "Highway"),
            VolumeProfilePreset.AGGRESSIVE to AppStrings.tr("Динамичный", "Dynamic")
        ).forEach { (preset, label) ->
            FilterChip(
                selected = !SettingsStore.useCustomCurve && SettingsStore.volumePreset == preset && localTick >= 0,
                onClick = {
                    SettingsStore.useCustomCurve = false
                    SettingsStore.volumePreset = preset
                    SettingsStore.save(context)
                    localTick++
                    onUiChanged()
                },
                colors = chipColors,
                label = { Text(label) }
            )
        }
    }

    // Диапазон громкости (Мин / Макс)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = style.cardBorder.copy(alpha = 0.24f),
        border = BorderStroke(1.dp, style.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = AppStrings.tr(
                    "Диапазон громкости: от $minVol до $maxVol (из $maxSystemVol)",
                    "Volume Range: $minVol to $maxVol (of $maxSystemVol)"
                ),
                color = style.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = AppStrings.tr("Минимальная громкость (на стоянке): $minVol", "Min Volume (Stopped): $minVol"),
                color = style.textSecondary,
                fontSize = 12.sp
            )
            Slider(
                value = minVol.toFloat(),
                onValueChange = { raw ->
                    val next = raw.roundToInt().coerceIn(0, maxSystemVol - 1)
                    minVol = next
                    SettingsStore.minVolume = next
                    if (maxVol <= next) {
                        maxVol = (next + 1).coerceAtMost(maxSystemVol)
                        SettingsStore.maxVolume = maxVol
                    }
                },
                onValueChangeFinished = {
                    SettingsStore.save(context)
                    localTick++
                    onUiChanged()
                },
                valueRange = 0f..(maxSystemVol - 1).toFloat()
            )

            Text(
                text = AppStrings.tr("Максимальная громкость (на скорости): $maxVol", "Max Volume (At Speed): $maxVol"),
                color = style.textSecondary,
                fontSize = 12.sp
            )
            Slider(
                value = maxVol.toFloat(),
                onValueChange = { raw ->
                    val next = raw.roundToInt().coerceIn(1, maxSystemVol)
                    maxVol = next
                    SettingsStore.maxVolume = next
                    if (minVol >= next) {
                        minVol = (next - 1).coerceAtLeast(0)
                        SettingsStore.minVolume = minVol
                    }
                },
                onValueChangeFinished = {
                    SettingsStore.save(context)
                    localTick++
                    onUiChanged()
                },
                valueRange = 1f..maxSystemVol.toFloat()
            )

            DividerLine(style.cardBorder)

            Text(
                text = AppStrings.tr(
                    "Пороги скорости: $thr1 / $thr2 / $thr3 км/ч",
                    "Speed Thresholds: $thr1 / $thr2 / $thr3 km/h"
                ),
                color = style.textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    Triple(20, 50, 80) to AppStrings.tr("Город (20/50/80)", "City (20/50/80)"),
                    Triple(30, 65, 95) to AppStrings.tr("Стандарт (30/65/95)", "Standard (30/65/95)"),
                    Triple(40, 80, 110) to AppStrings.tr("Трасса (40/80/110)", "Highway (40/80/110)")
                ).forEach { (triple, label) ->
                    FilterChip(
                        selected = thr1 == triple.first && thr2 == triple.second && thr3 == triple.third,
                        onClick = {
                            thr1 = triple.first
                            thr2 = triple.second
                            thr3 = triple.third
                            SettingsStore.speedThreshold1 = thr1
                            SettingsStore.speedThreshold2 = thr2
                            SettingsStore.speedThreshold3 = thr3
                            SettingsStore.save(context)
                            localTick++
                            onUiChanged()
                        },
                        colors = chipColors,
                        label = { Text(label, fontSize = 11.sp) }
                    )
                }
            }
        }
    }

    ProSectionDivider(accentAmber = style.accentAmber)

    // Графический редактор кривой (PRO)
    ProSwitchRow(
        title = AppStrings.tr("Свой график кривой (5 точек)", "Custom 5-Point Volume Curve"),
        subtitle = AppStrings.tr(
            "Точная настройка уровня громкости для каждой скорости движения",
            "Fine-tune target volume for 5 speed checkpoints"
        ),
        checked = isPro && SettingsStore.useCustomCurve && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.useCustomCurve = desired
            SettingsStore.save(context)
            localTick++
            onUiChanged()
        }
    }

    if (isPro && SettingsStore.useCustomCurve && localTick >= 0) {
        val points = SettingsStore.customCurvePoints
        val safeIdx = selectedCurveIdx.coerceIn(0, (points.size - 1).coerceAtLeast(0))

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = style.cardBorder.copy(alpha = 0.25f),
            border = BorderStroke(1.dp, style.accentBlue.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                ) {
                    val w = size.width
                    val h = size.height
                    val padX = 16.dp.toPx()
                    val padY = 14.dp.toPx()
                    val usableW = (w - padX * 2).coerceAtLeast(1f)
                    val usableH = (h - padY * 2).coerceAtLeast(1f)

                    // Сетка
                    for (g in 0..4) {
                        val gy = padY + usableH * (g / 4f)
                        drawLine(
                            color = style.cardBorder.copy(alpha = 0.5f),
                            start = Offset(padX, gy),
                            end = Offset(w - padX, gy),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    if (points.isNotEmpty()) {
                        val path = Path()
                        points.forEachIndexed { idx, pt ->
                            val x = padX + (pt.speedKmh.coerceIn(0, 140) / 140f) * usableW
                            val y = padY + (1f - (pt.volume.coerceIn(0, maxSystemVol).toFloat() / maxSystemVol)) * usableH
                            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(
                            path = path,
                            color = style.accentBlue,
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )

                        points.forEachIndexed { idx, pt ->
                            val x = padX + (pt.speedKmh.coerceIn(0, 140) / 140f) * usableW
                            val y = padY + (1f - (pt.volume.coerceIn(0, maxSystemVol).toFloat() / maxSystemVol)) * usableH
                            val active = idx == safeIdx
                            drawCircle(
                                color = if (active) style.accentAmber else style.accentGreen,
                                radius = if (active) 7.dp.toPx() else 5.dp.toPx(),
                                center = Offset(x, y)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    points.forEachIndexed { idx, pt ->
                        FilterChip(
                            selected = safeIdx == idx,
                            onClick = { selectedCurveIdx = idx },
                            colors = chipColors,
                            label = {
                                Text(
                                    text = "${pt.speedKmh} км/ч → ${pt.volume}",
                                    fontSize = 11.sp
                                )
                            }
                        )
                    }
                }

                points.getOrNull(safeIdx)?.let { activePt ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = AppStrings.tr(
                                "Точка ${activePt.speedKmh} км/ч: громкость ${activePt.volume}",
                                "Point ${activePt.speedKmh} km/h: volume ${activePt.volume}"
                            ),
                            color = style.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = style.cardBorder.copy(alpha = 0.55f),
                                modifier = Modifier.clickable {
                                    val updated = points.toMutableList()
                                    updated[safeIdx] = CustomCurvePoint(
                                        speedKmh = activePt.speedKmh,
                                        volume = (activePt.volume - 1).coerceIn(0, maxSystemVol)
                                    )
                                    SettingsStore.customCurvePoints = updated
                                    SettingsStore.save(context)
                                    localTick++
                                    onUiChanged()
                                }
                            ) {
                                Box(modifier = Modifier.padding(6.dp)) {
                                    Icon(
                                        imageVector = Icons.Default.Remove,
                                        contentDescription = "-",
                                        tint = style.textPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = style.cardBorder.copy(alpha = 0.55f),
                                modifier = Modifier.clickable {
                                    val updated = points.toMutableList()
                                    updated[safeIdx] = CustomCurvePoint(
                                        speedKmh = activePt.speedKmh,
                                        volume = (activePt.volume + 1).coerceIn(0, maxSystemVol)
                                    )
                                    SettingsStore.customCurvePoints = updated
                                    SettingsStore.save(context)
                                    localTick++
                                    onUiChanged()
                                }
                            ) {
                                Box(modifier = Modifier.padding(6.dp)) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = "+",
                                        tint = style.textPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    ProSwitchRow(
        title = AppStrings.tr("Безопасный старт (защита от резкого звука)", "Safe Start Volume Limit"),
        subtitle = AppStrings.tr(
            "Ограничивать громкость до $safeStartMax при запуске двигателя или подключении авто",
            "Cap initial volume at $safeStartMax when ignition turns on"
        ),
        checked = isPro && SettingsStore.safeStartEnabled && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.safeStartEnabled = desired
            SettingsStore.save(context)
            localTick++
        }
    }

    if (isPro && SettingsStore.safeStartEnabled && localTick >= 0) {
        Text(
            text = AppStrings.tr("Потолок при старте: $safeStartMax", "Safe Start Cap: $safeStartMax"),
            color = style.textSecondary,
            fontSize = 12.sp
        )
        Slider(
            value = safeStartMax.toFloat(),
            onValueChange = { raw ->
                val next = raw.roundToInt().coerceIn(2, maxSystemVol)
                safeStartMax = next
                SettingsStore.safeStartMaxVolume = next
            },
            onValueChangeFinished = {
                SettingsStore.save(context)
                localTick++
            },
            valueRange = 2f..maxSystemVol.toFloat()
        )
    }

    ProSwitchRow(
        title = AppStrings.tr("Адаптивный бас (тонкомпенсация в пробке)", "Adaptive Low-Speed Bass"),
        subtitle = AppStrings.tr(
            "Мягкое усиление низких частот (+$bassBoostLevel%) на малой скорости",
            "Boost bass (+$bassBoostLevel%) at low speeds"
        ),
        checked = isPro && SettingsStore.adaptiveBassEnabled && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.adaptiveBassEnabled = desired
            SettingsStore.save(context)
            localTick++
        }
    }

    if (isPro && SettingsStore.adaptiveBassEnabled && localTick >= 0) {
        Slider(
            value = bassBoostLevel.toFloat(),
            onValueChange = { raw ->
                val next = raw.roundToInt().coerceIn(10, 100)
                bassBoostLevel = next
                SettingsStore.adaptiveBassBoostPercent = next
            },
            onValueChangeFinished = {
                SettingsStore.save(context)
                localTick++
            },
            valueRange = 10f..100f
        )
    }

    ProSwitchRow(
        title = AppStrings.tr("Приглушать музыку при подсказках навигатора и камер", "Audio Ducking on Nav & Radars"),
        subtitle = AppStrings.tr(
            "Снижать громкость музыки во время голосовых предупреждений",
            "Duck media volume during navigation or radar alerts"
        ),
        checked = isPro && SettingsStore.radarDuckingEnabled && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.radarDuckingEnabled = desired
            SettingsStore.save(context)
            localTick++
        }
    }
}

@Composable
fun VoiceSettingsTab(
    context: Context,
    isPro: Boolean,
    hasMicPermission: Boolean,
    hasMediaNotificationAccess: Boolean,
    style: SettingsTabStyle,
    onRequestAllPermissions: () -> Unit,
    requireProOrWarn: (() -> Unit) -> Unit,
    onNotice: (String) -> Unit,
    onUiChanged: () -> Unit
) {
    val chipColors = style.chipColors()
    val textFieldColors = style.textFieldColors()
    var localTick by remember { mutableIntStateOf(0) }
    var wakeWordInput by remember(SettingsStore.voiceWakeWord) {
        mutableStateOf(SettingsStore.voiceWakeWord)
    }
    var favPlayerInput by remember(SettingsStore.favoritePlayerPackage) {
        mutableStateOf(SettingsStore.favoritePlayerPackage)
    }
    var favRadioInput by remember(SettingsStore.favoriteRadioPackage) {
        mutableStateOf(SettingsStore.favoriteRadioPackage)
    }

    SettingSwitchRow(
        title = AppStrings.tr("Голосовой ассистент без рук", "Hands-Free Voice Assistant"),
        subtitle = AppStrings.tr(
            "Постоянное прослушивание ключевого слова «${SettingsStore.voiceWakeWord}»",
            "Always-on wake word listener (\"${SettingsStore.voiceWakeWord}\")"
        ),
        checked = SettingsStore.voiceAssistantEnabled && localTick >= 0,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary
    ) { enabled ->
        SettingsStore.voiceAssistantEnabled = enabled
        SettingsStore.save(context)
        localTick++
        onUiChanged()
        if (enabled && !hasMicPermission) {
            onRequestAllPermissions()
        } else {
            restartDriveService(context, reloadVoice = enabled)
        }
    }

    SettingSwitchRow(
        title = AppStrings.tr("Голосовая озвучка ответов (TTS)", "Spoken Voice Feedback (TTS)"),
        subtitle = AppStrings.tr(
            "Озвучивать подтверждения команд и предупреждения",
            "Speak command confirmations and safety alerts"
        ),
        checked = SettingsStore.voiceTtsFeedbackEnabled && localTick >= 0,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary
    ) {
        SettingsStore.voiceTtsFeedbackEnabled = it
        SettingsStore.save(context)
        localTick++
        onUiChanged()
    }

    OutlinedTextField(
        value = wakeWordInput,
        onValueChange = { wakeWordInput = it },
        label = {
            Text(
                AppStrings.tr(
                    "Своё имя ассистента (слово активации)",
                    "Custom Assistant Wake Word"
                )
            )
        },
        colors = textFieldColors,
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf("Марчик", "Джарвис", "Штурман", "Алиса", "Driver").forEach { presetName ->
            FilterChip(
                selected = wakeWordInput.equals(presetName, ignoreCase = true),
                onClick = { wakeWordInput = presetName },
                colors = chipColors,
                label = { Text(presetName, fontSize = 11.sp) }
            )
        }
    }

    Button(
        onClick = {
            val cleaned = wakeWordInput.trim().ifEmpty { "Марчик" }
            wakeWordInput = cleaned
            SettingsStore.voiceWakeWord = cleaned
            SettingsStore.save(context)
            restartDriveService(context, reloadVoice = SettingsStore.voiceAssistantEnabled)
            onNotice(
                AppStrings.tr(
                    "Имя ассистента обновлено: «$cleaned»",
                    "Assistant wake word updated: \"$cleaned\""
                )
            )
            localTick++
            onUiChanged()
        },
        colors = ButtonDefaults.buttonColors(containerColor = style.accentBlue),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = AppStrings.tr("Сохранить имя ассистента", "Save Assistant Wake Word"),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
        )
    }

    DividerLine(style.cardBorder)

    val notifGranted = hasMediaNotificationAccess || MediaNotificationListener.isNotificationAccessGranted(context)
    OutlinedButton(
        onClick = {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = if (notifGranted) {
                AppStrings.tr(
                    "Доступ к уведомлениям (Треки / Навигатор HUD): ВКЛ",
                    "Notification Access (Tracks / Nav HUD): ON"
                )
            } else {
                AppStrings.tr(
                    "Включить доступ к уведомлениям (для треков и HUD)",
                    "Enable Notification Access (for Tracks & HUD)"
                )
            },
            color = if (notifGranted) style.accentGreen else style.accentAmber,
            fontSize = 12.sp
        )
    }

    ProSectionDivider(accentAmber = style.accentAmber)

    ProSwitchRow(
        title = AppStrings.tr("Голосовая карусель плееров и радио", "Voice Media & Radio Carousel"),
        subtitle = AppStrings.tr(
            "Команда «Следующий плеер» / «Радио» переключает любимые приложения",
            "Say \"Next player\" or \"Radio\" to cycle media apps"
        ),
        checked = isPro && SettingsStore.mediaCarouselEnabled && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.mediaCarouselEnabled = desired
            SettingsStore.save(context)
            localTick++
        }
    }

    if (isPro) {
        OutlinedTextField(
            value = favPlayerInput,
            onValueChange = {
                favPlayerInput = it
                SettingsStore.favoritePlayerPackage = it.trim()
                SettingsStore.save(context)
            },
            label = { Text(AppStrings.tr("Пакет основного плеера", "Primary Player Package")) },
            colors = textFieldColors,
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = favRadioInput,
            onValueChange = {
                favRadioInput = it
                SettingsStore.favoriteRadioPackage = it.trim()
                SettingsStore.save(context)
            },
            label = { Text(AppStrings.tr("Пакет интернет-радио", "Internet Radio Package")) },
            colors = textFieldColors,
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
    }

    ProSwitchRow(
        title = AppStrings.tr("Гео-закладки («Якоря навигации»)", "Geo-Bookmarks (Navigation Anchors)"),
        subtitle = AppStrings.tr(
            "Команды «Запомни точку Дом / Работа / Гараж» и «Поехали Дом»",
            "Say \"Save point Home / Work\" and \"Navigate Home\""
        ),
        checked = isPro && SettingsStore.geoAnchorsEnabled && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.geoAnchorsEnabled = desired
            SettingsStore.save(context)
            localTick++
        }
    }

    // Справочник поддерживаемых голосовых команд
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = style.cardBorder.copy(alpha = 0.22f),
        border = BorderStroke(1.dp, style.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val w = SettingsStore.voiceWakeWord
            Text(
                text = AppStrings.tr("Примеры голосовых команд:", "Voice Command Examples:"),
                color = style.accentBlue,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = AppStrings.tr(
                    "• «$w, громче / тише / звук 12 / без звука»\n" +
                        "• «$w, следующий трек / пауза / продолжить»\n" +
                        "• «$w, навигатор / домой / на работу»\n" +
                        "• «$w, лимит 60 / запиши инцидент / включи запись» [PRO]",
                    "• \"$w, volume up / down / volume 12 / mute\"\n" +
                        "• \"$w, next track / pause / resume\"\n" +
                        "• \"$w, navigator / go home / go to work\"\n" +
                        "• \"$w, limit 60 / record incident / start recording\" [PRO]"
                ),
                color = style.textSecondary,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
        }
    }
}

@Composable
fun OverlaySettingsTab(
    context: Context,
    isPro: Boolean,
    hasOverlayPermission: Boolean,
    style: SettingsTabStyle,
    requireProOrWarn: (() -> Unit) -> Unit,
    onUiChanged: () -> Unit
) {
    val chipColors = style.chipColors()
    var localTick by remember { mutableIntStateOf(0) }
    var scalePercent by remember(SettingsStore.overlayScalePercent) {
        mutableFloatStateOf(SettingsStore.overlayScalePercent.toFloat())
    }
    var opacityPercent by remember(SettingsStore.overlayOpacityPercent) {
        mutableFloatStateOf(SettingsStore.overlayOpacityPercent.toFloat())
    }

    SettingSwitchRow(
        title = AppStrings.tr("Показывать плавающее окно управления", "Show Floating Control Bar"),
        subtitle = if (hasOverlayPermission) {
            AppStrings.tr(
                "Компактный виджет громкости, треков и микрофона поверх других приложений",
                "Compact volume, media & mic bar over other apps"
            )
        } else {
            AppStrings.tr(
                "Требуется разрешение «Поверх других окон»",
                "Requires \"Display over other apps\" permission"
            )
        },
        checked = SettingsStore.isOverlayVisible && localTick >= 0,
        textPrimary = style.textPrimary,
        textSecondary = if (hasOverlayPermission) style.textSecondary else style.accentAmber
    ) { enabled ->
        if (enabled && !hasOverlayPermission) {
            openOverlayPermission(context)
        }
        SettingsStore.isOverlayVisible = enabled
        SettingsStore.save(context)
        restartDriveService(context)
        localTick++
        onUiChanged()
    }

    if (!hasOverlayPermission) {
        OutlinedButton(
            onClick = { openOverlayPermission(context) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = AppStrings.tr("Открыть разрешение «Поверх других окон»", "Grant Overlay Permission"),
                color = style.accentAmber,
                fontSize = 12.sp
            )
        }
    }

    Text(
        text = AppStrings.tr("Компоновка плавающей панели", "Floating Bar Layout"),
        color = style.textPrimary,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(
            OverlayWidgetLayout.CAPSULE to AppStrings.tr("Капсула (Горизонтальная)", "Capsule (Horizontal)"),
            OverlayWidgetLayout.SIDEBAR to AppStrings.tr("Боковая (Вертикальная)", "Sidebar (Vertical)"),
            OverlayWidgetLayout.COMPACT_MINI to AppStrings.tr("Мини-кнопка", "Mini Pill")
        ).forEach { (layout, label) ->
            FilterChip(
                selected = SettingsStore.overlayLayout == layout && localTick >= 0,
                onClick = {
                    SettingsStore.overlayLayout = layout
                    SettingsStore.save(context)
                    restartDriveService(context)
                    localTick++
                    onUiChanged()
                },
                colors = chipColors,
                label = { Text(label, fontSize = 12.sp) }
            )
        }
    }

    Text(
        text = AppStrings.tr("Позиционирование и прилипание", "Position & Edge Snapping"),
        color = style.textPrimary,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(
            OverlayPositionMode.AUTO_EDGES to AppStrings.tr("Магнит к краям", "Snap to Edges"),
            OverlayPositionMode.FIXED_COORDS to AppStrings.tr("Свободное место", "Free Position")
        ).forEach { (posMode, label) ->
            FilterChip(
                selected = SettingsStore.overlayPositionMode == posMode && localTick >= 0,
                onClick = {
                    SettingsStore.overlayPositionMode = posMode
                    SettingsStore.save(context)
                    restartDriveService(context)
                    localTick++
                    onUiChanged()
                },
                colors = chipColors,
                label = { Text(label, fontSize = 12.sp) }
            )
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = style.cardBorder.copy(alpha = 0.24f),
        border = BorderStroke(1.dp, style.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = AppStrings.tr(
                    "Масштаб окна: ${scalePercent.roundToInt()}%",
                    "Overlay Scale: ${scalePercent.roundToInt()}%"
                ),
                color = style.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Slider(
                value = scalePercent,
                onValueChange = { scalePercent = it },
                onValueChangeFinished = {
                    SettingsStore.overlayScalePercent = scalePercent.roundToInt().coerceIn(70, 160)
                    SettingsStore.save(context)
                    restartDriveService(context)
                    localTick++
                    onUiChanged()
                },
                valueRange = 70f..160f
            )

            Text(
                text = AppStrings.tr(
                    "Непрозрачность: ${opacityPercent.roundToInt()}%",
                    "Opacity: ${opacityPercent.roundToInt()}%"
                ),
                color = style.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Slider(
                value = opacityPercent,
                onValueChange = { opacityPercent = it },
                onValueChangeFinished = {
                    SettingsStore.overlayOpacityPercent = opacityPercent.roundToInt().coerceIn(35, 100)
                    SettingsStore.save(context)
                    restartDriveService(context)
                    localTick++
                    onUiChanged()
                },
                valueRange = 35f..100f
            )
        }
    }

    SettingSwitchRow(
        title = AppStrings.tr("Заблокировать перетаскивание окна", "Lock Overlay Position"),
        subtitle = AppStrings.tr(
            "Защита от случайного сдвига панели во время езды по неровностям",
            "Prevent accidental dragging while driving"
        ),
        checked = SettingsStore.overlayPositionLocked && localTick >= 0,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary
    ) {
        SettingsStore.overlayPositionLocked = it
        SettingsStore.save(context)
        restartDriveService(context)
        localTick++
        onUiChanged()
    }

    SettingSwitchRow(
        title = AppStrings.tr("Кнопка микрофона в плавающей панели", "Show Mic Button in Overlay"),
        subtitle = AppStrings.tr(
            "Ручной вызов голосового помощника одним нажатием",
            "One-tap manual voice trigger on floating bar"
        ),
        checked = SettingsStore.showVoiceButtonInOverlay && localTick >= 0,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary
    ) {
        SettingsStore.showVoiceButtonInOverlay = it
        SettingsStore.save(context)
        restartDriveService(context)
        localTick++
        onUiChanged()
    }

    SettingSwitchRow(
        title = AppStrings.tr("Управление треками в плавающей панели", "Show Media Controls in Overlay"),
        subtitle = AppStrings.tr(
            "Кнопки предыдущего/следующего трека и паузы",
            "Previous / Play-Pause / Next buttons on floating bar"
        ),
        checked = SettingsStore.showMediaControlsInOverlay && localTick >= 0,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary
    ) {
        SettingsStore.showMediaControlsInOverlay = it
        SettingsStore.save(context)
        restartDriveService(context)
        localTick++
        onUiChanged()
    }

    ProSectionDivider(accentAmber = style.accentAmber)

    ProSwitchRow(
        title = AppStrings.tr("Полупрозрачный режим при бездействии", "Auto-Dim Idle Overlay"),
        subtitle = AppStrings.tr(
            "Снижать яркость панели через 5 секунд после касания, чтобы не отвлекать ночью",
            "Dim overlay 5s after touch to reduce night glare"
        ),
        checked = isPro && SettingsStore.overlayAutoDimIdle && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.overlayAutoDimIdle = desired
            SettingsStore.save(context)
            restartDriveService(context)
            localTick++
        }
    }

    OutlinedButton(
        onClick = {
            SettingsStore.overlayPosX = 24
            SettingsStore.overlayPosY = 140
            SettingsStore.save(context)
            restartDriveService(context)
            localTick++
            onUiChanged()
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = AppStrings.tr("Сбросить координаты окна в угол экрана", "Reset Overlay Coordinates"),
            color = style.accentBlue,
            fontSize = 12.sp
        )
    }
}
