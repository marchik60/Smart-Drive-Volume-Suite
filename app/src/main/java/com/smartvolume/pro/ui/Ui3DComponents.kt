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
import androidx.compose.foundation.layout.*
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

/**
 * Объёмная 3D-карточка с верхним световым бликом, градиентной глубиной и мягкой тенью.
 */
@Composable
fun Card3D(
    isNight: Boolean,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    elevation: Dp = 14.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val surfaceGradient = if (isNight) {
        Brush.verticalGradient(
            colors = listOf(Color(0xFF162238), Color(0xFF0B1221))
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(Color(0xFFFFFFFF), Color(0xFFF1F5F9))
        )
    }

    val rimGradient = if (isNight) {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF38BDF8).copy(alpha = 0.35f),
                Color(0xFF1E293B).copy(alpha = 0.65f)
            )
        )
    } else {
        Brush.verticalGradient(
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
                ambientColor = if (isNight) Color.Black else Color(0xFF64748B).copy(alpha = 0.25f),
                spotColor = if (isNight) Color(0xFF0284C7).copy(alpha = 0.25f) else Color(0xFF94A3B8).copy(alpha = 0.35f)
            )
            .clip(shape)
            .background(surfaceGradient)
            .border(BorderStroke(1.2.dp, rimGradient), shape)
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
 * Тактильная 3D-кнопка с эффектом физического нажатия, виброоткликом и объёмной фаской.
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
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "btn3d_scale"
    )
    val shadowDp by animateFloatAsState(
        targetValue = if (isPressed) 2f else 9f,
        label = "btn3d_shadow"
    )

    val shape = RoundedCornerShape(cornerRadius)
    val fillBrush = when {
        accentColor != null -> Brush.verticalGradient(
            colors = listOf(accentColor.copy(alpha = 0.95f), accentColor.copy(alpha = 0.72f))
        )
        isNight -> Brush.verticalGradient(
            colors = listOf(Color(0xFF1E2D4A), Color(0xFF111A2E))
        )
        else -> Brush.verticalGradient(
            colors = listOf(Color.White, Color(0xFFE2E8F0))
        )
    }

    val borderBrush = when {
        accentColor != null -> Brush.verticalGradient(
            colors = listOf(Color.White.copy(alpha = 0.45f), accentColor.copy(alpha = 0.4f))
        )
        isNight -> Brush.verticalGradient(
            colors = listOf(Color.White.copy(alpha = 0.16f), Color.Black.copy(alpha = 0.4f))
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
 * 3D-спидометр телеметрии с объёмным металлическим ободом и дугой ускорения.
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
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 180f),
        label = "gauge_speed"
    )

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val diameter = minOf(size.width, size.height)
            val strokeW = diameter * 0.085f
            val radius = (diameter - strokeW) / 2f
            val topLeft = Offset((size.width - radius * 2f) / 2f, (size.height - radius * 2f) / 2f)
            val arcSize = Size(radius * 2f, radius * 2f)

            // Внешний 3D-обод
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = if (isNight) listOf(Color(0xFF1E293B), Color(0xFF090E1A))
                    else listOf(Color(0xFFE2E8F0), Color(0xFFCBD5E1))
                ),
                radius = diameter / 2f,
                center = center
            )

            // Внутренний утопленный колодец шкалы
            drawCircle(
                brush = Brush.radialGradient(
                    colors = if (isNight) listOf(Color(0xFF0F172A), Color(0xFF060A12))
                    else listOf(Color.White, Color(0xFFF1F5F9)),
                    center = center,
                    radius = radius
                ),
                radius = radius - strokeW * 0.35f,
                center = center
            )

            // Фоновая дуга шкалы (240 градусов)
            drawArc(
                color = if (isNight) Color(0xFF1E293B) else Color(0xFFE2E8F0),
                startAngle = 150f,
                sweepAngle = 240f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )

            // Активная дуга скорости с градиентом
            val sweep = (animatedSpeed / 160f).coerceIn(0f, 1f) * 240f
            if (sweep > 1f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(Color(0xFF06B6D4), accentBlue, Color(0xFF10B981), Color(0xFF06B6D4))
                    ),
                    startAngle = 150f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$speedKmh",
                color = textPrimary,
                fontSize = 54.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 56.sp
            )
            Text(
                text = unitLabel,
                color = textSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
