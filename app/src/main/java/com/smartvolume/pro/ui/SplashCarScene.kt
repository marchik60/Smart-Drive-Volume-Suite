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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.VehicleBodyType
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

private fun androidx.compose.ui.graphics.Path.quadraticTo(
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

            // Верхний HUD с логотипом, корректным горизонтальным бейджем v. 3.0 PRO и плашкой лимитатора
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
                    // Неоновая 3D-эмблема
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

                // Информационная капсула лимитатора и статуса систем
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

                // Индикатор прогресса инициализации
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

            // Нижний телеметрический футер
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

        // 1. Ночное атмосферное небо с циановым горизонтом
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

        // Звёзды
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

        // Неоновое зарево мегаполиса у горизонта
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

        // 2. Многослойные небоскрёбы мегаполиса с светящимися окнами и неоновыми гранями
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
                // Неоновая вертикальная полоса на высотках
                if (idx % 2 == 1) {
                    drawLine(
                        color = Color(0xFF38BDF8).copy(alpha = 0.55f),
                        start = Offset(offsetX + bw * 0.16f, by + 6f),
                        end = Offset(offsetX + bw * 0.16f, horizonY - 4f),
                        strokeWidth = 2f
                    )
                }
                // Сетка тёплых и холодных окон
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

        // Эстакада на заднем плане с огнями встречного потока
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

        // 3. Мокрый скоростной автобан с перспективными бликами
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

        // Отбойник автобана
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

        // Фонарные столбы и световые конусы на мокром асфальте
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

        // Скоростная разметка полос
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

        // Нижний неоновый сплиттер-горизонт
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

        // 4. Позиционирование выбранного кузова в центре кадра
        val vehicleWidth = (w * 0.76f).coerceIn(250f, 520f)
        val vehicleHeight = vehicleWidth * 0.38f
        val bounceY = sin(suspensionPhase) * 2.4f
        val vehicleLeft = (w - vehicleWidth) * 0.45f
        val roadContactY = horizonY + (roadBottomY - horizonY) * 0.74f + bounceY
        val vehicleTop = roadContactY - vehicleHeight

        // Отражение кузова и неоновой подсветки на мокром асфальте
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF0EA5E9).copy(alpha = 0.38f),
                    Color(0xFF1D4ED8).copy(alpha = 0.14f),
                    Color.Transparent
                ),
                center = Offset(vehicleLeft + vehicleWidth * 0.50f, roadContactY + 4f),
                radius = vehicleWidth * 0.58f
            ),
            topLeft = Offset(vehicleLeft - vehicleWidth * 0.08f, roadContactY - 12f),
            size = Size(vehicleWidth * 1.16f, 32f)
        )

        // Отражение красного габарита на мокрой дороге
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFEF4444).copy(alpha = 0.32f),
                    Color.Transparent
                ),
                center = Offset(vehicleLeft + vehicleWidth * 0.08f, roadContactY + 6f),
                radius = vehicleWidth * 0.22f
            ),
            topLeft = Offset(vehicleLeft - vehicleWidth * 0.12f, roadContactY - 6f),
            size = Size(vehicleWidth * 0.40f, 22f)
        )

        // Отрисовка выбранного типа транспорта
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
    val bodyGradient = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF7DD3FC),
            Color(0xFF2563EB),
            Color(0xFF1E3A8A),
            Color(0xFF0F172A)
        ),
        startY = top,
        endY = top + height
    )
    val glassGradient = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF020617),
            Color(0xFF0F294A),
            Color(0xFF1E3A8A).copy(alpha = 0.75f)
        ),
        startY = top,
        endY = top + height * 0.6f
    )
    val outlineColor = Color(0xFF93C5FD).copy(alpha = 0.85f)

    fun drawHeadlightBeam(originX: Float, originY: Float, spread: Float = 1.0f) {
        val beamEnd = (originX + canvasWidth * 0.55f).coerceAtLeast(left + width * 1.45f)
        val beam = Path().apply {
            moveTo(originX, originY - 5f)
            lineTo(beamEnd, originY - 26f * spread)
            lineTo(beamEnd, originY + 34f * spread)
            lineTo(originX, originY + 7f)
            close()
        }
        drawPath(
            path = beam,
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFFE0F2FE).copy(alpha = 0.58f),
                    Color(0xFF38BDF8).copy(alpha = 0.22f),
                    Color.Transparent
                ),
                startX = originX,
                endX = beamEnd
            )
        )
        // LED-линза фары
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(originX - 10f, originY - 4f),
            size = Size(12f, 6.5f),
            cornerRadius = CornerRadius(3f, 3f)
        )
    }

    fun drawTaillight(x: Float, y: Float, wRect: Float = 14f, hRect: Float = 6f) {
        drawRoundRect(
            color = Color(0xFFEF4444),
            topLeft = Offset(x, y),
            size = Size(wRect, hRect),
            cornerRadius = CornerRadius(3f, 3f)
        )
        drawCircle(
            color = Color(0xFFF87171).copy(alpha = 0.45f),
            radius = wRect * 1.1f,
            center = Offset(x + wRect * 0.5f, y + hRect * 0.5f)
        )
    }

    fun drawSportWheel(cx: Float, cy: Float, radius: Float, spokes: Int = 5) {
        // Шина
        drawCircle(color = Color(0xFF060A12), radius = radius, center = Offset(cx, cy))
        drawCircle(
            color = Color(0xFF334155),
            radius = radius - 1.5f,
            center = Offset(cx, cy),
            style = Stroke(width = 2.2f)
        )
        // Кованый обод
        val rimR = radius * 0.68f
        drawCircle(color = Color(0xFF0F172A), radius = rimR, center = Offset(cx, cy))
        drawCircle(
            color = Color(0xFF7DD3FC),
            radius = rimR,
            center = Offset(cx, cy),
            style = Stroke(width = 2.2f)
        )
        // Спицы
        rotate(degrees = wheelRotation, pivot = Offset(cx, cy)) {
            for (s in 0 until spokes) {
                rotate(degrees = s * (360f / spokes), pivot = Offset(cx, cy)) {
                    drawLine(
                        color = Color(0xFFCBD5E1),
                        start = Offset(cx, cy),
                        end = Offset(cx, cy - rimR + 1.5f),
                        strokeWidth = 2.1f,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
        // Тормозной суппорт и ступица
        drawCircle(color = Color(0xFFEF4444), radius = rimR * 0.28f, center = Offset(cx - rimR * 0.25f, cy - rimR * 0.2f))
        drawCircle(color = Color(0xFF38BDF8), radius = rimR * 0.22f, center = Offset(cx, cy))
    }

    when (bodyType) {
        VehicleBodyType.MOTORCYCLE -> {
            val mLeft = left + width * 0.22f
            val mW = width * 0.56f
            val wheelR = height * 0.24f
            val rearX = mLeft + mW * 0.20f
            val frontX = mLeft + mW * 0.80f
            val wheelY = top + height - wheelR

            drawHeadlightBeam(mLeft + mW * 0.84f, top + height * 0.44f, spread = 0.85f)

            // Передняя телескопическая вилка
            drawLine(
                color = Color(0xFF94A3B8),
                start = Offset(mLeft + mW * 0.68f, top + height * 0.36f),
                end = Offset(frontX, wheelY),
                strokeWidth = 4.5f,
                cap = StrokeCap.Round
            )
            // Задний маятник и выхлопная труба
            drawLine(
                color = Color(0xFF475569),
                start = Offset(mLeft + mW * 0.42f, top + height * 0.68f),
                end = Offset(rearX, wheelY),
                strokeWidth = 5f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFFCBD5E1),
                start = Offset(mLeft + mW * 0.46f, top + height * 0.72f),
                end = Offset(mLeft + mW * 0.14f, top + height * 0.62f),
                strokeWidth = 5.5f,
                cap = StrokeCap.Round
            )

            // Обтекатель спортбайка
            val fairing = Path().apply {
                moveTo(mLeft + mW * 0.14f, top + height * 0.46f)
                lineTo(mLeft + mW * 0.36f, top + height * 0.52f)
                quadraticTo(mLeft + mW * 0.52f, top + height * 0.36f, mLeft + mW * 0.66f, top + height * 0.36f)
                lineTo(mLeft + mW * 0.84f, top + height * 0.44f)
                lineTo(mLeft + mW * 0.74f, top + height * 0.66f)
                lineTo(mLeft + mW * 0.44f, top + height * 0.70f)
                lineTo(mLeft + mW * 0.32f, top + height * 0.56f)
                close()
            }
            drawPath(fairing, brush = bodyGradient)
            drawPath(fairing, color = outlineColor, style = Stroke(width = 1.6f))

            // Ветровой щиток
            val visor = Path().apply {
                moveTo(mLeft + mW * 0.64f, top + height * 0.36f)
                lineTo(mLeft + mW * 0.74f, top + height * 0.24f)
                lineTo(mLeft + mW * 0.80f, top + height * 0.38f)
                close()
            }
            drawPath(visor, brush = glassGradient)

            // Силуэт пилота в шлеме
            drawCircle(
                color = Color(0xFF0F172A),
                radius = height * 0.11f,
                center = Offset(mLeft + mW * 0.54f, top + height * 0.20f)
            )
            drawArc(
                color = Color(0xFF38BDF8),
                startAngle = -35f,
                sweepAngle = 75f,
                useCenter = false,
                topLeft = Offset(mLeft + mW * 0.45f, top + height * 0.11f),
                size = Size(height * 0.18f, height * 0.18f),
                style = Stroke(width = 2.5f)
            )

            drawTaillight(mLeft + mW * 0.13f, top + height * 0.45f, wRect = 9f, hRect = 4.5f)
            drawSportWheel(rearX, wheelY, wheelR, spokes = 6)
            drawSportWheel(frontX, wheelY, wheelR, spokes = 6)
        }

        VehicleBodyType.SEDAN -> {
            val wheelR = height * 0.21f
            val wheelY = top + height - wheelR
            drawHeadlightBeam(left + width * 0.96f, top + height * 0.64f)

            val body = Path().apply {
                moveTo(left + width * 0.04f, top + height * 0.74f)
                lineTo(left + width * 0.06f, top + height * 0.52f)
                lineTo(left + width * 0.18f, top + height * 0.48f)
                quadraticTo(left + width * 0.34f, top + height * 0.22f, left + width * 0.54f, top + height * 0.22f)
                lineTo(left + width * 0.72f, top + height * 0.48f)
                quadraticTo(left + width * 0.92f, top + height * 0.50f, left + width * 0.97f, top + height * 0.62f)
                lineTo(left + width * 0.96f, top + height * 0.78f)
                lineTo(left + width * 0.05f, top + height * 0.78f)
                close()
            }
            drawPath(body, brush = bodyGradient)
            drawPath(body, color = outlineColor, style = Stroke(width = 1.6f))

            val glass = Path().apply {
                moveTo(left + width * 0.22f, top + height * 0.47f)
                quadraticTo(left + width * 0.36f, top + height * 0.27f, left + width * 0.53f, top + height * 0.27f)
                lineTo(left + width * 0.69f, top + height * 0.47f)
                close()
            }
            drawPath(glass, brush = glassGradient)
            drawLine(
                color = Color(0xFF38BDF8).copy(alpha = 0.5f),
                start = Offset(left + width * 0.46f, top + height * 0.27f),
                end = Offset(left + width * 0.46f, top + height * 0.47f),
                strokeWidth = 2f
            )
            drawTaillight(left + width * 0.045f, top + height * 0.52f)
            drawSportWheel(left + width * 0.22f, wheelY, wheelR)
            drawSportWheel(left + width * 0.79f, wheelY, wheelR)
        }

        VehicleBodyType.COUPE -> {
            val wheelR = height * 0.22f
            val wheelY = top + height - wheelR
            drawHeadlightBeam(left + width * 0.97f, top + height * 0.66f, spread = 1.1f)

            // Карбоновый спойлер
            val wing = Path().apply {
                moveTo(left + width * 0.04f, top + height * 0.44f)
                lineTo(left + width * 0.12f, top + height * 0.44f)
                lineTo(left + width * 0.10f, top + height * 0.52f)
                close()
            }
            drawPath(wing, color = Color(0xFF38BDF8))

            val body = Path().apply {
                moveTo(left + width * 0.04f, top + height * 0.76f)
                lineTo(left + width * 0.07f, top + height * 0.50f)
                quadraticTo(left + width * 0.32f, top + height * 0.21f, left + width * 0.54f, top + height * 0.23f)
                lineTo(left + width * 0.74f, top + height * 0.49f)
                quadraticTo(left + width * 0.93f, top + height * 0.51f, left + width * 0.98f, top + height * 0.66f)
                lineTo(left + width * 0.96f, top + height * 0.80f)
                lineTo(left + width * 0.05f, top + height * 0.80f)
                close()
            }
            drawPath(body, brush = bodyGradient)
            drawPath(body, color = outlineColor, style = Stroke(width = 1.7f))

            val glass = Path().apply {
                moveTo(left + width * 0.19f, top + height * 0.48f)
                quadraticTo(left + width * 0.35f, top + height * 0.26f, left + width * 0.53f, top + height * 0.27f)
                lineTo(left + width * 0.70f, top + height * 0.48f)
                close()
            }
            drawPath(glass, brush = glassGradient)
            drawTaillight(left + width * 0.05f, top + height * 0.53f, wRect = 16f)
            drawSportWheel(left + width * 0.22f, wheelY, wheelR, spokes = 6)
            drawSportWheel(left + width * 0.80f, wheelY, wheelR, spokes = 6)
        }

        VehicleBodyType.HATCHBACK_5D -> {
            val wheelR = height * 0.21f
            val wheelY = top + height - wheelR
            drawHeadlightBeam(left + width * 0.95f, top + height * 0.64f)

            val body = Path().apply {
                moveTo(left + width * 0.08f, top + height * 0.76f)
                lineTo(left + width * 0.12f, top + height * 0.28f)
                quadraticTo(left + width * 0.32f, top + height * 0.20f, left + width * 0.54f, top + height * 0.22f)
                lineTo(left + width * 0.72f, top + height * 0.48f)
                quadraticTo(left + width * 0.91f, top + height * 0.50f, left + width * 0.96f, top + height * 0.63f)
                lineTo(left + width * 0.95f, top + height * 0.78f)
                lineTo(left + width * 0.09f, top + height * 0.78f)
                close()
            }
            drawPath(body, brush = bodyGradient)
            drawPath(body, color = outlineColor, style = Stroke(width = 1.6f))

            val glass = Path().apply {
                moveTo(left + width * 0.16f, top + height * 0.46f)
                lineTo(left + width * 0.18f, top + height * 0.28f)
                lineTo(left + width * 0.52f, top + height * 0.27f)
                lineTo(left + width * 0.68f, top + height * 0.46f)
                close()
            }
            drawPath(glass, brush = glassGradient)
            drawLine(
                color = Color(0xFF38BDF8).copy(alpha = 0.55f),
                start = Offset(left + width * 0.42f, top + height * 0.27f),
                end = Offset(left + width * 0.42f, top + height * 0.46f),
                strokeWidth = 2f
            )
            drawTaillight(left + width * 0.09f, top + height * 0.44f, wRect = 11f, hRect = 9f)
            drawSportWheel(left + width * 0.24f, wheelY, wheelR)
            drawSportWheel(left + width * 0.78f, wheelY, wheelR)
        }

        VehicleBodyType.HATCHBACK_3D -> {
            val wheelR = height * 0.22f
            val wheelY = top + height - wheelR
            drawHeadlightBeam(left + width * 0.95f, top + height * 0.64f)

            val body = Path().apply {
                moveTo(left + width * 0.10f, top + height * 0.76f)
                lineTo(left + width * 0.15f, top + height * 0.27f)
                quadraticTo(left + width * 0.35f, top + height * 0.20f, left + width * 0.56f, top + height * 0.22f)
                lineTo(left + width * 0.74f, top + height * 0.48f)
                quadraticTo(left + width * 0.92f, top + height * 0.50f, left + width * 0.96f, top + height * 0.64f)
                lineTo(left + width * 0.95f, top + height * 0.79f)
                lineTo(left + width * 0.11f, top + height * 0.79f)
                close()
            }
            drawPath(body, brush = bodyGradient)
            drawPath(body, color = outlineColor, style = Stroke(width = 1.6f))

            // Длинная дверь купе-хэтчбека со сдвинутой назад стойкой B
            val glass = Path().apply {
                moveTo(left + width * 0.19f, top + height * 0.46f)
                lineTo(left + width * 0.21f, top + height * 0.28f)
                lineTo(left + width * 0.54f, top + height * 0.27f)
                lineTo(left + width * 0.70f, top + height * 0.46f)
                close()
            }
            drawPath(glass, brush = glassGradient)
            drawLine(
                color = Color(0xFF38BDF8).copy(alpha = 0.65f),
                start = Offset(left + width * 0.34f, top + height * 0.28f),
                end = Offset(left + width * 0.32f, top + height * 0.46f),
                strokeWidth = 2.4f
            )
            drawTaillight(left + width * 0.11f, top + height * 0.45f, wRect = 11f, hRect = 8f)
            drawSportWheel(left + width * 0.25f, wheelY, wheelR, spokes = 6)
            drawSportWheel(left + width * 0.78f, wheelY, wheelR, spokes = 6)
        }

        VehicleBodyType.WAGON -> {
            val wheelR = height * 0.21f
            val wheelY = top + height - wheelR
            drawHeadlightBeam(left + width * 0.96f, top + height * 0.64f)

            // Рейлинги на крыше
            drawLine(
                color = Color(0xFF7DD3FC),
                start = Offset(left + width * 0.12f, top + height * 0.20f),
                end = Offset(left + width * 0.54f, top + height * 0.20f),
                strokeWidth = 2.2f,
                cap = StrokeCap.Round
            )

            val body = Path().apply {
                moveTo(left + width * 0.04f, top + height * 0.76f)
                lineTo(left + width * 0.07f, top + height * 0.26f)
                lineTo(left + width * 0.56f, top + height * 0.22f)
                lineTo(left + width * 0.73f, top + height * 0.48f)
                quadraticTo(left + width * 0.92f, top + height * 0.50f, left + width * 0.97f, top + height * 0.63f)
                lineTo(left + width * 0.96f, top + height * 0.78f)
                lineTo(left + width * 0.05f, top + height * 0.78f)
                close()
            }
            drawPath(body, brush = bodyGradient)
            drawPath(body, color = outlineColor, style = Stroke(width = 1.6f))

            val glass = Path().apply {
                moveTo(left + width * 0.10f, top + height * 0.46f)
                lineTo(left + width * 0.12f, top + height * 0.27f)
                lineTo(left + width * 0.54f, top + height * 0.27f)
                lineTo(left + width * 0.69f, top + height * 0.46f)
                close()
            }
            drawPath(glass, brush = glassGradient)
            drawLine(
                color = Color(0xFF38BDF8).copy(alpha = 0.5f),
                start = Offset(left + width * 0.30f, top + height * 0.27f),
                end = Offset(left + width * 0.30f, top + height * 0.46f),
                strokeWidth = 2f
            )
            drawLine(
                color = Color(0xFF38BDF8).copy(alpha = 0.5f),
                start = Offset(left + width * 0.49f, top + height * 0.27f),
                end = Offset(left + width * 0.49f, top + height * 0.46f),
                strokeWidth = 2f
            )
            drawTaillight(left + width * 0.045f, top + height * 0.44f, wRect = 11f, hRect = 9f)
            drawSportWheel(left + width * 0.21f, wheelY, wheelR)
            drawSportWheel(left + width * 0.80f, wheelY, wheelR)
        }

        VehicleBodyType.CROSSOVER -> {
            val wheelR = height * 0.23f
            val wheelY = top + height - wheelR
            drawHeadlightBeam(left + width * 0.96f, top + height * 0.60f)

            val body = Path().apply {
                moveTo(left + width * 0.06f, top + height * 0.72f)
                lineTo(left + width * 0.10f, top + height * 0.23f)
                quadraticTo(left + width * 0.32f, top + height * 0.16f, left + width * 0.56f, top + height * 0.18f)
                lineTo(left + width * 0.73f, top + height * 0.44f)
                quadraticTo(left + width * 0.92f, top + height * 0.46f, left + width * 0.97f, top + height * 0.58f)
                lineTo(left + width * 0.95f, top + height * 0.74f)
                lineTo(left + width * 0.07f, top + height * 0.74f)
                close()
            }
            drawPath(body, brush = bodyGradient)
            drawPath(body, color = outlineColor, style = Stroke(width = 1.6f))

            // Защитный чёрный пластиковый обвес порога
            drawRoundRect(
                color = Color(0xFF090F1D),
                topLeft = Offset(left + width * 0.08f, top + height * 0.70f),
                size = Size(width * 0.86f, height * 0.06f),
                cornerRadius = CornerRadius(4f, 4f)
            )

            val glass = Path().apply {
                moveTo(left + width * 0.14f, top + height * 0.42f)
                lineTo(left + width * 0.16f, top + height * 0.23f)
                lineTo(left + width * 0.54f, top + height * 0.23f)
                lineTo(left + width * 0.69f, top + height * 0.42f)
                close()
            }
            drawPath(glass, brush = glassGradient)
            drawTaillight(left + width * 0.07f, top + height * 0.42f, wRect = 13f, hRect = 7f)
            drawSportWheel(left + width * 0.23f, wheelY, wheelR)
            drawSportWheel(left + width * 0.79f, wheelY, wheelR)
        }

        VehicleBodyType.SUV -> {
            val wheelR = height * 0.25f
            val wheelY = top + height - wheelR
            drawHeadlightBeam(left + width * 0.96f, top + height * 0.56f, spread = 1.15f)

            // Запасное колесо на задней двери
            drawRoundRect(
                color = Color(0xFF0F172A),
                topLeft = Offset(left + width * 0.01f, top + height * 0.28f),
                size = Size(width * 0.055f, height * 0.34f),
                cornerRadius = CornerRadius(6f, 6f)
            )

            // Экспедиционные рейлинги
            drawLine(
                color = Color(0xFF7DD3FC),
                start = Offset(left + width * 0.10f, top + height * 0.12f),
                end = Offset(left + width * 0.56f, top + height * 0.12f),
                strokeWidth = 2.6f,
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
            drawPath(body, brush = bodyGradient)
            drawPath(body, color = outlineColor, style = Stroke(width = 1.8f))

            val glass = Path().apply {
                moveTo(left + width * 0.12f, top + height * 0.39f)
                lineTo(left + width * 0.13f, top + height * 0.19f)
                lineTo(left + width * 0.55f, top + height * 0.19f)
                lineTo(left + width * 0.67f, top + height * 0.39f)
                close()
            }
            drawPath(glass, brush = glassGradient)
            drawTaillight(left + width * 0.065f, top + height * 0.40f, wRect = 10f, hRect = 12f)
            drawSportWheel(left + width * 0.23f, wheelY, wheelR, spokes = 6)
            drawSportWheel(left + width * 0.80f, wheelY, wheelR, spokes = 6)
        }

        VehicleBodyType.PICKUP -> {
            val wheelR = height * 0.24f
            val wheelY = top + height - wheelR
            drawHeadlightBeam(left + width * 0.97f, top + height * 0.56f, spread = 1.1f)

            // Силовая дуга в кузове
            drawLine(
                color = Color(0xFF7DD3FC),
                start = Offset(left + width * 0.36f, top + height * 0.18f),
                end = Offset(left + width * 0.24f, top + height * 0.42f),
                strokeWidth = 3.5f,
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
            drawPath(body, brush = bodyGradient)
            drawPath(body, color = outlineColor, style = Stroke(width = 1.7f))

            val glass = Path().apply {
                moveTo(left + width * 0.41f, top + height * 0.40f)
                lineTo(left + width * 0.41f, top + height * 0.20f)
                lineTo(left + width * 0.60f, top + height * 0.20f)
                lineTo(left + width * 0.70f, top + height * 0.40f)
                close()
            }
            drawPath(glass, brush = glassGradient)
            drawTaillight(left + width * 0.045f, top + height * 0.44f, wRect = 9f, hRect = 12f)
            drawSportWheel(left + width * 0.21f, wheelY, wheelR, spokes = 6)
            drawSportWheel(left + width * 0.81f, wheelY, wheelR, spokes = 6)
        }

        VehicleBodyType.MINIVAN -> {
            val wheelR = height * 0.21f
            val wheelY = top + height - wheelR
            drawHeadlightBeam(left + width * 0.96f, top + height * 0.62f)

            val body = Path().apply {
                moveTo(left + width * 0.05f, top + height * 0.76f)
                lineTo(left + width * 0.07f, top + height * 0.20f)
                quadraticTo(left + width * 0.35f, top + height * 0.14f, left + width * 0.64f, top + height * 0.17f)
                lineTo(left + width * 0.85f, top + height * 0.45f)
                quadraticTo(left + width * 0.95f, top + height * 0.49f, left + width * 0.97f, top + height * 0.62f)
                lineTo(left + width * 0.96f, top + height * 0.78f)
                close()
            }
            drawPath(body, brush = bodyGradient)
            drawPath(body, color = outlineColor, style = Stroke(width = 1.6f))

            val glass = Path().apply {
                moveTo(left + width * 0.11f, top + height * 0.44f)
                lineTo(left + width * 0.12f, top + height * 0.21f)
                lineTo(left + width * 0.62f, top + height * 0.21f)
                lineTo(left + width * 0.80f, top + height * 0.44f)
                close()
            }
            drawPath(glass, brush = glassGradient)
            // Направляющая сдвижной двери
            drawLine(
                color = Color(0xFF38BDF8).copy(alpha = 0.6f),
                start = Offset(left + width * 0.12f, top + height * 0.48f),
                end = Offset(left + width * 0.46f, top + height * 0.48f),
                strokeWidth = 2f
            )
            drawTaillight(left + width * 0.055f, top + height * 0.42f, wRect = 10f, hRect = 14f)
            drawSportWheel(left + width * 0.22f, wheelY, wheelR)
            drawSportWheel(left + width * 0.80f, wheelY, wheelR)
        }

        VehicleBodyType.CAMPER -> {
            val wheelR = height * 0.21f
            val wheelY = top + height - wheelR
            drawHeadlightBeam(left + width * 0.97f, top + height * 0.62f, spread = 1.1f)

            // Жилой модуль с альковом над кабиной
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
            drawPath(body, brush = bodyGradient)
            drawPath(body, color = outlineColor, style = Stroke(width = 1.7f))

            // Маркиза и жилые окна кемпера
            drawLine(
                color = Color(0xFF34D399),
                start = Offset(left + width * 0.08f, top + height * 0.14f),
                end = Offset(left + width * 0.64f, top + height * 0.14f),
                strokeWidth = 3f,
                cap = StrokeCap.Round
            )
            drawRoundRect(
                brush = glassGradient,
                topLeft = Offset(left + width * 0.12f, top + height * 0.22f),
                size = Size(width * 0.18f, height * 0.16f),
                cornerRadius = CornerRadius(4f, 4f)
            )
            drawRoundRect(
                brush = glassGradient,
                topLeft = Offset(left + width * 0.36f, top + height * 0.22f),
                size = Size(width * 0.18f, height * 0.16f),
                cornerRadius = CornerRadius(4f, 4f)
            )
            // Лобовое стекло кабины
            val cabGlass = Path().apply {
                moveTo(left + width * 0.66f, top + height * 0.45f)
                lineTo(left + width * 0.66f, top + height * 0.26f)
                lineTo(left + width * 0.72f, top + height * 0.26f)
                lineTo(left + width * 0.81f, top + height * 0.45f)
                close()
            }
            drawPath(cabGlass, brush = glassGradient)
            drawTaillight(left + width * 0.045f, top + height * 0.50f, wRect = 9f, hRect = 14f)
            drawSportWheel(left + width * 0.22f, wheelY, wheelR)
            drawSportWheel(left + width * 0.81f, wheelY, wheelR)
        }

        VehicleBodyType.TRACTOR_TRUCK -> {
            val wheelR = height * 0.22f
            val wheelY = top + height - wheelR
            drawHeadlightBeam(left + width * 0.96f, top + height * 0.64f, spread = 1.2f)

            // Седло тягача на раме
            drawRect(
                color = Color(0xFF0F172A),
                topLeft = Offset(left + width * 0.06f, top + height * 0.60f),
                size = Size(width * 0.48f, height * 0.10f)
            )
            drawRoundRect(
                color = Color(0xFF38BDF8),
                topLeft = Offset(left + width * 0.18f, top + height * 0.54f),
                size = Size(width * 0.16f, height * 0.06f),
                cornerRadius = CornerRadius(3f, 3f)
            )

            // Высокая кабина магистрального тягача с аэродинамическим обтекателем
            val cab = Path().apply {
                moveTo(left + width * 0.52f, top + height * 0.72f)
                lineTo(left + width * 0.52f, top + height * 0.06f)
                quadraticTo(left + width * 0.74f, top + height * 0.06f, left + width * 0.88f, top + height * 0.20f)
                lineTo(left + width * 0.96f, top + height * 0.54f)
                lineTo(left + width * 0.96f, top + height * 0.74f)
                close()
            }
            drawPath(cab, brush = bodyGradient)
            drawPath(cab, color = outlineColor, style = Stroke(width = 1.8f))

            val cabGlass = Path().apply {
                moveTo(left + width * 0.68f, top + height * 0.44f)
                lineTo(left + width * 0.68f, top + height * 0.22f)
                lineTo(left + width * 0.85f, top + height * 0.22f)
                lineTo(left + width * 0.92f, top + height * 0.44f)
                close()
            }
            drawPath(cabGlass, brush = glassGradient)
            drawTaillight(left + width * 0.06f, top + height * 0.62f, wRect = 10f, hRect = 7f)

            // 3 оси тягача (задняя тележка + передняя управляемая)
            drawSportWheel(left + width * 0.15f, wheelY, wheelR, spokes = 6)
            drawSportWheel(left + width * 0.34f, wheelY, wheelR, spokes = 6)
            drawSportWheel(left + width * 0.83f, wheelY, wheelR, spokes = 6)
        }

        VehicleBodyType.CARGO_TRUCK -> {
            val wheelR = height * 0.22f
            val wheelY = top + height - wheelR
            drawHeadlightBeam(left + width * 0.97f, top + height * 0.64f, spread = 1.2f)

            // Изотермический / промтоварный фургон
            val box = Path().apply {
                moveTo(left + width * 0.04f, top + height * 0.66f)
                lineTo(left + width * 0.04f, top + height * 0.08f)
                lineTo(left + width * 0.64f, top + height * 0.08f)
                lineTo(left + width * 0.64f, top + height * 0.66f)
                close()
            }
            drawPath(
                path = box,
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF1E3A8A), Color(0xFF0F172A)),
                    startY = top + height * 0.08f,
                    endY = top + height * 0.66f
                )
            )
            drawPath(box, color = outlineColor, style = Stroke(width = 1.6f))
            // Рёбра жёсткости фургона
            for (rib in 1..4) {
                val rx = left + width * (0.04f + rib * 0.12f)
                drawLine(
                    color = Color(0xFF38BDF8).copy(alpha = 0.28f),
                    start = Offset(rx, top + height * 0.11f),
                    end = Offset(rx, top + height * 0.63f),
                    strokeWidth = 1.5f
                )
            }

            // Кабина грузовика
            val cab = Path().apply {
                moveTo(left + width * 0.65f, top + height * 0.72f)
                lineTo(left + width * 0.65f, top + height * 0.18f)
                lineTo(left + width * 0.84f, top + height * 0.18f)
                lineTo(left + width * 0.96f, top + height * 0.48f)
                lineTo(left + width * 0.97f, top + height * 0.72f)
                close()
            }
            drawPath(cab, brush = bodyGradient)
            drawPath(cab, color = outlineColor, style = Stroke(width = 1.7f))

            val cabGlass = Path().apply {
                moveTo(left + width * 0.71f, top + height * 0.44f)
                lineTo(left + width * 0.71f, top + height * 0.23f)
                lineTo(left + width * 0.83f, top + height * 0.23f)
                lineTo(left + width * 0.92f, top + height * 0.44f)
                close()
            }
            drawPath(cabGlass, brush = glassGradient)
            drawTaillight(left + width * 0.045f, top + height * 0.56f, wRect = 9f, hRect = 10f)

            drawSportWheel(left + width * 0.17f, wheelY, wheelR, spokes = 6)
            drawSportWheel(left + width * 0.36f, wheelY, wheelR, spokes = 6)
            drawSportWheel(left + width * 0.83f, wheelY, wheelR, spokes = 6)
        }
    }
}
