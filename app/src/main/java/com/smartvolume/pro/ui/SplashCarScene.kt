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

private fun Path.quadraticTo(
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float
) = quadraticBezierTo(x1, y1, x2, y2)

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
                .background(Color(0xFF020612))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() }
        ) {
            CinematicAutobahnCanvas(
                bodyType = bodyType,
                modifier = Modifier.fillMaxSize()
            )

            // Верхний HUD с логотипом, горизонтальным бейджем версии и плашкой лимитатора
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
                                    colors = listOf(Color(0xFF0F294A), Color(0xFF071326))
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
                                border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.70f))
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
                        color = Color(0xFF091528).copy(alpha = 0.85f),
                        border = BorderStroke(
                            1.dp,
                            if (limiterActive) Color(0xFF34D399).copy(alpha = 0.55f)
                            else Color(0xFF38BDF8).copy(alpha = 0.35f)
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
            animation = tween(durationMillis = 520, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "roadPhase"
    )

    val skylinePhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "skylinePhase"
    )

    val suspensionPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "suspensionPhase"
    )

    val wheelRotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 280, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wheelRotation"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val horizonY = h * 0.56f
        val roadBottomY = h * 0.90f

        // 1. Ночное небо с циановым горизонтом
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF01040C),
                    Color(0xFF050E22),
                    Color(0xFF0B2242),
                    Color(0xFF10345A)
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
            val twinkle = 0.35f + 0.5f * ((sin(suspensionPhase + idx) + 1f) * 0.5f)
            drawCircle(
                color = Color(0xFFE0F2FE).copy(alpha = twinkle),
                radius = if (idx % 3 == 0) 2.2f else 1.4f,
                center = Offset(w * sx, h * sy)
            )
        }

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF0EA5E9).copy(alpha = 0.28f),
                    Color(0xFF2563EB).copy(alpha = 0.10f),
                    Color.Transparent
                ),
                center = Offset(w * 0.54f, horizonY),
                radius = w * 0.68f
            ),
            radius = w * 0.68f,
            center = Offset(w * 0.54f, horizonY)
        )

        // 2. Небоскрёбы мегаполиса
        val buildings = listOf(
            Triple(0.03f, 0.11f, 0.20f),
            Triple(0.15f, 0.13f, 0.29f),
            Triple(0.29f, 0.10f, 0.18f),
            Triple(0.41f, 0.14f, 0.34f),
            Triple(0.57f, 0.12f, 0.25f),
            Triple(0.71f, 0.15f, 0.37f),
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
                        colors = listOf(Color(0xFF09162D), Color(0xFF040A17)),
                        startY = by,
                        endY = horizonY
                    ),
                    topLeft = Offset(offsetX, by),
                    size = Size(bw, bh)
                )
                if (idx % 2 == 1) {
                    drawLine(
                        color = Color(0xFF38BDF8).copy(alpha = 0.55f),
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

        // Эстакада
        val bridgeY = horizonY - 12f
        drawRect(
            color = Color(0xFF071122),
            topLeft = Offset(0f, bridgeY),
            size = Size(w, 8f)
        )
        val tailLightX = ((1f - roadPhase) * w * 1.4f) % w
        drawCircle(
            color = Color(0xFFEF4444).copy(alpha = 0.75f),
            radius = 4f,
            center = Offset(tailLightX, bridgeY - 2f)
        )
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, Color(0xFFEF4444).copy(alpha = 0.45f)),
                startX = tailLightX - 55f,
                endX = tailLightX
            ),
            start = Offset(tailLightX - 55f, bridgeY - 2f),
            end = Offset(tailLightX, bridgeY - 2f),
            strokeWidth = 3f
        )

        // 3. Мокрый скоростной автобан
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF081426),
                    Color(0xFF0C1D36),
                    Color(0xFF07101F),
                    Color(0xFF030711)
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
            color = Color(0xFF38BDF8).copy(alpha = 0.50f),
            start = Offset(0f, horizonY),
            end = Offset(w, horizonY),
            strokeWidth = 1.6f
        )

        // Фонарные столбы и световые конусы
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
                lineTo(lx - 42f, horizonY + 28f)
                lineTo(lx + 68f, horizonY + 28f)
                close()
            }
            drawPath(
                path = beamPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFBAE6FD).copy(alpha = 0.30f),
                        Color(0xFF38BDF8).copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    startY = topY,
                    endY = horizonY + 28f
                )
            )
            drawCircle(
                color = Color(0xFFE0F2FE),
                radius = 4.2f,
                center = Offset(lx + 14f, topY)
            )
        }

        // Разметка полос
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
                color = Color(0xFFE2E8F0).copy(alpha = 0.68f),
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

        // 4. Студийная тень и автомобиль в центре кадра
        val vehicleWidth = (w * 0.78f).coerceIn(260f, 540f)
        val vehicleHeight = vehicleWidth * 0.37f
        val bounceY = sin(suspensionPhase) * 2.1f
        val vehicleLeft = (w - vehicleWidth) * 0.45f
        val roadContactY = horizonY + (roadBottomY - horizonY) * 0.74f + bounceY
        val vehicleTop = roadContactY - vehicleHeight

        // Контактная тень под днищем (как на студийном рендере)
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.Black.copy(alpha = 0.92f),
                    Color(0xFF020617).copy(alpha = 0.55f),
                    Color.Transparent
                ),
                center = Offset(vehicleLeft + vehicleWidth * 0.50f, roadContactY + 2f),
                radius = vehicleWidth * 0.54f
            ),
            topLeft = Offset(vehicleLeft - vehicleWidth * 0.04f, roadContactY - 9f),
            size = Size(vehicleWidth * 1.08f, 24f)
        )

        // Неоновый рефлекс на мокром асфальте
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF38BDF8).copy(alpha = 0.28f),
                    Color.Transparent
                ),
                center = Offset(vehicleLeft + vehicleWidth * 0.50f, roadContactY + 6f),
                radius = vehicleWidth * 0.58f
            ),
            topLeft = Offset(vehicleLeft - vehicleWidth * 0.08f, roadContactY - 8f),
            size = Size(vehicleWidth * 1.16f, 28f)
        )

        DrawDetailedVehicle(
            bodyType = bodyType,
            left = vehicleLeft,
            top = vehicleTop,
            width = vehicleWidth,
            height = vehicleHeight,
            wheelRotation = wheelRotation,
            canvasWidth = w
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
    canvasWidth: Float
) {
    // Реалистичный студийный перламутр / серебристо-белый металлик со светотеневыми рефлексами
    val studioPaintBrush = Brush.verticalGradient(
        colorStops = arrayOf(
            0.00f to Color(0xFFFFFFFF),
            0.24f to Color(0xFFF1F5F9),
            0.46f to Color(0xFFE2E8F0),
            0.54f to Color(0xFFF8FAFC), // Резкий плечевой блик по линии дверей
            0.76f to Color(0xFFCBD5E1),
            0.91f to Color(0xFF64748B),
            1.00f to Color(0xFF334155)
        ),
        startY = top,
        endY = top + height
    )

    val roofCapBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFFCBD5E1),
            Color(0xFFFFFFFF),
            Color(0xFFF8FAFC),
            Color(0xFF94A3B8)
        ),
        startX = left,
        endX = left + width
    )

    val tintedGlassBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF070D19),
            Color(0xFF132238),
            Color(0xFF1E3A5F),
            Color(0xFF09111E)
        ),
        startY = top + height * 0.12f,
        endY = top + height * 0.54f
    )

    val bodyRimStroke = Color(0xFF94A3B8).copy(alpha = 0.75f)
    val panelSeamColor = Color(0xFF475569).copy(alpha = 0.55f)
    val chromeTrimColor = Color(0xFFE2E8F0).copy(alpha = 0.90f)

    fun drawHeadlightBeam(originX: Float, originY: Float, spread: Float = 1.0f) {
        val beamEnd = (originX + canvasWidth * 0.55f).coerceAtLeast(left + width * 1.45f)
        val beam = Path().apply {
            moveTo(originX, originY - 4f)
            lineTo(beamEnd, originY - 24f * spread)
            lineTo(beamEnd, originY + 32f * spread)
            lineTo(originX, originY + 6f)
            close()
        }
        drawPath(
            path = beam,
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFFF0F9FF).copy(alpha = 0.52f),
                    Color(0xFF38BDF8).copy(alpha = 0.18f),
                    Color.Transparent
                ),
                startX = originX,
                endX = beamEnd
            )
        )
    }

    fun drawModernHeadlight(x: Float, y: Float, wL: Float = 18f, hL: Float = 7f) {
        val lamp = Path().apply {
            moveTo(x, y + hL * 0.35f)
            quadraticTo(x + wL * 0.55f, y - hL * 0.15f, x + wL, y + hL * 0.25f)
            lineTo(x + wL * 0.88f, y + hL)
            lineTo(x + wL * 0.12f, y + hL * 0.92f)
            close()
        }
        drawPath(lamp, color = Color(0xFF0F172A))
        drawPath(
            lamp,
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0xFF38BDF8), Color.White),
                startX = x,
                endX = x + wL
            )
        )
        // LED ДХО-ресничка
        drawLine(
            color = Color.White,
            start = Offset(x + 2f, y + hL * 0.78f),
            end = Offset(x + wL - 2f, y + hL * 0.55f),
            strokeWidth = 1.8f,
            cap = StrokeCap.Round
        )
    }

    fun drawModernTaillight(x: Float, y: Float, wT: Float = 16f, hT: Float = 8f) {
        val lamp = Path().apply {
            moveTo(x, y + hT * 0.2f)
            lineTo(x + wT, y)
            lineTo(x + wT * 0.82f, y + hT)
            lineTo(x + wT * 0.08f, y + hT * 0.92f)
            close()
        }
        drawPath(lamp, color = Color(0xFF991B1B))
        drawPath(lamp, color = Color(0xFFEF4444))
        // Светодиодная полоса внутри фонаря
        drawLine(
            color = Color(0xFFFCA5A5),
            start = Offset(x + 2f, y + hT * 0.45f),
            end = Offset(x + wT * 0.86f, y + hT * 0.35f),
            strokeWidth = 1.6f,
            cap = StrokeCap.Round
        )
        drawCircle(
            color = Color(0xFFEF4444).copy(alpha = 0.34f),
            radius = wT * 1.15f,
            center = Offset(x + wT * 0.4f, y + hT * 0.5f)
        )
    }

    fun drawSideMirror(x: Float, y: Float) {
        // Ножка зеркала
        drawLine(
            color = Color(0xFF1E293B),
            start = Offset(x + 3f, y + 6f),
            end = Offset(x + 6f, y + 2f),
            strokeWidth = 2.6f
        )
        // Корпус зеркала в цвет кузова
        drawRoundRect(
            color = Color(0xFFF8FAFC),
            topLeft = Offset(x, y - 2f),
            size = Size(12f, 7.5f),
            cornerRadius = CornerRadius(3.5f, 3.5f)
        )
        drawRoundRect(
            color = Color(0xFF64748B),
            topLeft = Offset(x, y - 2f),
            size = Size(12f, 7.5f),
            cornerRadius = CornerRadius(3.5f, 3.5f),
            style = Stroke(width = 1f)
        )
    }

    fun drawDoorHandle(x: Float, y: Float) {
        drawRoundRect(
            color = Color(0xFF475569).copy(alpha = 0.45f),
            topLeft = Offset(x, y + 1.2f),
            size = Size(11f, 3.4f),
            cornerRadius = CornerRadius(1.7f, 1.7f)
        )
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(x, y),
            size = Size(11f, 3f),
            cornerRadius = CornerRadius(1.5f, 1.5f)
        )
    }

    fun drawWheelArchCutout(cx: Float, cy: Float, archRadius: Float) {
        // Глубокая тёмная колёсная ниша
        drawArc(
            color = Color(0xFF050811),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(cx - archRadius, cy - archRadius),
            size = Size(archRadius * 2f, archRadius * 2f)
        )
        // Выштампованная кромка крыла
        drawArc(
            color = Color(0xFF94A3B8),
            startAngle = 185f,
            sweepAngle = 170f,
            useCenter = false,
            topLeft = Offset(cx - archRadius - 1.5f, cy - archRadius - 1.5f),
            size = Size((archRadius + 1.5f) * 2f, (archRadius + 1.5f) * 2f),
            style = Stroke(width = 2.4f)
        )
    }

    fun drawMultiSpokeAlloyWheel(cx: Float, cy: Float, radius: Float, pairs: Int = 5) {
        // 1. Низкопрофильная шина с объёмной боковиной
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF090D16), Color(0xFF1E293B), Color(0xFF05080F)),
                center = Offset(cx, cy),
                radius = radius
            ),
            radius = radius,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = Color(0xFF334155).copy(alpha = 0.7f),
            radius = radius * 0.86f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.4f)
        )

        // 2. Внутренний тёмный обод и вентилируемый тормозной диск
        val rimR = radius * 0.72f
        drawCircle(color = Color(0xFF090E1A), radius = rimR, center = Offset(cx, cy))

        val rotorR = rimR * 0.76f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF334155), Color(0xFF64748B), Color(0xFF334155)),
                center = Offset(cx, cy),
                radius = rotorR
            ),
            radius = rotorR,
            center = Offset(cx, cy)
        )

        // Тормозной суппорт
        drawArc(
            color = Color(0xFF94A3B8),
            startAngle = 195f,
            sweepAngle = 55f,
            useCenter = false,
            topLeft = Offset(cx - rotorR * 0.85f, cy - rotorR * 0.85f),
            size = Size(rotorR * 1.7f, rotorR * 1.7f),
            style = Stroke(width = radius * 0.14f, cap = StrokeCap.Butt)
        )

        // 3. Полированный внешний кант диска
        drawCircle(
            color = Color(0xFFF8FAFC),
            radius = rimR,
            center = Offset(cx, cy),
            style = Stroke(width = 2.2f)
        )

        // 4. Сдвоенные Y-образные легкосплавные спицы
        rotate(degrees = wheelRotation, pivot = Offset(cx, cy)) {
            val step = 360f / pairs
            for (i in 0 until pairs) {
                val baseAngle = Math.toRadians((i * step).toDouble())
                val leftTipAngle = Math.toRadians((i * step - 11.0).toDouble())
                val rightTipAngle = Math.toRadians((i * step + 11.0).toDouble())

                val hubDist = rimR * 0.28f
                val outerDist = rimR - 1.5f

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

                drawLine(
                    color = Color(0xFFE2E8F0),
                    start = pStart,
                    end = pLeft,
                    strokeWidth = 2.1f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color(0xFFF8FAFC),
                    start = pStart,
                    end = pRight,
                    strokeWidth = 2.1f,
                    cap = StrokeCap.Round
                )
            }
        }

        // 5. Центральный колпачок ступицы с болтами
        drawCircle(color = Color(0xFF0F172A), radius = rimR * 0.27f, center = Offset(cx, cy))
        drawCircle(
            color = Color(0xFFE2E8F0),
            radius = rimR * 0.27f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.4f)
        )
        drawCircle(color = Color(0xFF38BDF8), radius = rimR * 0.10f, center = Offset(cx, cy))
    }

    // Вспомогательная отрисовка рельефа кузова внутри его контура (блик плеча, юбка порога, расшивки дверей)
    fun drawBodySculpting(
        bodyPath: Path,
        beltStartX: Float,
        beltEndX: Float,
        beltY: Float,
        skirtStartX: Float,
        skirtEndX: Float,
        skirtY: Float,
        doorSeams: List<Triple<Float, Float, Float>> // x, topY, bottomY
    ) {
        drawPath(bodyPath, brush = studioPaintBrush)

        clipPath(bodyPath) {
            // Верхний световой блик крыши и капота
            drawRect(
                brush = roofCapBrush,
                topLeft = Offset(left, top),
                size = Size(width, height * 0.34f),
                alpha = 0.45f
            )

            // Чёткая плечевая линия (выштамповка вдоль борта)
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.4f), Color.White, Color.White.copy(alpha = 0.5f)),
                    startX = beltStartX,
                    endX = beltEndX
                ),
                start = Offset(beltStartX, beltY),
                end = Offset(beltEndX, beltY + 1.5f),
                strokeWidth = 2.4f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFF64748B).copy(alpha = 0.45f),
                start = Offset(beltStartX, beltY + 2.4f),
                end = Offset(beltEndX, beltY + 3.8f),
                strokeWidth = 1.4f
            )

            // Тёмный аэродинамический диффузор / порог снизу
            drawRect(
                color = Color(0xFF0F172A),
                topLeft = Offset(skirtStartX, skirtY),
                size = Size(skirtEndX - skirtStartX, height * 0.14f)
            )
            // Хромированный молдинг порога
            drawLine(
                color = chromeTrimColor,
                start = Offset(skirtStartX + 8f, skirtY - 1f),
                end = Offset(skirtEndX - 8f, skirtY - 1f),
                strokeWidth = 1.6f
            )

            // Вертикальные линии зазоров дверей
            doorSeams.forEach { (sx, sy1, sy2) ->
                drawLine(
                    color = panelSeamColor,
                    start = Offset(sx, sy1),
                    end = Offset(sx, sy2),
                    strokeWidth = 1.3f
                )
            }
        }

        drawPath(
            path = bodyPath,
            color = bodyRimStroke,
            style = Stroke(width = 1.4f, join = StrokeJoin.Round)
        )
    }

    when (bodyType) {
        VehicleBodyType.MOTORCYCLE -> {
            val mLeft = left + width * 0.20f
            val mW = width * 0.60f
            val wheelR = height * 0.25f
            val rearX = mLeft + mW * 0.20f
            val frontX = mLeft + mW * 0.80f
            val wheelY = top + height - wheelR

            drawHeadlightBeam(mLeft + mW * 0.86f, top + height * 0.43f, spread = 0.85f)

            // Вилка перевёрнутого типа (золотистая анодировка) и тормозной диск
            drawLine(
                color = Color(0xFFFBBF24),
                start = Offset(mLeft + mW * 0.67f, top + height * 0.34f),
                end = Offset(frontX, wheelY),
                strokeWidth = 5f,
                cap = StrokeCap.Round
            )
            // Задний маятник и титановый выхлоп
            drawLine(
                color = Color(0xFF334155),
                start = Offset(mLeft + mW * 0.42f, top + height * 0.66f),
                end = Offset(rearX, wheelY),
                strokeWidth = 5.5f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFFE2E8F0),
                start = Offset(mLeft + mW * 0.45f, top + height * 0.70f),
                end = Offset(mLeft + mW * 0.13f, top + height * 0.58f),
                strokeWidth = 6f,
                cap = StrokeCap.Round
            )

            // Двигатель и рама
            drawRoundRect(
                color = Color(0xFF1E293B),
                topLeft = Offset(mLeft + mW * 0.42f, top + height * 0.48f),
                size = Size(mW * 0.24f, height * 0.22f),
                cornerRadius = CornerRadius(6f, 6f)
            )

            // Перламутровый обтекатель спортбайка
            val fairing = Path().apply {
                moveTo(mLeft + mW * 0.12f, top + height * 0.44f)
                lineTo(mLeft + mW * 0.36f, top + height * 0.50f)
                quadraticTo(mLeft + mW * 0.52f, top + height * 0.34f, mLeft + mW * 0.66f, top + height * 0.34f)
                lineTo(mLeft + mW * 0.86f, top + height * 0.43f)
                lineTo(mLeft + mW * 0.75f, top + height * 0.66f)
                lineTo(mLeft + mW * 0.52f, top + height * 0.68f)
                lineTo(mLeft + mW * 0.46f, top + height * 0.52f)
                lineTo(mLeft + mW * 0.30f, top + height * 0.54f)
                close()
            }
            drawPath(fairing, brush = studioPaintBrush)
            drawPath(fairing, color = bodyRimStroke, style = Stroke(width = 1.4f))

            // Ветровой щиток
            val visor = Path().apply {
                moveTo(mLeft + mW * 0.64f, top + height * 0.34f)
                lineTo(mLeft + mW * 0.75f, top + height * 0.22f)
                lineTo(mLeft + mW * 0.81f, top + height * 0.37f)
                close()
            }
            drawPath(visor, brush = tintedGlassBrush)

            // Пилот в аэродинамическом шлеме
            drawCircle(
                color = Color(0xFF0F172A),
                radius = height * 0.11f,
                center = Offset(mLeft + mW * 0.53f, top + height * 0.19f)
            )
            drawArc(
                color = Color(0xFF38BDF8),
                startAngle = -35f,
                sweepAngle = 75f,
                useCenter = false,
                topLeft = Offset(mLeft + mW * 0.44f, top + height * 0.10f),
                size = Size(height * 0.18f, height * 0.18f),
                style = Stroke(width = 2.6f)
            )

            drawModernTaillight(mLeft + mW * 0.11f, top + height * 0.43f, wT = 10f, hT = 5f)
            drawMultiSpokeAlloyWheel(rearX, wheelY, wheelR, pairs = 5)
            drawMultiSpokeAlloyWheel(frontX, wheelY, wheelR, pairs = 5)
        }

        VehicleBodyType.SEDAN -> {
            val wheelR = height * 0.215f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.22f
            val frontX = left + width * 0.79f

            drawHeadlightBeam(left + width * 0.96f, top + height * 0.63f)

            val body = Path().apply {
                moveTo(left + width * 0.045f, top + height * 0.74f)
                lineTo(left + width * 0.055f, top + height * 0.51f)
                lineTo(left + width * 0.17f, top + height * 0.47f)
                quadraticTo(left + width * 0.34f, top + height * 0.21f, left + width * 0.54f, top + height * 0.21f)
                lineTo(left + width * 0.72f, top + height * 0.47f)
                quadraticTo(left + width * 0.92f, top + height * 0.49f, left + width * 0.965f, top + height * 0.61f)
                lineTo(left + width * 0.955f, top + height * 0.78f)
                lineTo(left + width * 0.055f, top + height * 0.78f)
                close()
            }
            drawBodySculpting(
                bodyPath = body,
                beltStartX = left + width * 0.09f,
                beltEndX = left + width * 0.91f,
                beltY = top + height * 0.52f,
                skirtStartX = left + width * 0.05f,
                skirtEndX = left + width * 0.96f,
                skirtY = top + height * 0.74f,
                doorSeams = listOf(
                    Triple(left + width * 0.31f, top + height * 0.48f, top + height * 0.73f),
                    Triple(left + width * 0.47f, top + height * 0.48f, top + height * 0.74f),
                    Triple(left + width * 0.68f, top + height * 0.48f, top + height * 0.73f)
                )
            )

            val glass = Path().apply {
                moveTo(left + width * 0.21f, top + height * 0.465f)
                quadraticTo(left + width * 0.35f, top + height * 0.255f, left + width * 0.53f, top + height * 0.255f)
                lineTo(left + width * 0.69f, top + height * 0.465f)
                close()
            }
            drawPath(glass, brush = tintedGlassBrush)
            drawPath(glass, color = chromeTrimColor, style = Stroke(width = 1.4f))
            // Глянцевая центральная стойка B
            drawLine(
                color = Color(0xFF090D16),
                start = Offset(left + width * 0.465f, top + height * 0.255f),
                end = Offset(left + width * 0.465f, top + height * 0.465f),
                strokeWidth = 4.2f
            )

            drawSideMirror(left + width * 0.635f, top + height * 0.445f)
            drawDoorHandle(left + width * 0.35f, top + height * 0.53f)
            drawDoorHandle(left + width * 0.52f, top + height * 0.53f)
            drawModernTaillight(left + width * 0.048f, top + height * 0.51f)
            drawModernHeadlight(left + width * 0.88f, top + height * 0.58f)

            drawWheelArchCutout(rearX, wheelY, wheelR * 1.14f)
            drawWheelArchCutout(frontX, wheelY, wheelR * 1.14f)
            drawMultiSpokeAlloyWheel(rearX, wheelY, wheelR)
            drawMultiSpokeAlloyWheel(frontX, wheelY, wheelR)
        }

        VehicleBodyType.COUPE -> {
            // Как верхний кабриолет / спорткупе на скриншоте
            val wheelR = height * 0.225f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.22f
            val frontX = left + width * 0.80f

            drawHeadlightBeam(left + width * 0.97f, top + height * 0.65f, spread = 1.1f)

            // Подголовники и спинки спортивных кресел в открытом кокпите
            drawRoundRect(
                color = Color(0xFF1E293B),
                topLeft = Offset(left + width * 0.35f, top + height * 0.33f),
                size = Size(width * 0.055f, height * 0.16f),
                cornerRadius = CornerRadius(5f, 5f)
            )
            drawRoundRect(
                color = Color(0xFF0F172A),
                topLeft = Offset(left + width * 0.49f, top + height * 0.31f),
                size = Size(width * 0.06f, height * 0.18f),
                cornerRadius = CornerRadius(5f, 5f)
            )

            // Наклонное лобовое стекло родстера/кабриолета
            val windshield = Path().apply {
                moveTo(left + width * 0.54f, top + height * 0.48f)
                lineTo(left + width * 0.56f, top + height * 0.26f)
                lineTo(left + width * 0.71f, top + height * 0.48f)
                close()
            }
            drawPath(windshield, brush = tintedGlassBrush)
            drawLine(
                color = chromeTrimColor,
                start = Offset(left + width * 0.56f, top + height * 0.26f),
                end = Offset(left + width * 0.71f, top + height * 0.48f),
                strokeWidth = 2.4f,
                cap = StrokeCap.Round
            )

            val body = Path().apply {
                moveTo(left + width * 0.04f, top + height * 0.75f)
                lineTo(left + width * 0.065f, top + height * 0.49f)
                lineTo(left + width * 0.55f, top + height * 0.48f)
                lineTo(left + width * 0.72f, top + height * 0.48f)
                quadraticTo(left + width * 0.92f, top + height * 0.50f, left + width * 0.975f, top + height * 0.65f)
                lineTo(left + width * 0.955f, top + height * 0.79f)
                lineTo(left + width * 0.05f, top + height * 0.79f)
                close()
            }
            drawBodySculpting(
                bodyPath = body,
                beltStartX = left + width * 0.08f,
                beltEndX = left + width * 0.92f,
                beltY = top + height * 0.53f,
                skirtStartX = left + width * 0.05f,
                skirtEndX = left + width * 0.96f,
                skirtY = top + height * 0.75f,
                doorSeams = listOf(
                    Triple(left + width * 0.36f, top + height * 0.49f, top + height * 0.74f),
                    Triple(left + width * 0.67f, top + height * 0.49f, top + height * 0.74f)
                )
            )

            drawSideMirror(left + width * 0.625f, top + height * 0.455f)
            drawDoorHandle(left + width * 0.41f, top + height * 0.54f)
            drawModernTaillight(left + width * 0.048f, top + height * 0.51f, wT = 17f)
            drawModernHeadlight(left + width * 0.89f, top + height * 0.59f)

            drawWheelArchCutout(rearX, wheelY, wheelR * 1.15f)
            drawWheelArchCutout(frontX, wheelY, wheelR * 1.15f)
            drawMultiSpokeAlloyWheel(rearX, wheelY, wheelR, pairs = 6)
            drawMultiSpokeAlloyWheel(frontX, wheelY, wheelR, pairs = 6)
        }

        VehicleBodyType.HATCHBACK_5D -> {
            // Как карточка «Хэтчбек» на скриншоте
            val wheelR = height * 0.215f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.24f
            val frontX = left + width * 0.78f

            drawHeadlightBeam(left + width * 0.95f, top + height * 0.63f)

            val body = Path().apply {
                moveTo(left + width * 0.08f, top + height * 0.75f)
                lineTo(left + width * 0.125f, top + height * 0.27f)
                quadraticTo(left + width * 0.33f, top + height * 0.19f, left + width * 0.54f, top + height * 0.21f)
                lineTo(left + width * 0.72f, top + height * 0.47f)
                quadraticTo(left + width * 0.91f, top + height * 0.49f, left + width * 0.955f, top + height * 0.62f)
                lineTo(left + width * 0.945f, top + height * 0.78f)
                lineTo(left + width * 0.09f, top + height * 0.78f)
                close()
            }
            drawBodySculpting(
                bodyPath = body,
                beltStartX = left + width * 0.12f,
                beltEndX = left + width * 0.90f,
                beltY = top + height * 0.51f,
                skirtStartX = left + width * 0.085f,
                skirtEndX = left + width * 0.95f,
                skirtY = top + height * 0.74f,
                doorSeams = listOf(
                    Triple(left + width * 0.31f, top + height * 0.47f, top + height * 0.73f),
                    Triple(left + width * 0.46f, top + height * 0.47f, top + height * 0.74f),
                    Triple(left + width * 0.67f, top + height * 0.47f, top + height * 0.73f)
                )
            )

            val glass = Path().apply {
                moveTo(left + width * 0.16f, top + height * 0.455f)
                lineTo(left + width * 0.185f, top + height * 0.265f)
                lineTo(left + width * 0.52f, top + height * 0.255f)
                lineTo(left + width * 0.68f, top + height * 0.455f)
                close()
            }
            drawPath(glass, brush = tintedGlassBrush)
            drawPath(glass, color = chromeTrimColor, style = Stroke(width = 1.4f))
            drawLine(
                color = Color(0xFF090D16),
                start = Offset(left + width * 0.44f, top + height * 0.258f),
                end = Offset(left + width * 0.44f, top + height * 0.455f),
                strokeWidth = 4.2f
            )

            drawSideMirror(left + width * 0.625f, top + height * 0.435f)
            drawDoorHandle(left + width * 0.34f, top + height * 0.52f)
            drawDoorHandle(left + width * 0.51f, top + height * 0.52f)
            drawModernTaillight(left + width * 0.095f, top + height * 0.44f, wT = 13f, hT = 9f)
            drawModernHeadlight(left + width * 0.87f, top + height * 0.57f)

            drawWheelArchCutout(rearX, wheelY, wheelR * 1.14f)
            drawWheelArchCutout(frontX, wheelY, wheelR * 1.14f)
            drawMultiSpokeAlloyWheel(rearX, wheelY, wheelR)
            drawMultiSpokeAlloyWheel(frontX, wheelY, wheelR)
        }

        VehicleBodyType.HATCHBACK_3D -> {
            // Как карточка «Хэтчбек 3 дв.» со сдвинутой назад широкой дверью и каплевидным окном
            val wheelR = height * 0.22f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.25f
            val frontX = left + width * 0.78f

            drawHeadlightBeam(left + width * 0.95f, top + height * 0.63f)

            val body = Path().apply {
                moveTo(left + width * 0.10f, top + height * 0.75f)
                lineTo(left + width * 0.155f, top + height * 0.26f)
                quadraticTo(left + width * 0.36f, top + height * 0.19f, left + width * 0.56f, top + height * 0.21f)
                lineTo(left + width * 0.74f, top + height * 0.47f)
                quadraticTo(left + width * 0.92f, top + height * 0.49f, left + width * 0.955f, top + height * 0.63f)
                lineTo(left + width * 0.945f, top + height * 0.78f)
                lineTo(left + width * 0.11f, top + height * 0.78f)
                close()
            }
            drawBodySculpting(
                bodyPath = body,
                beltStartX = left + width * 0.13f,
                beltEndX = left + width * 0.90f,
                beltY = top + height * 0.51f,
                skirtStartX = left + width * 0.105f,
                skirtEndX = left + width * 0.95f,
                skirtY = top + height * 0.74f,
                doorSeams = listOf(
                    Triple(left + width * 0.35f, top + height * 0.47f, top + height * 0.73f),
                    Triple(left + width * 0.68f, top + height * 0.47f, top + height * 0.73f)
                )
            )

            val glass = Path().apply {
                moveTo(left + width * 0.20f, top + height * 0.455f)
                quadraticTo(left + width * 0.21f, top + height * 0.27f, left + width * 0.36f, top + height * 0.26f)
                lineTo(left + width * 0.54f, top + height * 0.255f)
                lineTo(left + width * 0.70f, top + height * 0.455f)
                close()
            }
            drawPath(glass, brush = tintedGlassBrush)
            drawPath(glass, color = chromeTrimColor, style = Stroke(width = 1.4f))
            // Наклонная центральная стойка 3-дверного хэтчбека
            drawLine(
                color = Color(0xFF090D16),
                start = Offset(left + width * 0.37f, top + height * 0.26f),
                end = Offset(left + width * 0.35f, top + height * 0.455f),
                strokeWidth = 4.5f
            )

            drawSideMirror(left + width * 0.64f, top + height * 0.435f)
            drawDoorHandle(left + width * 0.41f, top + height * 0.52f)
            drawModernTaillight(left + width * 0.115f, top + height * 0.44f, wT = 13f, hT = 9f)
            drawModernHeadlight(left + width * 0.87f, top + height * 0.58f)

            drawWheelArchCutout(rearX, wheelY, wheelR * 1.14f)
            drawWheelArchCutout(frontX, wheelY, wheelR * 1.14f)
            drawMultiSpokeAlloyWheel(rearX, wheelY, wheelR, pairs = 5)
            drawMultiSpokeAlloyWheel(frontX, wheelY, wheelR, pairs = 5)
        }

        VehicleBodyType.WAGON -> {
            // Как карточка «Универсал» на скриншоте
            val wheelR = height * 0.215f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.21f
            val frontX = left + width * 0.80f

            drawHeadlightBeam(left + width * 0.96f, top + height * 0.63f)

            // Алюминиевые рейлинги на крыше
            drawLine(
                color = Color(0xFFE2E8F0),
                start = Offset(left + width * 0.12f, top + height * 0.195f),
                end = Offset(left + width * 0.54f, top + height * 0.195f),
                strokeWidth = 2.4f,
                cap = StrokeCap.Round
            )

            val body = Path().apply {
                moveTo(left + width * 0.04f, top + height * 0.75f)
                lineTo(left + width * 0.07f, top + height * 0.25f)
                lineTo(left + width * 0.56f, top + height * 0.21f)
                lineTo(left + width * 0.73f, top + height * 0.47f)
                quadraticTo(left + width * 0.92f, top + height * 0.49f, left + width * 0.965f, top + height * 0.62f)
                lineTo(left + width * 0.955f, top + height * 0.78f)
                lineTo(left + width * 0.05f, top + height * 0.78f)
                close()
            }
            drawBodySculpting(
                bodyPath = body,
                beltStartX = left + width * 0.08f,
                beltEndX = left + width * 0.91f,
                beltY = top + height * 0.51f,
                skirtStartX = left + width * 0.045f,
                skirtEndX = left + width * 0.96f,
                skirtY = top + height * 0.74f,
                doorSeams = listOf(
                    Triple(left + width * 0.29f, top + height * 0.47f, top + height * 0.73f),
                    Triple(left + width * 0.48f, top + height * 0.47f, top + height * 0.74f),
                    Triple(left + width * 0.68f, top + height * 0.47f, top + height * 0.73f)
                )
            )

            val glass = Path().apply {
                moveTo(left + width * 0.105f, top + height * 0.455f)
                lineTo(left + width * 0.125f, top + height * 0.255f)
                lineTo(left + width * 0.54f, top + height * 0.255f)
                lineTo(left + width * 0.69f, top + height * 0.455f)
                close()
            }
            drawPath(glass, brush = tintedGlassBrush)
            drawPath(glass, color = chromeTrimColor, style = Stroke(width = 1.4f))
            // Стойки C и B универсала
            drawLine(
                color = Color(0xFF090D16),
                start = Offset(left + width * 0.29f, top + height * 0.255f),
                end = Offset(left + width * 0.29f, top + height * 0.455f),
                strokeWidth = 3.8f
            )
            drawLine(
                color = Color(0xFF090D16),
                start = Offset(left + width * 0.48f, top + height * 0.255f),
                end = Offset(left + width * 0.48f, top + height * 0.455f),
                strokeWidth = 4.2f
            )

            drawSideMirror(left + width * 0.635f, top + height * 0.435f)
            drawDoorHandle(left + width * 0.34f, top + height * 0.52f)
            drawDoorHandle(left + width * 0.53f, top + height * 0.52f)
            drawModernTaillight(left + width * 0.048f, top + height * 0.44f, wT = 13f, hT = 9f)
            drawModernHeadlight(left + width * 0.88f, top + height * 0.57f)

            drawWheelArchCutout(rearX, wheelY, wheelR * 1.14f)
            drawWheelArchCutout(frontX, wheelY, wheelR * 1.14f)
            drawMultiSpokeAlloyWheel(rearX, wheelY, wheelR)
            drawMultiSpokeAlloyWheel(frontX, wheelY, wheelR)
        }

        VehicleBodyType.CROSSOVER -> {
            // Как карточка «Кроссовер» на скриншоте
            val wheelR = height * 0.23f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.23f
            val frontX = left + width * 0.79f

            drawHeadlightBeam(left + width * 0.96f, top + height * 0.59f)

            drawLine(
                color = Color(0xFFE2E8F0),
                start = Offset(left + width * 0.14f, top + height * 0.165f),
                end = Offset(left + width * 0.54f, top + height * 0.165f),
                strokeWidth = 2.4f,
                cap = StrokeCap.Round
            )

            val body = Path().apply {
                moveTo(left + width * 0.06f, top + height * 0.72f)
                lineTo(left + width * 0.10f, top + height * 0.22f)
                quadraticTo(left + width * 0.32f, top + height * 0.16f, left + width * 0.56f, top + height * 0.18f)
                lineTo(left + width * 0.73f, top + height * 0.44f)
                quadraticTo(left + width * 0.92f, top + height * 0.46f, left + width * 0.965f, top + height * 0.58f)
                lineTo(left + width * 0.945f, top + height * 0.74f)
                lineTo(left + width * 0.07f, top + height * 0.74f)
                close()
            }
            drawBodySculpting(
                bodyPath = body,
                beltStartX = left + width * 0.10f,
                beltEndX = left + width * 0.90f,
                beltY = top + height * 0.48f,
                skirtStartX = left + width * 0.065f,
                skirtEndX = left + width * 0.95f,
                skirtY = top + height * 0.69f,
                doorSeams = listOf(
                    Triple(left + width * 0.31f, top + height * 0.44f, top + height * 0.69f),
                    Triple(left + width * 0.47f, top + height * 0.44f, top + height * 0.69f),
                    Triple(left + width * 0.68f, top + height * 0.44f, top + height * 0.69f)
                )
            )

            val glass = Path().apply {
                moveTo(left + width * 0.14f, top + height * 0.42f)
                lineTo(left + width * 0.16f, top + height * 0.225f)
                lineTo(left + width * 0.54f, top + height * 0.225f)
                lineTo(left + width * 0.69f, top + height * 0.42f)
                close()
            }
            drawPath(glass, brush = tintedGlassBrush)
            drawPath(glass, color = chromeTrimColor, style = Stroke(width = 1.4f))
            drawLine(
                color = Color(0xFF090D16),
                start = Offset(left + width * 0.31f, top + height * 0.225f),
                end = Offset(left + width * 0.31f, top + height * 0.42f),
                strokeWidth = 3.6f
            )
            drawLine(
                color = Color(0xFF090D16),
                start = Offset(left + width * 0.47f, top + height * 0.225f),
                end = Offset(left + width * 0.47f, top + height * 0.42f),
                strokeWidth = 4.2f
            )

            drawSideMirror(left + width * 0.635f, top + height * 0.405f)
            drawDoorHandle(left + width * 0.34f, top + height * 0.49f)
            drawDoorHandle(left + width * 0.52f, top + height * 0.49f)
            drawModernTaillight(left + width * 0.072f, top + height * 0.41f, wT = 14f, hT = 8f)
            drawModernHeadlight(left + width * 0.88f, top + height * 0.54f)

            drawWheelArchCutout(rearX, wheelY, wheelR * 1.15f)
            drawWheelArchCutout(frontX, wheelY, wheelR * 1.15f)
            drawMultiSpokeAlloyWheel(rearX, wheelY, wheelR)
            drawMultiSpokeAlloyWheel(frontX, wheelY, wheelR)
        }

        VehicleBodyType.SUV -> {
            val wheelR = height * 0.245f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.23f
            val frontX = left + width * 0.80f

            drawHeadlightBeam(left + width * 0.96f, top + height * 0.55f, spread = 1.15f)

            // Запасное колесо в перламутровом кофре на пятой двери
            drawRoundRect(
                color = Color(0xFF0F172A),
                topLeft = Offset(left + width * 0.01f, top + height * 0.27f),
                size = Size(width * 0.055f, height * 0.35f),
                cornerRadius = CornerRadius(6f, 6f)
            )
            drawRoundRect(
                color = Color(0xFFE2E8F0),
                topLeft = Offset(left + width * 0.014f, top + height * 0.29f),
                size = Size(width * 0.03f, height * 0.31f),
                cornerRadius = CornerRadius(4f, 4f)
            )

            drawLine(
                color = Color(0xFFE2E8F0),
                start = Offset(left + width * 0.10f, top + height * 0.12f),
                end = Offset(left + width * 0.56f, top + height * 0.12f),
                strokeWidth = 2.8f,
                cap = StrokeCap.Round
            )

            val body = Path().apply {
                moveTo(left + width * 0.06f, top + height * 0.70f)
                lineTo(left + width * 0.08f, top + height * 0.15f)
                lineTo(left + width * 0.58f, top + height * 0.15f)
                lineTo(left + width * 0.71f, top + height * 0.40f)
                lineTo(left + width * 0.96f, top + height * 0.43f)
                lineTo(left + width * 0.97f, top + height * 0.70f)
                close()
            }
            drawBodySculpting(
                bodyPath = body,
                beltStartX = left + width * 0.08f,
                beltEndX = left + width * 0.93f,
                beltY = top + height * 0.44f,
                skirtStartX = left + width * 0.06f,
                skirtEndX = left + width * 0.97f,
                skirtY = top + height * 0.66f,
                doorSeams = listOf(
                    Triple(left + width * 0.30f, top + height * 0.40f, top + height * 0.66f),
                    Triple(left + width * 0.48f, top + height * 0.40f, top + height * 0.66f),
                    Triple(left + width * 0.68f, top + height * 0.40f, top + height * 0.66f)
                )
            )

            val glass = Path().apply {
                moveTo(left + width * 0.12f, top + height * 0.39f)
                lineTo(left + width * 0.13f, top + height * 0.19f)
                lineTo(left + width * 0.55f, top + height * 0.19f)
                lineTo(left + width * 0.67f, top + height * 0.39f)
                close()
            }
            drawPath(glass, brush = tintedGlassBrush)
            drawPath(glass, color = chromeTrimColor, style = Stroke(width = 1.4f))
            drawLine(
                color = Color(0xFF090D16),
                start = Offset(left + width * 0.30f, top + height * 0.19f),
                end = Offset(left + width * 0.30f, top + height * 0.39f),
                strokeWidth = 4f
            )
            drawLine(
                color = Color(0xFF090D16),
                start = Offset(left + width * 0.48f, top + height * 0.19f),
                end = Offset(left + width * 0.48f, top + height * 0.39f),
                strokeWidth = 4.4f
            )

            drawSideMirror(left + width * 0.625f, top + height * 0.375f)
            drawDoorHandle(left + width * 0.34f, top + height * 0.45f)
            drawDoorHandle(left + width * 0.52f, top + height * 0.45f)
            drawModernTaillight(left + width * 0.065f, top + height * 0.39f, wT = 11f, hT = 12f)
            drawModernHeadlight(left + width * 0.89f, top + height * 0.48f)

            drawWheelArchCutout(rearX, wheelY, wheelR * 1.15f)
            drawWheelArchCutout(frontX, wheelY, wheelR * 1.15f)
            drawMultiSpokeAlloyWheel(rearX, wheelY, wheelR, pairs = 6)
            drawMultiSpokeAlloyWheel(frontX, wheelY, wheelR, pairs = 6)
        }

        VehicleBodyType.PICKUP -> {
            val wheelR = height * 0.24f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.21f
            val frontX = left + width * 0.81f

            drawHeadlightBeam(left + width * 0.97f, top + height * 0.55f, spread = 1.1f)

            drawLine(
                color = Color(0xFFE2E8F0),
                start = Offset(left + width * 0.36f, top + height * 0.18f),
                end = Offset(left + width * 0.24f, top + height * 0.42f),
                strokeWidth = 3.8f,
                cap = StrokeCap.Round
            )

            val body = Path().apply {
                moveTo(left + width * 0.04f, top + height * 0.70f)
                lineTo(left + width * 0.05f, top + height * 0.42f)
                lineTo(left + width * 0.36f, top + height * 0.42f)
                lineTo(left + width * 0.38f, top + height * 0.16f)
                lineTo(left + width * 0.62f, top + height * 0.16f)
                lineTo(left + width * 0.74f, top + height * 0.41f)
                lineTo(left + width * 0.97f, top + height * 0.44f)
                lineTo(left + width * 0.97f, top + height * 0.70f)
                close()
            }
            drawBodySculpting(
                bodyPath = body,
                beltStartX = left + width * 0.06f,
                beltEndX = left + width * 0.94f,
                beltY = top + height * 0.45f,
                skirtStartX = left + width * 0.045f,
                skirtEndX = left + width * 0.97f,
                skirtY = top + height * 0.66f,
                doorSeams = listOf(
                    Triple(left + width * 0.37f, top + height * 0.42f, top + height * 0.66f),
                    Triple(left + width * 0.53f, top + height * 0.41f, top + height * 0.66f),
                    Triple(left + width * 0.70f, top + height * 0.41f, top + height * 0.66f)
                )
            )

            val glass = Path().apply {
                moveTo(left + width * 0.41f, top + height * 0.40f)
                lineTo(left + width * 0.41f, top + height * 0.20f)
                lineTo(left + width * 0.60f, top + height * 0.20f)
                lineTo(left + width * 0.70f, top + height * 0.40f)
                close()
            }
            drawPath(glass, brush = tintedGlassBrush)
            drawPath(glass, color = chromeTrimColor, style = Stroke(width = 1.4f))
            drawLine(
                color = Color(0xFF090D16),
                start = Offset(left + width * 0.53f, top + height * 0.20f),
                end = Offset(left + width * 0.53f, top + height * 0.40f),
                strokeWidth = 4.2f
            )

            drawSideMirror(left + width * 0.655f, top + height * 0.385f)
            drawDoorHandle(left + width * 0.43f, top + height * 0.46f)
            drawDoorHandle(left + width * 0.57f, top + height * 0.46f)
            drawModernTaillight(left + width * 0.048f, top + height * 0.44f, wT = 10f, hT = 12f)
            drawModernHeadlight(left + width * 0.89f, top + height * 0.49f)

            drawWheelArchCutout(rearX, wheelY, wheelR * 1.15f)
            drawWheelArchCutout(frontX, wheelY, wheelR * 1.15f)
            drawMultiSpokeAlloyWheel(rearX, wheelY, wheelR, pairs = 6)
            drawMultiSpokeAlloyWheel(frontX, wheelY, wheelR, pairs = 6)
        }

        VehicleBodyType.MINIVAN -> {
            val wheelR = height * 0.215f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.22f
            val frontX = left + width * 0.80f

            drawHeadlightBeam(left + width * 0.96f, top + height * 0.61f)

            val body = Path().apply {
                moveTo(left + width * 0.05f, top + height * 0.75f)
                lineTo(left + width * 0.07f, top + height * 0.20f)
                quadraticTo(left + width * 0.35f, top + height * 0.14f, left + width * 0.64f, top + height * 0.17f)
                lineTo(left + width * 0.85f, top + height * 0.45f)
                quadraticTo(left + width * 0.95f, top + height * 0.49f, left + width * 0.965f, top + height * 0.62f)
                lineTo(left + width * 0.955f, top + height * 0.78f)
                close()
            }
            drawBodySculpting(
                bodyPath = body,
                beltStartX = left + width * 0.08f,
                beltEndX = left + width * 0.91f,
                beltY = top + height * 0.48f,
                skirtStartX = left + width * 0.055f,
                skirtEndX = left + width * 0.96f,
                skirtY = top + height * 0.74f,
                doorSeams = listOf(
                    Triple(left + width * 0.31f, top + height * 0.44f, top + height * 0.73f),
                    Triple(left + width * 0.56f, top + height * 0.44f, top + height * 0.74f),
                    Triple(left + width * 0.75f, top + height * 0.44f, top + height * 0.73f)
                )
            )

            val glass = Path().apply {
                moveTo(left + width * 0.11f, top + height * 0.44f)
                lineTo(left + width * 0.12f, top + height * 0.21f)
                lineTo(left + width * 0.62f, top + height * 0.21f)
                lineTo(left + width * 0.80f, top + height * 0.44f)
                close()
            }
            drawPath(glass, brush = tintedGlassBrush)
            drawPath(glass, color = chromeTrimColor, style = Stroke(width = 1.4f))
            drawLine(
                color = Color(0xFF090D16),
                start = Offset(left + width * 0.32f, top + height * 0.21f),
                end = Offset(left + width * 0.32f, top + height * 0.44f),
                strokeWidth = 4f
            )
            drawLine(
                color = Color(0xFF090D16),
                start = Offset(left + width * 0.56f, top + height * 0.21f),
                end = Offset(left + width * 0.56f, top + height * 0.44f),
                strokeWidth = 4.4f
            )

            // Направляющая сдвижной двери
            drawLine(
                color = Color(0xFF475569),
                start = Offset(left + width * 0.12f, top + height * 0.485f),
                end = Offset(left + width * 0.48f, top + height * 0.485f),
                strokeWidth = 2f
            )

            drawSideMirror(left + width * 0.71f, top + height * 0.425f)
            drawDoorHandle(left + width * 0.50f, top + height * 0.51f)
            drawDoorHandle(left + width * 0.60f, top + height * 0.51f)
            drawModernTaillight(left + width * 0.058f, top + height * 0.41f, wT = 11f, hT = 14f)
            drawModernHeadlight(left + width * 0.89f, top + height * 0.56f)

            drawWheelArchCutout(rearX, wheelY, wheelR * 1.14f)
            drawWheelArchCutout(frontX, wheelY, wheelR * 1.14f)
            drawMultiSpokeAlloyWheel(rearX, wheelY, wheelR)
            drawMultiSpokeAlloyWheel(frontX, wheelY, wheelR)
        }

        VehicleBodyType.CAMPER -> {
            val wheelR = height * 0.215f
            val wheelY = top + height - wheelR
            val rearX = left + width * 0.22f
            val frontX = left + width * 0.81f

            drawHeadlightBeam(left + width * 0.97f, top + height * 0.61f, spread = 1.1f)

            val body = Path().apply {
                moveTo(left + width * 0.04f, top + height * 0.75f)
                lineTo(left + width * 0.04f, top + height * 0.08f)
                lineTo(left + width * 0.76f, top + height * 0.08f)
                quadraticTo(left + width * 0.84f, top + height * 0.14f, left + width * 0.76f, top + height * 0.24f)
                lineTo(left + width * 0.72f, top + height * 0.24f)
                lineTo(left + width * 0.84f, top + height * 0.46f)
                lineTo(left + width * 0.97f, top + height * 0.50f)
                lineTo(left + width * 0.97f, top + height * 0.75f)
                close()
            }
            drawBodySculpting(
                bodyPath = body,
                beltStartX = left + width * 0.05f,
                beltEndX = left + width * 0.94f,
                beltY = top + height * 0.48f,
                skirtStartX = left + width * 0.04f,
                skirtEndX = left + width * 0.97f,
                skirtY = top + height * 0.72f,
                doorSeams = listOf(
                    Triple(left + width * 0.54f, top + height * 0.24f, top + height * 0.71f),
                    Triple(left + width * 0.64f, top + height * 0.26f, top + height * 0.71f)
                )
            )

            // Кассета маркизы
            drawRoundRect(
                color = Color(0xFF334155),
                topLeft = Offset(left + width * 0.08f, top + height * 0.12f),
                size = Size(width * 0.54f, height * 0.04f),
                cornerRadius = CornerRadius(3f, 3f)
            )
            // Жилые окна
            drawRoundRect(
                brush = tintedGlassBrush,
                topLeft = Offset(left + width * 0.12f, top + height * 0.22f),
                size = Size(width * 0.18f, height * 0.16f),
                cornerRadius = CornerRadius(5f, 5f)
            )
            drawRoundRect(
                color = chromeTrimColor,
                topLeft = Offset(left + width * 0.12f, top + height * 0.22f),
                size = Size(width * 0.18f, height * 0.16f),
                cornerRadius = CornerRadius(5f, 5f),
                style = Stroke(width = 1.4f)
            )
            drawRoundRect(
                brush = tintedGlassBrush,
                topLeft = Offset(left + width * 0.34f, top + height * 0.22f),
                size = Size(width * 0.17f, height * 0.16f),
                cornerRadius = CornerRadius(5f, 5f)
            )
            drawRoundRect(
                color = chromeTrimColor,
                topLeft = Offset(left + width * 0.34f, top + height * 0.22f),
                size = Size(width * 0.17f, height * 0.16f),
                cornerRadius = CornerRadius(5f, 5f),
                style = Stroke(width = 1.4f)
            )

            val cabGlass = Path().apply {
                moveTo(left + width * 0.66f, top + height * 0.45f)
                lineTo(left + width * 0.66f, top + height * 0.26f)
                lineTo(left + width * 0.72f, top + height * 0.26f)
                lineTo(left + width * 0.81f, top + height * 0.45f)
                close()
            }
            drawPath(cabGlass, brush = tintedGlassBrush)
            drawSideMirror(left + width * 0.75f, top + height * 0.43f)
            drawModernTaillight(left + width * 0.048f, top + height * 0.50f, wT = 10f, hT = 14f)
            drawModernHeadlight(left + width * 0.90f, top + height * 0.56f)

            drawWheelArchCutout(rearX, wheelY, wheelR * 1.14f)
            drawWheelArchCutout(frontX, wheelY, wheelR * 1.14f)
            drawMultiSpokeAlloyWheel(rearX, wheelY, wheelR)
            drawMultiSpokeAlloyWheel(frontX, wheelY, wheelR)
        }

        VehicleBodyType.TRACTOR_TRUCK -> {
            val wheelR = height * 0.22f
            val wheelY = top + height - wheelR
            drawHeadlightBeam(left + width * 0.96f, top + height * 0.63f, spread = 1.2f)

            // Рама и седельно-сцепное устройство
            drawRect(
                color = Color(0xFF0F172A),
                topLeft = Offset(left + width * 0.06f, top + height * 0.59f),
                size = Size(width * 0.48f, height * 0.11f)
            )
            drawRoundRect(
                color = Color(0xFF94A3B8),
                topLeft = Offset(left + width * 0.18f, top + height * 0.53f),
                size = Size(width * 0.16f, height * 0.06f),
                cornerRadius = CornerRadius(3f, 3f)
            )
            // Топливный бак
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFF8FAFC), Color(0xFF94A3B8), Color(0xFF475569)),
                    startY = top + height * 0.56f,
                    endY = top + height * 0.72f
                ),
                topLeft = Offset(left + width * 0.45f, top + height * 0.56f),
                size = Size(width * 0.18f, height * 0.15f),
                cornerRadius = CornerRadius(8f, 8f)
            )

            val cab = Path().apply {
                moveTo(left + width * 0.52f, top + height * 0.72f)
                lineTo(left + width * 0.52f, top + height * 0.06f)
                quadraticTo(left + width * 0.74f, top + height * 0.06f, left + width * 0.88f, top + height * 0.20f)
                lineTo(left + width * 0.96f, top + height * 0.54f)
                lineTo(left + width * 0.96f, top + height * 0.74f)
                close()
            }
            drawBodySculpting(
                bodyPath = cab,
                beltStartX = left + width * 0.53f,
                beltEndX = left + width * 0.94f,
                beltY = top + height * 0.47f,
                skirtStartX = left + width * 0.52f,
                skirtEndX = left + width * 0.96f,
                skirtY = top + height * 0.70f,
                doorSeams = listOf(
                    Triple(left + width * 0.66f, top + height * 0.22f, top + height * 0.69f)
                )
            )

            val cabGlass = Path().apply {
                moveTo(left + width * 0.68f, top + height * 0.44f)
                lineTo(left + width * 0.68f, top + height * 0.22f)
                lineTo(left + width * 0.85f, top + height * 0.22f)
                lineTo(left + width * 0.92f, top + height * 0.44f)
                close()
            }
            drawPath(cabGlass, brush = tintedGlassBrush)
            drawPath(cabGlass, color = chromeTrimColor, style = Stroke(width = 1.4f))

            drawSideMirror(left + width * 0.83f, top + height * 0.36f)
            drawDoorHandle(left + width * 0.70f, top + height * 0.52f)
            drawModernTaillight(left + width * 0.06f, top + height * 0.61f, wT = 11f, hT = 7f)
            drawModernHeadlight(left + width * 0.90f, top + height * 0.60f)

            drawWheelArchCutout(left + width * 0.15f, wheelY, wheelR * 1.12f)
            drawWheelArchCutout(left + width * 0.34f, wheelY, wheelR * 1.12f)
            drawWheelArchCutout(left + width * 0.83f, wheelY, wheelR * 1.14f)
            drawMultiSpokeAlloyWheel(left + width * 0.15f, wheelY, wheelR, pairs = 6)
            drawMultiSpokeAlloyWheel(left + width * 0.34f, wheelY, wheelR, pairs = 6)
            drawMultiSpokeAlloyWheel(left + width * 0.83f, wheelY, wheelR, pairs = 6)
        }

        VehicleBodyType.CARGO_TRUCK -> {
            val wheelR = height * 0.22f
            val wheelY = top + height - wheelR
            drawHeadlightBeam(left + width * 0.97f, top + height * 0.63f, spread = 1.2f)

            // Перламутровый фургон с обтекателем
            val box = Path().apply {
                moveTo(left + width * 0.04f, top + height * 0.66f)
                lineTo(left + width * 0.04f, top + height * 0.08f)
                lineTo(left + width * 0.64f, top + height * 0.08f)
                lineTo(left + width * 0.64f, top + height * 0.66f)
                close()
            }
            drawPath(box, brush = studioPaintBrush)
            drawPath(box, color = bodyRimStroke, style = Stroke(width = 1.5f))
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
                lineTo(left + width * 0.65f, top + height * 0.18f)
                lineTo(left + width * 0.84f, top + height * 0.18f)
                lineTo(left + width * 0.96f, top + height * 0.48f)
                lineTo(left + width * 0.97f, top + height * 0.72f)
                close()
            }
            drawBodySculpting(
                bodyPath = cab,
                beltStartX = left + width * 0.66f,
                beltEndX = left + width * 0.95f,
                beltY = top + height * 0.47f,
                skirtStartX = left + width * 0.65f,
                skirtEndX = left + width * 0.97f,
                skirtY = top + height * 0.68f,
                doorSeams = listOf(
                    Triple(left + width * 0.69f, top + height * 0.23f, top + height * 0.67f)
                )
            )

            val cabGlass = Path().apply {
                moveTo(left + width * 0.71f, top + height * 0.44f)
                lineTo(left + width * 0.71f, top + height * 0.23f)
                lineTo(left + width * 0.83f, top + height * 0.23f)
                lineTo(left + width * 0.92f, top + height * 0.44f)
                close()
            }
            drawPath(cabGlass, brush = tintedGlassBrush)
            drawPath(cabGlass, color = chromeTrimColor, style = Stroke(width = 1.4f))

            drawSideMirror(left + width * 0.84f, top + height * 0.36f)
            drawDoorHandle(left + width * 0.72f, top + height * 0.51f)
            drawModernTaillight(left + width * 0.045f, top + height * 0.56f, wT = 10f, hT = 10f)
            drawModernHeadlight(left + width * 0.90f, top + height * 0.58f)

            drawWheelArchCutout(left + width * 0.17f, wheelY, wheelR * 1.12f)
            drawWheelArchCutout(left + width * 0.36f, wheelY, wheelR * 1.12f)
            drawWheelArchCutout(left + width * 0.83f, wheelY, wheelR * 1.14f)
            drawMultiSpokeAlloyWheel(left + width * 0.17f, wheelY, wheelR, pairs = 6)
            drawMultiSpokeAlloyWheel(left + width * 0.36f, wheelY, wheelR, pairs = 6)
            drawMultiSpokeAlloyWheel(left + width * 0.83f, wheelY, wheelR, pairs = 6)
        }
    }
}
