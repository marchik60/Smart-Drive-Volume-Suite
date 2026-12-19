package com.smartvolume.pro.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.data.SettingsStore
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Стеклянная 3D-панель кокпита (Glassmorphism + верхняя световая фаска).
 */
@Composable
fun Card3D(
    isNight: Boolean,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    elevation: Dp = 12.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val surfaceGradient = if (isNight) {
        Brush.linearGradient(
            colors = listOf(
                Color(0xFF131F36),
                Color(0xFF0B1324),
                Color(0xFF080E1B)
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color(0xFFFFFFFF),
                Color(0xFFF8FAFC),
                Color(0xFFF1F5F9)
            )
        )
    }

    val rimGradient = if (isNight) {
        Brush.linearGradient(
            colors = listOf(
                Color(0xFF38BDF8).copy(alpha = 0.42f),
                Color(0xFF1E293B).copy(alpha = 0.55f),
                Color(0xFF0EA5E9).copy(alpha = 0.18f)
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color.White,
                Color(0xFFCBD5E1)
            )
        )
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = if (isNight) Color.Black else Color(0xFF64748B).copy(alpha = 0.22f),
                spotColor = if (isNight) Color(0xFF0284C7).copy(alpha = 0.28f) else Color(0xFF94A3B8).copy(alpha = 0.30f)
            )
            .clip(shape)
            .background(surfaceGradient)
            .border(BorderStroke(1.1.dp, rimGradient), shape)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
            verticalArrangement = Arrangement.SpaceBetween,
            content = content
        )
    }
}

/**
 * Тактильная клавиша кокпита с упругим откликом и виброотдачей.
 */
@Composable
fun TactileButton3D(
    onClick: () -> Unit,
    isNight: Boolean,
    modifier: Modifier = Modifier,
    accentColor: Color? = null,
    cornerRadius: Dp = 16.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "btn3d_scale"
    )
    val shadowDp by animateFloatAsState(
        targetValue = if (isPressed) 2f else 8f,
        label = "btn3d_shadow"
    )

    val shape = RoundedCornerShape(cornerRadius)
    val fillBrush = when {
        accentColor != null -> Brush.verticalGradient(
            colors = listOf(accentColor, accentColor.copy(alpha = 0.76f))
        )
        isNight -> Brush.verticalGradient(
            colors = listOf(Color(0xFF1D2C49), Color(0xFF0F182B))
        )
        else -> Brush.verticalGradient(
            colors = listOf(Color.White, Color(0xFFE2E8F0))
        )
    }

    val borderBrush = when {
        accentColor != null -> Brush.verticalGradient(
            colors = listOf(Color.White.copy(alpha = 0.50f), accentColor.copy(alpha = 0.45f))
        )
        isNight -> Brush.verticalGradient(
            colors = listOf(Color(0xFF38BDF8).copy(alpha = 0.28f), Color.Black.copy(alpha = 0.45f))
        )
        else -> Brush.verticalGradient(
            colors = listOf(Color.White, Color(0xFFCBD5E1))
        )
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = shadowDp.dp,
                shape = shape,
                spotColor = accentColor?.copy(alpha = 0.45f) ?: Color.Black.copy(alpha = 0.35f)
            )
            .clip(shape)
            .background(fillBrush)
            .border(BorderStroke(1.dp, borderBrush), shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center,
        content = content
    )
}

/**
 * Цифровой HUD-спидометр с динамической подсветкой режима скорости, рисками шкалы и световым курсором.
 */
@Composable
fun Speedometer3DGauge(
    speedKmh: Int,
    unitLabel: String,
    isNight: Boolean,
    accentBlue: Color,
    textPrimary: Color,
    textSecondary: Color,
    modifier: Modifier = Modifier
) {
    val animatedSpeed by animateFloatAsState(
        targetValue = speedKmh.coerceIn(0, 180).toFloat(),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 175f),
        label = "gauge_speed"
    )

    val limitCeiling = if (SettingsStore.speedLimiterEnabled) {
        SettingsStore.speedLimitKmh + SettingsStore.speedLimitOffsetKmh
    } else {
        130
    }

    val dynamicAccent = when {
        speedKmh >= limitCeiling -> Color(0xFFEF4444)
        speedKmh >= SettingsStore.speedThreshold3 -> Color(0xFFF59E0B)
        speedKmh >= SettingsStore.speedThreshold1 -> Color(0xFF10B981)
        else -> accentBlue
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val diameter = minOf(size.width, size.height)
            val strokeW = diameter * 0.082f
            val radius = (diameter - strokeW) / 2f
            val topLeft = Offset((size.width - radius * 2f) / 2f, (size.height - radius * 2f) / 2f)
            val arcSize = Size(radius * 2f, radius * 2f)

            // Внешний металлический безель
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = if (isNight) listOf(Color(0xFF23324D), Color(0xFF070C17))
                    else listOf(Color(0xFFE2E8F0), Color(0xFFCBD5E1))
                ),
                radius = diameter / 2f,
                center = center
            )

            // Утопленный циферблат
            drawCircle(
                brush = Brush.radialGradient(
                    colors = if (isNight) listOf(Color(0xFF0E182B), Color(0xFF050912))
                    else listOf(Color.White, Color(0xFFF1F5F9)),
                    center = center,
                    radius = radius
                ),
                radius = radius - strokeW * 0.30f,
                center = center
            )

            // Мягкое атмосферное свечение от текущей скорости
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(dynamicAccent.copy(alpha = 0.22f), Color.Transparent),
                    center = center,
                    radius = radius * 0.85f
                ),
                radius = radius * 0.85f,
                center = center
            )

            // Фоновая дуга шкалы (240°)
            drawArc(
                color = if (isNight) Color(0xFF1E293B) else Color(0xFFE2E8F0),
                startAngle = 150f,
                sweepAngle = 240f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )

            // Риски шкалы каждые 20 км/ч
            val ticks = 9
            for (i in 0..ticks) {
                val deg = 150f + (240f / ticks) * i
                val rad = (deg * PI / 180.0).toFloat()
                val innerR = radius - strokeW * 0.95f
                val outerR = radius - strokeW * 0.55f
                drawLine(
                    color = if (isNight) Color.White.copy(alpha = 0.24f) else Color(0xFF64748B).copy(alpha = 0.35f),
                    start = Offset(center.x + cos(rad) * innerR, center.y + sin(rad) * innerR),
                    end = Offset(center.x + cos(rad) * outerR, center.y + sin(rad) * outerR),
                    strokeWidth = 1.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Активная неоновая дуга скорости
            val fraction = (animatedSpeed / 180f).coerceIn(0f, 1f)
            val sweep = fraction * 240f
            if (sweep > 1f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color(0xFF06B6D4),
                            accentBlue,
                            dynamicAccent,
                            Color(0xFF06B6D4)
                        )
                    ),
                    startAngle = 150f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )

                // Светящаяся точка на конце дуги
                val tipRad = ((150f + sweep) * PI / 180.0).toFloat()
                val tipPos = Offset(
                    center.x + cos(tipRad) * radius,
                    center.y + sin(tipRad) * radius
                )
                drawCircle(
                    color = Color.White,
                    radius = strokeW * 0.34f,
                    center = tipPos
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$speedKmh",
                color = textPrimary,
                fontSize = 46.sp,
                fontWeight = FontWeight.Black,
                lineHeight = 48.sp
            )
            Text(
                text = unitLabel.uppercase(),
                color = dynamicAccent,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp
            )
        }
    }
}
