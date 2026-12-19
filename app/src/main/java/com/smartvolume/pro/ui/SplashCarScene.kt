package com.smartvolume.pro.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.data.HardwareInfo
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

@Composable
fun SplashOverlayScreen(
    visible: Boolean,
    context: Context,
    onDismiss: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(animationSpec = tween(durationMillis = 360))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF02040A),
                            Color(0xFF071022),
                            Color(0xFF040812)
                        )
                    )
                )
                .clickable { onDismiss() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.40f)
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFF38BDF8).copy(alpha = 0.34f),
                                        Color(0xFF1E3A8A).copy(alpha = 0.16f)
                                    )
                                )
                            )
                            .border(1.8.dp, Color(0xFF38BDF8), RoundedCornerShape(22.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.VolumeUp,
                            contentDescription = "Logo",
                            tint = Color(0xFF7DD3FC),
                            modifier = Modifier.size(38.dp)
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    Text(
                        text = "Smart Drive Suite",
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(3.dp))

                    Text(
                        text = "v. 2.0",
                        color = Color(0xFF38BDF8),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(Modifier.height(5.dp))

                    Text(
                        text = HardwareInfo.getPlatformSummary(context),
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                RealisticNightHighwayScene(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.60f)
                )
            }
        }
    }
}

@Composable
fun RealisticNightHighwayScene(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "realistic_highway_loop")

    // Быстрое движение асфальта и фонарных столбов (передний/средний план)
    val roadProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 480, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "road_progress"
    )

    // Средний параллакс: эстакады и пригородные огни
    val midCityProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "mid_city_progress"
    )

    // Дальний параллакс: небоскрёбы мегаполиса на горизонте
    val farSkylineProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "far_skyline_progress"
    )

    // Вращение колёс и лёгкая работа подвески на стыках трассы
    val wheelAngleDeg by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 390, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wheel_rotation"
    )

    val suspensionPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 480, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "suspension_bounce"
    )

    // Таймлайн двойного моргания дальним светом (как приветствие на трассе)
    val blinkTimeline = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        blinkTimeline.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 2500, easing = FastOutSlowInEasing)
        )
    }

    val t = blinkTimeline.value
    fun gaussianPulse(center: Float, width: Float): Float {
        val d = (t - center) / width
        return exp(-d * d)
    }

    val flash1 = gaussianPulse(center = 0.30f, width = 0.048f) * 0.92f
    val flash2 = gaussianPulse(center = 0.50f, width = 0.062f) * 1.0f
    val blinkIntensity = max(flash1, flash2).coerceIn(0f, 1f)
    val carAccelerationShift = (sin(t * PI.toFloat()) * 14f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 10f || h <= 10f) return@Canvas

        val horizonY = h * 0.25f
        val roadTopY = h * 0.35f
        val roadBotY = h * 0.87f
        val roadHeight = (roadBotY - roadTopY).coerceAtLeast(24f)

        // 1. НОЧНОЕ НЕБО И АТМОСФЕРНОЕ ЗАРЕВО МЕГАПОЛИСА
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF02040A),
                    Color(0xFF071126),
                    Color(0xFF0D2144)
                ),
                startY = 0f,
                endY = roadTopY
            ),
            topLeft = Offset.Zero,
            size = Size(w, roadTopY)
        )

        // Мягкое ночное свечение города на горизонте
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF1D4ED8).copy(alpha = 0.26f),
                    Color(0xFF0EA5E9).copy(alpha = 0.14f + blinkIntensity * 0.08f),
                    Color.Transparent
                ),
                center = Offset(w * 0.55f, horizonY),
                radius = max(w * 0.65f, h * 0.45f)
            ),
            topLeft = Offset.Zero,
            size = Size(w, roadTopY)
        )

        // 2. ДАЛЬНИЙ ПЛАН: МЕГАПОЛИС С СВЕТЯЩИМИСЯ ОКНАМИ И АВИАЦИОННЫМИ ОГНЯМИ
        val farBlockW = 54.dp.toPx()
        val farCount = (w / farBlockW).toInt() + 4
        val farShift = farSkylineProgress * farBlockW
        for (i in 0 until farCount) {
            val bx = i * farBlockW - farShift
            val seed = (i * 29 + 7) % 7
            val bh = h * (0.06f + seed * 0.022f)
            val bw = farBlockW * (0.72f + (seed % 3) * 0.10f)
            val bTop = horizonY - bh

            // Силуэт небоскрёба
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF0B172E), Color(0xFF060D1C)),
                    startY = bTop,
                    endY = roadTopY
                ),
                topLeft = Offset(bx, bTop),
                size = Size(bw, bh + (roadTopY - horizonY))
            )

            // Тонкая неоновая грань крыши
            drawLine(
                color = Color(0xFF38BDF8).copy(alpha = 0.25f),
                start = Offset(bx, bTop),
                end = Offset(bx + bw, bTop),
                strokeWidth = 1.dp.toPx()
            )

            // Ряды светящихся окон в высотках
            val rows = (bh / 7.dp.toPx()).toInt().coerceIn(2, 8)
            val cols = 3
            for (r in 1 until rows) {
                for (c in 0 until cols) {
                    if ((i + r * 3 + c) % 3 == 0) {
                        val winColor = if ((i + r) % 4 == 0) {
                            Color(0xFFFDE68A).copy(alpha = 0.45f)
                        } else {
                            Color(0xFF7DD3FC).copy(alpha = 0.35f)
                        }
                        drawRect(
                            color = winColor,
                            topLeft = Offset(
                                bx + 5.dp.toPx() + c * (bw / 3.4f),
                                bTop + r * 6.5.dp.toPx()
                            ),
                            size = Size(3.5.dp.toPx(), 2.2.dp.toPx())
                        )
                    }
                }
            }

            // Красный сигнальный маячок на высоких башнях
            if (seed >= 5) {
                drawCircle(
                    color = Color(0xFFEF4444).copy(alpha = 0.85f),
                    radius = 1.8.dp.toPx(),
                    center = Offset(bx + bw * 0.5f, bTop - 2.dp.toPx())
                )
            }
        }

        // 3. СРЕДНИЙ ПЛАН: СИЛУЭТЫ МОСТОВ И ЗДАНИЙ ПОБЛИЖЕ
        val midBlockW = 92.dp.toPx()
        val midCount = (w / midBlockW).toInt() + 4
        val midShift = midCityProgress * midBlockW
        for (i in 0 until midCount) {
            val mx = i * midBlockW - midShift
            val mh = h * (0.03f + ((i * 19) % 4) * 0.015f)
            drawRect(
                color = Color(0xFF050A14).copy(alpha = 0.92f),
                topLeft = Offset(mx, roadTopY - mh),
                size = Size(midBlockW * 0.88f, mh)
            )
        }

        // 4. МОКРЫЙ АСФАЛЬТ ШОССЕ С РЕАЛИСТИЧНОЙ ТЕКСТУРОЙ И ЗЕРКАЛЬНЫМИ БЛИКАМИ
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF080F1E),
                    Color(0xFF111D35),
                    Color(0xFF0B1426),
                    Color(0xFF060B16)
                ),
                startY = roadTopY,
                endY = roadBotY
            ),
            topLeft = Offset(0f, roadTopY),
            size = Size(w, roadHeight)
        )

        // Ближняя обочина за отбойником
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF070C18), Color(0xFF03050B)),
                startY = roadBotY,
                endY = h
            ),
            topLeft = Offset(0f, roadBotY),
            size = Size(w, h - roadBotY)
        )

        // Дальний металлический отбойник
        val guardrailY = roadTopY - 6.dp.toPx()
        drawLine(
            color = Color(0xFF38BDF8).copy(alpha = 0.65f),
            start = Offset(0f, guardrailY),
            end = Offset(w, guardrailY),
            strokeWidth = 2.dp.toPx()
        )
        drawLine(
            color = Color(0xFF1E293B),
            start = Offset(0f, roadTopY),
            end = Offset(w, roadTopY),
            strokeWidth = 2.dp.toPx()
        )

        // 5. ПРОНОСЯЩИЕСЯ ФОНАРНЫЕ СТОЛБЫ И СВЕТОВЫЕ ПЯТНА НА МОКРОМ АСФАЛЬТЕ
        val polePeriod = 135.dp.toPx()
        val poleCount = (w / polePeriod).toInt() + 4
        val poleShift = roadProgress * polePeriod
        for (i in 0 until poleCount) {
            val px = i * polePeriod - poleShift

            // Стойка отбойника
            drawLine(
                color = Color(0xFF475569),
                start = Offset(px, guardrailY),
                end = Offset(px, roadTopY),
                strokeWidth = 2.dp.toPx()
            )

            // Фонарный столб с изогнутым кронштейном
            val poleTopY = roadTopY - h * 0.23f
            val lampX = px + 10.dp.toPx()
            drawLine(
                color = Color(0xFF334155).copy(alpha = 0.85f),
                start = Offset(px, roadTopY),
                end = Offset(px, poleTopY),
                strokeWidth = 2.4.dp.toPx()
            )
            drawLine(
                color = Color(0xFF475569),
                start = Offset(px, poleTopY),
                end = Offset(lampX, poleTopY - 2.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )

            // Конус света от уличного фонаря
            val conePath = Path().apply {
                moveTo(lampX - 2.dp.toPx(), poleTopY)
                lineTo(lampX + 2.dp.toPx(), poleTopY)
                lineTo(lampX + 38.dp.toPx(), roadTopY + roadHeight * 0.42f)
                lineTo(lampX - 34.dp.toPx(), roadTopY + roadHeight * 0.42f)
                close()
            }
            drawPath(
                path = conePath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFBAE6FD).copy(alpha = 0.22f),
                        Color(0xFF38BDF8).copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    startY = poleTopY,
                    endY = roadTopY + roadHeight * 0.42f
                )
            )

            // Яркий LED-светильник
            drawCircle(
                color = Color.White,
                radius = 2.4.dp.toPx(),
                center = Offset(lampX, poleTopY - 1.dp.toPx())
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF7DD3FC).copy(alpha = 0.65f), Color.Transparent),
                    center = Offset(lampX, poleTopY - 1.dp.toPx()),
                    radius = 12.dp.toPx()
                ),
                radius = 12.dp.toPx(),
                center = Offset(lampX, poleTopY - 1.dp.toPx())
            )

            // Отражение фонаря в мокром асфальте
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF38BDF8).copy(alpha = 0.16f),
                        Color.Transparent
                    ),
                    center = Offset(lampX, roadTopY + roadHeight * 0.22f),
                    radius = 34.dp.toPx()
                ),
                topLeft = Offset(lampX - 34.dp.toPx(), roadTopY + roadHeight * 0.12f),
                size = Size(68.dp.toPx(), roadHeight * 0.20f)
            )
        }

        // 6. ДОРОЖНАЯ РАЗМЕТКА И СКОРОСТНЫЕ ПОТОКИ ВОЗДУХА
        val laneDividerY = roadTopY + roadHeight * 0.45f
        val dashPeriod = 96.dp.toPx()
        val dashLength = 48.dp.toPx()
        val dashCount = (w / dashPeriod).toInt() + 4
        val dashShift = roadProgress * dashPeriod

        for (i in 0 until dashCount) {
            val dx1 = i * dashPeriod - dashShift
            drawLine(
                color = Color(0xFFE0F2FE).copy(alpha = 0.78f),
                start = Offset(dx1, laneDividerY),
                end = Offset(dx1 + dashLength, laneDividerY),
                strokeWidth = 3.5.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // Тонкие полосы движения воздуха / мокрого асфальта
        val streakPeriod = 145.dp.toPx()
        val streakShift = ((roadProgress * 1.4f) % 1f) * streakPeriod
        val streakCount = (w / streakPeriod).toInt() + 4
        for (i in 0 until streakCount) {
            val sx = i * streakPeriod - streakShift
            drawLine(
                color = Color(0xFF38BDF8).copy(alpha = 0.22f),
                start = Offset(sx, roadTopY + roadHeight * 0.20f),
                end = Offset(sx + 34.dp.toPx(), roadTopY + roadHeight * 0.20f),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFF38BDF8).copy(alpha = 0.25f),
                start = Offset(sx + 60.dp.toPx(), roadTopY + roadHeight * 0.80f),
                end = Offset(sx + 28.dp.toPx(), roadTopY + roadHeight * 0.80f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // Ближняя сплошная линия со светоотражателями (катафотами)
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFF38BDF8).copy(alpha = 0.55f),
                    Color(0xFF34D399).copy(alpha = 0.95f),
                    Color(0xFF38BDF8).copy(alpha = 0.55f)
                )
            ),
            start = Offset(0f, roadBotY),
            end = Offset(w, roadBotY),
            strokeWidth = 2.8.dp.toPx()
        )
        val reflectorPeriod = 72.dp.toPx()
        val reflectorShift = roadProgress * reflectorPeriod
        val reflectorCount = (w / reflectorPeriod).toInt() + 4
        for (i in 0 until reflectorCount) {
            val rx = i * reflectorPeriod - reflectorShift
            drawRoundRect(
                color = Color(0xFF38BDF8).copy(alpha = 0.65f),
                topLeft = Offset(rx, roadBotY + 5.dp.toPx()),
                size = Size(14.dp.toPx(), 3.dp.toPx()),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            )
        }

        // 7. ДЕТАЛИЗИРОВАННЫЙ 3D-АВТОМОБИЛЬ В РАКУРСЕ 3/4
        val u = min(w * 0.35f, roadHeight * 0.90f)
        val bounceY = sin(suspensionPhase) * (1.6.dp.toPx())
        val cx = w * 0.40f + carAccelerationShift
        val cy = roadTopY + roadHeight * 0.54f + bounceY

        fun pt(dx: Float, dy: Float): Offset = Offset(cx + dx * u, cy + dy * u)

        // Неоновая подсветка днища и густая тень на мокром асфальте
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF38BDF8).copy(alpha = 0.42f + blinkIntensity * 0.25f),
                    Color(0xFF0284C7).copy(alpha = 0.16f),
                    Color.Transparent
                ),
                center = pt(0.05f, 0.29f),
                radius = 1.32f * u
            ),
            topLeft = pt(-1.24f, 0.08f),
            size = Size(2.58f * u, 0.44f * u)
        )
        drawOval(
            color = Color(0xFF010409).copy(alpha = 0.94f),
            topLeft = pt(-1.10f, 0.14f),
            size = Size(2.26f * u, 0.26f * u)
        )

        // Дальнее переднее колесо
        drawDetailedWheel(
            center = pt(0.98f, 0.19f),
            rx = 0.10f * u,
            ry = 0.15f * u,
            wheelAngleDeg = wheelAngleDeg,
            isNearSide = false
        )

        // Аэродинамический силуэт кузова фастбэка
        val bodyPath = Path().apply {
            moveTo(pt(-1.05f, 0.17f).x, pt(-1.05f, 0.17f).y)
            lineTo(pt(-1.09f, -0.05f).x, pt(-1.09f, -0.05f).y)
            cubicTo(
                pt(-0.98f, -0.15f).x, pt(-0.98f, -0.15f).y,
                pt(-0.84f, -0.37f).x, pt(-0.84f, -0.37f).y,
                pt(-0.68f, -0.44f).x, pt(-0.68f, -0.44f).y
            )
            cubicTo(
                pt(-0.42f, -0.48f).x, pt(-0.42f, -0.48f).y,
                pt(0.06f, -0.47f).x, pt(0.06f, -0.47f).y,
                pt(0.32f, -0.40f).x, pt(0.32f, -0.40f).y
            )
            lineTo(pt(0.76f, -0.13f).x, pt(0.76f, -0.13f).y)
            cubicTo(
                pt(0.96f, -0.10f).x, pt(0.96f, -0.10f).y,
                pt(1.09f, -0.07f).x, pt(1.09f, -0.07f).y,
                pt(1.14f, -0.01f).x, pt(1.14f, -0.01f).y
            )
            lineTo(pt(1.12f, 0.18f).x, pt(1.12f, 0.18f).y)
            lineTo(pt(0.84f, 0.26f).x, pt(0.84f, 0.26f).y)
            lineTo(pt(0.45f, 0.25f).x, pt(0.45f, 0.25f).y)
            lineTo(pt(-0.95f, 0.19f).x, pt(-0.95f, 0.19f).y)
            close()
        }

        // Металлик-градиент кузова
        drawPath(
            path = bodyPath,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF0B1E38),
                    Color(0xFF1E40AF),
                    Color(0xFF0284C7),
                    Color(0xFF091326)
                ),
                start = pt(-1.05f, -0.46f),
                end = pt(1.12f, 0.26f)
            )
        )

        // Глянцевый перелив на крыше и капоте
        val hoodRoofGloss = Path().apply {
            moveTo(pt(-0.66f, -0.43f).x, pt(-0.66f, -0.43f).y)
            cubicTo(
                pt(-0.35f, -0.47f).x, pt(-0.35f, -0.47f).y,
                pt(0.05f, -0.46f).x, pt(0.05f, -0.46f).y,
                pt(0.30f, -0.39f).x, pt(0.30f, -0.39f).y
            )
            lineTo(pt(0.74f, -0.13f).x, pt(0.74f, -0.13f).y)
            lineTo(pt(1.12f, -0.02f).x, pt(1.12f, -0.02f).y)
            lineTo(pt(0.66f, 0.04f).x, pt(0.66f, 0.04f).y)
            lineTo(pt(0.20f, -0.14f).x, pt(0.20f, -0.14f).y)
            lineTo(pt(-0.18f, -0.41f).x, pt(-0.18f, -0.41f).y)
            close()
        }
        drawPath(
            path = hoodRoofGloss,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFFBAE6FD).copy(alpha = 0.62f),
                    Color(0xFF38BDF8).copy(alpha = 0.26f),
                    Color.Transparent
                ),
                start = pt(-0.40f, -0.46f),
                end = pt(1.06f, 0.04f)
            )
        )

        // Лобовое стекло с отражением уличных фонарей
        val windshieldPath = Path().apply {
            moveTo(pt(-0.14f, -0.40f).x, pt(-0.14f, -0.40f).y)
            lineTo(pt(0.29f, -0.38f).x, pt(0.29f, -0.38f).y)
            lineTo(pt(0.70f, -0.13f).x, pt(0.70f, -0.13f).y)
            lineTo(pt(0.22f, -0.15f).x, pt(0.22f, -0.15f).y)
            close()
        }
        drawPath(
            path = windshieldPath,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF040812),
                    Color(0xFF0D213E),
                    Color(0xFF1D3B63)
                ),
                start = pt(-0.10f, -0.40f),
                end = pt(0.68f, -0.13f)
            )
        )
        val glassFlare = Path().apply {
            moveTo(pt(0.02f, -0.39f).x, pt(0.02f, -0.39f).y)
            lineTo(pt(0.15f, -0.39f).x, pt(0.15f, -0.39f).y)
            lineTo(pt(0.43f, -0.14f).x, pt(0.43f, -0.14f).y)
            lineTo(pt(0.29f, -0.14f).x, pt(0.29f, -0.14f).y)
            close()
        }
        drawPath(path = glassFlare, color = Color.White.copy(alpha = 0.22f))

        // Боковое остекление и центральная стойка
        val sideWindowPath = Path().apply {
            moveTo(pt(-0.66f, -0.38f).x, pt(-0.66f, -0.38f).y)
            lineTo(pt(-0.22f, -0.40f).x, pt(-0.22f, -0.40f).y)
            lineTo(pt(0.12f, -0.15f).x, pt(0.12f, -0.15f).y)
            lineTo(pt(-0.82f, -0.11f).x, pt(-0.82f, -0.11f).y)
            close()
        }
        drawPath(
            path = sideWindowPath,
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF040811), Color(0xFF0D203B)),
                startY = pt(-0.40f, -0.40f).y,
                endY = pt(-0.11f, -0.11f).y
            )
        )
        drawLine(
            color = Color(0xFF050914),
            start = pt(-0.44f, -0.39f),
            end = pt(-0.41f, -0.13f),
            strokeWidth = 3.5.dp.toPx()
        )

        // Плечевая выштамповка кузова и дверные ручки
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFF38BDF8).copy(alpha = 0.40f),
                    Color(0xFFBAE6FD).copy(alpha = 0.95f),
                    Color(0xFF38BDF8).copy(alpha = 0.45f)
                )
            ),
            start = pt(-0.98f, -0.05f),
            end = pt(0.55f, 0.04f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )

        // Задний светодиодный фонарь с красным шлейфом
        drawLine(
            color = Color(0xFFEF4444),
            start = pt(-1.06f, -0.05f),
            end = pt(-0.93f, -0.08f),
            strokeWidth = 3.2.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFEF4444).copy(alpha = 0.45f), Color.Transparent),
                center = pt(-1.02f, -0.06f),
                radius = 0.16f * u
            ),
            radius = 0.16f * u,
            center = pt(-1.02f, -0.06f)
        )

        // Боковое зеркало с повторителем поворотника
        drawRoundRect(
            color = Color(0xFF1E3A8A),
            topLeft = pt(0.06f, -0.18f),
            size = Size(0.13f * u, 0.075f * u),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        )
        drawLine(
            color = Color(0xFFFBBF24),
            start = pt(0.08f, -0.145f),
            end = pt(0.17f, -0.145f),
            strokeWidth = 1.8.dp.toPx(),
            cap = StrokeCap.Round
        )

        // Радиаторная решётка
        val grillePath = Path().apply {
            moveTo(pt(0.76f, 0.05f).x, pt(0.76f, 0.05f).y)
            lineTo(pt(1.04f, 0.00f).x, pt(1.04f, 0.00f).y)
            lineTo(pt(1.01f, 0.16f).x, pt(1.01f, 0.16f).y)
            lineTo(pt(0.78f, 0.20f).x, pt(0.78f, 0.20f).y)
            close()
        }
        drawPath(path = grillePath, color = Color(0xFF040710))
        drawPath(
            path = grillePath,
            color = Color(0xFF38BDF8).copy(alpha = 0.75f),
            style = Stroke(width = 1.6.dp.toPx(), join = StrokeJoin.Round)
        )

        // Контур кузова
        drawPath(
            path = bodyPath,
            color = Color(0xFF38BDF8).copy(alpha = 0.60f),
            style = Stroke(width = 1.4.dp.toPx(), join = StrokeJoin.Round)
        )

        // Ближние колёса с вращающимися дисками и суппортами
        drawDetailedWheel(
            center = pt(-0.72f, 0.17f),
            rx = 0.15f * u,
            ry = 0.18f * u,
            wheelAngleDeg = wheelAngleDeg,
            isNearSide = true
        )
        drawDetailedWheel(
            center = pt(0.17f, 0.21f),
            rx = 0.175f * u,
            ry = 0.205f * u,
            wheelAngleDeg = wheelAngleDeg,
            isNearSide = true
        )

        // 8. ОБЪЁМНЫЙ СВЕТ ФАР И РЕАЛИСТИЧНОЕ МОРГАНИЕ ДАЛЬНИМ СВЕТОМ
        val leftHeadlightCenter = pt(0.65f, 0.05f)
        val rightHeadlightCenter = pt(1.08f, -0.02f)

        val beamAlpha = 0.20f + blinkIntensity * 0.64f
        val beamReach = (1.45f + blinkIntensity * 1.25f) * u

        val leftBeamPath = Path().apply {
            moveTo(leftHeadlightCenter.x, leftHeadlightCenter.y - 0.015f * u)
            lineTo(leftHeadlightCenter.x + beamReach * 1.18f, leftHeadlightCenter.y + 0.07f * u)
            lineTo(leftHeadlightCenter.x + beamReach * 0.96f, leftHeadlightCenter.y + 0.35f * u)
            lineTo(leftHeadlightCenter.x - 0.02f * u, leftHeadlightCenter.y + 0.03f * u)
            close()
        }
        drawPath(
            path = leftBeamPath,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFFF0F9FF).copy(alpha = beamAlpha),
                    Color(0xFF38BDF8).copy(alpha = beamAlpha * 0.48f),
                    Color.Transparent
                ),
                start = leftHeadlightCenter,
                end = Offset(
                    leftHeadlightCenter.x + beamReach * 1.08f,
                    leftHeadlightCenter.y + 0.22f * u
                )
            ),
            blendMode = BlendMode.Screen
        )

        val rightBeamPath = Path().apply {
            moveTo(rightHeadlightCenter.x, rightHeadlightCenter.y - 0.015f * u)
            lineTo(rightHeadlightCenter.x + beamReach * 1.28f, rightHeadlightCenter.y + 0.03f * u)
            lineTo(rightHeadlightCenter.x + beamReach * 1.06f, rightHeadlightCenter.y + 0.29f * u)
            lineTo(rightHeadlightCenter.x, rightHeadlightCenter.y + 0.02f * u)
            close()
        }
        drawPath(
            path = rightBeamPath,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFFF0F9FF).copy(alpha = beamAlpha * 0.96f),
                    Color(0xFF38BDF8).copy(alpha = beamAlpha * 0.44f),
                    Color.Transparent
                ),
                start = rightHeadlightCenter,
                end = Offset(
                    rightHeadlightCenter.x + beamReach * 1.18f,
                    rightHeadlightCenter.y + 0.16f * u
                )
            ),
            blendMode = BlendMode.Screen
        )

        // Световой пучок фар на мокром асфальте впереди машины
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFBAE6FD).copy(alpha = 0.18f + blinkIntensity * 0.36f),
                    Color(0xFF38BDF8).copy(alpha = 0.08f + blinkIntensity * 0.16f),
                    Color.Transparent
                ),
                center = pt(1.62f, 0.22f),
                radius = 0.92f * u
            ),
            topLeft = pt(0.84f, 0.07f),
            size = Size(1.56f * u, 0.30f * u)
        )

        // Линзы LED-фар
        val leftHeadlightPath = Path().apply {
            moveTo(pt(0.55f, 0.05f).x, pt(0.55f, 0.05f).y)
            lineTo(pt(0.74f, 0.03f).x, pt(0.74f, 0.03f).y)
            lineTo(pt(0.72f, 0.08f).x, pt(0.72f, 0.08f).y)
            lineTo(pt(0.57f, 0.08f).x, pt(0.57f, 0.08f).y)
            close()
        }
        val rightHeadlightPath = Path().apply {
            moveTo(pt(1.03f, -0.01f).x, pt(1.03f, -0.01f).y)
            lineTo(pt(1.13f, -0.04f).x, pt(1.13f, -0.04f).y)
            lineTo(pt(1.12f, 0.01f).x, pt(1.12f, 0.01f).y)
            lineTo(pt(1.03f, 0.03f).x, pt(1.03f, 0.03f).y)
            close()
        }

        val lampCoreColor = if (blinkIntensity > 0.12f) Color.White else Color(0xFFBAE6FD)
        drawPath(path = leftHeadlightPath, color = lampCoreColor)
        drawPath(path = rightHeadlightPath, color = lampCoreColor)

        // Ослепляющая вспышка и горизонтальный анаморфотный блик в момент моргания
        if (blinkIntensity > 0.02f) {
            listOf(leftHeadlightCenter to 1.05f, rightHeadlightCenter to 0.92f).forEach { (lampPos, scale) ->
                val haloRadius = (0.18f + blinkIntensity * 0.28f) * u * scale
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.98f * blinkIntensity),
                            Color(0xFF7DD3FC).copy(alpha = 0.70f * blinkIntensity),
                            Color(0xFF38BDF8).copy(alpha = 0.24f * blinkIntensity),
                            Color.Transparent
                        ),
                        center = lampPos,
                        radius = haloRadius
                    ),
                    radius = haloRadius,
                    center = lampPos
                )

                val flareHalfW = (0.36f + blinkIntensity * 0.56f) * u * scale
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFF38BDF8).copy(alpha = 0.85f * blinkIntensity),
                            Color.White,
                            Color(0xFF38BDF8).copy(alpha = 0.85f * blinkIntensity),
                            Color.Transparent
                        ),
                        startX = lampPos.x - flareHalfW,
                        endX = lampPos.x + flareHalfW
                    ),
                    start = Offset(lampPos.x - flareHalfW, lampPos.y),
                    end = Offset(lampPos.x + flareHalfW, lampPos.y),
                    strokeWidth = (2.5f + blinkIntensity * 4.0f).dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

private fun DrawScope.drawDetailedWheel(
    center: Offset,
    rx: Float,
    ry: Float,
    wheelAngleDeg: Float,
    isNearSide: Boolean
) {
    drawOval(
        color = Color(0xFF04070F),
        topLeft = Offset(center.x - rx, center.y - ry),
        size = Size(rx * 2f, ry * 2f)
    )
    drawOval(
        color = Color(0xFF1E293B),
        topLeft = Offset(center.x - rx, center.y - ry),
        size = Size(rx * 2f, ry * 2f),
        style = Stroke(width = 2.dp.toPx())
    )

    if (!isNearSide) return

    val rimRx = rx * 0.67f
    val rimRy = ry * 0.67f
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF334155), Color(0xFF0F172A)),
            center = center,
            radius = max(rimRx, rimRy)
        ),
        topLeft = Offset(center.x - rimRx, center.y - rimRy),
        size = Size(rimRx * 2f, rimRy * 2f)
    )
    drawOval(
        color = Color(0xFF38BDF8).copy(alpha = 0.80f),
        topLeft = Offset(center.x - rimRx, center.y - rimRy),
        size = Size(rimRx * 2f, rimRy * 2f),
        style = Stroke(width = 1.6.dp.toPx())
    )

    // Спортивный тормозной суппорт
    drawArc(
        color = Color(0xFFFBBF24).copy(alpha = 0.90f),
        startAngle = 195f,
        sweepAngle = 55f,
        useCenter = false,
        topLeft = Offset(center.x - rimRx * 0.78f, center.y - rimRy * 0.78f),
        size = Size(rimRx * 1.56f, rimRy * 1.56f),
        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
    )

    // 5 вращающихся спиц диска
    val radBase = (wheelAngleDeg * PI / 180.0).toFloat()
    for (i in 0 until 5) {
        val angle = radBase + (i * (2.0 * PI / 5.0)).toFloat()
        val endX = center.x + cos(angle) * rimRx * 0.92f
        val endY = center.y + sin(angle) * rimRy * 0.92f
        drawLine(
            color = Color(0xFFE2E8F0),
            start = center,
            end = Offset(endX, endY),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
    }

    drawCircle(
        color = Color(0xFF38BDF8),
        radius = rx * 0.16f,
        center = center
    )
}
