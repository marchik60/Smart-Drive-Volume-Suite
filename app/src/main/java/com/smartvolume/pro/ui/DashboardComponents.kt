package com.smartvolume.pro.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.AudioControlMethod
import com.smartvolume.pro.data.PresetMode
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.service.SmartDriveService
import java.util.Locale
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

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
    val hasInternet = if (liveTick >= 0) {
        SettingsStore.hasInternetConnection && SettingsStore.hasInternetWeather
    } else {
        false
    }
    val canTemp = if (liveTick >= 0) SettingsStore.canOutsideTempC else null
    val effectiveTemp: Float? = if (hasInternet) SettingsStore.weatherTempC else canTemp
    val isIceRisk = effectiveTemp != null && effectiveTemp <= 2.0f

    val borderStrokeColor = when {
        isIceRisk -> accentAmber.copy(alpha = 0.72f)
        hasInternet -> accentBlue.copy(alpha = 0.45f)
        else -> cardBorder
    }

    val cardBrush = if (isNight) {
        Brush.linearGradient(
            colors = listOf(Color(0xFF0E1B33), Color(0xFF132646), cardBg)
        )
    } else {
        Brush.linearGradient(
            colors = listOf(Color(0xFFE0F2FE), Color(0xFFF0F9FF), cardBg)
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        border = BorderStroke(1.2.dp, borderStrokeColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(cardBrush)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Weather3DAnimatedIcon(
                        weatherCode = if (hasInternet) SettingsStore.weatherCode else if (isIceRisk) 71 else 1,
                        isDay = if (hasInternet) SettingsStore.weatherIsDay else !isNight,
                        isIceRisk = isIceRisk
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val tempString = if (effectiveTemp != null) {
                            String.format(Locale.US, "%+.1f°C", effectiveTemp)
                        } else {
                            "--.-°C"
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = tempString,
                                color = if (isIceRisk) accentAmber else textPrimary,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.ExtraBold
                            )

                            val sourceBadge = when {
                                hasInternet -> AppStrings.tr("Онлайн", "Online")
                                canTemp != null -> "CAN-шина"
                                else -> AppStrings.tr("Ожидание", "Standby")
                            }
                            val badgeColor = when {
                                hasInternet -> accentBlue
                                canTemp != null -> accentGreen
                                else -> textSecondary
                            }
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                color = badgeColor.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = sourceBadge,
                                    color = badgeColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }

                        val conditionTitle = when {
                            hasInternet && SettingsStore.weatherConditionText.isNotBlank() ->
                                SettingsStore.weatherConditionText
                            canTemp != null -> AppStrings.tr(
                                "Датчик наружной температуры автомобиля",
                                "Vehicle exterior temperature sensor"
                            )
                            else -> AppStrings.tr(
                                "Нет сети и данных CAN • Включите GPS или Wi-Fi",
                                "No network or CAN data • Enable GPS or Wi-Fi"
                            )
                        }

                        Text(
                            text = conditionTitle,
                            color = textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (hasInternet) {
                            val feelsStr = String.format(Locale.US, "%+.0f°", SettingsStore.weatherFeelsLikeC)
                            Text(
                                text = AppStrings.tr(
                                    "Ощущается $feelsStr • Ветер ${SettingsStore.weatherWindKmh} км/ч",
                                    "Feels like $feelsStr • Wind ${SettingsStore.weatherWindKmh} km/h"
                                ),
                                color = textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                IconButton(onClick = onRefreshClick) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh Weather",
                        tint = accentBlue,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (isIceRisk) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = accentAmber.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, accentAmber.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "❄️ " + SettingsStore.weatherWarningText.ifBlank {
                            AppStrings.tr(
                                "Риск гололёда! Будьте осторожны на поворотах, мостах и эстакадах.",
                                "Black ice risk! Drive carefully on bridges, overpasses and turns."
                            )
                        },
                        color = accentAmber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun Weather3DAnimatedIcon(
    weatherCode: Int,
    isDay: Boolean,
    isIceRisk: Boolean
) {
    val infinite = rememberInfiniteTransition(label = "weather_3d_anim")
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "weather_pulse"
    )
    val dropPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "precip_drop"
    )

    val floatOffset = sin(pulse) * 2.5f
    val isRain = weatherCode in listOf(51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82)
    val isSnow = isIceRisk || weatherCode in listOf(71, 73, 75, 77, 85, 86)
    val isThunder = weatherCode in listOf(95, 96, 99)
    val isCloudy = weatherCode in listOf(2, 3, 45, 48) || isRain || isSnow || isThunder
    val showSunOrMoon = weatherCode in listOf(0, 1, 2)

    Canvas(modifier = Modifier.size(64.dp)) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.48f + floatOffset

        val glowColor = when {
            isSnow -> Color(0xFF38BDF8)
            isThunder -> Color(0xFFA855F7)
            isRain -> Color(0xFF0EA5E9)
            isDay -> Color(0xFFFBBF24)
            else -> Color(0xFF60A5FA)
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glowColor.copy(alpha = 0.34f), Color.Transparent),
                center = Offset(cx, cy),
                radius = w * 0.52f
            ),
            radius = w * 0.52f,
            center = Offset(cx, cy)
        )

        if (showSunOrMoon) {
            val orbCenter = if (isCloudy) Offset(cx - w * 0.14f, cy - h * 0.12f) else Offset(cx, cy)
            val orbR = if (isCloudy) w * 0.21f else w * 0.27f

            if (isDay) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFFEF08A), Color(0xFFFBBF24), Color(0xFFD97706)),
                        center = Offset(orbCenter.x - orbR * 0.28f, orbCenter.y - orbR * 0.28f),
                        radius = orbR * 1.35f
                    ),
                    radius = orbR,
                    center = orbCenter
                )
            } else {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFF1F5F9), Color(0xFF93C5FD), Color(0xFF3B82F6)),
                        center = Offset(orbCenter.x - orbR * 0.25f, orbCenter.y - orbR * 0.25f),
                        radius = orbR * 1.3f
                    ),
                    radius = orbR,
                    center = orbCenter
                )
            }
        }

        if (isCloudy) {
            val cloudY = cy + h * 0.06f
            val cloudBrush = Brush.verticalGradient(
                colors = listOf(Color(0xFFFFFFFF), Color(0xFFE2E8F0), Color(0xFF94A3B8)),
                startY = cloudY - h * 0.24f,
                endY = cloudY + h * 0.22f
            )

            drawCircle(brush = cloudBrush, radius = w * 0.18f, center = Offset(cx - w * 0.16f, cloudY))
            drawCircle(brush = cloudBrush, radius = w * 0.23f, center = Offset(cx + w * 0.02f, cloudY - h * 0.06f))
            drawCircle(brush = cloudBrush, radius = w * 0.16f, center = Offset(cx + w * 0.20f, cloudY + h * 0.02f))
            drawRoundRect(
                brush = cloudBrush,
                topLeft = Offset(cx - w * 0.30f, cloudY - h * 0.02f),
                size = Size(w * 0.60f, h * 0.20f),
                cornerRadius = CornerRadius(h * 0.10f, h * 0.10f)
            )
        }

        if (isRain || isThunder) {
            val offsets = listOf(-0.18f, 0f, 0.18f)
            offsets.forEachIndexed { idx, dx ->
                val phase = (dropPhase + idx * 0.33f) % 1f
                val startY = cy + h * 0.22f + phase * (h * 0.18f)
                val x = cx + w * dx
                drawLine(
                    color = Color(0xFF38BDF8).copy(alpha = 1f - phase * 0.7f),
                    start = Offset(x, startY),
                    end = Offset(x - w * 0.04f, startY + h * 0.10f),
                    strokeWidth = 2.4.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }

        if (isSnow && !isRain) {
            val offsets = listOf(-0.18f, 0f, 0.18f)
            offsets.forEachIndexed { idx, dx ->
                val phase = (dropPhase + idx * 0.33f) % 1f
                val y = cy + h * 0.22f + phase * (h * 0.20f)
                val x = cx + w * dx + sin((phase * 2.0 * PI).toFloat()) * 2.dp.toPx()
                drawCircle(
                    color = Color(0xFFE0F2FE).copy(alpha = 1f - phase * 0.65f),
                    radius = 2.6.dp.toPx(),
                    center = Offset(x, y)
                )
            }
        }

        if (isThunder) {
            val bolt = Path().apply {
                moveTo(cx + w * 0.02f, cy + h * 0.14f)
                lineTo(cx - w * 0.06f, cy + h * 0.28f)
                lineTo(cx + w * 0.02f, cy + h * 0.28f)
                lineTo(cx - w * 0.04f, cy + h * 0.43f)
            }
            drawPath(
                path = bolt,
                color = Color(0xFFFBBF24),
                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

@Composable
fun ProSectionDivider(accentAmber: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.5.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, accentAmber.copy(alpha = 0.75f))
                    )
                )
        )
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = accentAmber.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, accentAmber.copy(alpha = 0.7f)),
            modifier = Modifier.padding(horizontal = 10.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = accentAmber,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = "PRO",
                    color = accentAmber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp
                )
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.5.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(accentAmber.copy(alpha = 0.75f), Color.Transparent)
                    )
                )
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
    onToggleAttempt: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggleAttempt(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!isPro) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "PRO",
                        tint = accentAmber,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Text(
                    text = title,
                    color = textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = subtitle,
                color = textSecondary,
                fontSize = 11.sp
            )
        }
        Switch(
            checked = if (isPro) checked else false,
            onCheckedChange = { desired -> onToggleAttempt(desired) }
        )
    }
}

@Composable
fun InteractiveSpeedCurveEditor(
    context: Context,
    isPro: Boolean,
    onProBlocked: () -> Unit,
    onCurveModified: () -> Unit,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color
) {
    var selectedNode by remember { mutableIntStateOf(1) }

    val maxSpeedAxis = 160f
    val maxBoostAxis = 16f

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cardBorder.copy(alpha = 0.22f),
        border = BorderStroke(1.dp, cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = AppStrings.tr("Свой график: Скорость → Громкость", "Custom Curve: Speed → Volume"),
                    color = textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isPro) {
                        AppStrings.tr("Тяните точки 1–3", "Drag points 1–3")
                    } else {
                        AppStrings.tr("Редактирование в PRO", "Edit in PRO")
                    },
                    color = textSecondary,
                    fontSize = 11.sp
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val pointsSummary = listOf(
                    Triple(1, SettingsStore.speedThreshold1, SettingsStore.speedBoost1),
                    Triple(2, SettingsStore.speedThreshold2, SettingsStore.speedBoost2),
                    Triple(3, SettingsStore.speedThreshold3, SettingsStore.speedBoost3)
                )
                pointsSummary.forEach { (idx, spd, bst) ->
                    val active = selectedNode == idx
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (active) accentBlue.copy(alpha = 0.22f) else cardBorder.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, if (active) accentBlue else cardBorder),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { selectedNode = idx }
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = AppStrings.tr("Точка $idx", "Pt $idx"),
                                color = if (active) accentBlue else textSecondary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "$spd км/ч → +$bst",
                                color = textPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF070D19).copy(alpha = 0.65f))
                    .padding(12.dp)
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(isPro) {
                            detectTapGestures { offset ->
                                if (!isPro) {
                                    onProBlocked()
                                    return@detectTapGestures
                                }
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val pts = listOf(
                                    1 to Offset((SettingsStore.speedThreshold1 / maxSpeedAxis) * w, h - (SettingsStore.speedBoost1 / maxBoostAxis) * h),
                                    2 to Offset((SettingsStore.speedThreshold2 / maxSpeedAxis) * w, h - (SettingsStore.speedBoost2 / maxBoostAxis) * h),
                                    3 to Offset((SettingsStore.speedThreshold3 / maxSpeedAxis) * w, h - (SettingsStore.speedBoost3 / maxBoostAxis) * h)
                                )
                                val nearest = pts.minByOrNull { hypot(it.second.x - offset.x, it.second.y - offset.y) }
                                if (nearest != null) {
                                    selectedNode = nearest.first
                                }
                            }
                        }
                        .pointerInput(isPro) {
                            var draggedIdx = 1
                            detectDragGestures(
                                onDragStart = { startOffset ->
                                    if (!isPro) {
                                        onProBlocked()
                                        return@detectDragGestures
                                    }
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val pts = listOf(
                                        1 to Offset((SettingsStore.speedThreshold1 / maxSpeedAxis) * w, h - (SettingsStore.speedBoost1 / maxBoostAxis) * h),
                                        2 to Offset((SettingsStore.speedThreshold2 / maxSpeedAxis) * w, h - (SettingsStore.speedBoost2 / maxBoostAxis) * h),
                                        3 to Offset((SettingsStore.speedThreshold3 / maxSpeedAxis) * w, h - (SettingsStore.speedBoost3 / maxBoostAxis) * h)
                                    )
                                    draggedIdx = pts.minByOrNull {
                                        hypot(it.second.x - startOffset.x, it.second.y - startOffset.y)
                                    }?.first ?: 1
                                    selectedNode = draggedIdx
                                },
                                onDrag = { change, _ ->
                                    if (!isPro) return@detectDragGestures
                                    change.consume()
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val pos = change.position
                                    val rawSpeed = ((pos.x / w) * maxSpeedAxis).roundToInt()
                                    val rawBoost = (((h - pos.y) / h) * maxBoostAxis).roundToInt()

                                    when (draggedIdx) {
                                        1 -> {
                                            SettingsStore.speedThreshold1 = rawSpeed.coerceIn(15, SettingsStore.speedThreshold2 - 10)
                                            SettingsStore.speedBoost1 = rawBoost.coerceIn(0, 14)
                                        }
                                        2 -> {
                                            SettingsStore.speedThreshold2 = rawSpeed.coerceIn(SettingsStore.speedThreshold1 + 10, SettingsStore.speedThreshold3 - 10)
                                            SettingsStore.speedBoost2 = rawBoost.coerceIn(0, 15)
                                        }
                                        3 -> {
                                            SettingsStore.speedThreshold3 = rawSpeed.coerceIn(SettingsStore.speedThreshold2 + 10, 160)
                                            SettingsStore.speedBoost3 = rawBoost.coerceIn(0, 16)
                                        }
                                    }
                                    SettingsStore.activePreset = PresetMode.CUSTOM
                                    SettingsStore.save(context)
                                    onCurveModified()
                                }
                            )
                        }
                ) {
                    val w = size.width
                    val h = size.height

                    for (i in 0..4) {
                        val y = h * (i / 4f)
                        drawLine(
                            color = Color.White.copy(alpha = 0.12f),
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 1.dp.toPx()
                        )
                        val x = w * (i / 4f)
                        drawLine(
                            color = Color.White.copy(alpha = 0.12f),
                            start = Offset(x, 0f),
                            end = Offset(x, h),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    val p0 = Offset(0f, h)
                    val p1 = Offset(
                        (SettingsStore.speedThreshold1 / maxSpeedAxis) * w,
                        h - (SettingsStore.speedBoost1 / maxBoostAxis) * h
                    )
                    val p2 = Offset(
                        (SettingsStore.speedThreshold2 / maxSpeedAxis) * w,
                        h - (SettingsStore.speedBoost2 / maxBoostAxis) * h
                    )
                    val p3 = Offset(
                        (SettingsStore.speedThreshold3 / maxSpeedAxis) * w,
                        h - (SettingsStore.speedBoost3 / maxBoostAxis) * h
                    )
                    val pEnd = Offset(w, p3.y)

                    val fillPath = Path().apply {
                        moveTo(p0.x, h)
                        lineTo(p0.x, p0.y)
                        lineTo(p1.x, p1.y)
                        lineTo(p2.x, p2.y)
                        lineTo(p3.x, p3.y)
                        lineTo(pEnd.x, pEnd.y)
                        lineTo(pEnd.x, h)
                        close()
                    }
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(accentBlue.copy(alpha = 0.35f), accentBlue.copy(alpha = 0.02f))
                        )
                    )

                    val linePath = Path().apply {
                        moveTo(p0.x, p0.y)
                        lineTo(p1.x, p1.y)
                        lineTo(p2.x, p2.y)
                        lineTo(p3.x, p3.y)
                        lineTo(pEnd.x, pEnd.y)
                    }
                    drawPath(
                        path = linePath,
                        color = accentBlue,
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )

                    val curX = ((SettingsStore.currentSpeedKmh.toFloat().coerceIn(0f, maxSpeedAxis)) / maxSpeedAxis) * w
                    drawLine(
                        color = accentGreen.copy(alpha = 0.75f),
                        start = Offset(curX, 0f),
                        end = Offset(curX, h),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    )

                    listOf(1 to p1, 2 to p2, 3 to p3).forEach { (idx, pt) ->
                        val isSel = selectedNode == idx
                        drawCircle(
                            color = if (isSel) accentGreen else accentBlue,
                            radius = if (isSel) 10.dp.toPx() else 7.dp.toPx(),
                            center = pt
                        )
                        drawCircle(
                            color = Color.White,
                            radius = if (isSel) 4.dp.toPx() else 3.dp.toPx(),
                            center = pt
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = AppStrings.tr("Скорость:", "Speed:"),
                        color = textSecondary,
                        fontSize = 11.sp
                    )
                    SmallStepChip("−5") {
                        if (!isPro) onProBlocked() else {
                            adjustSelectedPoint(context, selectedNode, -5, 0)
                            onCurveModified()
                        }
                    }
                    SmallStepChip("+5") {
                        if (!isPro) onProBlocked() else {
                            adjustSelectedPoint(context, selectedNode, 5, 0)
                            onCurveModified()
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = AppStrings.tr("Громк.:", "Boost:"),
                        color = textSecondary,
                        fontSize = 11.sp
                    )
                    SmallStepChip("−1") {
                        if (!isPro) onProBlocked() else {
                            adjustSelectedPoint(context, selectedNode, 0, -1)
                            onCurveModified()
                        }
                    }
                    SmallStepChip("+1") {
                        if (!isPro) onProBlocked() else {
                            adjustSelectedPoint(context, selectedNode, 0, 1)
                            onCurveModified()
                        }
                    }
                }
            }
        }
    }
}

private fun adjustSelectedPoint(
    context: Context,
    nodeIdx: Int,
    deltaSpeed: Int,
    deltaBoost: Int
) {
    when (nodeIdx) {
        1 -> {
            SettingsStore.speedThreshold1 = (SettingsStore.speedThreshold1 + deltaSpeed).coerceIn(15, SettingsStore.speedThreshold2 - 10)
            SettingsStore.speedBoost1 = (SettingsStore.speedBoost1 + deltaBoost).coerceIn(0, 14)
        }
        2 -> {
            SettingsStore.speedThreshold2 = (SettingsStore.speedThreshold2 + deltaSpeed).coerceIn(SettingsStore.speedThreshold1 + 10, SettingsStore.speedThreshold3 - 10)
            SettingsStore.speedBoost2 = (SettingsStore.speedBoost2 + deltaBoost).coerceIn(0, 15)
        }
        3 -> {
            SettingsStore.speedThreshold3 = (SettingsStore.speedThreshold3 + deltaSpeed).coerceIn(SettingsStore.speedThreshold2 + 10, 160)
            SettingsStore.speedBoost3 = (SettingsStore.speedBoost3 + deltaBoost).coerceIn(0, 16)
        }
    }
    SettingsStore.activePreset = PresetMode.CUSTOM
    SettingsStore.save(context)
}

@Composable
fun SmallStepChip(label: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = Color(0xFF38BDF8).copy(alpha = 0.16f),
        border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.4f)),
        modifier = Modifier.clickable { onClick() }
    ) {
        Text(
            text = label,
            color = Color(0xFF38BDF8),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun DashboardCard(
    cardBg: Color,
    cardBorder: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            content = content
        )
    }
}

@Composable
fun DividerLine(color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
            .height(1.dp)
            .background(color)
    )
}

@Composable
fun FilledCircleButton(
    text: String,
    bg: Color,
    fg: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.45f), CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun SpeedGauge3D(
    speedKmh: Float,
    accentColor: Color,
    trackColor: Color,
    textPrimary: Color,
    textSecondary: Color
) {
    val clampedSpeed = speedKmh.coerceIn(0f, 180f)
    val sweepFraction = clampedSpeed / 180f

    Box(
        modifier = Modifier.size(138.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 12.dp.toPx()
            val inset = strokeWidth / 2f + 4.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)

            drawArc(
                color = trackColor,
                startAngle = 140f,
                sweepAngle = 260f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )

            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.65f),
                        accentColor,
                        Color(0xFF34D399)
                    )
                ),
                startAngle = 140f,
                sweepAngle = 260f * sweepFraction,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "${speedKmh.roundToInt()}",
                color = textPrimary,
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = AppStrings.tr("км/ч", "km/h"),
                color = textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    textPrimary: Color,
    textSecondary: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                color = textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = textSecondary,
                fontSize = 11.sp
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun SettingSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    textColor: Color,
    onValueChange: (Float) -> Unit
) {
    var sliderPos by remember(value) { mutableFloatStateOf(value.coerceIn(range.start, range.endInclusive)) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            color = textColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        Slider(
            value = sliderPos,
            onValueChange = { next ->
                sliderPos = next
                onValueChange(next)
            },
            valueRange = range
        )
    }
}

fun applyAudioControlMethod(context: Context, method: AudioControlMethod) {
    SettingsStore.audioControlMethod = method
    val newMax = VolumeController.getMaxVolumeSteps(context)
    SettingsStore.maxVolumeSteps = newMax
    val current = VolumeController.readCurrentSystemVolume(context, forceFresh = true).coerceIn(0, newMax)
    SettingsStore.baseVolume = (current - SettingsStore.currentVolumeBoost).coerceIn(0, newMax)
    SettingsStore.currentDisplayVolume = if (SettingsStore.isMuted) 0 else current
    SettingsStore.save(context)
    AppLog.i("AUDIO", "Режим аудиопотока переключён на ${method.name} (0..$newMax)")
}

fun openOverlayPermission(context: Context) {
    runCatching {
        context.startActivity(
            Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }
}

fun restartDriveService(context: Context, reloadVoice: Boolean = false) {
    if (!reloadVoice) {
        SmartDriveService.requestLiveOverlayUpdate()
    }
    runCatching {
        val intent = Intent(context, SmartDriveService::class.java).apply {
            action = if (reloadVoice) {
                SmartDriveService.ACTION_RELOAD_VOICE
            } else {
                SmartDriveService.ACTION_REFRESH_UI
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.startForegroundService(context, intent)
        } else {
            context.startService(intent)
        }
    }
}
