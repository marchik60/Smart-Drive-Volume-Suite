package com.smartvolume.pro.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.data.AppStrings
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    var startExit by remember { mutableStateOf(false) }

    val screenAlpha by animateFloatAsState(
        targetValue = if (startExit) 0f else 1f,
        animationSpec = tween(durationMillis = 450),
        label = "splash_fade"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "laser_scan")
    val laserProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "laser_pos"
    )

    val titleAlpha by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(durationMillis = 900, delayMillis = 250),
        label = "title_alpha"
    )

    LaunchedEffect(Unit) {
        delay(2700L)
        startExit = true
        delay(450L)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .alpha(screenAlpha)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF030712),
                        Color(0xFF0A1229),
                        Color(0xFF070B14)
                    )
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val horizonY = h * 0.56f

            // 1. Свечение неба над ночным городом на горизонте
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFF1D4ED8).copy(alpha = 0.22f),
                        Color(0xFF06B6D4).copy(alpha = 0.28f)
                    ),
                    startY = horizonY - h * 0.25f,
                    endY = horizonY
                ),
                topLeft = Offset(0f, horizonY - h * 0.25f),
                size = Size(w, h * 0.25f)
            )

            // 2. Панорама города на горизонте (небоскрёбы и огни окон)
            val buildings = listOf(
                floatArrayOf(0.02f, 0.14f, 0.06f),
                floatArrayOf(0.09f, 0.21f, 0.07f),
                floatArrayOf(0.17f, 0.12f, 0.05f),
                floatArrayOf(0.24f, 0.25f, 0.08f),
                floatArrayOf(0.34f, 0.17f, 0.06f),
                floatArrayOf(0.42f, 0.28f, 0.09f),
                floatArrayOf(0.53f, 0.19f, 0.07f),
                floatArrayOf(0.62f, 0.24f, 0.08f),
                floatArrayOf(0.72f, 0.15f, 0.06f),
                floatArrayOf(0.80f, 0.22f, 0.08f),
                floatArrayOf(0.90f, 0.13f, 0.07f)
            )

            buildings.forEachIndexed { idx, b ->
                val bx = w * b[0]
                val bh = h * b[1]
                val bw = w * b[2]
                val by = horizonY - bh

                drawRect(
                    color = Color(0xFF0F172A),
                    topLeft = Offset(bx, by),
                    size = Size(bw, bh)
                )
                drawRect(
                    color = Color(0xFF38BDF8).copy(alpha = 0.22f),
                    topLeft = Offset(bx, by),
                    size = Size(bw, bh),
                    style = Stroke(width = 1.5f)
                )

                // Окна небоскрёбов
                val cols = 3
                val rows = (bh / 26f).toInt().coerceAtLeast(2)
                val winW = bw / (cols * 2.2f)
                val winH = 6f
                for (r in 1 until rows) {
                    for (c in 0 until cols) {
                        if ((r + c + idx) % 3 != 0) {
                            val wx = bx + (c + 0.5f) * (bw / cols) - winW / 2f
                            val wy = by + r * (bh / rows)
                            drawRect(
                                color = if ((r + idx) % 4 == 0) Color(0xFF38BDF8).copy(alpha = 0.65f)
                                else Color(0xFFFDE047).copy(alpha = 0.45f),
                                topLeft = Offset(wx, wy),
                                size = Size(winW, winH)
                            )
                        }
                    }
                }
            }

            // Линия горизонта
            drawLine(
                color = Color(0xFF38BDF8).copy(alpha = 0.5f),
                start = Offset(0f, horizonY),
                end = Offset(w, horizonY),
                strokeWidth = 2f
            )

            // 3. Перспектива ночной дороги и цифровая сетка
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF090D16), Color(0xFF04070D)),
                    startY = horizonY,
                    endY = h
                ),
                topLeft = Offset(0f, horizonY),
                size = Size(w, h - horizonY)
            )

            // Перспективные полосы трассы
            val roadCenterX = w * 0.5f
            drawLine(
                color = Color(0xFF38BDF8).copy(alpha = 0.25f),
                start = Offset(roadCenterX - w * 0.08f, horizonY),
                end = Offset(w * 0.05f, h),
                strokeWidth = 2f
            )
            drawLine(
                color = Color(0xFF38BDF8).copy(alpha = 0.25f),
                start = Offset(roadCenterX + w * 0.08f, horizonY),
                end = Offset(w * 0.95f, h),
                strokeWidth = 2f
            )

            // 4. Силуэты людей на набережной / обочине у авто
            val personBaseScale = (h / 900f).coerceIn(0.75f, 1.35f)
            fun drawPersonSilhouette(px: Float, footY: Float, scaleMult: Float) {
                val scale = personBaseScale * scaleMult
                val headR = 7f * scale
                val bodyH = 26f * scale
                val legH = 24f * scale
                val bodyTopY = footY - legH - bodyH

                // Голова
                drawCircle(
                    color = Color(0xFF1E293B),
                    radius = headR,
                    center = Offset(px, bodyTopY - headR - 2f * scale)
                )
                drawCircle(
                    color = Color(0xFF38BDF8).copy(alpha = 0.55f),
                    radius = headR,
                    center = Offset(px, bodyTopY - headR - 2f * scale),
                    style = Stroke(width = 1.5f)
                )
                // Торс
                drawRoundRect(
                    color = Color(0xFF1E293B),
                    topLeft = Offset(px - 8f * scale, bodyTopY),
                    size = Size(16f * scale, bodyH),
                    cornerRadius = CornerRadius(6f * scale, 6f * scale)
                )
                // Ноги
                drawLine(
                    color = Color(0xFF1E293B),
                    start = Offset(px - 3.5f * scale, bodyTopY + bodyH),
                    end = Offset(px - 5f * scale, footY),
                    strokeWidth = 4.5f * scale,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color(0xFF1E293B),
                    start = Offset(px + 3.5f * scale, bodyTopY + bodyH),
                    end = Offset(px + 5f * scale, footY),
                    strokeWidth = 4.5f * scale,
                    cap = StrokeCap.Round
                )
            }

            // Пара людей слева и человек у автомобиля справа
            drawPersonSilhouette(w * 0.16f, horizonY + h * 0.14f, 0.95f)
            drawPersonSilhouette(w * 0.21f, horizonY + h * 0.145f, 0.88f)
            drawPersonSilhouette(w * 0.84f, horizonY + h * 0.16f, 1.05f)

            // 5. Силуэт автомобиля по центру трассы (адаптивный масштаб для смартфонов и 2K-магнитол)
            val carCenterX = w * 0.52f
            val carBottomY = horizonY + h * 0.21f
            val carW = (w * 0.46f).coerceAtMost(h * 0.78f)
            val carH = carW * 0.30f
            val carLeft = carCenterX - carW / 2f
            val carTop = carBottomY - carH

            // Тень под авто
            drawOval(
                color = Color.Black.copy(alpha = 0.75f),
                topLeft = Offset(carLeft - 14f, carBottomY - 10f),
                size = Size(carW + 28f, 22f)
            )

            // Контур кузова (седан / кроссовер обтекаемого профиля)
            val bodyPath = Path().apply {
                moveTo(carLeft + carW * 0.04f, carBottomY - carH * 0.22f)
                lineTo(carLeft + carW * 0.06f, carTop + carH * 0.48f)
                lineTo(carLeft + carW * 0.26f, carTop + carH * 0.42f)
                lineTo(carLeft + carW * 0.42f, carTop + carH * 0.08f)
                lineTo(carLeft + carW * 0.72f, carTop + carH * 0.08f)
                lineTo(carLeft + carW * 0.88f, carTop + carH * 0.44f)
                lineTo(carLeft + carW * 0.97f, carTop + carH * 0.52f)
                lineTo(carLeft + carW * 0.97f, carBottomY - carH * 0.22f)
                close()
            }
            drawPath(bodyPath, color = Color(0xFF0F172A))
            drawPath(
                bodyPath,
                color = Color(0xFF38BDF8).copy(alpha = 0.85f),
                style = Stroke(width = 3f)
            )

            // Остекление салона
            val cabinPath = Path().apply {
                moveTo(carLeft + carW * 0.31f, carTop + carH * 0.40f)
                lineTo(carLeft + carW * 0.44f, carTop + carH * 0.14f)
                lineTo(carLeft + carW * 0.69f, carTop + carH * 0.14f)
                lineTo(carLeft + carW * 0.82f, carTop + carH * 0.40f)
                close()
            }
            drawPath(cabinPath, color = Color(0xFF1E293B))

            // Передняя LED-фара и задний габарит
            drawCircle(
                color = Color(0xFF38BDF8),
                radius = 7f,
                center = Offset(carLeft + carW * 0.94f, carTop + carH * 0.58f)
            )
            drawCircle(
                color = Color(0xFFEF4444),
                radius = 6f,
                center = Offset(carLeft + carW * 0.07f, carTop + carH * 0.56f)
            )

            // Колёса с неоновым ободом
            val wheelR = carH * 0.27f
            val wheel1 = Offset(carLeft + carW * 0.24f, carBottomY - wheelR * 0.75f)
            val wheel2 = Offset(carLeft + carW * 0.78f, carBottomY - wheelR * 0.75f)
            listOf(wheel1, wheel2).forEach { center ->
                drawCircle(color = Color(0xFF020617), radius = wheelR, center = center)
                drawCircle(color = Color(0xFF38BDF8), radius = wheelR, center = center, style = Stroke(width = 3f))
                drawCircle(color = Color(0xFF94A3B8), radius = wheelR * 0.45f, center = center)
            }

            // 6. ЛУЧ ЛАЗЕРНОГО СКАНИРОВАНИЯ (проходит по авто и людям слева направо и обратно)
            val scanStartX = w * 0.10f
            val scanEndX = w * 0.90f
            val laserX = scanStartX + (scanEndX - scanStartX) * laserProgress
            val laserTopY = horizonY - h * 0.12f
            val laserBottomY = carBottomY + 26f

            // Широкий шлейф свечения лазера
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFF06B6D4).copy(alpha = 0.28f),
                        Color(0xFF38BDF8).copy(alpha = 0.55f),
                        Color(0xFF06B6D4).copy(alpha = 0.28f),
                        Color.Transparent
                    ),
                    startX = laserX - 48f,
                    endX = laserX + 48f
                ),
                topLeft = Offset(laserX - 48f, laserTopY),
                size = Size(96f, laserBottomY - laserTopY)
            )

            // Яркий центральный луч лазера
            drawLine(
                color = Color(0xFF7DD3FC),
                start = Offset(laserX, laserTopY),
                end = Offset(laserX, laserBottomY),
                strokeWidth = 4f,
                cap = StrokeCap.Round
            )

            // Точки лазерного захвата в местах пересечения с уровнем авто
            drawCircle(
                color = Color.White,
                radius = 6f,
                center = Offset(laserX, carTop + carH * 0.45f)
            )
            drawCircle(
                color = Color(0xFF38BDF8),
                radius = 12f,
                center = Offset(laserX, carTop + carH * 0.45f),
                style = Stroke(width = 2f)
            )
        }

                // Верхний заголовок заставки
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 42.dp)
                .alpha(titleAlpha),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "SMART DRIVE SUITE v. 2.0",
                color = Color(0xFFF8FAFC),
                fontSize = 25.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.8.sp
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .background(Color(0xFF38BDF8).copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(
                    text = AppStrings.tr(
                        "ЛАЗЕРНОЕ СКАНИРОВАНИЕ СИСТЕМ • v. 2.0",
                        "SYSTEM LASER SCAN • v. 2.0"
                    ),
                    color = Color(0xFF38BDF8),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
            }
        }


        // Нижняя строка инициализации
        Text(
            text = AppStrings.tr(
                "Калибровка GPS, CAN-шины и голосового модуля...",
                "Calibrating GPS, CAN-bus and voice module..."
            ),
            color = Color(0xFF94A3B8),
            fontSize = 12.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 28.dp)
                .alpha(titleAlpha)
        )
    }
}
