package com.smartvolume.pro.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.SplashVisualStyle
import com.smartvolume.pro.data.VehicleGarageCatalog

@Composable
fun SplashCarScene(
    visible: Boolean,
    modifier: Modifier = Modifier,
    onFinished: () -> Unit = {}
) {
    if (!visible) return

    val context = LocalContext.current
    var styleRevision by remember { mutableIntStateOf(0) }
    val selectedStyle = if (styleRevision >= 0) SettingsStore.splashVisualStyle else SplashVisualStyle.AUTO
    val effectiveStyle = remember(selectedStyle, SettingsStore.isNightThemeActive, styleRevision) {
        SettingsStore.resolveEffectiveSplashStyle()
    }
    val isGoogle3D = effectiveStyle == SplashVisualStyle.GOOGLE_3D

    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        started = true
    }

    val revealProgress by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "splash_reveal"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "splash_pulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    val spec = remember(
        SettingsStore.vehicleBodyType,
        SettingsStore.vehicleBrandId,
        SettingsStore.vehicleModelId,
        SettingsStore.vehicleCustomLabel,
        SettingsStore.isProActive
    ) {
        VehicleGarageCatalog.resolveEffectiveRenderSpec(context, SettingsStore.isProActive)
    }

    val bgBrush = if (isGoogle3D) {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFFF8FAFC),
                Color(0xFFEFF6FF),
                Color(0xFFE2E8F0)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF040812),
                Color(0xFF091226),
                Color(0xFF060B16)
            )
        )
    }

    val primaryText = if (isGoogle3D) Color(0xFF0F172A) else Color(0xFFF8FAFC)
    val secondaryText = if (isGoogle3D) Color(0xFF475569) else Color(0xFF94A3B8)
    val accentMain = if (isGoogle3D) Color(0xFF1A73E8) else Color(0xFF38BDF8)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgBrush)
            .clickable { onFinished() }
            .padding(24.dp)
    ) {
        // Верхний заголовок кокпита
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "SMART DRIVE SUITE",
                color = primaryText,
                fontSize = 22.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.6.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = spec.displayTitle,
                color = accentMain,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // Центральная 3D-сцена автомобиля
        Canvas(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(270.dp)
        ) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h * 0.56f
            val carW = (w * 0.62f * spec.lengthScale).coerceIn(220f, 540f) * (0.86f + 0.14f * revealProgress)
            val carH = carW * (0.31f + spec.roofHeightDelta * 0.4f)

            if (isGoogle3D) {
                // Студийная перспектива Google Material 3D (светлый подиум + мягкие 3D-тени)
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF1A73E8).copy(alpha = 0.12f * pulse),
                            Color(0xFFCBD5E1).copy(alpha = 0.35f),
                            Color.Transparent
                        ),
                        center = Offset(cx, cy + carH * 0.62f),
                        radius = carW * 0.72f
                    ),
                    topLeft = Offset(cx - carW * 0.72f, cy + carH * 0.34f),
                    size = Size(carW * 1.44f, carH * 0.56f)
                )

                // Мягкая контактная тень под кузовом
                drawOval(
                    color = Color(0xFF0F172A).copy(alpha = 0.22f * revealProgress),
                    topLeft = Offset(cx - carW * 0.48f, cy + carH * 0.44f),
                    size = Size(carW * 0.96f, carH * 0.18f)
                )

                // Объёмный кузов в стиле Google 3D (гладкие студийные градиенты)
                val bodyPath = Path().apply {
                    moveTo(cx - carW * 0.48f, cy + carH * 0.42f)
                    lineTo(cx - carW * 0.47f, cy + carH * 0.08f)
                    cubicTo(
                        cx - carW * 0.42f, cy - carH * 0.06f,
                        cx - carW * 0.30f, cy - carH * 0.12f,
                        cx - carW * 0.22f, cy - carH * 0.36f
                    )
                    lineTo(cx + carW * 0.18f, cy - carH * 0.36f)
                    cubicTo(
                        cx + carW * 0.28f, cy - carH * 0.12f,
                        cx + carW * 0.43f, cy - carH * 0.05f,
                        cx + carW * 0.48f, cy + carH * 0.12f
                    )
                    lineTo(cx + carW * 0.48f, cy + carH * 0.42f)
                    close()
                }

                drawPath(
                    path = bodyPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFFFFFF),
                            Color(0xFFE8EEF7),
                            Color(0xFFCBD5E1)
                        ),
                        startY = cy - carH * 0.38f,
                        endY = cy + carH * 0.44f
                    )
                )

                drawPath(
                    path = bodyPath,
                    color = Color(0xFF1A73E8).copy(alpha = 0.28f),
                    style = Stroke(width = 2.2.dp.toPx())
                )

                // Панорамное остекление
                val cabinPath = Path().apply {
                    moveTo(cx - carW * 0.24f, cy - carH * 0.04f)
                    lineTo(cx - carW * 0.18f, cy - carH * 0.30f)
                    lineTo(cx + carW * 0.15f, cy - carH * 0.30f)
                    lineTo(cx + carW * 0.24f, cy - carH * 0.04f)
                    close()
                }
                drawPath(
                    path = cabinPath,
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFF1E293B), Color(0xFF334155))
                    )
                )

                // Фирменные светодиодные фары Google Blue / White
                drawRoundRect(
                    color = Color(0xFF1A73E8),
                    topLeft = Offset(cx + carW * 0.39f, cy + carH * 0.08f),
                    size = Size(carW * 0.08f, carH * 0.08f),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                drawRoundRect(
                    color = Color(0xFFEA4335),
                    topLeft = Offset(cx - carW * 0.47f, cy + carH * 0.07f),
                    size = Size(carW * 0.06f, carH * 0.08f),
                    cornerRadius = CornerRadius(6f, 6f)
                )

                // Объёмные 3D-колёса
                val wheelRadius = carH * 0.24f
                listOf(cx - carW * 0.30f, cx + carW * 0.31f).forEach { wx ->
                    val wy = cy + carH * 0.42f
                    drawCircle(color = Color(0xFF1E293B), radius = wheelRadius, center = Offset(wx, wy))
                    drawCircle(color = Color(0xFFE2E8F0), radius = wheelRadius * 0.62f, center = Offset(wx, wy))
                    drawCircle(color = Color(0xFF1A73E8), radius = wheelRadius * 0.22f, center = Offset(wx, wy))
                }
            } else {
                // Тёмный неоновый режим кокпита
                val gridLines = 7
                for (i in 0..gridLines) {
                    val yLine = cy + carH * 0.28f + i * 11.dp.toPx()
                    val alpha = (0.28f - i * 0.03f).coerceAtLeast(0.04f)
                    drawLine(
                        color = Color(0xFF38BDF8).copy(alpha = alpha),
                        start = Offset(cx - carW * 0.78f, yLine),
                        end = Offset(cx + carW * 0.78f, yLine),
                        strokeWidth = 1.2.dp.toPx()
                    )
                }

                // Неоновая подсветка днища
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF00E5FF).copy(alpha = 0.42f * pulse),
                            Color(0xFF2563EB).copy(alpha = 0.16f),
                            Color.Transparent
                        ),
                        center = Offset(cx, cy + carH * 0.46f),
                        radius = carW * 0.60f
                    ),
                    topLeft = Offset(cx - carW * 0.60f, cy + carH * 0.32f),
                    size = Size(carW * 1.20f, carH * 0.28f)
                )

                val bodyPath = Path().apply {
                    moveTo(cx - carW * 0.48f, cy + carH * 0.42f)
                    lineTo(cx - carW * 0.47f, cy + carH * 0.08f)
                    cubicTo(
                        cx - carW * 0.42f, cy - carH * 0.06f,
                        cx - carW * 0.30f, cy - carH * 0.12f,
                        cx - carW * 0.22f, cy - carH * 0.36f
                    )
                    lineTo(cx + carW * 0.18f, cy - carH * 0.36f)
                    cubicTo(
                        cx + carW * 0.28f, cy - carH * 0.12f,
                        cx + carW * 0.43f, cy - carH * 0.05f,
                        cx + carW * 0.48f, cy + carH * 0.12f
                    )
                    lineTo(cx + carW * 0.48f, cy + carH * 0.42f)
                    close()
                }

                drawPath(
                    path = bodyPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(Color(0xFF16243E), Color(0xFF0A1120))
                    )
                )
                drawPath(
                    path = bodyPath,
                    color = Color(0xFF38BDF8),
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
                )

                // Неоновые ДХО и задние фонари
                drawRoundRect(
                    color = Color(0xFF38BDF8),
                    topLeft = Offset(cx + carW * 0.39f, cy + carH * 0.08f),
                    size = Size(carW * 0.08f, carH * 0.08f),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                drawRoundRect(
                    color = Color(0xFFEF4444),
                    topLeft = Offset(cx - carW * 0.47f, cy + carH * 0.07f),
                    size = Size(carW * 0.06f, carH * 0.08f),
                    cornerRadius = CornerRadius(6f, 6f)
                )

                val wheelRadius = carH * 0.24f
                listOf(cx - carW * 0.30f, cx + carW * 0.31f).forEach { wx ->
                    val wy = cy + carH * 0.42f
                    drawCircle(color = Color(0xFF050912), radius = wheelRadius, center = Offset(wx, wy))
                    drawCircle(
                        color = Color(0xFF38BDF8),
                        radius = wheelRadius * 0.72f,
                        center = Offset(wx, wy),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }
        }

        // Нижняя панель с быстрым переключателем стиля заставки
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(
                    SplashVisualStyle.AUTO to AppStrings.tr("Авто", "Auto"),
                    SplashVisualStyle.NEON to AppStrings.tr("Неон", "Neon"),
                    SplashVisualStyle.GOOGLE_3D to "Google 3D"
                ).forEach { (mode, label) ->
                    val active = selectedStyle == mode
                    Surface(
                        shape = CircleShape,
                        color = when {
                            active -> accentMain
                            isGoogle3D -> Color.White.copy(alpha = 0.85f)
                            else -> Color(0xFF132038).copy(alpha = 0.85f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (active) accentMain else secondaryText.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier.clickable {
                            SettingsStore.splashVisualStyle = mode
                            SettingsStore.save(context)
                            styleRevision++
                        }
                    ) {
                        Text(
                            text = label,
                            color = if (active) Color.White else primaryText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Text(
                text = AppStrings.tr(
                    "Нажмите на экран, чтобы перейти в кокпит",
                    "Tap anywhere to enter cockpit"
                ),
                color = secondaryText,
                fontSize = 11.sp
            )
        }
    }
}
