package com.smartvolume.pro.ui

import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.VehicleBodyType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun SplashOverlayScreen(
    visible: Boolean,
    context: Context,
    onDismiss: () -> Unit
) {
    var targetProgress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(visible) {
        if (visible) {
            targetProgress = 1f
        }
    }

    val loadingProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 2500, easing = FastOutSlowInEasing),
        label = "splashProgress"
    )

    val versionTag = remember(context) {
        val rawVersion = runCatching {
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            pkgInfo.versionName?.trim().orEmpty()
        }.getOrDefault("")
        val ver = if (rawVersion.isNotEmpty()) rawVersion else "3.0"
        if (SettingsStore.isProActive) "v. $ver PRO" else "v. $ver"
    }

    val bodyType = SettingsStore.vehicleBodyType
    val bodyLabel = AppStrings.vehicleBodyName(bodyType)

    AnimatedVisibility(
        visible = visible,
        exit = fadeOut(animationSpec = tween(420))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF01040B))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() }
        ) {
            CinematicAutobahnCanvas(
                bodyType = bodyType,
                modifier = Modifier.fillMaxSize()
            )

            // Верхний HUD с логотипом, горизонтальным бейджем версии и статусом лимитатора
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF0F294A), Color(0xFF061021))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            shape = RoundedCornerShape(16.dp),
                            color = Color.Transparent,
                            border = BorderStroke(
                                1.5.dp,
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF38BDF8), Color(0xFF34D399))
                                )
                            )
                        ) {}
                        Icon(
                            imageVector = Icons.Default.GraphicEq,
                            contentDescription = null,
                            tint = Color(0xFF7DD3FC),
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "SMART DRIVE",
                                color = Color.White,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.1.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFF0EA5E9).copy(alpha = 0.22f),
                                border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.72f))
                            ) {
                                Text(
                                    text = versionTag,
                                    color = Color(0xFF7DD3FC),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        val platformKind = if (HardwareInfo.isHeadUnit()) {
                            AppStrings.tr("Автомагнитола Android", "Android Head Unit")
                        } else {
                            AppStrings.tr("Смартфон / Планшет", "Smartphone / Tablet")
                        }
                        Text(
                            text = "$platformKind • ${Build.MODEL} • $bodyLabel",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val limiterActive = SettingsStore.speedLimiterEnabled
                    val totalLimit = SettingsStore.speedLimitKmh + SettingsStore.speedLimitOffsetKmh
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xFF071122).copy(alpha = 0.88f),
                        border = BorderStroke(
                            1.dp,
                            if (limiterActive) Color(0xFF34D399).copy(alpha = 0.60f)
                            else Color(0xFF38BDF8).copy(alpha = 0.38f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Speed,
                                contentDescription = null,
                                tint = if (limiterActive) Color(0xFF34D399) else Color(0xFF38BDF8),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (limiterActive) {
                                    AppStrings.tr(
                                        "ЛИМИТАТОР: ${SettingsStore.speedLimitKmh} + ${SettingsStore.speedLimitOffsetKmh} ($totalLimit км/ч) • АКТИВЕН",
                                        "LIMITER: ${SettingsStore.speedLimitKmh} + ${SettingsStore.speedLimitOffsetKmh} ($totalLimit km/h) • ON"
                                    )
                                } else {
                                    AppStrings.tr(
                                        "ДОПУСК ЛИМИТАТОРА: +${SettingsStore.speedLimitOffsetKmh} км/ч • ГОТОВ",
                                        "LIMITER OFFSET: +${SettingsStore.speedLimitOffsetKmh} km/h • READY"
                                    )
                                },
                                color = if (limiterActive) Color(0xFFA7F3D0) else Color(0xFFBAE6FD),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.78f)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0F1E36))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(loadingProgress.coerceIn(0.05f, 1f))
                            .fillMaxHeight()
                            .clip(CircleShape)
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

                val pct = (loadingProgress * 100).roundToInt().coerceIn(0, 100)
                Text(
                    text = AppStrings.tr(
                        "Калибровка GPS, CAN и нейросети голоса... [$pct%]",
                        "Calibrating GPS, CAN & neural voice... [$pct%]"
                    ),
                    color = Color(0xFFCBD5E1),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = AppStrings.tr(
                        "КУЗОВ: ${bodyLabel.uppercase()} • ДОПУСК +${SettingsStore.speedLimitOffsetKmh} КМ/Ч",
                        "BODY: ${bodyLabel.uppercase()} • OFFSET +${SettingsStore.speedLimitOffsetKmh} KM/H"
                    ),
                    color = Color(0xFF7DD3FC),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp
                )
                Text(
                    text = AppStrings.tr(
                        "СИСТЕМЫ КОКПИТА ГОТОВЫ • НАЖМИТЕ ДЛЯ ВХОДА",
                        "COCKPIT SYSTEMS READY • TAP TO ENTER"
                    ),
                    color = Color(0xFF94A3B8),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.7.sp
                )
            }
        }
    }
}

@Composable
private fun CinematicAutobahnCanvas(
    bodyType: VehicleBodyType,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "autobahnDrive")

    val roadPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 480, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "roadPhase"
    )

    val skylinePhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "skylinePhase"
    )

    val suspensionPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 950, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "suspensionPhase"
    )

    val wheelRotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wheelRotation"
    )

    // Проход светового блика от прожекторов по кузову и стёклам
    val lightSweepPhase by transition.animateFloat(
        initialValue = 1.25f,
        targetValue = -0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1450, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "lightSweepPhase"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val horizonY = h * 0.56f
        val roadBottomY = h * 0.90f

        // 1. Ночное небо с глубинным циановым свечением горизонта
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF01030A),
                    Color(0xFF040C1E),
                    Color(0xFF0A203E),
                    Color(0xFF10365E)
                ),
                startY = 0f,
                endY = horizonY
            ),
            size = Size(w, horizonY)
        )

        val stars = listOf(
            0.07f to 0.14f, 0.16f to 0.22f, 0.27f to 0.11f, 0.39f to 0.19f,
            0.51f to 0.09f, 0.64f to 0.21f, 0.77f to 0.13f, 0.89f to 0.24f,
            0.94f to 0.12f, 0.12f to 0.31f, 0.45f to 0.28f, 0.72f to 0.29f
        )
        stars.forEachIndexed { idx, (sx, sy) ->
            val twinkle = 0.30f + 0.55f * ((sin(suspensionPhase + idx) + 1f) * 0.5f)
            drawCircle(
                color = Color(0xFFE0F2FE).copy(alpha = twinkle),
                radius = if (idx % 3 == 0) 2.2f else 1.4f,
                center = Offset(w * sx, h * sy)
            )
        }

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF0EA5E9).copy(alpha = 0.32f),
                    Color(0xFF2563EB).copy(alpha = 0.12f),
                    Color.Transparent
                ),
                center = Offset(w * 0.52f, horizonY),
                radius = w * 0.72f
            ),
            radius = w * 0.72f,
            center = Offset(w * 0.52f, horizonY)
        )

        // 2. Панорама ночного мегаполиса
        val buildings = listOf(
            Triple(0.03f, 0.11f, 0.20f),
            Triple(0.15f, 0.13f, 0.29f),
            Triple(0.29f, 0.10f, 0.18f),
            Triple(0.41f, 0.14f, 0.35f),
            Triple(0.57f, 0.12f, 0.25f),
            Triple(0.71f, 0.15f, 0.38f),
            Triple(0.88f, 0.12f, 0.23f)
        )
        val cityScroll = skylinePhase * w
        buildings.forEachIndexed { idx, (xFrac, wFrac, hFrac) ->
            val bx = ((xFrac * w - cityScroll) % w + w) % w
            val bw = wFrac * w
            val bh = hFrac * h
            val by = horizonY - bh

            fun drawTower(offsetX: Float) {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color(0xFF09162E), Color(0xFF040915)),
                        startY = by,
                        endY = horizonY
                    ),
                    topLeft = Offset(offsetX, by),
                    size = Size(bw, bh)
                )
                if (idx % 2 == 1) {
                    drawLine(
                        color = Color(0xFF38BDF8).copy(alpha = 0.58f),
                        start = Offset(offsetX + bw * 0.16f, by + 6f),
                        end = Offset(offsetX + bw * 0.16f, horizonY - 4f),
                        strokeWidth = 2f
                    )
                }
                val cols = 3
                val rows = (bh / 18f).toInt().coerceIn(3, 14)
                for (r in 1 until rows) {
                    for (c in 0 until cols) {
                        if ((r * 7 + c * 3 + idx) % 4 != 0) {
                            val winColor = if ((r + c + idx) % 5 == 0) {
                                Color(0xFFFDE68A).copy(alpha = 0.42f)
                            } else {
                                Color(0xFF7DD3FC).copy(alpha = 0.30f)
                            }
                            drawRect(
                                color = winColor,
                                topLeft = Offset(
                                    offsetX + bw * (0.24f + c * 0.24f),
                                    by + r * (bh / rows)
                                ),
                                size = Size(bw * 0.13f, 3.2f)
                            )
                        }
                    }
                }
            }

            drawTower(bx)
            if (bx + bw > w) drawTower(bx - w)
        }

        // Эстакада на горизонте
        val bridgeY = horizonY - 12f
        drawRect(
            color = Color(0xFF071122),
            topLeft = Offset(0f, bridgeY),
            size = Size(w, 8f)
        )
        val tailLightX = ((1f - roadPhase) * w * 1.4f) % w
        drawCircle(
            color = Color(0xFFEF4444).copy(alpha = 0.80f),
            radius = 4f,
            center = Offset(tailLightX, bridgeY - 2f)
        )
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, Color(0xFFEF4444).copy(alpha = 0.48f)),
                startX = tailLightX - 60f,
                endX = tailLightX
            ),
            start = Offset(tailLightX - 60f, bridgeY - 2f),
            end = Offset(tailLightX, bridgeY - 2f),
            strokeWidth = 3f
        )

        // 3. Мокрый скоростной автобан с отражающим покрытием
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF071224),
                    Color(0xFF0C1E38),
                    Color(0xFF060E1D),
                    Color(0xFF02060F)
                ),
                startY = horizonY,
                endY = h
            ),
            topLeft = Offset(0f, horizonY),
            size = Size(w, h - horizonY)
        )

        drawLine(
            color = Color(0xFF1E3A5F),
            start = Offset(0f, horizonY + 2f),
            end = Offset(w, horizonY + 2f),
            strokeWidth = 4f
        )
        drawLine(
            color = Color(0xFF38BDF8).copy(alpha = 0.55f),
            start = Offset(0f, horizonY),
            end = Offset(w, horizonY),
            strokeWidth = 1.6f
        )

        // Фонарные столбы и объёмные конусы света
        val lampCount = 4
        val lampStep = w / (lampCount - 1)
        for (i in 0..lampCount) {
            val lx = i * lampStep - roadPhase * lampStep
            val topY = horizonY - h * 0.14f
            drawLine(
                color = Color(0xFF1E293B),
                start = Offset(lx, horizonY + 2f),
                end = Offset(lx, topY),
                strokeWidth = 4.5f
            )
            drawLine(
                color = Color(0xFF334155),
                start = Offset(lx, topY),
                end = Offset(lx + 18f, topY - 3f),
                strokeWidth = 3.5f,
                cap = StrokeCap.Round
            )
            val beamPath = Path().apply {
                moveTo(lx + 12f, topY)
                lineTo(lx - 44f, horizonY + 30f)
                lineTo(lx + 72f, horizonY + 30f)
                close()
            }
            drawPath(
                path = beamPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFBAE6FD).copy(alpha = 0.32f),
                        Color(0xFF38BDF8).copy(alpha = 0.07f),
                        Color.Transparent
                    ),
                    startY = topY,
                    endY = horizonY + 30f
                )
            )
            drawCircle(
                color = Color(0xFFE0F2FE),
                radius = 4.2f,
                center = Offset(lx + 14f, topY)
            )
        }

        // Разметка полос движения
        val laneY1 = horizonY + (roadBottomY - horizonY) * 0.34f
        val laneY2 = horizonY + (roadBottomY - horizonY) * 0.72f
        val dashWidth = w * 0.14f
        val dashGap = w * 0.16f
        val dashPeriod = dashWidth + dashGap
        var dx = -roadPhase * dashPeriod
        while (dx < w + dashPeriod) {
            drawRoundRect(
                color = Color(0xFF94A3B8).copy(alpha = 0.42f),
                topLeft = Offset(dx, laneY1),
                size = Size(dashWidth * 0.75f, 3.5f),
                cornerRadius = CornerRadius(2f, 2f)
            )
            drawRoundRect(
                color = Color(0xFFE2E8F0).copy(alpha = 0.70f),
                topLeft = Offset(dx, laneY2),
                size = Size(dashWidth, 5.5f),
                cornerRadius = CornerRadius(3f, 3f)
            )
            dx += dashPeriod
        }

        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    Color(0xFF38BDF8),
                    Color(0xFF34D399),
                    Color.Transparent
                )
            ),
            start = Offset(0f, roadBottomY),
            end = Offset(w, roadBottomY),
            strokeWidth = 2.6f
        )

        // 4. Параметры автомобиля и зеркального отражения на мокром асфальте
        val vehicleWidth = (w * 0.80f).coerceIn(270f, 560f)
        val vehicleHeight = vehicleWidth * 0.365f
        val bounceY = sin(suspensionPhase) * 1.9f
        val vehicleLeft = (w - vehicleWidth) * 0.45f
        val roadContactY = horizonY + (roadBottomY - horizonY) * 0.74f + bounceY
        val vehicleTop = roadContactY - vehicleHeight

        // Глубокая контактная тень под днищем
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.Black.copy(alpha = 0.96f),
                    Color(0xFF020617).copy(alpha = 0.65f),
                    Color.Transparent
                ),
                center = Offset(vehicleLeft + vehicleWidth * 0.50f, roadContactY + 2f),
                radius = vehicleWidth * 0.55f
            ),
            topLeft = Offset(vehicleLeft - vehicleWidth * 0.05f, roadContactY - 9f),
            size = Size(vehicleWidth * 1.10f, 24f)
        )

        // Зеркальный рефлекс кузова, дисков и оптики на мокром покрытии
        drawOval(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFFEF4444).copy(alpha = 0.24f),
                    Color(0xFF94A3B8).copy(alpha = 0.22f),
                    Color(0xFFCBD5E1).copy(alpha = 0.26f),
                    Color(0xFF38BDF8).copy(alpha = 0.34f)
                ),
                startX = vehicleLeft,
                endX = vehicleLeft + vehicleWidth
            ),
            topLeft = Offset(vehicleLeft + vehicleWidth * 0.03f, roadContactY + 1f),
            size = Size(vehicleWidth * 0.94f, 22f)
        )

        // 5. Аэродинамические потоки встречного воздуха (Wind Tunnel Streamlines)
        val streamLines = listOf(
            Triple(0.14f, 0.26f, 0.22f),
            Triple(0.06f, 0.52f, 0.26f),
            Triple(0.18f, 0.38f, 0.18f)
        )
        streamLines.forEachIndexed { idx, (yFrac, lenFrac, alphaMax) ->
            val sxStart = vehicleLeft + vehicleWidth * ((lightSweepPhase + idx * 0.32f) % 1.1f)
            val sy = vehicleTop + vehicleHeight * yFrac
            val sLen = vehicleWidth * lenFrac
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFF7DD3FC).copy(alpha = alphaMax),
                        Color.Transparent
                    ),
                    startX = sxStart - sLen,
                    endX = sxStart
                ),
                start = Offset(sxStart - sLen, sy),
                end = Offset(sxStart, sy),
                strokeWidth = 1.6f,
                cap = StrokeCap.Round
            )
        }

        DrawDetailedVehicle(
            bodyType = bodyType,
            left = vehicleLeft,
            top = vehicleTop,
            width = vehicleWidth,
            height = vehicleHeight,
            wheelRotation = wheelRotation,
            canvasWidth = w,
            lightSweepPhase = lightSweepPhase
        )
    }
}

fun DrawScope.DrawDetailedVehicle(
    bodyType: VehicleBodyType,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    wheelRotation: Float,
    canvasWidth: Float,
    lightSweepPhase: Float = 0.55f
) {
    // Многослойная окраска Liquid Pearl Metallic с отражением тёмного асфальта снизу и резкой линией горизонта
    val liquidPearlBrush = Brush.verticalGradient(
        colorStops = arrayOf(
            0.00f to Color(0xFFFFFFFF),
            0.18f to Color(0xFFF8FAFC),
            0.40f to Color(0xFFE2E8F0),
            0.49f to Color(0xFF94A3B8), // Верхняя кромка отражения дороги
            0.52f to Color(0xFFFFFFFF), // Резкий хромированный перелом горизонта (Environment Horizon)
            0.66f to Color(0xFFCBD5E1),
            0.84f to Color(0xFF64748B),
            0.94f to Color(0xFF1E293B),
            1.00f to Color(0xFF090E1A)
        ),
        startY = top,
        endY = top + height
    )

    val roofHighlightBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFF94A3B8),
            Color(0xFFFFFFFF),
            Color(0xFFFFFFFF),
            Color(0xFFCBD5E1)
        ),
        startX = left,
        endX = left + width
    )

    val tintedGlassBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF050A14).copy(alpha = 0.92f),
            Color(0xFF0F213A).copy(alpha = 0.84f),
            Color(0xFF1E3A5F).copy(alpha = 0.78f),
            Color(0xFF070E1A).copy(alpha = 0.94f)
        ),
        startY = top + height * 0.12f,
        endY = top + height * 0.54f
    )

    val outerRimColor = Color(0xFFCBD5E1).copy(alpha = 0.85f)
    val seamDarkColor = Color(0xFF1E293B).copy(alpha = 0.65f)
    val seamLightColor = Color.White.copy(alpha = 0.65f)
    val chromeTrimColor = Color(0xFFF1F5F9).copy(alpha = 0.95f)

    // Живой световой проход по кузову и стёклам
    val sweepX = left + width * lightSweepPhase
    val dynamicLightSweepBrush = Brush.horizontalGradient(
        colors = listOf(
            Color.Transparent,
            Color.White.copy(alpha = 0.36f),
            Color(0xFFBAE6FD).copy(alpha = 0.24f),
            Color.Transparent
        ),
        startX = sweepX - width * 0.14f,
        endX = sweepX + width * 0.14f
    )

    fun drawHeadlightBeam(originX: Float, originY: Float, spread: Float = 1.0f) {
        val beamEnd = (originX + canvasWidth * 0.58f).coerceAtLeast(left + width * 1.48f)
        // Широкий рассеянный конус ближнего света
        val wideBeam = Path().apply {
            moveTo(originX, originY - 5f)
            lineTo(beamEnd, originY - 28f * spread)
            lineTo(beamEnd, originY + 36f * spread)
            lineTo(originX, originY + 7f)
            close()
        }
        drawPath(
            path = wideBeam,
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFFE0F2FE).copy(alpha = 0.45f),
                    Color(0xFF38BDF8).copy(alpha = 0.15f),
                    Color.Transparent
                ),
                startX = originX,
                endX = beamEnd
            )
        )
        // Узкий лазерный пучок дальнего света
        val coreBeam = Path().apply {
            moveTo(originX, originY - 2f)
            lineTo(beamEnd * 0.92f, originY - 10f * spread)
            lineTo(beamEnd * 0.92f, originY + 14f * spread)
            lineTo(originX, originY + 3f)
            close()
        }
        drawPath(
            path = coreBeam,
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.72f),
                    Color(0xFF7DD3FC).copy(alpha = 0.22f),
                    Color.Transparent
                ),
                startX = originX,
                endX = beamEnd * 0.92f
            )
        )
    }

    fun drawMatrixHeadlight(x: Float, y: Float, wL: Float = 20f, hL: Float = 7.5f) {
        val lamp = Path().apply {
            moveTo(x, y + hL * 0.35f)
            cubicTo(
                x + wL * 0.35f, y - hL * 0.15f,
                x + wL * 0.75f, y - hL * 0.05f,
                x + wL, y + hL * 0.28f
            )
            lineTo(x + wL * 0.86f, y + hL)
            lineTo(x + wL * 0.10f, y + hL * 0.90f)
            close()
        }
        drawPath(lamp, color = Color(0xFF060B14))
        drawPath(
            lamp,
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0xFF0284C7), Color(0xFF7DD3FC), Color.White),
                startX = x,
                endX = x + wL
            )
        )
        // Две матричные линзы внутри фары
        drawCircle(
            color = Color.White,
            radius = hL * 0.26f,
            center = Offset(x + wL * 0.42f, y + hL * 0.48f)
        )
        drawCircle(
            color = Color.White,
            radius = hL * 0.28f,
            center = Offset(x + wL * 0.72f, y + hL * 0.46f)
        )
        // Световод ДХО (LED DRL)
        drawLine(
            color = Color.White,
            start = Offset(x + 2f, y + hL * 0.82f),
            end = Offset(x + wL - 2f, y + hL * 0.60f),
            strokeWidth = 1.9f,
            cap = StrokeCap.Round
        )
        // Bloom-ореол вокруг фары
        drawCircle(
            color = Color(0xFF7DD3FC).copy(alpha = 0.38f),
            radius = wL * 0.85f,
            center = Offset(x + wL * 0.75f, y + hL * 0.5f)
        )
    }

    fun drawMatrixTaillight(x: Float, y: Float, wT: Float = 17f, hT: Float = 8.5f) {
        val lamp = Path().apply {
            moveTo(x, y + hT * 0.20f)
            lineTo(x + wT, y)
            lineTo(x + wT * 0.84f, y + hT)
            lineTo(x + wT * 0.08f, y + hT * 0.92f)
            close()
        }
        drawPath(lamp, color = Color(0xFF450A0A))
        drawPath(
            lamp,
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0xFFEF4444), Color(0xFFDC2626)),
                startX = x,
                endX = x + wT
            )
        )
        // 3D LED-световод внутри фонаря
        drawLine(
            color = Color(0xFFFECACA),
            start = Offset(x + 2f, y + hT * 0.42f),
            end = Offset(x + wT * 0.88f, y + hT * 0.32f),
            strokeWidth = 1.8f,
            cap = StrokeCap.Round
        )
        drawCircle(
            color = Color(0xFFEF4444).copy(alpha = 0.42f),
            radius = wT * 1.25f,
            center = Offset(x + wT * 0.35f, y + hT * 0.5f)
        )
    }

    fun drawAeroSideMirror(x: Float, y: Float) {
        // Аэродинамическая стойка зеркала
        drawLine(
            color = Color(0xFF0F172A),
            start = Offset(x + 2f, y + 6.5f),
            end = Offset(x + 6f, y + 2.5f),
            strokeWidth = 2.8f,
            cap = StrokeCap.Round
        )
        // Двухцветный корпус зеркала (перламутровый верх + чёрный глянцевый низ)
        drawRoundRect(
            color = Color(0xFF090D16),
            topLeft = Offset(x, y + 1.5f),
            size = Size(13f, 4.5f),
            cornerRadius = CornerRadius(2.5f, 2.5f)
        )
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(x, y - 2.5f),
            size = Size(13f, 5f),
            cornerRadius = CornerRadius(3f, 3f)
        )
        // Тонкий повторитель поворотника в зеркале
        drawLine(
            color = Color(0xFF38BDF8),
            start = Offset(x + 3f, y + 1.5f),
            end = Offset(x + 11f, y + 1.5f),
            strokeWidth = 1.2f
        )
    }

    fun drawFlushDoorHandle(x: Float, y: Float) {
        // Ниша под ручку
        drawRoundRect(
            color = Color(0xFF334155).copy(alpha = 0.55f),
            topLeft = Offset(x - 0.5f, y + 0.8f),
            size = Size(12f, 3.6f),
            cornerRadius = CornerRadius(1.8f, 1.8f)
        )
        // Выдвижная ручка с хромированной гранью
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(x, y),
            size = Size(11f, 2.8f),
            cornerRadius = CornerRadius(1.4f, 1.4f)
        )
    }

    fun drawBumperIntakeAndSplitter(frontX: Float, bumperBottomY: Float) {
        // Воздухозаборник в переднем бампере
        val intake = Path().apply {
            moveTo(frontX - width * 0.085f, bumperBottomY - height * 0.11f)
            lineTo(frontX - width * 0.015f, bumperBottomY - height * 0.09f)
            lineTo(frontX - width * 0.025f, bumperBottomY - height * 0.03f)
            lineTo(frontX - width * 0.075f, bumperBottomY - height * 0.03f)
            close()
        }
        drawPath(intake, color = Color(0xFF050811))
        drawPath(intake, color = Color(0xFF64748B), style = Stroke(width = 1f))
    }

    fun drawInteriorSilhouette(
        rearSeatX: Float,
        frontSeatX: Float,
        seatTopY: Float,
        beltY: Float,
        dashX: Float
    ) {
        // Задний подголовник
        drawRoundRect(
            color = Color(0xFF1E293B).copy(alpha = 0.85f),
            topLeft = Offset(rearSeatX, seatTopY + 2f),
            size = Size(width * 0.032f, height * 0.08f),
            cornerRadius = CornerRadius(3f, 3f)
        )
        // Переднее спортивное кресло с подголовником
        drawRoundRect(
            color = Color(0xFF1E293B).copy(alpha = 0.90f),
            topLeft = Offset(frontSeatX, seatTopY),
            size = Size(width * 0.038f, height * 0.19f),
            cornerRadius = CornerRadius(4f, 4f)
        )
        // Торпедо и верхняя дуга руля
        drawLine(
            color = Color(0xFF334155).copy(alpha = 0.85f),
            start = Offset(dashX - width * 0.04f, beltY - 4f),
            end = Offset(dashX - width * 0.015f, beltY - 11f),
            strokeWidth = 3f,
            cap = StrokeCap.Round
        )
    }

    fun drawGlassGlareAndPillars(
        glassPath: Path,
        pillars: List<Pair<Float, Float>>, // topX to bottomX
        glassTopY: Float,
        glassBottomY: Float
    ) {
        drawPath(glassPath, brush = tintedGlassBrush)

        clipPath(glassPath) {
            // Диагональные студийные блики на стёклах
            val glare1 = Path().apply {
                moveTo(left + width * 0.34f, glassTopY)
                lineTo(left + width * 0.41f, glassTopY)
                lineTo(left + width * 0.33f, glassBottomY)
                lineTo(left + width * 0.26f, glassBottomY)
                close()
            }
            drawPath(glare1, color = Color.White.copy(alpha = 0.11f))

            val glare2 = Path().apply {
                moveTo(left + width * 0.56f, glassTopY)
                lineTo(left + width * 0.60f, glassTopY)
                lineTo(left + width * 0.54f, glassBottomY)
                lineTo(left + width * 0.50f, glassBottomY)
                close()
            }
            drawPath(glare2, color = Color.White.copy(alpha = 0.09f))

            // Динамический световой проход по окнам
            drawRect(
                brush = dynamicLightSweepBrush,
                topLeft = Offset(left, glassTopY),
                size = Size(width, glassBottomY - glassTopY)
            )

            // Чёрные глянцевые центральные стойки (B / C Pillars)
            pillars.forEach { (pxTop, pxBottom) ->
                drawLine(
                    color = Color(0xFF060911),
                    start = Offset(pxTop, glassTopY),
                    end = Offset(pxBottom, glassBottomY),
                    strokeWidth = 4.6f
                )
            }
        }

        // Хромированный молдинг по периметру остекления
        drawPath(
            path = glassPath,
            color = chromeTrimColor,
            style = Stroke(width = 1.5f, join = StrokeJoin.Round)
        )
    }

    fun drawWheelArchWithAO(cx: Float, cy: Float, archRadius: Float) {
        // Глубокая тёмная колёсная арка
        drawArc(
            color = Color(0xFF04070E),
            startAngle = 178f,
            sweepAngle = 184f,
            useCenter = true,
            topLeft = Offset(cx - archRadius, cy - archRadius),
            size = Size(archRadius * 2f, archRadius * 2f)
        )
        // Тень Ambient Occlusion от крыла внутри арки
        drawArc(
            brush = Brush.radialGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)),
                center = Offset(cx, cy),
                radius = archRadius
            ),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(cx - archRadius, cy - archRadius),
            size = Size(archRadius * 2f, archRadius * 2f)
        )
        // Объёмная выштампованная кромка крыла со световым бликом
        drawArc(
            brush = Brush.verticalGradient(
                colors = listOf(Color.White, Color(0xFF94A3B8), Color(0xFF334155)),
                startY = cy - archRadius,
                endY = cy
            ),
            startAngle = 184f,
            sweepAngle = 172f,
            useCenter = false,
            topLeft = Offset(cx - archRadius - 1.6f, cy - archRadius - 1.6f),
            size = Size((archRadius + 1.6f) * 2f, (archRadius + 1.6f) * 2f),
            style = Stroke(width = 2.6f)
        )
    }

    fun drawForgedAlloyWheel(
        cx: Float,
        cy: Float,
        radius: Float,
        pairs: Int = 5,
        caliperColor: Color = Color(0xFF38BDF8)
    ) {
        // 1. Низкопрофильная спортивная шина с реалистичной боковиной
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF070B13), Color(0xFF1E293B), Color(0xFF090D16), Color(0xFF03060C)),
                center = Offset(cx, cy),
                radius = radius
            ),
            radius = radius,
            center = Offset(cx, cy)
        )
        // Боковое ребро жёсткости шины
        drawCircle(
            color = Color(0xFF334155).copy(alpha = 0.65f),
            radius = radius * 0.86f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.3f)
        )

        // 2. Внутренняя тёмная чаша диска
        val rimR = radius * 0.72f
        drawCircle(color = Color(0xFF060A12), radius = rimR, center = Offset(cx, cy))

        // 3. Вентилируемый тормозной диск (ротор) с металлическим отливом
        val rotorR = rimR * 0.78f
        drawCircle(
            brush = Brush.sweepGradient(
                colors = listOf(
                    Color(0xFF475569),
                    Color(0xFF94A3B8),
                    Color(0xFF334155),
                    Color(0xFFCBD5E1),
                    Color(0xFF475569)
                ),
                center = Offset(cx, cy)
            ),
            radius = rotorR,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = Color(0xFF1E293B),
            radius = rotorR * 0.62f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.2f)
        )

        // 4. Многопоршневой тормозной суппорт (фиксированный, не вращается вместе с колесом)
        drawArc(
            color = caliperColor,
            startAngle = 195f,
            sweepAngle = 56f,
            useCenter = false,
            topLeft = Offset(cx - rotorR * 0.84f, cy - rotorR * 0.84f),
            size = Size(rotorR * 1.68f, rotorR * 1.68f),
            style = Stroke(width = radius * 0.15f, cap = StrokeCap.Butt)
        )

        // 5. Полированный внешний кант кованого диска
        drawCircle(
            color = Color(0xFFF8FAFC),
            radius = rimR,
            center = Offset(cx, cy),
            style = Stroke(width = 2.3f)
        )

        // 6. Вращающиеся сдвоенные Y-образные спицы с гранями света и тени
        rotate(degrees = wheelRotation, pivot = Offset(cx, cy)) {
            val step = 360f / pairs
            for (i in 0 until pairs) {
                val baseAngle = Math.toRadians((i * step).toDouble())
                val leftTipAngle = Math.toRadians((i * step - 11.5).toDouble())
                val rightTipAngle = Math.toRadians((i * step + 11.5).toDouble())

                val hubDist = rimR * 0.28f
                val outerDist = rimR - 1.4f

                val pStart = Offset(
                    cx + (cos(baseAngle) * hubDist).toFloat(),
                    cy + (sin(baseAngle) * hubDist).toFloat()
                )
                val pLeft = Offset(
                    cx + (cos(leftTipAngle) * outerDist).toFloat(),
                    cy + (sin(leftTipAngle) * outerDist).toFloat()
                )
                val pRight = Offset(
                    cx + (cos(rightTipAngle) * outerDist).toFloat(),
                    cy + (sin(rightTipAngle) * outerDist).toFloat()
                )

                // Теневая грань спицы
                drawLine(
                    color = Color(0xFF64748B),
                    start = Offset(pStart.x + 0.8f, pStart.y + 0.8f),
                    end = Offset(pLeft.x + 0.8f, pLeft.y + 0.8f),
                    strokeWidth = 2.4f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color(0xFF64748B),
                    start = Offset(pStart.x + 0.8f, pStart.y + 0.8f),
                    end = Offset(pRight.x + 0.8f, pRight.y + 0.8f),
                    strokeWidth = 2.4f,
                    cap = StrokeCap.Round
                )

                // Полированная лицевая грань спицы
                drawLine(
                    color = Color(0xFFF8FAFC),
                    start = pStart,
                    end = pLeft,
                    strokeWidth = 2.0f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color.White,
                    start = pStart,
                    end = pRight,
                    strokeWidth = 2.0f,
                    cap = StrokeCap.Round
                )
            }

            // 5 ступичных болтов
            val lugDist = rimR * 0.21f
            for (b in 0 until 5) {
                val bAng = Math.toRadians((b * 72.0).toDouble())
                drawCircle(
                    color = Color(0xFFCBD5E1),
                    radius = 1.1f,
                    center = Offset(
                        cx + (cos(bAng) * lugDist).toFloat(),
                        cy + (sin(bAng) * lugDist).toFloat()
                    )
                )
            }
        }

        // 7. Центральный колпачок ступицы
        drawCircle(color = Color(0xFF090E1A), radius = rimR * 0.27f, center = Offset(cx, cy))
        drawCircle(
            color = Color(0xFFE2E8F0),
            radius = rimR * 0.27f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.4f)
        )
        drawCircle(color = Color(0xFF38BDF8), radius = rimR * 0.10f, center = Offset(cx, cy))
    }

    // Многослойная скульптурная проработка кузова внутри его контура
    fun drawSculptedBodyShell(
        bodyPath: Path,
        beltStartX: Float,
        beltEndX: Float,
        beltY: Float,
        skirtStartX: Float,
        skirtEndX: Float,
        skirtY: Float,
        doorSeams: List<Triple<Float, Float, Float>>
    ) {
        drawPath(bodyPath, brush = liquidPearlBrush)

        clipPath(bodyPath) {
            // 1. Верхний студийный софтбокс-блик по крыше и капоту
            drawRect(
                brush = roofHighlightBrush,
                topLeft = Offset(left, top),
                size = Size(width, height * 0.34f),
                alpha = 0.42f
            )

            // 2. Отражение горизонта на борту (резкое световое лезвие + тень подштамповки)
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.45f),
                        Color.White,
                        Color.White.copy(alpha = 0.55f)
                    ),
                    startX = beltStartX,
                    endX = beltEndX
                ),
                start = Offset(beltStartX, beltY),
                end = Offset(beltEndX, beltY + 1.5f),
                strokeWidth = 2.6f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFF475569).copy(alpha = 0.55f),
                start = Offset(beltStartX, beltY + 2.6f),
                end = Offset(beltEndX, beltY + 4.0f),
                strokeWidth = 1.5f
            )

            // 3. Нижняя рельефная подштамповка двери (Rocker Panel Crease)
            drawLine(
                color = Color(0xFF334155).copy(alpha = 0.50f),
                start = Offset(skirtStartX + width * 0.18f, skirtY - height * 0.06f),
                end = Offset(skirtEndX - width * 0.20f, skirtY - height * 0.06f),
                strokeWidth = 1.6f
            )

            // 4. Карбоновый / чёрный глянцевый аэродинамический обвес (сплиттер + пороги + диффузор)
            drawRect(
                color = Color(0xFF070B14),
                topLeft = Offset(skirtStartX, skirtY),
                size = Size(skirtEndX - skirtStartX, height * 0.15f)
            )
            drawLine(
                color = chromeTrimColor,
                start = Offset(skirtStartX + 10f, skirtY - 0.8f),
                end = Offset(skirtEndX - 10f, skirtY - 0.8f),
                strokeWidth = 1.5f
            )

            // 5. Двойные межпанельные зазоры дверей (тёмная щель + микроблик кромки)
            doorSeams.forEach { (sx, sy1, sy2) ->
                drawLine(
                    color = seamDarkColor,
                    start = Offset(sx, sy1),
                    end = Offset(sx, sy2),
                    strokeWidth = 1.4f
                )
                drawLine(
                    color = seamLightColor,
                    start = Offset(sx + 1.3f, sy1),
                    end = Offset(sx + 1.3f, sy2),
                    strokeWidth = 0.9f
                )
            }

            // 6. Живой световой проход от уличных фонарей по кузову
            drawRect(
                brush = dynamicLightSweepBrush,
                topLeft = Offset(left, top),
                size = Size(width, height)
            )
        }

        // Тонкий световой контур кузова (Rim Light)
        drawPath(
            path = bodyPath,
            color = outerRimColor,
            style = Stroke(width = 1.4f, join = StrokeJoin.Round)
        )
    }

    when (bodyType) {
        VehicleBodyType.MOTORCYCLE -> {
            val mLeft = left + width * 0.19f
            val mW = width * 0.62f
            val wheelR = height * 0.255f
            val rearX = mLeft + mW * 0.20f
            val frontX = mLeft + mW * 0.80f
            val wheelY = top + height - wheelR

            drawHeadlightBeam(mLeft + mW * 0.87f, top + height * 0.43f, spread = 0.88f)

            // Вилка перевёрнутого типа Ohlins Gold
            drawLine(
                color = Color(0xFFFBBF24),
                start = Offset(mLeft + mW * 0.67f, top + height * 0.33f),
                end = Offset(frontX, wheelY),
                strokeWidth = 5.4f,
                cap = StrokeCap.Round
            )
            // Маятник и титановый глушитель
            drawLine(
                color = Color(0xFF334155),
                start = Offset(mLeft + mW * 0.42f, top + height * 0.66f),
                end = Offset(rearX, wheelY),
                strokeWidth = 5.8f,
                cap = StrokeCap.Round
            )
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color(0xFF38BDF8), Color(0xFFE2E8F0)),
                    startX = mLeft + mW * 0.12f,
                    endX = mLeft + mW * 0.45f
                ),
                start = Offset(mLeft + mW * 0.45f, top + height * 0.70f),
                end = Offset(mLeft + mW * 0.12f, top + height * 0.57f),
                strokeWidth = 6.2f,
                cap = StrokeCap.Round
            )

            // Двигатель и рама
            drawRoundRect(
                color = Color(0xFF0F172A),
                topLeft = Offset(mLeft + mW * 0.41f, top + height * 0.47f),
                size = Size(mW * 0.25f, height * 0.23f),
                cornerRadius = CornerRadius(6f, 6f)
            )

            // Аэродинамический обтекатель гипербайка на кривых Безье
            val fairing = Path().apply {
                moveTo(mLeft + mW * 0.11f, top + height * 0.43f)
                lineTo(mLeft + mW * 0.36f, top + height * 0.49f)
                cubicTo(
                    mLeft + mW * 0.48f, top + height * 0.35f,
                    mLeft + mW * 0.58f, top + height * 0.33f,
                    mLeft + mW * 0.68f, top + height * 0.34f
                )
                lineTo(mLeft + mW * 0.87f, top + height * 0.43f)
                cubicTo(
                    mLeft + mW * 0.84f, top + height * 0.55f,
                    mLeft + mW * 0.79f, top + height * 0.63f,
                    mLeft + mW * 0.74f, top + height * 0.67f
                )
                lineTo(mLeft + mW * 0.52f, top + height * 0.69f)
                lineTo(mLeft + mW * 0.45f, top + height * 0.52f)
                lineTo(mLeft + mW * 0.29f, top + height * 0.54f)
                close()
            }
            drawPath(fairing, brush = liquidPearlBrush)
            clipPath(fairing) {
                drawRect(
                    brush = dynamicLightSweepBrush,
                    topLeft = Offset(mLeft, top),
                    size = Size(mW, height)
                )
            }
            drawPath(fairing, color = outerRimColor, style = Stroke(width = 1.4f))

            // Ветровой щиток
            val visor = Path().apply {
                moveTo(mLeft + mW * 0.64f, top + height * 0.34f)
                lineTo(mLeft + mW * 0.75f, top + height * 0.21f)
                lineTo(mLeft + mW * 0.81f, top + height * 0.37f)
                close()
            }
            drawPath(visor, brush = tintedGlassBrush)

            // Шлем пилота
            drawCircle(
                color = Color(0xFF090E1A),
                radius = height * 0.115f,
                center = Offset(mLeft + mW * 0.53f, top + height * 0.19f)
            )
            drawArc(
                color = Color(0xFF38BDF8),
                startAngle = -35f,
                sweepAngle = 78f,
                useCenter = false,
                topLeft = Offset(mLeft + mW * 0.44f, top + height * 0.10f),
                size = Size(height * 0.18f, height * 0.18f),
                style = Stroke(width = 2.8f)
            )

            drawMatrixTaillight(mLeft + mW * 0.10f, top + height * 0.42f, wT = 11f, hT = 5.5f)
            drawForgedAlloyWheel(rearX, wheelY, wheelR, pairs = 5, caliperColor = Color(0xFFEF4444))
            drawForgedAlloyWheel(frontX, wheelY, wheelR, pairs = 5, caliperColor = Color(0xFFEF4444))
        }

        VehicleBodyType.SEDAN -> {
            val wheelR = height * 0.218f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.22f
            val frontX = left + width * 0.79f

            drawHeadlightBeam(left + width * 0.965f, top + height * 0.63f)

            val body = Path().apply {
                moveTo(left + width * 0.045f, top + height * 0.75f)
                cubicTo(
                    left + width * 0.038f, top + height * 0.64f,
                    left + width * 0.042f, top + height * 0.56f,
                    left + width * 0.055f, top + height * 0.50f
                )
                lineTo(left + width * 0.175f, top + height * 0.465f)
                cubicTo(
                    left + width * 0.28f, top + height * 0.27f,
                    left + width * 0.38f, top + height * 0.205f,
                    left + width * 0.53f, top + height * 0.205f
                )
                cubicTo(
                    left + width * 0.61f, top + height * 0.205f,
                    left + width * 0.67f, top + height * 0.36f,
                    left + width * 0.725f, top + height * 0.465f
                )
                cubicTo(
                    left + width * 0.86f, top + height * 0.48f,
                    left + width * 0.94f, top + height * 0.52f,
                    left + width * 0.965f, top + height * 0.61f
                )
                cubicTo(
                    left + width * 0.975f, top + height * 0.67f,
                    left + width * 0.968f, top + height * 0.73f,
                    left + width * 0.955f, top + height * 0.78f
                )
                lineTo(left + width * 0.055f, top + height * 0.78f)
                close()
            }
            drawSculptedBodyShell(
                bodyPath = body,
                beltStartX = left + width * 0.08f,
                beltEndX = left + width * 0.91f,
                beltY = top + height * 0.515f,
                skirtStartX = left + width * 0.05f,
                skirtEndX = left + width * 0.96f,
                skirtY = top + height * 0.74f,
                doorSeams = listOf(
                    Triple(left + width * 0.31f, top + height * 0.47f, top + height * 0.73f),
                    Triple(left + width * 0.47f, top + height * 0.47f, top + height * 0.74f),
                    Triple(left + width * 0.68f, top + height * 0.47f, top + height * 0.73f)
                )
            )

            drawInteriorSilhouette(
                rearSeatX = left + width * 0.29f,
                frontSeatX = left + width * 0.475f,
                seatTopY = top + height * 0.27f,
                beltY = top + height * 0.46f,
                dashX = left + width * 0.69f
            )

            val glass = Path().apply {
                moveTo(left + width * 0.21f, top + height * 0.46f)
                cubicTo(
                    left + width * 0.30f, top + height * 0.29f,
                    left + width * 0.39f, top + height * 0.25f,
                    left + width * 0.525f, top + height * 0.25f
                )
                lineTo(left + width * 0.69f, top + height * 0.46f)
                close()
            }
            drawGlassGlareAndPillars(
                glassPath = glass,
                pillars = listOf(left + width * 0.465f to left + width * 0.465f),
                glassTopY = top + height * 0.25f,
                glassBottomY = top + height * 0.46f
            )

            drawAeroSideMirror(left + width * 0.635f, top + height * 0.44f)
            drawFlushDoorHandle(left + width * 0.35f, top + height * 0.53f)
            drawFlushDoorHandle(left + width * 0.52f, top + height * 0.53f)
            drawBumperIntakeAndSplitter(left + width * 0.96f, top + height * 0.75f)
            drawMatrixTaillight(left + width * 0.048f, top + height * 0.505f)
            drawMatrixHeadlight(left + width * 0.875f, top + height * 0.575f)

            drawWheelArchWithAO(rearX, wheelY, wheelR * 1.14f)
            drawWheelArchWithAO(frontX, wheelY, wheelR * 1.14f)
            drawForgedAlloyWheel(rearX, wheelY, wheelR)
            drawForgedAlloyWheel(frontX, wheelY, wheelR)
        }

        VehicleBodyType.COUPE -> {
            // Аэродинамический супер-родстер / кабриолет с открытым кокпитом
            val wheelR = height * 0.228f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.22f
            val frontX = left + width * 0.80f

            drawHeadlightBeam(left + width * 0.975f, top + height * 0.64f, spread = 1.12f)

            // Спортивные ковши с подголовниками и дугами безопасности
            drawRoundRect(
                color = Color(0xFF1E293B),
                topLeft = Offset(left + width * 0.34f, top + height * 0.32f),
                size = Size(width * 0.052f, height * 0.17f),
                cornerRadius = CornerRadius(5f, 5f)
            )
            drawRoundRect(
                color = Color(0xFF0F172A),
                topLeft = Offset(left + width * 0.485f, top + height * 0.30f),
                size = Size(width * 0.058f, height * 0.19f),
                cornerRadius = CornerRadius(5f, 5f)
            )
            // Наклонное лобовое стекло с хромированной рамкой
            val windshield = Path().apply {
                moveTo(left + width * 0.54f, top + height * 0.48f)
                lineTo(left + width * 0.565f, top + height * 0.255f)
                lineTo(left + width * 0.715f, top + height * 0.48f)
                close()
            }
            drawPath(windshield, brush = tintedGlassBrush)
            drawLine(
                color = chromeTrimColor,
                start = Offset(left + width * 0.565f, top + height * 0.255f),
                end = Offset(left + width * 0.715f, top + height * 0.48f),
                strokeWidth = 2.5f,
                cap = StrokeCap.Round
            )

            val body = Path().apply {
                moveTo(left + width * 0.04f, top + height * 0.75f)
                cubicTo(
                    left + width * 0.035f, top + height * 0.63f,
                    left + width * 0.048f, top + height * 0.54f,
                    left + width * 0.068f, top + height * 0.485f
                )
                lineTo(left + width * 0.55f, top + height * 0.475f)
                lineTo(left + width * 0.725f, top + height * 0.475f)
                cubicTo(
                    left + width * 0.87f, top + height * 0.49f,
                    left + width * 0.945f, top + height * 0.54f,
                    left + width * 0.975f, top + height * 0.64f
                )
                cubicTo(
                    left + width * 0.98f, top + height * 0.70f,
                    left + width * 0.97f, top + height * 0.75f,
                    left + width * 0.955f, top + height * 0.79f
                )
                lineTo(left + width * 0.05f, top + height * 0.79f)
                close()
            }
            drawSculptedBodyShell(
                bodyPath = body,
                beltStartX = left + width * 0.08f,
                beltEndX = left + width * 0.92f,
                beltY = top + height * 0.525f,
                skirtStartX = left + width * 0.05f,
                skirtEndX = left + width * 0.96f,
                skirtY = top + height * 0.75f,
                doorSeams = listOf(
                    Triple(left + width * 0.36f, top + height * 0.485f, top + height * 0.74f),
                    Triple(left + width * 0.67f, top + height * 0.485f, top + height * 0.74f)
                )
            )

            drawAeroSideMirror(left + width * 0.625f, top + height * 0.45f)
            drawFlushDoorHandle(left + width * 0.41f, top + height * 0.535f)
            drawBumperIntakeAndSplitter(left + width * 0.97f, top + height * 0.76f)
            drawMatrixTaillight(left + width * 0.048f, top + height * 0.505f, wT = 18f)
            drawMatrixHeadlight(left + width * 0.885f, top + height * 0.585f)

            drawWheelArchWithAO(rearX, wheelY, wheelR * 1.15f)
            drawWheelArchWithAO(frontX, wheelY, wheelR * 1.15f)
            drawForgedAlloyWheel(rearX, wheelY, wheelR, pairs = 6, caliperColor = Color(0xFFEF4444))
            drawForgedAlloyWheel(frontX, wheelY, wheelR, pairs = 6, caliperColor = Color(0xFFEF4444))
        }

        VehicleBodyType.HATCHBACK_5D -> {
            val wheelR = height * 0.218f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.24f
            val frontX = left + width * 0.78f

            drawHeadlightBeam(left + width * 0.955f, top + height * 0.63f)

            val body = Path().apply {
                moveTo(left + width * 0.08f, top + height * 0.75f)
                cubicTo(
                    left + width * 0.085f, top + height * 0.54f,
                    left + width * 0.105f, top + height * 0.36f,
                    left + width * 0.13f, top + height * 0.26f
                )
                cubicTo(
                    left + width * 0.26f, top + height * 0.20f,
                    left + width * 0.42f, top + height * 0.195f,
                    left + width * 0.54f, top + height * 0.205f
                )
                lineTo(left + width * 0.72f, top + height * 0.465f)
                cubicTo(
                    left + width * 0.86f, top + height * 0.485f,
                    left + width * 0.93f, top + height * 0.53f,
                    left + width * 0.955f, top + height * 0.62f
                )
                lineTo(left + width * 0.945f, top + height * 0.78f)
                lineTo(left + width * 0.09f, top + height * 0.78f)
                close()
            }
            drawSculptedBodyShell(
                bodyPath = body,
                beltStartX = left + width * 0.12f,
                beltEndX = left + width * 0.90f,
                beltY = top + height * 0.505f,
                skirtStartX = left + width * 0.085f,
                skirtEndX = left + width * 0.95f,
                skirtY = top + height * 0.74f,
                doorSeams = listOf(
                    Triple(left + width * 0.31f, top + height * 0.465f, top + height * 0.73f),
                    Triple(left + width * 0.46f, top + height * 0.465f, top + height * 0.74f),
                    Triple(left + width * 0.67f, top + height * 0.465f, top + height * 0.73f)
                )
            )

            drawInteriorSilhouette(
                rearSeatX = left + width * 0.25f,
                frontSeatX = left + width * 0.45f,
                seatTopY = top + height * 0.26f,
                beltY = top + height * 0.45f,
                dashX = left + width * 0.68f
            )

            val glass = Path().apply {
                moveTo(left + width * 0.16f, top + height * 0.45f)
                lineTo(left + width * 0.185f, top + height * 0.255f)
                lineTo(left + width * 0.52f, top + height * 0.248f)
                lineTo(left + width * 0.68f, top + height * 0.45f)
                close()
            }
            drawGlassGlareAndPillars(
                glassPath = glass,
                pillars = listOf(left + width * 0.44f to left + width * 0.44f),
                glassTopY = top + height * 0.248f,
                glassBottomY = top + height * 0.45f
            )

            drawAeroSideMirror(left + width * 0.625f, top + height * 0.43f)
            drawFlushDoorHandle(left + width * 0.34f, top + height * 0.515f)
            drawFlushDoorHandle(left + width * 0.51f, top + height * 0.515f)
            drawBumperIntakeAndSplitter(left + width * 0.95f, top + height * 0.75f)
            drawMatrixTaillight(left + width * 0.095f, top + height * 0.435f, wT = 14f, hT = 9.5f)
            drawMatrixHeadlight(left + width * 0.87f, top + height * 0.57f)

            drawWheelArchWithAO(rearX, wheelY, wheelR * 1.14f)
            drawWheelArchWithAO(frontX, wheelY, wheelR * 1.14f)
            drawForgedAlloyWheel(rearX, wheelY, wheelR)
            drawForgedAlloyWheel(frontX, wheelY, wheelR)
        }

        VehicleBodyType.HATCHBACK_3D -> {
            val wheelR = height * 0.222f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.25f
            val frontX = left + width * 0.78f

            drawHeadlightBeam(left + width * 0.955f, top + height * 0.63f)

            val body = Path().apply {
                moveTo(left + width * 0.10f, top + height * 0.75f)
                cubicTo(
                    left + width * 0.11f, top + height * 0.53f,
                    left + width * 0.13f, top + height * 0.35f,
                    left + width * 0.16f, top + height * 0.255f
                )
                cubicTo(
                    left + width * 0.30f, top + height * 0.195f,
                    left + width * 0.45f, top + height * 0.195f,
                    left + width * 0.56f, top + height * 0.205f
                )
                lineTo(left + width * 0.74f, top + height * 0.465f)
                cubicTo(
                    left + width * 0.87f, top + height * 0.485f,
                    left + width * 0.93f, top + height * 0.53f,
                    left + width * 0.955f, top + height * 0.63f
                )
                lineTo(left + width * 0.945f, top + height * 0.78f)
                lineTo(left + width * 0.11f, top + height * 0.78f)
                close()
            }
            drawSculptedBodyShell(
                bodyPath = body,
                beltStartX = left + width * 0.13f,
                beltEndX = left + width * 0.90f,
                beltY = top + height * 0.505f,
                skirtStartX = left + width * 0.105f,
                skirtEndX = left + width * 0.95f,
                skirtY = top + height * 0.74f,
                doorSeams = listOf(
                    Triple(left + width * 0.35f, top + height * 0.465f, top + height * 0.73f),
                    Triple(left + width * 0.68f, top + height * 0.465f, top + height * 0.73f)
                )
            )

            drawInteriorSilhouette(
                rearSeatX = left + width * 0.26f,
                frontSeatX = left + width * 0.43f,
                seatTopY = top + height * 0.26f,
                beltY = top + height * 0.45f,
                dashX = left + width * 0.70f
            )

            val glass = Path().apply {
                moveTo(left + width * 0.20f, top + height * 0.45f)
                cubicTo(
                    left + width * 0.21f, top + height * 0.28f,
                    left + width * 0.29f, top + height * 0.255f,
                    left + width * 0.38f, top + height * 0.25f
                )
                lineTo(left + width * 0.54f, top + height * 0.248f)
                lineTo(left + width * 0.70f, top + height * 0.45f)
                close()
            }
            drawGlassGlareAndPillars(
                glassPath = glass,
                pillars = listOf(left + width * 0.375f to left + width * 0.35f),
                glassTopY = top + height * 0.248f,
                glassBottomY = top + height * 0.45f
            )

            drawAeroSideMirror(left + width * 0.64f, top + height * 0.43f)
            drawFlushDoorHandle(left + width * 0.41f, top + height * 0.515f)
            drawBumperIntakeAndSplitter(left + width * 0.95f, top + height * 0.75f)
            drawMatrixTaillight(left + width * 0.115f, top + height * 0.435f, wT = 14f, hT = 9.5f)
            drawMatrixHeadlight(left + width * 0.87f, top + height * 0.575f)

            drawWheelArchWithAO(rearX, wheelY, wheelR * 1.14f)
            drawWheelArchWithAO(frontX, wheelY, wheelR * 1.14f)
            drawForgedAlloyWheel(rearX, wheelY, wheelR, pairs = 5, caliperColor = Color(0xFFEF4444))
            drawForgedAlloyWheel(frontX, wheelY, wheelR, pairs = 5, caliperColor = Color(0xFFEF4444))
        }

        VehicleBodyType.WAGON -> {
            val wheelR = height * 0.218f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.21f
            val frontX = left + width * 0.80f

            drawHeadlightBeam(left + width * 0.965f, top + height * 0.63f)

            // Интегрированные рейлинги на крыше
            drawLine(
                color = chromeTrimColor,
                start = Offset(left + width * 0.12f, top + height * 0.19f),
                end = Offset(left + width * 0.54f, top + height * 0.19f),
                strokeWidth = 2.5f,
                cap = StrokeCap.Round
            )

            val body = Path().apply {
                moveTo(left + width * 0.04f, top + height * 0.75f)
                cubicTo(
                    left + width * 0.045f, top + height * 0.52f,
                    left + width * 0.055f, top + height * 0.34f,
                    left + width * 0.072f, top + height * 0.245f
                )
                lineTo(left + width * 0.56f, top + height * 0.205f)
                lineTo(left + width * 0.73f, top + height * 0.465f)
                cubicTo(
                    left + width * 0.87f, top + height * 0.485f,
                    left + width * 0.94f, top + height * 0.53f,
                    left + width * 0.965f, top + height * 0.62f
                )
                lineTo(left + width * 0.955f, top + height * 0.78f)
                lineTo(left + width * 0.05f, top + height * 0.78f)
                close()
            }
            drawSculptedBodyShell(
                bodyPath = body,
                beltStartX = left + width * 0.08f,
                beltEndX = left + width * 0.91f,
                beltY = top + height * 0.505f,
                skirtStartX = left + width * 0.045f,
                skirtEndX = left + width * 0.96f,
                skirtY = top + height * 0.74f,
                doorSeams = listOf(
                    Triple(left + width * 0.29f, top + height * 0.465f, top + height * 0.73f),
                    Triple(left + width * 0.48f, top + height * 0.465f, top + height * 0.74f),
                    Triple(left + width * 0.68f, top + height * 0.465f, top + height * 0.73f)
                )
            )

            drawInteriorSilhouette(
                rearSeatX = left + width * 0.31f,
                frontSeatX = left + width * 0.49f,
                seatTopY = top + height * 0.26f,
                beltY = top + height * 0.45f,
                dashX = left + width * 0.69f
            )

            val glass = Path().apply {
                moveTo(left + width * 0.105f, top + height * 0.45f)
                lineTo(left + width * 0.125f, top + height * 0.25f)
                lineTo(left + width * 0.54f, top + height * 0.248f)
                lineTo(left + width * 0.69f, top + height * 0.45f)
                close()
            }
            drawGlassGlareAndPillars(
                glassPath = glass,
                pillars = listOf(
                    left + width * 0.29f to left + width * 0.29f,
                    left + width * 0.48f to left + width * 0.48f
                ),
                glassTopY = top + height * 0.248f,
                glassBottomY = top + height * 0.45f
            )

            drawAeroSideMirror(left + width * 0.635f, top + height * 0.43f)
            drawFlushDoorHandle(left + width * 0.34f, top + height * 0.515f)
            drawFlushDoorHandle(left + width * 0.53f, top + height * 0.515f)
            drawBumperIntakeAndSplitter(left + width * 0.96f, top + height * 0.75f)
            drawMatrixTaillight(left + width * 0.048f, top + height * 0.435f, wT = 14f, hT = 9.5f)
            drawMatrixHeadlight(left + width * 0.88f, top + height * 0.57f)

            drawWheelArchWithAO(rearX, wheelY, wheelR * 1.14f)
            drawWheelArchWithAO(frontX, wheelY, wheelR * 1.14f)
            drawForgedAlloyWheel(rearX, wheelY, wheelR)
            drawForgedAlloyWheel(frontX, wheelY, wheelR)
        }

        VehicleBodyType.CROSSOVER -> {
            val wheelR = height * 0.232f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.23f
            val frontX = left + width * 0.79f

            drawHeadlightBeam(left + width * 0.965f, top + height * 0.59f)

            drawLine(
                color = chromeTrimColor,
                start = Offset(left + width * 0.14f, top + height * 0.16f),
                end = Offset(left + width * 0.54f, top + height * 0.16f),
                strokeWidth = 2.5f,
                cap = StrokeCap.Round
            )

            val body = Path().apply {
                moveTo(left + width * 0.06f, top + height * 0.72f)
                cubicTo(
                    left + width * 0.068f, top + height * 0.50f,
                    left + width * 0.082f, top + height * 0.32f,
                    left + width * 0.105f, top + height * 0.215f
                )
                cubicTo(
                    left + width * 0.25f, top + height * 0.165f,
                    left + width * 0.42f, top + height * 0.165f,
                    left + width * 0.56f, top + height * 0.178f
                )
                lineTo(left + width * 0.73f, top + height * 0.435f)
                cubicTo(
                    left + width * 0.87f, top + height * 0.455f,
                    left + width * 0.94f, top + height * 0.50f,
                    left + width * 0.965f, top + height * 0.58f
                )
                lineTo(left + width * 0.945f, top + height * 0.74f)
                lineTo(left + width * 0.07f, top + height * 0.74f)
                close()
            }
            drawSculptedBodyShell(
                bodyPath = body,
                beltStartX = left + width * 0.10f,
                beltEndX = left + width * 0.90f,
                beltY = top + height * 0.475f,
                skirtStartX = left + width * 0.065f,
                skirtEndX = left + width * 0.95f,
                skirtY = top + height * 0.69f,
                doorSeams = listOf(
                    Triple(left + width * 0.31f, top + height * 0.435f, top + height * 0.69f),
                    Triple(left + width * 0.47f, top + height * 0.435f, top + height * 0.69f),
                    Triple(left + width * 0.68f, top + height * 0.435f, top + height * 0.69f)
                )
            )

            drawInteriorSilhouette(
                rearSeatX = left + width * 0.32f,
                frontSeatX = left + width * 0.48f,
                seatTopY = top + height * 0.23f,
                beltY = top + height * 0.42f,
                dashX = left + width * 0.69f
            )

            val glass = Path().apply {
                moveTo(left + width * 0.14f, top + height * 0.415f)
                lineTo(left + width * 0.16f, top + height * 0.22f)
                lineTo(left + width * 0.54f, top + height * 0.22f)
                lineTo(left + width * 0.69f, top + height * 0.415f)
                close()
            }
            drawGlassGlareAndPillars(
                glassPath = glass,
                pillars = listOf(
                    left + width * 0.31f to left + width * 0.31f,
                    left + width * 0.47f to left + width * 0.47f
                ),
                glassTopY = top + height * 0.22f,
                glassBottomY = top + height * 0.415f
            )

            drawAeroSideMirror(left + width * 0.635f, top + height * 0.40f)
            drawFlushDoorHandle(left + width * 0.34f, top + height * 0.485f)
            drawFlushDoorHandle(left + width * 0.52f, top + height * 0.485f)
            drawBumperIntakeAndSplitter(left + width * 0.95f, top + height * 0.71f)
            drawMatrixTaillight(left + width * 0.072f, top + height * 0.405f, wT = 15f, hT = 8.5f)
            drawMatrixHeadlight(left + width * 0.88f, top + height * 0.535f)

            drawWheelArchWithAO(rearX, wheelY, wheelR * 1.15f)
            drawWheelArchWithAO(frontX, wheelY, wheelR * 1.15f)
            drawForgedAlloyWheel(rearX, wheelY, wheelR)
            drawForgedAlloyWheel(frontX, wheelY, wheelR)
        }

        VehicleBodyType.SUV -> {
            val wheelR = height * 0.248f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.23f
            val frontX = left + width * 0.80f

            drawHeadlightBeam(left + width * 0.965f, top + height * 0.55f, spread = 1.15f)

            // Запасное колесо в перламутровом кофре на пятой двери
            drawRoundRect(
                color = Color(0xFF090E1A),
                topLeft = Offset(left + width * 0.01f, top + height * 0.26f),
                size = Size(width * 0.056f, height * 0.36f),
                cornerRadius = CornerRadius(6f, 6f)
            )
            drawRoundRect(
                color = Color(0xFFF8FAFC),
                topLeft = Offset(left + width * 0.014f, top + height * 0.28f),
                size = Size(width * 0.032f, height * 0.32f),
                cornerRadius = CornerRadius(4f, 4f)
            )

            drawLine(
                color = chromeTrimColor,
                start = Offset(left + width * 0.10f, top + height * 0.115f),
                end = Offset(left + width * 0.56f, top + height * 0.115f),
                strokeWidth = 2.8f,
                cap = StrokeCap.Round
            )

            val body = Path().apply {
                moveTo(left + width * 0.06f, top + height * 0.70f)
                lineTo(left + width * 0.08f, top + height * 0.145f)
                lineTo(left + width * 0.58f, top + height * 0.145f)
                lineTo(left + width * 0.71f, top + height * 0.395f)
                cubicTo(
                    left + width * 0.85f, top + height * 0.405f,
                    left + width * 0.93f, top + height * 0.415f,
                    left + width * 0.965f, top + height * 0.43f
                )
                lineTo(left + width * 0.97f, top + height * 0.70f)
                close()
            }
            drawSculptedBodyShell(
                bodyPath = body,
                beltStartX = left + width * 0.08f,
                beltEndX = left + width * 0.93f,
                beltY = top + height * 0.435f,
                skirtStartX = left + width * 0.06f,
                skirtEndX = left + width * 0.97f,
                skirtY = top + height * 0.66f,
                doorSeams = listOf(
                    Triple(left + width * 0.30f, top + height * 0.395f, top + height * 0.66f),
                    Triple(left + width * 0.48f, top + height * 0.395f, top + height * 0.66f),
                    Triple(left + width * 0.68f, top + height * 0.395f, top + height * 0.66f)
                )
            )

            drawInteriorSilhouette(
                rearSeatX = left + width * 0.31f,
                frontSeatX = left + width * 0.49f,
                seatTopY = top + height * 0.20f,
                beltY = top + height * 0.38f,
                dashX = left + width * 0.67f
            )

            val glass = Path().apply {
                moveTo(left + width * 0.12f, top + height * 0.385f)
                lineTo(left + width * 0.13f, top + height * 0.185f)
                lineTo(left + width * 0.55f, top + height * 0.185f)
                lineTo(left + width * 0.67f, top + height * 0.385f)
                close()
            }
            drawGlassGlareAndPillars(
                glassPath = glass,
                pillars = listOf(
                    left + width * 0.30f to left + width * 0.30f,
                    left + width * 0.48f to left + width * 0.48f
                ),
                glassTopY = top + height * 0.185f,
                glassBottomY = top + height * 0.385f
            )

            drawAeroSideMirror(left + width * 0.625f, top + height * 0.37f)
            drawFlushDoorHandle(left + width * 0.34f, top + height * 0.445f)
            drawFlushDoorHandle(left + width * 0.52f, top + height * 0.445f)
            drawBumperIntakeAndSplitter(left + width * 0.965f, top + height * 0.67f)
            drawMatrixTaillight(left + width * 0.065f, top + height * 0.385f, wT = 12f, hT = 12f)
            drawMatrixHeadlight(left + width * 0.89f, top + height * 0.475f)

            drawWheelArchWithAO(rearX, wheelY, wheelR * 1.15f)
            drawWheelArchWithAO(frontX, wheelY, wheelR * 1.15f)
            drawForgedAlloyWheel(rearX, wheelY, wheelR, pairs = 6)
            drawForgedAlloyWheel(frontX, wheelY, wheelR, pairs = 6)
        }

        VehicleBodyType.PICKUP -> {
            val wheelR = height * 0.242f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.21f
            val frontX = left + width * 0.81f

            drawHeadlightBeam(left + width * 0.975f, top + height * 0.55f, spread = 1.1f)

            // Хромированная дуга безопасности в кузове
            drawLine(
                color = chromeTrimColor,
                start = Offset(left + width * 0.36f, top + height * 0.175f),
                end = Offset(left + width * 0.24f, top + height * 0.415f),
                strokeWidth = 3.8f,
                cap = StrokeCap.Round
            )

            val body = Path().apply {
                moveTo(left + width * 0.04f, top + height * 0.70f)
                lineTo(left + width * 0.05f, top + height * 0.415f)
                lineTo(left + width * 0.36f, top + height * 0.415f)
                lineTo(left + width * 0.38f, top + height * 0.155f)
                lineTo(left + width * 0.62f, top + height * 0.155f)
                lineTo(left + width * 0.74f, top + height * 0.405f)
                lineTo(left + width * 0.97f, top + height * 0.435f)
                lineTo(left + width * 0.97f, top + height * 0.70f)
                close()
            }
            drawSculptedBodyShell(
                bodyPath = body,
                beltStartX = left + width * 0.06f,
                beltEndX = left + width * 0.94f,
                beltY = top + height * 0.445f,
                skirtStartX = left + width * 0.045f,
                skirtEndX = left + width * 0.97f,
                skirtY = top + height * 0.66f,
                doorSeams = listOf(
                    Triple(left + width * 0.37f, top + height * 0.415f, top + height * 0.66f),
                    Triple(left + width * 0.53f, top + height * 0.405f, top + height * 0.66f),
                    Triple(left + width * 0.70f, top + height * 0.405f, top + height * 0.66f)
                )
            )

            drawInteriorSilhouette(
                rearSeatX = left + width * 0.42f,
                frontSeatX = left + width * 0.54f,
                seatTopY = top + height * 0.21f,
                beltY = top + height * 0.39f,
                dashX = left + width * 0.70f
            )

            val glass = Path().apply {
                moveTo(left + width * 0.41f, top + height * 0.395f)
                lineTo(left + width * 0.41f, top + height * 0.195f)
                lineTo(left + width * 0.60f, top + height * 0.195f)
                lineTo(left + width * 0.70f, top + height * 0.395f)
                close()
            }
            drawGlassGlareAndPillars(
                glassPath = glass,
                pillars = listOf(left + width * 0.53f to left + width * 0.53f),
                glassTopY = top + height * 0.195f,
                glassBottomY = top + height * 0.395f
            )

            drawAeroSideMirror(left + width * 0.655f, top + height * 0.38f)
            drawFlushDoorHandle(left + width * 0.43f, top + height * 0.455f)
            drawFlushDoorHandle(left + width * 0.57f, top + height * 0.455f)
            drawBumperIntakeAndSplitter(left + width * 0.965f, top + height * 0.67f)
            drawMatrixTaillight(left + width * 0.048f, top + height * 0.435f, wT = 11f, hT = 12f)
            drawMatrixHeadlight(left + width * 0.89f, top + height * 0.485f)

            drawWheelArchWithAO(rearX, wheelY, wheelR * 1.15f)
            drawWheelArchWithAO(frontX, wheelY, wheelR * 1.15f)
            drawForgedAlloyWheel(rearX, wheelY, wheelR, pairs = 6)
            drawForgedAlloyWheel(frontX, wheelY, wheelR, pairs = 6)
        }

        VehicleBodyType.MINIVAN -> {
            val wheelR = height * 0.218f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.22f
            val frontX = left + width * 0.80f

            drawHeadlightBeam(left + width * 0.965f, top + height * 0.61f)

            val body = Path().apply {
                moveTo(left + width * 0.05f, top + height * 0.75f)
                cubicTo(
                    left + width * 0.055f, top + height * 0.52f,
                    left + width * 0.062f, top + height * 0.32f,
                    left + width * 0.072f, top + height * 0.195f
                )
                cubicTo(
                    left + width * 0.25f, top + height * 0.15f,
                    left + width * 0.48f, top + height * 0.15f,
                    left + width * 0.64f, top + height * 0.168f
                )
                lineTo(left + width * 0.85f, top + height * 0.445f)
                cubicTo(
                    left + width * 0.92f, top + height * 0.475f,
                    left + width * 0.955f, top + height * 0.53f,
                    left + width * 0.965f, top + height * 0.62f
                )
                lineTo(left + width * 0.955f, top + height * 0.78f)
                close()
            }
            drawSculptedBodyShell(
                bodyPath = body,
                beltStartX = left + width * 0.08f,
                beltEndX = left + width * 0.91f,
                beltY = top + height * 0.475f,
                skirtStartX = left + width * 0.055f,
                skirtEndX = left + width * 0.96f,
                skirtY = top + height * 0.74f,
                doorSeams = listOf(
                    Triple(left + width * 0.31f, top + height * 0.435f, top + height * 0.73f),
                    Triple(left + width * 0.56f, top + height * 0.435f, top + height * 0.74f),
                    Triple(left + width * 0.75f, top + height * 0.435f, top + height * 0.73f)
                )
            )

            drawInteriorSilhouette(
                rearSeatX = left + width * 0.34f,
                frontSeatX = left + width * 0.57f,
                seatTopY = top + height * 0.22f,
                beltY = top + height * 0.43f,
                dashX = left + width * 0.80f
            )

            val glass = Path().apply {
                moveTo(left + width * 0.11f, top + height * 0.435f)
                lineTo(left + width * 0.12f, top + height * 0.205f)
                lineTo(left + width * 0.62f, top + height * 0.205f)
                lineTo(left + width * 0.80f, top + height * 0.435f)
                close()
            }
            drawGlassGlareAndPillars(
                glassPath = glass,
                pillars = listOf(
                    left + width * 0.32f to left + width * 0.32f,
                    left + width * 0.56f to left + width * 0.56f
                ),
                glassTopY = top + height * 0.205f,
                glassBottomY = top + height * 0.435f
            )

            // Скрытый рельс сдвижной двери
            drawLine(
                color = Color(0xFF475569),
                start = Offset(left + width * 0.12f, top + height * 0.48f),
                end = Offset(left + width * 0.48f, top + height * 0.48f),
                strokeWidth = 2f
            )

            drawAeroSideMirror(left + width * 0.71f, top + height * 0.42f)
            drawFlushDoorHandle(left + width * 0.50f, top + height * 0.505f)
            drawFlushDoorHandle(left + width * 0.60f, top + height * 0.505f)
            drawBumperIntakeAndSplitter(left + width * 0.96f, top + height * 0.75f)
            drawMatrixTaillight(left + width * 0.058f, top + height * 0.405f, wT = 12f, hT = 14f)
            drawMatrixHeadlight(left + width * 0.89f, top + height * 0.555f)

            drawWheelArchWithAO(rearX, wheelY, wheelR * 1.14f)
            drawWheelArchWithAO(frontX, wheelY, wheelR * 1.14f)
            drawForgedAlloyWheel(rearX, wheelY, wheelR)
            drawForgedAlloyWheel(frontX, wheelY, wheelR)
        }

        VehicleBodyType.CAMPER -> {
            val wheelR = height * 0.218f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.22f
            val frontX = left + width * 0.81f

            drawHeadlightBeam(left + width * 0.975f, top + height * 0.61f, spread = 1.1f)

            val body = Path().apply {
                moveTo(left + width * 0.04f, top + height * 0.75f)
                lineTo(left + width * 0.04f, top + height * 0.075f)
                lineTo(left + width * 0.76f, top + height * 0.075f)
                cubicTo(
                    left + width * 0.84f, top + height * 0.11f,
                    left + width * 0.84f, top + height * 0.21f,
                    left + width * 0.76f, top + height * 0.235f
                )
                lineTo(left + width * 0.72f, top + height * 0.235f)
                lineTo(left + width * 0.84f, top + height * 0.455f)
                lineTo(left + width * 0.97f, top + height * 0.495f)
                lineTo(left + width * 0.97f, top + height * 0.75f)
                close()
            }
            drawSculptedBodyShell(
                bodyPath = body,
                beltStartX = left + width * 0.05f,
                beltEndX = left + width * 0.94f,
                beltY = top + height * 0.475f,
                skirtStartX = left + width * 0.04f,
                skirtEndX = left + width * 0.97f,
                skirtY = top + height * 0.72f,
                doorSeams = listOf(
                    Triple(left + width * 0.54f, top + height * 0.235f, top + height * 0.71f),
                    Triple(left + width * 0.64f, top + height * 0.255f, top + height * 0.71f)
                )
            )

            // Кассета маркизы
            drawRoundRect(
                color = Color(0xFF1E293B),
                topLeft = Offset(left + width * 0.08f, top + height * 0.115f),
                size = Size(width * 0.54f, height * 0.042f),
                cornerRadius = CornerRadius(3f, 3f)
            )
            // Панорамные жилые окна
            listOf(0.12f to 0.18f, 0.34f to 0.17f).forEach { (xF, wF) ->
                drawRoundRect(
                    brush = tintedGlassBrush,
                    topLeft = Offset(left + width * xF, top + height * 0.215f),
                    size = Size(width * wF, height * 0.16f),
                    cornerRadius = CornerRadius(5f, 5f)
                )
                drawRoundRect(
                    color = chromeTrimColor,
                    topLeft = Offset(left + width * xF, top + height * 0.215f),
                    size = Size(width * wF, height * 0.16f),
                    cornerRadius = CornerRadius(5f, 5f),
                    style = Stroke(width = 1.4f)
                )
            }

            val cabGlass = Path().apply {
                moveTo(left + width * 0.66f, top + height * 0.445f)
                lineTo(left + width * 0.66f, top + height * 0.255f)
                lineTo(left + width * 0.72f, top + height * 0.255f)
                lineTo(left + width * 0.81f, top + height * 0.445f)
                close()
            }
            drawGlassGlareAndPillars(
                glassPath = cabGlass,
                pillars = emptyList(),
                glassTopY = top + height * 0.255f,
                glassBottomY = top + height * 0.445f
            )

            drawAeroSideMirror(left + width * 0.75f, top + height * 0.425f)
            drawFlushDoorHandle(left + width * 0.58f, top + height * 0.50f)
            drawMatrixTaillight(left + width * 0.048f, top + height * 0.495f, wT = 11f, hT = 14f)
            drawMatrixHeadlight(left + width * 0.90f, top + height * 0.555f)

            drawWheelArchWithAO(rearX, wheelY, wheelR * 1.14f)
            drawWheelArchWithAO(frontX, wheelY, wheelR * 1.14f)
            drawForgedAlloyWheel(rearX, wheelY, wheelR)
            drawForgedAlloyWheel(frontX, wheelY, wheelR)
        }

        VehicleBodyType.TRACTOR_TRUCK -> {
            val wheelR = height * 0.222f
            val wheelY = top + height - wheelR
            drawHeadlightBeam(left + width * 0.965f, top + height * 0.63f, spread = 1.2f)

            // Рама и седельно-сцепное устройство
            drawRect(
                color = Color(0xFF090E1A),
                topLeft = Offset(left + width * 0.06f, top + height * 0.59f),
                size = Size(width * 0.48f, height * 0.11f)
            )
            drawRoundRect(
                color = Color(0xFF94A3B8),
                topLeft = Offset(left + width * 0.18f, top + height * 0.53f),
                size = Size(width * 0.16f, height * 0.06f),
                cornerRadius = CornerRadius(3f, 3f)
            )
            // Полированный алюминиевый бак
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White, Color(0xFF94A3B8), Color(0xFF334155)),
                    startY = top + height * 0.56f,
                    endY = top + height * 0.72f
                ),
                topLeft = Offset(left + width * 0.45f, top + height * 0.56f),
                size = Size(width * 0.18f, height * 0.15f),
                cornerRadius = CornerRadius(8f, 8f)
            )

            val cab = Path().apply {
                moveTo(left + width * 0.52f, top + height * 0.72f)
                lineTo(left + width * 0.52f, top + height * 0.055f)
                cubicTo(
                    left + width * 0.68f, top + height * 0.055f,
                    left + width * 0.80f, top + height * 0.11f,
                    left + width * 0.88f, top + height * 0.195f
                )
                lineTo(left + width * 0.96f, top + height * 0.535f)
                lineTo(left + width * 0.96f, top + height * 0.74f)
                close()
            }
            drawSculptedBodyShell(
                bodyPath = cab,
                beltStartX = left + width * 0.53f,
                beltEndX = left + width * 0.94f,
                beltY = top + height * 0.465f,
                skirtStartX = left + width * 0.52f,
                skirtEndX = left + width * 0.96f,
                skirtY = top + height * 0.70f,
                doorSeams = listOf(
                    Triple(left + width * 0.66f, top + height * 0.215f, top + height * 0.69f)
                )
            )

            val cabGlass = Path().apply {
                moveTo(left + width * 0.68f, top + height * 0.435f)
                lineTo(left + width * 0.68f, top + height * 0.215f)
                lineTo(left + width * 0.85f, top + height * 0.215f)
                lineTo(left + width * 0.92f, top + height * 0.435f)
                close()
            }
            drawGlassGlareAndPillars(
                glassPath = cabGlass,
                pillars = emptyList(),
                glassTopY = top + height * 0.215f,
                glassBottomY = top + height * 0.435f
            )

            drawAeroSideMirror(left + width * 0.83f, top + height * 0.355f)
            drawFlushDoorHandle(left + width * 0.70f, top + height * 0.515f)
            drawMatrixTaillight(left + width * 0.06f, top + height * 0.61f, wT = 12f, hT = 7.5f)
            drawMatrixHeadlight(left + width * 0.90f, top + height * 0.595f)

            drawWheelArchWithAO(left + width * 0.15f, wheelY, wheelR * 1.12f)
            drawWheelArchWithAO(left + width * 0.34f, wheelY, wheelR * 1.12f)
            drawWheelArchWithAO(left + width * 0.83f, wheelY, wheelR * 1.14f)
            drawForgedAlloyWheel(left + width * 0.15f, wheelY, wheelR, pairs = 6)
            drawForgedAlloyWheel(left + width * 0.34f, wheelY, wheelR, pairs = 6)
            drawForgedAlloyWheel(left + width * 0.83f, wheelY, wheelR, pairs = 6)
        }

        VehicleBodyType.CARGO_TRUCK -> {
            val wheelR = height * 0.222f
            val wheelY = top + height - wheelR
            drawHeadlightBeam(left + width * 0.975f, top + height * 0.63f, spread = 1.2f)

            val box = Path().apply {
                moveTo(left + width * 0.04f, top + height * 0.66f)
                lineTo(left + width * 0.04f, top + height * 0.075f)
                lineTo(left + width * 0.64f, top + height * 0.075f)
                lineTo(left + width * 0.64f, top + height * 0.66f)
                close()
            }
            drawPath(box, brush = liquidPearlBrush)
            clipPath(box) {
                drawRect(
                    brush = dynamicLightSweepBrush,
                    topLeft = Offset(left, top),
                    size = Size(width, height)
                )
            }
            drawPath(box, color = outerRimColor, style = Stroke(width = 1.5f))
            for (rib in 1..4) {
                val rx = left + width * (0.04f + rib * 0.12f)
                drawLine(
                    color = Color(0xFF94A3B8).copy(alpha = 0.55f),
                    start = Offset(rx, top + height * 0.11f),
                    end = Offset(rx, top + height * 0.63f),
                    strokeWidth = 1.6f
                )
            }

            val cab = Path().apply {
                moveTo(left + width * 0.65f, top + height * 0.72f)
                lineTo(left + width * 0.65f, top + height * 0.175f)
                lineTo(left + width * 0.84f, top + height * 0.175f)
                lineTo(left + width * 0.96f, top + height * 0.475f)
                lineTo(left + width * 0.97f, top + height * 0.72f)
                close()
            }
            drawSculptedBodyShell(
                bodyPath = cab,
                beltStartX = left + width * 0.66f,
                beltEndX = left + width * 0.95f,
                beltY = top + height * 0.465f,
                skirtStartX = left + width * 0.65f,
                skirtEndX = left + width * 0.97f,
                skirtY = top + height * 0.68f,
                doorSeams = listOf(
                    Triple(left + width * 0.69f, top + height * 0.225f, top + height * 0.67f)
                )
            )

            val cabGlass = Path().apply {
                moveTo(left + width * 0.71f, top + height * 0.435f)
                lineTo(left + width * 0.71f, top + height * 0.225f)
                lineTo(left + width * 0.83f, top + height * 0.225f)
                lineTo(left + width * 0.92f, top + height * 0.435f)
                close()
            }
            drawGlassGlareAndPillars(
                glassPath = cabGlass,
                pillars = emptyList(),
                glassTopY = top + height * 0.225f,
                glassBottomY = top + height * 0.435f
            )

            drawAeroSideMirror(left + width * 0.84f, top + height * 0.355f)
            drawFlushDoorHandle(left + width * 0.72f, top + height * 0.505f)
            drawMatrixTaillight(left + width * 0.045f, top + height * 0.56f, wT = 11f, hT = 10f)
            drawMatrixHeadlight(left + width * 0.90f, top + height * 0.575f)

            drawWheelArchWithAO(left + width * 0.17f, wheelY, wheelR * 1.12f)
            drawWheelArchWithAO(left + width * 0.36f, wheelY, wheelR * 1.12f)
            drawWheelArchWithAO(left + width * 0.83f, wheelY, wheelR * 1.14f)
            drawForgedAlloyWheel(left + width * 0.17f, wheelY, wheelR, pairs = 6)
            drawForgedAlloyWheel(left + width * 0.36f, wheelY, wheelR, pairs = 6)
            drawForgedAlloyWheel(left + width * 0.83f, wheelY, wheelR, pairs = 6)
        }
    }
}
