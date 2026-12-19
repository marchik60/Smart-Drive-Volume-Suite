package com.smartvolume.pro.ui

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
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
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.SettingsStore
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

@Composable
fun SplashOverlayScreen(
    visible: Boolean,
    context: Context,
    onDismiss: () -> Unit
) {
    val versionTag = remember(context) {
        runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            val v = info.versionName?.trim().orEmpty()
            if (v.isNotEmpty()) "v. $v" else "v. 3.0"
        }.getOrDefault("v. 3.0")
    }

    val bootProgress = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) {
            bootProgress.snapTo(0f)
            bootProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 2550, easing = FastOutSlowInEasing)
            )
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(220)),
        exit = fadeOut(animationSpec = tween(420))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF02040A))
                .clickable { onDismiss() }
        ) {
            // Полноэкранная 3D-сцена ночного автобана
            CinematicNightAutobahnScene(
                modifier = Modifier.fillMaxSize()
            )

            // Верхний HUD-блок бренда и телеметрии запуска
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Эмблема с живым эквалайзером
                    LiveEqualizerEmblem()

                    Column(horizontalAlignment = Alignment.Start) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "SMART DRIVE SUITE",
                                color = Color.White,
                                fontSize = 23.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.4.sp
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color(0xFF38BDF8).copy(alpha = 0.20f),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    Color(0xFF38BDF8).copy(alpha = 0.65f)
                                )
                            ) {
                                Text(
                                    text = if (SettingsStore.isProActive) "$versionTag PRO" else versionTag,
                                    color = Color(0xFF7DD3FC),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(2.dp))

                        Text(
                            text = HardwareInfo.getPlatformSummary(context),
                            color = Color(0xFF94A3B8),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Индикатор инициализации систем автомобиля
                val p = bootProgress.value
                val stageText = when {
                    p < 0.35f -> AppStrings.tr("Инициализация аудиошины MCU...", "Initializing MCU audio bus...")
                    p < 0.72f -> AppStrings.tr("Калибровка GPS и нейросети голоса...", "Calibrating GPS & voice engine...")
                    else -> AppStrings.tr("Системы кокпита готовы к движению", "Cockpit systems ready")
                }

                Column(
                    modifier = Modifier.width(300.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(p.coerceIn(0.05f, 1f))
                                .height(3.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            Color(0xFF0284C7),
                                            Color(0xFF38BDF8),
                                            Color(0xFF34D399)
                                        )
                                    )
                                )
                        )
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = stageText,
                        color = Color(0xFF7DD3FC).copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveEqualizerEmblem() {
    val infinite = rememberInfiniteTransition(label = "splash_eq")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "eq_phase"
    )

    Box(
        modifier = Modifier
            .size(54.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF0F294A),
                        Color(0xFF071326)
                    )
                )
            )
            .border(
                width = 1.4.dp,
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFF7DD3FC), Color(0xFF0284C7))
                ),
                shape = RoundedCornerShape(16.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(30.dp)) {
            val bars = 5
            val barW = size.width / (bars * 1.85f)
            val gap = (size.width - barW * bars) / (bars - 1)
            for (i in 0 until bars) {
                val wave = 0.35f + 0.65f * ((sin(phase + i * 1.15f) + 1f) * 0.5f)
                val barH = size.height * wave
                val x = i * (barW + gap)
                val y = (size.height - barH) * 0.5f
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color(0xFFE0F2FE), Color(0xFF38BDF8))
                    ),
                    topLeft = Offset(x, y),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(barW * 0.5f, barW * 0.5f)
                )
            }
        }
    }
}

@Composable
fun CinematicNightAutobahnScene(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "cinematic_autobahn_loop")

    val roadProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 440, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "road_progress"
    )

    val midCityProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "mid_city_progress"
    )

    val farSkylineProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "far_skyline_progress"
    )

    val wheelAngleDeg by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 340, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wheel_rotation"
    )

    val suspensionPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 440, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "suspension_bounce"
    )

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

    val flash1 = gaussianPulse(center = 0.28f, width = 0.045f) * 0.92f
    val flash2 = gaussianPulse(center = 0.48f, width = 0.060f) * 1.0f
    val blinkIntensity = max(flash1, flash2).coerceIn(0f, 1f)
    val carAccelerationShift = (sin(t * PI.toFloat()) * 18f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 10f || h <= 10f) return@Canvas

        val horizonY = h * 0.44f
        val roadTopY = h * 0.52f
        val roadBotY = h * 0.91f
        val roadHeight = (roadBotY - roadTopY).coerceAtLeast(36f)

        // 1. ГЛУБОКОЕ НОЧНОЕ НЕБО И АТМОСФЕРНОЕ ЗАРЕВО МЕГАПОЛИСА
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF010308),
                    Color(0xFF040A17),
                    Color(0xFF091936),
                    Color(0xFF0E2954)
                ),
                startY = 0f,
                endY = roadTopY
            ),
            topLeft = Offset.Zero,
            size = Size(w, roadTopY)
        )

        // Звёзды в верхней части неба
        for (s in 0 until 28) {
            val sx = ((s * 173 + 41) % 1000) / 1000f * w
            val sy = ((s * 97 + 19) % 1000) / 1000f * (horizonY * 0.65f)
            val alpha = 0.22f + ((s % 5) * 0.12f)
            drawCircle(
                color = Color(0xFFE0F2FE).copy(alpha = alpha),
                radius = (0.8f + (s % 3) * 0.45f).dp.toPx(),
                center = Offset(sx, sy)
            )
        }

        // Рассеянное свечение города на горизонте
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF2563EB).copy(alpha = 0.30f),
                    Color(0xFF0EA5E9).copy(alpha = 0.16f + blinkIntensity * 0.10f),
                    Color.Transparent
                ),
                center = Offset(w * 0.62f, horizonY),
                radius = max(w * 0.72f, h * 0.48f)
            ),
            topLeft = Offset.Zero,
            size = Size(w, roadTopY)
        )

        // 2. ДАЛЬНИЙ ПЛАН: СИЛУЭТ МЕГАПОЛИСА С ОКНАМИ И МАЯЧКАМИ
        val farBlockW = 58.dp.toPx()
        val farCount = (w / farBlockW).toInt() + 4
        val farShift = farSkylineProgress * farBlockW
        for (i in 0 until farCount) {
            val bx = i * farBlockW - farShift
            val seed = (i * 31 + 11) % 8
            val bh = h * (0.05f + seed * 0.018f)
            val bw = farBlockW * (0.70f + (seed % 3) * 0.11f)
            val bTop = horizonY - bh

            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF0A162C), Color(0xFF040914)),
                    startY = bTop,
                    endY = roadTopY
                ),
                topLeft = Offset(bx, bTop),
                size = Size(bw, bh + (roadTopY - horizonY))
            )

            drawLine(
                color = Color(0xFF38BDF8).copy(alpha = 0.28f),
                start = Offset(bx, bTop),
                end = Offset(bx + bw, bTop),
                strokeWidth = 1.dp.toPx()
            )

            val rows = (bh / 6.5.dp.toPx()).toInt().coerceIn(2, 9)
            for (r in 1 until rows) {
                for (c in 0 until 3) {
                    if ((i + r * 3 + c) % 3 == 0) {
                        val winColor = if ((i + r) % 4 == 0) {
                            Color(0xFFFDE68A).copy(alpha = 0.46f)
                        } else {
                            Color(0xFF7DD3FC).copy(alpha = 0.34f)
                        }
                        drawRect(
                            color = winColor,
                            topLeft = Offset(
                                bx + 5.dp.toPx() + c * (bw / 3.4f),
                                bTop + r * 6.dp.toPx()
                            ),
                            size = Size(3.2.dp.toPx(), 2.dp.toPx())
                        )
                    }
                }
            }

            if (seed >= 6) {
                drawCircle(
                    color = Color(0xFFEF4444).copy(alpha = 0.90f),
                    radius = 1.8.dp.toPx(),
                    center = Offset(bx + bw * 0.5f, bTop - 2.dp.toPx())
                )
            }
        }

        // 3. СРЕДНИЙ ПЛАН: ЭСТАКАДЫ И ПРИГОРОДНЫЕ КОНСТРУКЦИИ
        val midBlockW = 104.dp.toPx()
        val midCount = (w / midBlockW).toInt() + 4
        val midShift = midCityProgress * midBlockW
        for (i in 0 until midCount) {
            val mx = i * midBlockW - midShift
            val mh = h * (0.025f + ((i * 17) % 4) * 0.012f)
            drawRect(
                color = Color(0xFF040812).copy(alpha = 0.94f),
                topLeft = Offset(mx, roadTopY - mh),
                size = Size(midBlockW * 0.88f, mh)
            )
        }

        // 4. МОКРОЕ ПОЛОТНО АВТОБАНА С РЕАЛИСТИЧНЫМ ЗЕРКАЛЬНЫМ ОТРАЖЕНИЕМ
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF060C1A),
                    Color(0xFF0F1C36),
                    Color(0xFF0A1326),
                    Color(0xFF040812)
                ),
                startY = roadTopY,
                endY = roadBotY
            ),
            topLeft = Offset(0f, roadTopY),
            size = Size(w, roadHeight)
        )

        // Ближняя обочина
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF050A14), Color(0xFF020409)),
                startY = roadBotY,
                endY = h
            ),
            topLeft = Offset(0f, roadBotY),
            size = Size(w, h - roadBotY)
        )

        // Металлический отбойник
        val guardrailY = roadTopY - 6.dp.toPx()
        drawLine(
            color = Color(0xFF38BDF8).copy(alpha = 0.70f),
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

        // 5. ФОНАРНЫЕ МАЧТЫ И СВЕТОВЫЕ КОНУСЫ НА МОКРОМ АСФАЛЬТЕ
        val polePeriod = 148.dp.toPx()
        val poleCount = (w / polePeriod).toInt() + 4
        val poleShift = roadProgress * polePeriod
        for (i in 0 until poleCount) {
            val px = i * polePeriod - poleShift

            drawLine(
                color = Color(0xFF475569),
                start = Offset(px, guardrailY),
                end = Offset(px, roadTopY),
                strokeWidth = 2.dp.toPx()
            )

            val poleTopY = roadTopY - h * 0.19f
            val lampX = px + 11.dp.toPx()
            drawLine(
                color = Color(0xFF334155).copy(alpha = 0.88f),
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

            val conePath = Path().apply {
                moveTo(lampX - 2.dp.toPx(), poleTopY)
                lineTo(lampX + 2.dp.toPx(), poleTopY)
                lineTo(lampX + 42.dp.toPx(), roadTopY + roadHeight * 0.44f)
                lineTo(lampX - 38.dp.toPx(), roadTopY + roadHeight * 0.44f)
                close()
            }
            drawPath(
                path = conePath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFBAE6FD).copy(alpha = 0.24f),
                        Color(0xFF38BDF8).copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    startY = poleTopY,
                    endY = roadTopY + roadHeight * 0.44f
                )
            )

            drawCircle(
                color = Color.White,
                radius = 2.4.dp.toPx(),
                center = Offset(lampX, poleTopY - 1.dp.toPx())
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF7DD3FC).copy(alpha = 0.70f), Color.Transparent),
                    center = Offset(lampX, poleTopY - 1.dp.toPx()),
                    radius = 13.dp.toPx()
                ),
                radius = 13.dp.toPx(),
                center = Offset(lampX, poleTopY - 1.dp.toPx())
            )

            // Отражение фонаря на мокром покрытии
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF38BDF8).copy(alpha = 0.18f),
                        Color.Transparent
                    ),
                    center = Offset(lampX, roadTopY + roadHeight * 0.22f),
                    radius = 36.dp.toPx()
                ),
                topLeft = Offset(lampX - 36.dp.toPx(), roadTopY + roadHeight * 0.12f),
                size = Size(72.dp.toPx(), roadHeight * 0.22f)
            )
        }

        // 6. ДОРОЖНАЯ РАЗМЕТКА И АЭРОДИНАМИЧЕСКИЕ ПОТОКИ
        val laneDividerY = roadTopY + roadHeight * 0.46f
        val dashPeriod = 104.dp.toPx()
        val dashLength = 52.dp.toPx()
        val dashCount = (w / dashPeriod).toInt() + 4
        val dashShift = roadProgress * dashPeriod

        for (i in 0 until dashCount) {
            val dx1 = i * dashPeriod - dashShift
            drawLine(
                color = Color(0xFFE0F2FE).copy(alpha = 0.82f),
                start = Offset(dx1, laneDividerY),
                end = Offset(dx1 + dashLength, laneDividerY),
                strokeWidth = 3.6.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        val streakPeriod = 150.dp.toPx()
        val streakShift = ((roadProgress * 1.45f) % 1f) * streakPeriod
        val streakCount = (w / streakPeriod).toInt() + 4
        for (i in 0 until streakCount) {
            val sx = i * streakPeriod - streakShift
            drawLine(
                color = Color(0xFF38BDF8).copy(alpha = 0.24f),
                start = Offset(sx, roadTopY + roadHeight * 0.20f),
                end = Offset(sx + 38.dp.toPx(), roadTopY + roadHeight * 0.20f),
                strokeWidth = 1.6.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFF38BDF8).copy(alpha = 0.28f),
                start = Offset(sx + 64.dp.toPx(), roadTopY + roadHeight * 0.82f),
                end = Offset(sx + 28.dp.toPx(), roadTopY + roadHeight * 0.82f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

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

        // 7. ДЕТАЛИЗИРОВАННЫЙ 3D-ФАСТБЭК В РАКУРСЕ 3/4
        val u = min(w * 0.34f, roadHeight * 0.94f)
        val bounceY = sin(suspensionPhase) * (1.5.dp.toPx())
        val cx = w * 0.40f + carAccelerationShift
        val cy = roadTopY + roadHeight * 0.55f + bounceY

        fun pt(dx: Float, dy: Float): Offset = Offset(cx + dx * u, cy + dy * u)

        // Неоновое свечение под днищем и глубокая тень на мокром асфальте
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF38BDF8).copy(alpha = 0.46f + blinkIntensity * 0.26f),
                    Color(0xFF0284C7).copy(alpha = 0.18f),
                    Color.Transparent
                ),
                center = pt(0.05f, 0.29f),
                radius = 1.35f * u
            ),
            topLeft = pt(-1.26f, 0.08f),
            size = Size(2.62f * u, 0.45f * u)
        )
        drawOval(
            color = Color(0xFF010409).copy(alpha = 0.95f),
            topLeft = pt(-1.10f, 0.14f),
            size = Size(2.26f * u, 0.26f * u)
        )

        // Дальнее колесо
        drawDetailedWheel(
            center = pt(0.98f, 0.19f),
            rx = 0.10f * u,
            ry = 0.15f * u,
            wheelAngleDeg = wheelAngleDeg,
            isNearSide = false
        )

        // Кузов фастбэка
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

        drawPath(
            path = bodyPath,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF0A1D38),
                    Color(0xFF1D4ED8),
                    Color(0xFF0284C7),
                    Color(0xFF081224)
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
                    Color(0xFFBAE6FD).copy(alpha = 0.65f),
                    Color(0xFF38BDF8).copy(alpha = 0.28f),
                    Color.Transparent
                ),
                start = pt(-0.40f, -0.46f),
                end = pt(1.06f, 0.04f)
            )
        )

        // Лобовое стекло с отражением фонарей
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
        drawPath(path = glassFlare, color = Color.White.copy(alpha = 0.24f))

        // Боковое остекление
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

        // Плечевая выштамповка
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFF38BDF8).copy(alpha = 0.42f),
                    Color(0xFFBAE6FD).copy(alpha = 0.96f),
                    Color(0xFF38BDF8).copy(alpha = 0.45f)
                )
            ),
            start = pt(-0.98f, -0.05f),
            end = pt(0.55f, 0.04f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )

        // Задний LED-фонарь с красным шлейфом
        drawLine(
            color = Color(0xFFEF4444),
            start = pt(-1.06f, -0.05f),
            end = pt(-0.93f, -0.08f),
            strokeWidth = 3.4.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFEF4444).copy(alpha = 0.50f), Color.Transparent),
                center = pt(-1.02f, -0.06f),
                radius = 0.18f * u
            ),
            radius = 0.18f * u,
            center = pt(-1.02f, -0.06f)
        )

        // Зеркало с поворотником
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
            color = Color(0xFF38BDF8).copy(alpha = 0.78f),
            style = Stroke(width = 1.6.dp.toPx(), join = StrokeJoin.Round)
        )

        drawPath(
            path = bodyPath,
            color = Color(0xFF38BDF8).copy(alpha = 0.65f),
            style = Stroke(width = 1.4.dp.toPx(), join = StrokeJoin.Round)
        )

        // Ближние колёса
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

        // 8. ОБЪЁМНЫЙ СВЕТ МАТРИЧНЫХ ФАР И ДВОЙНОЕ МОРГАНИЕ
        val leftHeadlightCenter = pt(0.65f, 0.05f)
        val rightHeadlightCenter = pt(1.08f, -0.02f)

        val beamAlpha = 0.22f + blinkIntensity * 0.66f
        val beamReach = (1.50f + blinkIntensity * 1.30f) * u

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
                    Color(0xFF38BDF8).copy(alpha = beamAlpha * 0.50f),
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
                    Color(0xFF38BDF8).copy(alpha = beamAlpha * 0.45f),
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

        // Световое пятно на мокром асфальте
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFBAE6FD).copy(alpha = 0.20f + blinkIntensity * 0.38f),
                    Color(0xFF38BDF8).copy(alpha = 0.09f + blinkIntensity * 0.18f),
                    Color.Transparent
                ),
                center = pt(1.64f, 0.22f),
                radius = 0.95f * u
            ),
            topLeft = pt(0.84f, 0.07f),
            size = Size(1.60f * u, 0.30f * u)
        )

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

        if (blinkIntensity > 0.02f) {
            listOf(leftHeadlightCenter to 1.05f, rightHeadlightCenter to 0.92f).forEach { (lampPos, scale) ->
                val haloRadius = (0.18f + blinkIntensity * 0.28f) * u * scale
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.98f * blinkIntensity),
                            Color(0xFF7DD3FC).copy(alpha = 0.72f * blinkIntensity),
                            Color(0xFF38BDF8).copy(alpha = 0.25f * blinkIntensity),
                            Color.Transparent
                        ),
                        center = lampPos,
                        radius = haloRadius
                    ),
                    radius = haloRadius,
                    center = lampPos
                )

                val flareHalfW = (0.38f + blinkIntensity * 0.58f) * u * scale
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
                    strokeWidth = (2.5f + blinkIntensity * 4.2f).dp.toPx(),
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
        color = Color(0xFF38BDF8).copy(alpha = 0.82f),
        topLeft = Offset(center.x - rimRx, center.y - rimRy),
        size = Size(rimRx * 2f, rimRy * 2f),
        style = Stroke(width = 1.6.dp.toPx())
    )

    drawArc(
        color = Color(0xFFFBBF24).copy(alpha = 0.92f),
        startAngle = 195f,
        sweepAngle = 55f,
        useCenter = false,
        topLeft = Offset(center.x - rimRx * 0.78f, center.y - rimRy * 0.78f),
        size = Size(rimRx * 1.56f, rimRy * 1.56f),
        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
    )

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
