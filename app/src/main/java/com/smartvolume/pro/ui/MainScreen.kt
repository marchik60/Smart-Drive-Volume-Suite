package com.smartvolume.pro.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.smartvolume.pro.data.*
import com.smartvolume.pro.data.AppStrings.tr
import com.smartvolume.pro.service.HotspotAccessibilityService
import com.smartvolume.pro.service.SmartDriveService
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.system.exitProcess

@Composable
fun MainScreen() {
    val context = LocalContext.current
    val isFirstBoot = !SettingsStore.firstScanCompleted
    var greetingShownThisSession by remember { mutableStateOf(false) }

    if (isFirstBoot) {
        StartupCarSceneScreen(
            isFirstScanMode = true,
            onFinished = { profile, audioBackend, maxVol ->
                SettingsStore.detectedHardwareProfile = profile
                SettingsStore.detectedAudioBackend = audioBackend
                SettingsStore.maxVolumeSteps = maxVol
                SettingsStore.firstScanCompleted = true
                SettingsStore.save(context)
                greetingShownThisSession = true
            }
        )
        return
    }

    if (SettingsStore.splashScreenEnabled && !greetingShownThisSession && !SettingsStore.openSettingsRequested) {
        StartupCarSceneScreen(
            isFirstScanMode = false,
            onFinished = { _, _, _ ->
                greetingShownThisSession = true
            }
        )
        return
    }

    val palette = getActivePalette()
    val baseDensity = LocalDensity.current
    val scaledDensity = Density(
        density = baseDensity.density * SettingsStore.uiScale,
        fontScale = baseDensity.fontScale * SettingsStore.uiScale
    )

    var showSettings by remember { mutableStateOf(false) }
    var initialSettingsTab by remember { mutableIntStateOf(0) }
    var showLogDialog by remember { mutableStateOf(false) }

    LaunchedEffect(SettingsStore.openSettingsRequested) {
        if (SettingsStore.openSettingsRequested) {
            greetingShownThisSession = true
            initialSettingsTab = 1
            showSettings = true
            SettingsStore.openSettingsRequested = false
        }
    }

    CompositionLocalProvider(LocalDensity provides scaledDensity) {
        val config = LocalConfiguration.current
        val isPortrait = when (SettingsStore.screenOverrideMode) {
            ScreenOverrideMode.AUTO -> config.screenHeightDp > config.screenWidthDp
            ScreenOverrideMode.FORCE_LANDSCAPE -> false
            ScreenOverrideMode.FORCE_PORTRAIT -> true
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.bgPrimary)
                .padding(16.dp)
        ) {
            TopHeaderBar(
                palette = palette,
                onOpenLog = { showLogDialog = true },
                onOpenSettings = {
                    initialSettingsTab = 0
                    showSettings = true
                }
            )

            Spacer(modifier = Modifier.height(14.dp))

            if (isPortrait) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SpeedometerCard(
                        palette = palette,
                        modifier = Modifier.weight(1.05f).fillMaxWidth(),
                        onOpenPro = {
                            initialSettingsTab = 4
                            showSettings = true
                        }
                    )
                    ControlAndSuiteCard(palette, Modifier.weight(1.1f).fillMaxWidth())
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    SpeedometerCard(
                        palette = palette,
                        modifier = Modifier.weight(1.05f).fillMaxHeight(),
                        onOpenPro = {
                            initialSettingsTab = 4
                            showSettings = true
                        }
                    )
                    ControlAndSuiteCard(palette, Modifier.weight(1.05f).fillMaxHeight())
                }
            }
        }

        if (showSettings) {
            SettingsDialog(
                palette = palette,
                initialTab = initialSettingsTab,
                onDismiss = { showSettings = false }
            )
        }

        if (showLogDialog) {
            DiagnosticLogDialog(
                palette = palette,
                onDismiss = { showLogDialog = false }
            )
        }
    }
}

@Composable
private fun StartupCarSceneScreen(
    isFirstScanMode: Boolean,
    onFinished: (profile: String, audioBackend: String, maxVol: Int) -> Unit
) {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val isLandscape = config.screenWidthDp > config.screenHeightDp

    var scanStepText by remember { mutableStateOf(tr("Инициализация сенсоров...", "Initializing sensors...")) }
    var progress by remember { mutableFloatStateOf(0f) }
    var headlightsOn by remember { mutableStateOf(false) }

    val defaultName = tr("Марчик", "Marchik")
    val assistantName = remember(SettingsStore.wakeWord, SettingsStore.appLanguage) {
        SettingsStore.wakeWord.trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            .ifBlank { defaultName }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "laserScan")
    val laserPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "laserBeam"
    )

    LaunchedEffect(isFirstScanMode) {
        if (isFirstScanMode) {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val sysMusic = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val sysMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val isHu = HardwareInfo.isHeadUnit()
            val fixedMax = isHu && (sysMusic == sysMax) && (sysMax in listOf(15, 25, 30, 36, 40))
            val maxVol = if (fixedMax) 36 else sysMax.coerceAtLeast(15)
            val summary = HardwareInfo.getPlatformSummary(context)

            scanStepText = tr(
                "Сканирование платформы: ${if (isHu) "Автомагнитола (ГУ)" else "Смартфон / Планшет"}",
                "Scanning platform: ${if (isHu) "Car Head Unit" else "Smartphone / Tablet"}"
            )
            progress = 0.35f
            delay(1100L)

            val chosenMethod = if (fixedMax || isHu) AudioControlMethod.BROADCAST_UNIVERSAL else AudioControlMethod.ANDROID_STANDARD
            SettingsStore.audioControlMethod = chosenMethod
            val audioType = if (AppStrings.isEnglish()) chosenMethod.titleEn else chosenMethod.titleRu
            scanStepText = tr(
                "Определение аудиошины: $audioType (шагов: $maxVol)",
                "Detecting audio bus: $audioType (steps: $maxVol)"
            )
            progress = 0.72f
            delay(1100L)

            scanStepText = tr(
                "Калибровка GPS / CAN и голосового модуля завершена!",
                "GPS / CAN and voice module calibration complete!"
            )
            progress = 1.0f
            delay(900L)

            onFinished(summary, audioType, maxVol)
        } else {
            delay(300L)
            headlightsOn = true
            delay(260L)
            headlightsOn = false
            delay(220L)
            headlightsOn = true
            delay(400L)
            headlightsOn = false
            delay(850L)
            onFinished(
                SettingsStore.detectedHardwareProfile,
                SettingsStore.detectedAudioBackend,
                SettingsStore.maxVolumeSteps
            )
        }
    }

    val headerText = if (isFirstScanMode) {
        tr("Захват мира будет скоро, но не сегодня...", "World domination is coming soon, just not today...")
    } else {
        tr("Привет, меня зовут $assistantName", "Hi, my name is $assistantName")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050914))
            .clickable {
                if (!isFirstScanMode) {
                    onFinished(
                        SettingsStore.detectedHardwareProfile,
                        SettingsStore.detectedAudioBackend,
                        SettingsStore.maxVolumeSteps
                    )
                }
            }
            .padding(horizontal = 20.dp, vertical = if (isLandscape) 12.dp else 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = headerText,
            color = Color(0xFF38BDF8),
            fontSize = if (isLandscape) 19.sp else 22.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center
        )

        Box(
            modifier = Modifier
                .weight(1f, fill = false)
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            val sceneModifier = if (isLandscape) {
                Modifier
                    .fillMaxHeight()
                    .aspectRatio(16f / 9f)
            } else {
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            }

            Box(
                modifier = sceneModifier
                    .shadow(16.dp, RoundedCornerShape(22.dp))
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF0B1120))
                    .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(22.dp))
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val u = min(size.width / 640f, size.height / 360f)
                    fun px(v: Float) = v * u

                    val w = size.width
                    val h = size.height
                    val horizonY = px(198f)
                    val groundY = px(304f)

                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFF030712), Color(0xFF0F172A), Color(0xFF1E293B)),
                            startY = 0f,
                            endY = horizonY
                        ),
                        size = Size(w, horizonY)
                    )

                    val stars = listOf(
                        Offset(px(85f), px(46f)),
                        Offset(px(178f), px(74f)),
                        Offset(px(292f), px(38f)),
                        Offset(px(405f), px(66f)),
                        Offset(px(530f), px(44f)),
                        Offset(px(585f), px(88f))
                    )
                    stars.forEach { st ->
                        drawCircle(Color.White.copy(alpha = 0.6f), radius = px(2.0f), center = st)
                    }

                    val buildings = listOf(
                        Triple(px(26f), px(64f), px(82f)),
                        Triple(px(102f), px(54f), px(118f)),
                        Triple(px(170f), px(74f), px(72f)),
                        Triple(px(345f), px(62f), px(96f)),
                        Triple(px(420f), px(82f), px(124f)),
                        Triple(px(518f), px(72f), px(78f))
                    )
                    buildings.forEach { (bx, bw, bh) ->
                        drawRect(
                            color = Color(0xFF0A1120),
                            topLeft = Offset(bx, horizonY - bh),
                            size = Size(bw, bh)
                        )
                    }

                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFF111827), Color(0xFF1E293B), Color(0xFF090D16)),
                            startY = horizonY,
                            endY = h
                        ),
                        topLeft = Offset(0f, horizonY),
                        size = Size(w, h - horizonY)
                    )
                    drawLine(Color(0xFF334155), Offset(0f, horizonY), Offset(w, horizonY), strokeWidth = px(2f))

                    for (i in 0..4) {
                        val dashX = px(44f + i * 128f)
                        drawLine(
                            color = Color(0xFF64748B).copy(alpha = 0.45f),
                            start = Offset(dashX, groundY + px(22f)),
                            end = Offset(dashX + px(64f), groundY + px(22f)),
                            strokeWidth = px(4f),
                            cap = StrokeCap.Round
                        )
                    }

                    val carLeft = px(44f)
                    val carRight = px(316f)
                    val carW = carRight - carLeft
                    val wheelR = px(25f)
                    val wheelY = groundY - wheelR + px(3f)
                    val rearWheelX = carLeft + px(58f)
                    val frontWheelX = carLeft + px(214f)

                    drawOval(
                        color = Color.Black.copy(alpha = 0.72f),
                        topLeft = Offset(carLeft - px(10f), groundY - px(5f)),
                        size = Size(carW + px(20f), px(15f))
                    )

                    val bodyPath = Path().apply {
                        moveTo(carLeft + px(10f), wheelY - px(2f))
                        lineTo(carLeft, wheelY - px(28f))
                        lineTo(carLeft + px(14f), wheelY - px(52f))
                        cubicTo(
                            carLeft + px(56f), wheelY - px(96f),
                            carLeft + px(124f), wheelY - px(98f),
                            carLeft + px(178f), wheelY - px(54f)
                        )
                        cubicTo(
                            carLeft + px(228f), wheelY - px(49f),
                            carRight - px(4f), wheelY - px(40f),
                            carRight, wheelY - px(14f)
                        )
                        lineTo(carRight - px(8f), wheelY - px(1f))
                        close()
                    }
                    drawPath(
                        path = bodyPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFF38BDF8), Color(0xFF0284C7), Color(0xFF0F172A)),
                            startY = wheelY - px(98f),
                            endY = wheelY
                        )
                    )
                    drawPath(
                        path = bodyPath,
                        color = Color(0xFF7DD3FC).copy(alpha = 0.65f),
                        style = Stroke(width = px(2f), join = StrokeJoin.Round)
                    )

                    val glassPath = Path().apply {
                        moveTo(carLeft + px(34f), wheelY - px(52f))
                        cubicTo(
                            carLeft + px(64f), wheelY - px(87f),
                            carLeft + px(118f), wheelY - px(88f),
                            carLeft + px(166f), wheelY - px(53f)
                        )
                        close()
                    }
                    drawPath(
                        path = glassPath,
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFF090D16), Color(0xFF1E293B))
                        )
                    )
                    drawLine(
                        color = Color(0xFF0F172A),
                        start = Offset(carLeft + px(98f), wheelY - px(86f)),
                        end = Offset(carLeft + px(100f), wheelY - px(52f)),
                        strokeWidth = px(4f)
                    )
                    drawLine(
                        color = Color(0xFF0369A1).copy(alpha = 0.7f),
                        start = Offset(carLeft + px(54f), wheelY - px(28f)),
                        end = Offset(carLeft + px(190f), wheelY - px(28f)),
                        strokeWidth = px(2f)
                    )

                    drawRoundRect(
                        color = Color(0xFFEF4444),
                        topLeft = Offset(carLeft + px(2f), wheelY - px(44f)),
                        size = Size(px(14f), px(7f)),
                        cornerRadius = CornerRadius(px(3f), px(3f))
                    )

                    val headlightPos = Offset(carRight - px(10f), wheelY - px(28f))
                    drawRoundRect(
                        color = if (headlightsOn && !isFirstScanMode) Color(0xFFFEF9C3) else Color(0xFF38BDF8),
                        topLeft = Offset(carRight - px(20f), wheelY - px(33f)),
                        size = Size(px(18f), px(8f)),
                        cornerRadius = CornerRadius(px(4f), px(4f))
                    )

                    listOf(rearWheelX, frontWheelX).forEach { wx ->
                        drawCircle(Color(0xFF030712), radius = wheelR + px(3f), center = Offset(wx, wheelY))
                        drawCircle(Color(0xFF1E293B), radius = wheelR * 0.64f, center = Offset(wx, wheelY))
                        drawCircle(Color(0xFF94A3B8), radius = wheelR * 0.56f, center = Offset(wx, wheelY), style = Stroke(px(2.4f)))
                        drawLine(Color(0xFFCBD5E1), Offset(wx - wheelR * 0.5f, wheelY), Offset(wx + wheelR * 0.5f, wheelY), px(2f))
                        drawLine(Color(0xFFCBD5E1), Offset(wx, wheelY - wheelR * 0.5f), Offset(wx, wheelY + wheelR * 0.5f), px(2f))
                        drawCircle(Color(0xFF38BDF8), radius = px(3.5f), center = Offset(wx, wheelY))
                    }

                    data class PersonSpec(val x: Float, val scale: Float, val coatColor: Color)
                    val people = listOf(
                        PersonSpec(px(445f), 1.0f, Color(0xFF334155)),
                        PersonSpec(px(535f), 0.90f, Color(0xFF475569))
                    )

                    people.forEach { p ->
                        val ph = px(124f) * p.scale
                        val footY = groundY + px(4f)
                        val headCenterY = footY - ph + px(13f) * p.scale
                        val shoulderY = headCenterY + px(18f) * p.scale
                        val hipY = footY - ph * 0.44f

                        drawOval(
                            color = Color.Black.copy(alpha = 0.55f),
                            topLeft = Offset(p.x - px(18f) * p.scale, footY - px(4f)),
                            size = Size(px(36f) * p.scale, px(10f))
                        )

                        drawLine(
                            color = Color(0xFF1E293B),
                            start = Offset(p.x - px(6f) * p.scale, hipY),
                            end = Offset(p.x - px(9f) * p.scale, footY),
                            strokeWidth = px(7.5f) * p.scale,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = Color(0xFF1E293B),
                            start = Offset(p.x + px(6f) * p.scale, hipY),
                            end = Offset(p.x + px(9f) * p.scale, footY),
                            strokeWidth = px(7.5f) * p.scale,
                            cap = StrokeCap.Round
                        )

                        val torsoPath = Path().apply {
                            moveTo(p.x - px(14f) * p.scale, shoulderY)
                            lineTo(p.x + px(14f) * p.scale, shoulderY)
                            lineTo(p.x + px(11f) * p.scale, hipY)
                            lineTo(p.x - px(11f) * p.scale, hipY)
                            close()
                        }
                        drawPath(torsoPath, color = p.coatColor)

                        drawLine(
                            color = p.coatColor,
                            start = Offset(p.x - px(14f) * p.scale, shoulderY + px(2f)),
                            end = Offset(p.x - px(18f) * p.scale, hipY + px(4f)),
                            strokeWidth = px(5.5f) * p.scale,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = p.coatColor,
                            start = Offset(p.x + px(14f) * p.scale, shoulderY + px(2f)),
                            end = Offset(p.x + px(18f) * p.scale, hipY + px(4f)),
                            strokeWidth = px(5.5f) * p.scale,
                            cap = StrokeCap.Round
                        )

                        drawCircle(
                            color = Color(0xFFE2E8F0),
                            radius = px(11.5f) * p.scale,
                            center = Offset(p.x, headCenterY)
                        )
                    }

                    if (isFirstScanMode) {
                        val scanTargetY = (groundY - px(144f)) + (px(144f) * laserPhase)
                        val scanEndX = px(580f)

                        val beamPath = Path().apply {
                            moveTo(headlightPos.x, headlightPos.y)
                            lineTo(scanEndX, scanTargetY - px(26f))
                            lineTo(scanEndX, scanTargetY + px(26f))
                            close()
                        }
                        drawPath(
                            path = beamPath,
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xFF10B981).copy(alpha = 0.62f),
                                    Color(0xFF38BDF8).copy(alpha = 0.14f)
                                ),
                                startX = headlightPos.x,
                                endX = scanEndX
                            )
                        )
                        drawLine(
                            color = Color(0xFF34D399),
                            start = headlightPos,
                            end = Offset(scanEndX, scanTargetY),
                            strokeWidth = px(3f)
                        )
                    } else if (headlightsOn) {
                        val lightEndX = px(605f)
                        val lightBeam = Path().apply {
                            moveTo(headlightPos.x, headlightPos.y - px(4f))
                            lineTo(lightEndX, groundY - px(155f))
                            lineTo(lightEndX, groundY + px(6f))
                            lineTo(headlightPos.x, headlightPos.y + px(6f))
                            close()
                        }
                        drawPath(
                            path = lightBeam,
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xFFFEF9C3).copy(alpha = 0.80f),
                                    Color(0xFFFDE047).copy(alpha = 0.06f)
                                ),
                                startX = headlightPos.x,
                                endX = lightEndX
                            )
                        )
                    }
                }
            }
        }

        if (isFirstScanMode) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp),
                    color = Color(0xFF10B981),
                    trackColor = Color(0xFF1E293B)
                )
                Text(
                    text = scanStepText,
                    color = Color(0xFF94A3B8),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Text(
                text = tr("Smart Drive Suite готов к поездке", "Smart Drive Suite is ready to drive"),
                color = Color(0xFF94A3B8),
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun TopHeaderBar(
    palette: SmartPalette,
    onOpenLog: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .shadow(6.dp, RoundedCornerShape(10.dp))
                    .background(
                        Brush.linearGradient(listOf(palette.accent, palette.accentSecondary)),
                        RoundedCornerShape(10.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.GraphicEq, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "Smart Drive Suite",
                color = palette.textPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        val hasErr = AppLog.hasErrors()
        Surface(
            modifier = Modifier.clickable { onOpenLog() },
            shape = RoundedCornerShape(12.dp),
            color = if (hasErr) Color(0xFFEF4444).copy(alpha = 0.2f) else palette.cardBg,
            border = BorderStroke(1.dp, if (hasErr) Color(0xFFEF4444) else palette.cardBorder)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Terminal,
                    contentDescription = tr("Лог", "Log"),
                    tint = if (hasErr) Color(0xFFEF4444) else palette.textSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(tr("Лог", "Log"), color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }

        Surface(
            modifier = Modifier
                .size(36.dp)
                .clickable { onOpenSettings() },
            shape = RoundedCornerShape(12.dp),
            color = palette.cardBg,
            border = BorderStroke(1.dp, palette.cardBorder)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Default.Settings,
                    contentDescription = tr("Настройки", "Settings"),
                    tint = palette.textPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun SpeedometerCard(
    palette: SmartPalette,
    modifier: Modifier,
    onOpenPro: () -> Unit
) {
    val speed = SettingsStore.currentSpeedKmh.roundToInt()
    val sourceLabel = AppStrings.speedSourceLabel(SettingsStore.activeSpeedSource, SettingsStore.connectedSatellites)
    val sourceColor = when (SettingsStore.activeSpeedSource) {
        "GPS" -> Color(0xFF10B981)
        "CAN" -> Color(0xFF38BDF8)
        else -> Color(0xFFF59E0B)
    }

    Box(
        modifier = modifier
            .shadow(10.dp, RoundedCornerShape(24.dp))
            .background(palette.cardBg, RoundedCornerShape(24.dp))
            .border(1.dp, palette.cardBorder, RoundedCornerShape(24.dp))
            .padding(18.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(sourceColor, CircleShape)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = sourceLabel,
                    color = sourceColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1
                )
            }

            Surface(
                modifier = Modifier.clickable { onOpenPro() },
                shape = RoundedCornerShape(16.dp),
                color = palette.accent.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.4f))
            ) {
                Text(
                    text = "PRO BETA",
                    color = palette.accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "$speed",
                color = palette.textPrimary,
                fontSize = 84.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 84.sp
            )
            Text(
                text = tr("км/ч", "km/h"),
                color = palette.textSecondary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun ControlAndSuiteCard(palette: SmartPalette, modifier: Modifier) {
    val context = LocalContext.current
    val base = SettingsStore.baseVolume
    val boost = SettingsStore.currentVolumeBoost
    val total = base + if (SettingsStore.isEnabled) boost else 0
    val presetsList = SettingsStore.availablePresets()

    Column(
        modifier = modifier
            .shadow(10.dp, RoundedCornerShape(24.dp))
            .background(palette.cardBg, RoundedCornerShape(24.dp))
            .border(1.dp, palette.cardBorder, RoundedCornerShape(24.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("Автогромкость", "Auto Volume"),
                    color = palette.textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                Switch(
                    checked = SettingsStore.isEnabled,
                    onCheckedChange = {
                        SettingsStore.isEnabled = it
                        SettingsStore.save(context)
                    }
                )
            }

            // Выбор профиля звука прямо на главном экране (с учётом Pro-доступа к «Свой»)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                presetsList.forEach { preset ->
                    val active = SettingsStore.activePreset == preset
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { SettingsStore.applyPreset(preset, context) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) palette.accent else palette.bgPrimary,
                        border = BorderStroke(1.dp, if (active) palette.accent else palette.cardBorder)
                    ) {
                        Text(
                            text = AppStrings.presetTitle(preset),
                            color = if (active) Color.White else palette.textSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp)
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (SettingsStore.isEnabled) "+$boost" else tr("ВЫКЛ", "OFF"),
                color = if (boost > 0 && SettingsStore.isEnabled) palette.accentSecondary else palette.textPrimary,
                fontSize = 42.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = tr("База: $base  |  Итого: $total", "Base: $base  |  Total: $total"),
                color = palette.textSecondary,
                fontSize = 12.sp
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickModuleToggle(
                    title = tr("Окно управления", "Control Window"),
                    active = SettingsStore.overlayEnabled,
                    palette = palette,
                    modifier = Modifier.weight(1.25f)
                ) {
                    if (!Settings.canDrawOverlays(context)) {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                    } else {
                        SettingsStore.overlayEnabled = !SettingsStore.overlayEnabled
                        SettingsStore.save(context)
                    }
                }

                val defaultVoiceTitle = tr("Марчик", "Marchik")
                val voiceTitle = SettingsStore.wakeWord.replaceFirstChar { it.uppercase() }.ifBlank { defaultVoiceTitle }
                QuickModuleToggle(
                    title = voiceTitle,
                    active = SettingsStore.voiceAssistantEnabled,
                    palette = palette,
                    modifier = Modifier.weight(0.85f)
                ) {
                    SettingsStore.voiceAssistantEnabled = !SettingsStore.voiceAssistantEnabled
                    SettingsStore.save(context)
                }
            }

            Button(
                onClick = {
                    if (SettingsStore.isCarConnected || HardwareInfo.isHeadUnit()) {
                        Toast.makeText(context, tr("Вы уже нашли своё авто!", "You already found your car!"), Toast.LENGTH_LONG).show()
                    } else {
                        val lat = SettingsStore.parkedLat
                        val lon = SettingsStore.parkedLon
                        if (lat != null && lon != null) {
                            val label = tr("Мой автомобиль", "My Car")
                            val geoUri = Uri.parse("geo:$lat,$lon?q=$lat,$lon($label)")
                            val mapIntent = Intent(Intent.ACTION_VIEW, geoUri)
                            try {
                                context.startActivity(mapIntent)
                            } catch (_: Exception) {
                                Toast.makeText(context, tr("Навигатор не найден ($lat, $lon)", "Navigator not found ($lat, $lon)"), Toast.LENGTH_LONG).show()
                            }
                        } else {
                            Toast.makeText(context, tr("Координаты парковки ещё не записаны", "Parking coordinates not saved yet"), Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(40.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Icon(Icons.Default.DirectionsCar, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(tr("Найти автомобиль", "Find My Car"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }

            OutlinedButton(
                onClick = {
                    try {
                        context.stopService(Intent(context, SmartDriveService::class.java))
                    } catch (_: Exception) { }
                    (context as? Activity)?.finishAffinity()
                    exitProcess(0)
                },
                modifier = Modifier.fillMaxWidth().height(38.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.65f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFEF4444)),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Icon(Icons.Default.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(tr("Выход", "Exit"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun QuickModuleToggle(
    title: String,
    active: Boolean,
    palette: SmartPalette,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val stateLabel = if (active) tr("ВКЛ", "ON") else tr("ВЫКЛ", "OFF")
    Surface(
        modifier = modifier.clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        color = if (active) palette.accentSecondary.copy(alpha = 0.2f) else palette.bgPrimary,
        border = BorderStroke(1.dp, if (active) palette.accentSecondary else palette.cardBorder)
    ) {
        Text(
            text = "$title: $stateLabel",
            color = if (active) palette.accentSecondary else palette.textSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)
        )
    }
}

@Composable
private fun SettingsDialog(
    palette: SmartPalette,
    initialTab: Int,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(initialTab) }
    val tabs = listOf(
        tr("Кривая", "Curve"),
        tr("Окно/Голос", "Window/Voice"),
        tr("Смартфон", "Phone"),
        tr("Экран/Язык", "Screen/Lang"),
        tr("Pro и ID", "Pro & ID")
    )
    val context = LocalContext.current

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .background(palette.bgPrimary, RoundedCornerShape(24.dp))
                .border(1.dp, palette.cardBorder, RoundedCornerShape(24.dp))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(tr("Настройки", "Settings"), color = palette.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = tr("Закрыть", "Close"), tint = palette.textPrimary)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TabChip(tabs[0], selectedTab == 0, palette, Modifier.weight(1f)) { selectedTab = 0 }
                    TabChip(tabs[1], selectedTab == 1, palette, Modifier.weight(1f)) { selectedTab = 1 }
                    TabChip(tabs[2], selectedTab == 2, palette, Modifier.weight(1f)) { selectedTab = 2 }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TabChip(tabs[3], selectedTab == 3, palette, Modifier.weight(1f)) { selectedTab = 3 }
                    TabChip(tabs[4], selectedTab == 4, palette, Modifier.weight(1f)) { selectedTab = 4 }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (selectedTab) {
                    0 -> CurveSettingsTab(palette, context)
                    1 -> OverlayVoiceSettingsTab(palette, context)
                    2 -> PhoneDriverSettingsTab(palette, context)
                    3 -> DisplayThemeSettingsTab(palette, context)
                    4 -> ProLicenseTab(palette, context)
                }
            }
        }
    }
}

@Composable
private fun TabChip(title: String, selected: Boolean, palette: SmartPalette, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        modifier = modifier.clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        color = if (selected) palette.accent else palette.cardBg,
        border = BorderStroke(1.dp, if (selected) palette.accent else palette.cardBorder)
    ) {
        Text(
            text = title,
            color = if (selected) Color.White else palette.textPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp)
        )
    }
}

@Composable
private fun CurveSettingsTab(palette: SmartPalette, context: Context) {
    val isCustomMode = SettingsStore.isProActive && SettingsStore.activePreset == "Свой"
    val presetsList = SettingsStore.availablePresets()

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        presetsList.forEach { preset ->
            val active = SettingsStore.activePreset == preset
            Surface(
                modifier = Modifier.weight(1f).clickable { SettingsStore.applyPreset(preset, context) },
                shape = RoundedCornerShape(12.dp),
                color = if (active) palette.accent else palette.cardBg,
                border = BorderStroke(1.dp, if (active) palette.accent else palette.cardBorder)
            ) {
                Text(
                    AppStrings.presetTitle(preset),
                    color = if (active) Color.White else palette.textPrimary,
                    textAlign = TextAlign.Center,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(vertical = 9.dp)
                )
            }
        }
    }

    val speeds = listOf("0", "40", "80", "120", "150")
    val graphModifier = if (isCustomMode) {
        Modifier
            .fillMaxWidth()
            .height(175.dp)
            .background(palette.cardBg, RoundedCornerShape(16.dp))
            .border(1.5.dp, palette.accent, RoundedCornerShape(16.dp))
            .padding(16.dp)
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val stepX = size.width / 4f
                    val idx = (change.position.x / stepX).roundToInt().coerceIn(0, 4)
                    val normY = 1f - (change.position.y / size.height).coerceIn(0f, 1f)
                    SettingsStore.curvePoints[idx] = (normY * 12f).roundToInt().coerceIn(0, 12)
                    SettingsStore.save(context)
                }
            }
    } else {
        Modifier
            .fillMaxWidth()
            .height(175.dp)
            .background(palette.cardBg, RoundedCornerShape(16.dp))
            .border(1.dp, palette.cardBorder, RoundedCornerShape(16.dp))
            .padding(16.dp)
    }

    Box(modifier = graphModifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val stepX = w / 4f
            val points = (0..4).map { i ->
                Offset(i * stepX, h - (SettingsStore.curvePoints[i] / 12f) * h)
            }
            val path = Path().apply {
                moveTo(points[0].x, points[0].y)
                for (i in 1..4) lineTo(points[i].x, points[i].y)
            }
            drawPath(path, color = palette.accent, style = Stroke(width = 6f, cap = StrokeCap.Round))
            points.forEach { pt ->
                drawCircle(color = palette.cardBg, radius = 15f, center = pt)
                drawCircle(
                    color = if (isCustomMode) palette.accentSecondary else palette.textSecondary,
                    radius = 10f,
                    center = pt
                )
            }
        }
        Text(
            text = if (isCustomMode) tr("Тяните точки", "Drag points") else tr("Фиксированный профиль", "Fixed profile"),
            color = if (isCustomMode) palette.accentSecondary else palette.textSecondary,
            fontSize = 11.sp,
            modifier = Modifier.align(Alignment.TopEnd)
        )
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        speeds.forEachIndexed { idx, s ->
            Text("$s (+${SettingsStore.curvePoints[idx]})", color = palette.textSecondary, fontSize = 11.sp)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.cardBg, RoundedCornerShape(16.dp))
            .border(1.dp, palette.cardBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            tr("Плавность реакции: ${SettingsStore.smoothingSeconds} сек.", "Response smoothing: ${SettingsStore.smoothingSeconds} sec."),
            color = palette.textPrimary,
            fontSize = 14.sp
        )
        Slider(
            value = SettingsStore.smoothingSeconds.toFloat(),
            onValueChange = { SettingsStore.smoothingSeconds = it.roundToInt(); SettingsStore.save(context) },
            valueRange = 1f..8f,
            steps = 6
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = tr("Безопасный старт ГУ (до ${SettingsStore.safeStartVolume})", "Safe head-unit start (max ${SettingsStore.safeStartVolume})"),
                color = palette.textPrimary,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Switch(checked = SettingsStore.safeStartEnabled, onCheckedChange = { SettingsStore.safeStartEnabled = it; SettingsStore.save(context) })
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = tr("Умный светофор (тише на 0 км/ч)", "Smart traffic light (quieter at 0 km/h)"),
                color = palette.textPrimary,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Switch(checked = SettingsStore.trafficLightMuteEnabled, onCheckedChange = { SettingsStore.trafficLightMuteEnabled = it; SettingsStore.save(context) })
        }
    }
}

@Composable
private fun OverlayVoiceSettingsTab(palette: SmartPalette, context: Context) {
    val isHoriz = SettingsStore.overlayOrientation == OverlayOrientation.HORIZONTAL
    val anchors = if (isHoriz) {
        listOf(SnapAnchor.TOP, SnapAnchor.CENTER_H, SnapAnchor.BOTTOM)
    } else {
        listOf(SnapAnchor.LEFT, SnapAnchor.CENTER_V, SnapAnchor.RIGHT)
    }

    var draftWakeWord by remember { mutableStateOf(SettingsStore.wakeWord) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.cardBg, RoundedCornerShape(16.dp))
            .border(1.dp, palette.cardBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(tr("Плавающее окно управления", "Floating Control Window"), color = palette.textPrimary, fontWeight = FontWeight.Bold)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tr("Показывать поверх всех окон", "Display over other apps"),
                color = palette.textPrimary,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Switch(
                checked = SettingsStore.overlayEnabled,
                onCheckedChange = {
                    if (it && !Settings.canDrawOverlays(context)) {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                    } else {
                        SettingsStore.overlayEnabled = it
                        SettingsStore.save(context)
                    }
                }
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OverlayOrientation.entries.forEach { orient ->
                val active = SettingsStore.overlayOrientation == orient
                Surface(
                    modifier = Modifier.weight(1f).clickable {
                        SettingsStore.overlayOrientation = orient
                        SettingsStore.overlaySnapAnchor = null
                        SettingsStore.save(context)
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = if (active) palette.accent else palette.bgPrimary,
                    border = BorderStroke(1.dp, if (active) palette.accent else palette.cardBorder)
                ) {
                    Text(
                        text = AppStrings.orientationTitle(orient),
                        color = if (active) Color.White else palette.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            }
        }

        Text(
            text = tr("Размер окна управления: ${(SettingsStore.overlayScale * 100).roundToInt()}%", "Control window size: ${(SettingsStore.overlayScale * 100).roundToInt()}%"),
            color = palette.textPrimary,
            fontSize = 13.sp
        )
        Slider(
            value = SettingsStore.overlayScale,
            onValueChange = {
                SettingsStore.overlayScale = it
                SettingsStore.save(context)
            },
            valueRange = 0.7f..1.5f
        )

        Text(
            text = tr(
                "Быстрое положение на экране (отжимается при ручном переносе):",
                "Quick screen position (resets when dragged manually):"
            ),
            color = palette.textPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(76.dp)
                .background(palette.bgPrimary, RoundedCornerShape(12.dp))
                .border(1.dp, palette.cardBorder, RoundedCornerShape(12.dp))
                .padding(8.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawLine(Color.Gray.copy(alpha = 0.35f), Offset(0f, h / 2f), Offset(w, h / 2f), 2f)
                drawLine(Color.Gray.copy(alpha = 0.35f), Offset(w / 2f, 0f), Offset(w / 2f, h), 2f)
            }
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                anchors.forEach { anchor ->
                    val selected = SettingsStore.overlaySnapAnchor == anchor
                    Surface(
                        modifier = Modifier.clickable {
                            SettingsStore.overlaySnapAnchor = anchor
                            SettingsStore.overlayPinned = true
                            SettingsStore.save(context)
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) palette.accent else palette.cardBg,
                        border = BorderStroke(1.dp, if (selected) palette.accent else palette.cardBorder)
                    ) {
                        Text(
                            text = AppStrings.anchorTitle(anchor),
                            color = if (selected) Color.White else palette.textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tr("Управление свайпами (влево / вправо)", "Swipe gestures (left / right)"),
                color = palette.textPrimary,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Switch(
                checked = SettingsStore.overlaySwipesEnabled,
                onCheckedChange = {
                    SettingsStore.overlaySwipesEnabled = it
                    SettingsStore.save(context)
                }
            )
        }

        HorizontalDivider(color = palette.cardBorder)

        Text(tr("Офлайн-голосовой ассистент", "Offline Voice Assistant"), color = palette.textPrimary, fontWeight = FontWeight.Bold)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tr("Голосовое управление без интернета", "Offline voice control"),
                color = palette.textPrimary,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Switch(
                checked = SettingsStore.voiceAssistantEnabled,
                onCheckedChange = {
                    SettingsStore.voiceAssistantEnabled = it
                    SettingsStore.save(context)
                }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tr("Требовать имя перед командой", "Require wake word before command"),
                color = palette.textPrimary,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Switch(
                checked = SettingsStore.voiceRequireWakeWord,
                onCheckedChange = {
                    SettingsStore.voiceRequireWakeWord = it
                    SettingsStore.save(context)
                }
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = tr("Имя ассистента (на русском или English):", "Assistant wake word (English or Russian):"),
                color = palette.textSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draftWakeWord,
                    onValueChange = { draftWakeWord = it },
                    textStyle = TextStyle(color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium),
                    placeholder = { Text(tr("Например: марчик / cruz", "e.g. marchik / cruz"), color = palette.textSecondary, fontSize = 14.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary,
                        focusedContainerColor = palette.bgPrimary,
                        unfocusedContainerColor = palette.bgPrimary,
                        cursorColor = palette.accent,
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.cardBorder
                    )
                )

                val isDirty = draftWakeWord.trim().lowercase() != SettingsStore.wakeWord.trim().lowercase()
                Surface(
                    modifier = Modifier
                        .size(44.dp)
                        .clickable {
                            val cleaned = draftWakeWord.trim().lowercase().ifEmpty { "марчик" }
                            draftWakeWord = cleaned
                            SettingsStore.wakeWord = cleaned
                            SettingsStore.save(context)
                            Toast.makeText(context, tr("Имя запомнено: $cleaned", "Wake word saved: $cleaned"), Toast.LENGTH_SHORT).show()
                        },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isDirty) palette.accentSecondary else palette.accent
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = tr("Утвердить имя", "Confirm wake word"),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        val wName = SettingsStore.wakeWord.ifBlank { "марчик" }
        Text(
            text = tr(
                "Статус: ${SettingsStore.voiceEngineStatus}\nКоманды (RU/EN): «$wName громче / louder», «тише / quieter», «мут / mute», «дальше / next», «назад / back», «пауза / pause», «играй / play».\nУслышано: ${SettingsStore.lastVoiceHeard}",
                "Status: ${SettingsStore.voiceEngineStatus}\nCommands (EN/RU): «$wName louder / громче», «quieter / тише», «mute», «next», «back», «pause», «play».\nHeard: ${SettingsStore.lastVoiceHeard}"
            ),
            color = palette.textSecondary,
            fontSize = 12.sp
        )
    }
}

private fun isAccessibilityServiceEnabled(context: Context): Boolean {
    val expectedId = "${context.packageName}/${HotspotAccessibilityService::class.java.name}"
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    return enabledServices.split(':').any { it.equals(expectedId, ignoreCase = true) }
}

private fun openHotspotSettingsDirect(context: Context) {
    val intents = listOf(
        Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings"),
        Intent().setClassName("com.android.settings", "com.android.settings.Settings\$TetherSettingsActivity"),
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    )
    for (i in intents) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
            return
        } catch (_: Exception) { }
    }
}

@Composable
private fun PhoneDriverSettingsTab(palette: SmartPalette, context: Context) {
    var hasAccessibility by remember { mutableStateOf(isAccessibilityServiceEnabled(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAccessibility = isAccessibilityServiceEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val wantsHotspot = SettingsStore.autoHotspotOnBt || SettingsStore.autoHotspotOnSpeed20

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.cardBg, RoundedCornerShape(16.dp))
            .border(1.dp, palette.cardBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(tr("Авто-раздача интернета (без Root)", "Auto Wi-Fi Hotspot (No Root)"), color = palette.textPrimary, fontWeight = FontWeight.Bold)

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = tr("Включать при Bluetooth авто", "Enable on Car Bluetooth"),
                color = palette.textPrimary,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Switch(
                checked = SettingsStore.autoHotspotOnBt,
                onCheckedChange = {
                    SettingsStore.autoHotspotOnBt = it
                    SettingsStore.save(context)
                }
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = tr("Включать при скорости больше 20 км/ч", "Enable when speed > 20 km/h"),
                color = palette.textPrimary,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Switch(
                checked = SettingsStore.autoHotspotOnSpeed20,
                onCheckedChange = {
                    SettingsStore.autoHotspotOnSpeed20 = it
                    SettingsStore.save(context)
                }
            )
        }

        if (wantsHotspot) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFF59E0B).copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                    .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (hasAccessibility) tr("Служба авто-нажатия активна", "Auto-tap service active") else tr("Для авто-включения точки доступа:", "For automatic hotspot toggle:"),
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Button(
                    onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                ) {
                    Text(tr("1. Включить в Доступности", "1. Enable in Accessibility"), fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { openHotspotSettingsDirect(context) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(tr("2. Проверить экран Модема", "2. Check Hotspot Screen"), fontSize = 12.sp)
                }
            }
        }

        HorizontalDivider(color = palette.cardBorder)

        Text(tr("Маршрутизация звука (Музыка / Гарнитура)", "Audio Routing (Music / Headset)"), color = palette.textPrimary, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = tr("Звонки в гарнитуру, музыка в авто", "Calls to headset, music to car"),
                color = palette.textPrimary,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Switch(
                checked = SettingsStore.splitAudioRoutingEnabled,
                onCheckedChange = {
                    SettingsStore.splitAudioRoutingEnabled = it
                    SettingsStore.save(context)
                }
            )
        }

        HorizontalDivider(color = palette.cardBorder)

        val parkedInfo = if (SettingsStore.parkedLat != null)
            tr(
                "Последняя точка: ${SettingsStore.parkedTime} (${String.format("%.4f", SettingsStore.parkedLat)}, ${String.format("%.4f", SettingsStore.parkedLon)})",
                "Last spot: ${SettingsStore.parkedTime} (${String.format("%.4f", SettingsStore.parkedLat)}, ${String.format("%.4f", SettingsStore.parkedLon)})"
            )
        else tr("Парковка ещё не фиксировалась (запишется при отключении BT)", "Parking spot not recorded yet (saves on BT disconnect)")
        Text(parkedInfo, color = palette.textSecondary, fontSize = 12.sp)
    }
}

@Composable
private fun DisplayThemeSettingsTab(palette: SmartPalette, context: Context) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.cardBg, RoundedCornerShape(16.dp))
            .border(1.dp, palette.cardBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(tr("Язык интерфейса / Language", "Language / Язык интерфейса"), color = palette.textPrimary, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            AppLanguage.entries.forEach { lang ->
                val active = SettingsStore.appLanguage == lang
                val shortTitle = when (lang) {
                    AppLanguage.AUTO -> tr("Авто", "Auto")
                    AppLanguage.RU -> "Русский"
                    AppLanguage.EN -> "English"
                }
                Surface(
                    modifier = Modifier.weight(1f).clickable {
                        SettingsStore.appLanguage = lang
                        SettingsStore.save(context)
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = if (active) palette.accent else palette.bgPrimary,
                    border = BorderStroke(1.dp, if (active) palette.accent else palette.cardBorder)
                ) {
                    Text(
                        text = shortTitle,
                        color = if (active) Color.White else palette.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            }
        }

        HorizontalDivider(color = palette.cardBorder)

        Text(tr("Канал управления громкостью", "Volume Control Channel"), color = palette.textPrimary, fontWeight = FontWeight.Bold)
        AudioControlMethod.entries.forEach { method ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable {
                    SettingsStore.audioControlMethod = method
                    SettingsStore.detectedAudioBackend = tr(method.titleRu, method.titleEn)
                    SettingsStore.save(context)
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = SettingsStore.audioControlMethod == method, onClick = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(tr(method.titleRu, method.titleEn), color = palette.textPrimary, fontSize = 14.sp)
            }
        }

        HorizontalDivider(color = palette.cardBorder)

        Text(tr("Источник скорости", "Speed Source"), color = palette.textPrimary, fontWeight = FontWeight.Bold)
        SpeedSourceMode.entries.forEach { mode ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { SettingsStore.speedSourceMode = mode; SettingsStore.save(context) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = SettingsStore.speedSourceMode == mode, onClick = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(AppStrings.speedModeTitle(mode), color = palette.textPrimary, fontSize = 14.sp)
            }
        }

        HorizontalDivider(color = palette.cardBorder)

        Text(tr("Тема оформления (День / Ночь)", "Theme (Day / Night)"), color = palette.textPrimary, fontWeight = FontWeight.Bold)
        DayNightAutoMode.entries.forEach { mode ->
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable {
                        SettingsStore.dayNightAutoMode = mode
                        SettingsStore.save(context)
                    },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = SettingsStore.dayNightAutoMode == mode, onClick = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(AppStrings.dayNightTitle(mode), color = palette.textPrimary, fontSize = 14.sp)
                }

                if (mode == DayNightAutoMode.MANUAL && SettingsStore.dayNightAutoMode == DayNightAutoMode.MANUAL) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 32.dp, top = 4.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            modifier = Modifier.weight(1f).clickable {
                                SettingsStore.manualNightTheme = false
                                SettingsStore.save(context)
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (!SettingsStore.manualNightTheme) palette.accent else palette.bgPrimary,
                            border = BorderStroke(
                                1.dp,
                                if (!SettingsStore.manualNightTheme) palette.accent else palette.cardBorder
                            )
                        ) {
                            Text(
                                text = tr("☀️ Дневная", "☀️ Day"),
                                color = if (!SettingsStore.manualNightTheme) Color.White else palette.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }

                        Surface(
                            modifier = Modifier.weight(1f).clickable {
                                SettingsStore.manualNightTheme = true
                                SettingsStore.save(context)
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (SettingsStore.manualNightTheme) palette.accent else palette.bgPrimary,
                            border = BorderStroke(
                                1.dp,
                                if (SettingsStore.manualNightTheme) palette.accent else palette.cardBorder
                            )
                        ) {
                            Text(
                                text = tr("🌙 Ночная", "🌙 Night"),
                                color = if (SettingsStore.manualNightTheme) Color.White else palette.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = palette.cardBorder)

        Text(tr("Ориентация и масштаб экрана", "Screen Orientation & Scale"), color = palette.textPrimary, fontWeight = FontWeight.Bold)
        ScreenOverrideMode.entries.forEach { mode ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { SettingsStore.screenOverrideMode = mode; SettingsStore.save(context) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = SettingsStore.screenOverrideMode == mode, onClick = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(AppStrings.screenModeTitle(mode), color = palette.textPrimary, fontSize = 14.sp)
            }
        }

        Text(tr("Масштаб интерфейса: ${(SettingsStore.uiScale * 100).roundToInt()}%", "UI Scale: ${(SettingsStore.uiScale * 100).roundToInt()}%"), color = palette.textPrimary, fontSize = 14.sp)
        Slider(
            value = SettingsStore.uiScale,
            onValueChange = { SettingsStore.uiScale = it; SettingsStore.save(context) },
            valueRange = 0.8f..1.3f
        )

        HorizontalDivider(color = palette.cardBorder)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tr("Автозапуск при включении", "Auto-start on boot"),
                color = palette.textPrimary,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Switch(
                checked = SettingsStore.autoStartOnBoot,
                onCheckedChange = {
                    SettingsStore.autoStartOnBoot = it
                    SettingsStore.save(context)
                }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tr("Заставка при запуске", "Startup splash animation"),
                color = palette.textPrimary,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Switch(
                checked = SettingsStore.splashScreenEnabled,
                onCheckedChange = {
                    SettingsStore.splashScreenEnabled = it
                    SettingsStore.save(context)
                }
            )
        }
    }
}

@Composable
private fun ProLicenseTab(palette: SmartPalette, context: Context) {
    val deviceId = remember { HardwareInfo.getDeviceId(context) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.cardBg, RoundedCornerShape(16.dp))
            .border(1.dp, palette.cardBorder, RoundedCornerShape(16.dp))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = palette.accentSecondary.copy(alpha = 0.18f)
        ) {
            Text(
                text = tr("PRO ТЕСТОВЫЙ РЕЖИМ АКТИВЕН", "PRO BETA TEST MODE ACTIVE"),
                color = palette.accentSecondary,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        Text(
            text = tr("ID устройства:", "Device ID:"),
            color = palette.textSecondary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.bgPrimary, RoundedCornerShape(12.dp))
                .padding(vertical = 12.dp, horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = deviceId,
                color = palette.textPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                softWrap = false
            )
        }

        Button(
            onClick = {
                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("Device ID", deviceId))
                Toast.makeText(context, tr("ID скопирован: $deviceId", "ID copied: $deviceId"), Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(tr("Скопировать ID устройства", "Copy Device ID"))
        }

        Text(
            text = "${SettingsStore.detectedHardwareProfile}\n${tr("Аудиошина", "Audio bus")}: ${SettingsStore.detectedAudioBackend}",
            color = palette.textSecondary,
            fontSize = 11.sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun DiagnosticLogDialog(palette: SmartPalette, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val hwInfo = remember { HardwareInfo.getPlatformSummary(context) + " | ID: " + HardwareInfo.getDeviceId(context) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .background(palette.bgPrimary, RoundedCornerShape(24.dp))
                .border(1.dp, palette.cardBorder, RoundedCornerShape(24.dp))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(tr("Диагностический лог", "Diagnostic Log"), color = palette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = tr("Закрыть", "Close"), tint = palette.textPrimary)
                }
            }

            Text(hwInfo, color = palette.textSecondary, fontSize = 11.sp)
            Spacer(modifier = Modifier.height(8.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(palette.cardBg, RoundedCornerShape(12.dp))
                    .padding(10.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AppLog.entries.forEach { entry ->
                    val color = when (entry.level) {
                        "ERR" -> Color(0xFFEF4444)
                        "WARN" -> Color(0xFFF59E0B)
                        else -> palette.textPrimary
                    }
                    Text(
                        text = "[${entry.timestamp}] ${entry.tag}: ${entry.message}",
                        color = color,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Button(
                onClick = {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("SmartDriveLog", AppLog.exportText(hwInfo)))
                    Toast.makeText(context, tr("Отчёт скопирован в буфер", "Log copied to clipboard"), Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(tr("Скопировать весь лог", "Copy Full Log"))
            }
        }
    }
}
