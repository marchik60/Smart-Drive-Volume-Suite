package com.smartvolume.pro.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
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
import com.smartvolume.pro.service.HotspotAccessibilityService
import kotlin.math.roundToInt

@Composable
fun MainScreen() {
    val palette = getActivePalette()
    val baseDensity = LocalDensity.current
    val scaledDensity = Density(
        density = baseDensity.density * SettingsStore.uiScale,
        fontScale = baseDensity.fontScale * SettingsStore.uiScale
    )

    var showSettings by remember { mutableStateOf(false) }
    var initialSettingsTab by remember { mutableIntStateOf(0) }
    var showLogDialog by remember { mutableStateOf(false) }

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
                        modifier = Modifier.weight(1.15f).fillMaxWidth(),
                        onOpenPro = {
                            initialSettingsTab = 4
                            showSettings = true
                        }
                    )
                    ControlAndSuiteCard(palette, Modifier.weight(1f).fillMaxWidth())
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    SpeedometerCard(
                        palette = palette,
                        modifier = Modifier.weight(1.1f).fillMaxHeight(),
                        onOpenPro = {
                            initialSettingsTab = 4
                            showSettings = true
                        }
                    )
                    ControlAndSuiteCard(palette, Modifier.weight(1f).fillMaxHeight())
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
            border = androidx.compose.foundation.BorderStroke(1.dp, if (hasErr) Color(0xFFEF4444) else palette.cardBorder)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Terminal,
                    contentDescription = "Лог",
                    tint = if (hasErr) Color(0xFFEF4444) else palette.textSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Лог", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }

        Surface(
            modifier = Modifier
                .size(36.dp)
                .clickable { onOpenSettings() },
            shape = RoundedCornerShape(12.dp),
            color = palette.cardBg,
            border = androidx.compose.foundation.BorderStroke(1.dp, palette.cardBorder)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Default.Settings,
                    contentDescription = "Настройки",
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
    val source = SettingsStore.activeSpeedSource
    val sats = SettingsStore.connectedSatellites

    val sourceLabel = when (source) {
        "GPS" -> if (sats > 0) "GPS · $sats сп." else "GPS"
        else -> source
    }
    val sourceColor = when (source) {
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
                border = androidx.compose.foundation.BorderStroke(1.dp, palette.accent.copy(alpha = 0.4f))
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
                text = "км/ч",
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

    Column(
        modifier = modifier
            .shadow(10.dp, RoundedCornerShape(24.dp))
            .background(palette.cardBg, RoundedCornerShape(24.dp))
            .border(1.dp, palette.cardBorder, RoundedCornerShape(24.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text("Автогромкость", color = palette.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("Пресет: ${SettingsStore.activePreset}", color = palette.textSecondary, fontSize = 12.sp)
            }
            Switch(
                checked = SettingsStore.isEnabled,
                onCheckedChange = {
                    SettingsStore.isEnabled = it
                    SettingsStore.save(context)
                }
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (SettingsStore.isEnabled) "+$boost" else "ВЫКЛ",
                color = if (boost > 0 && SettingsStore.isEnabled) palette.accentSecondary else palette.textPrimary,
                fontSize = 46.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "База: $base  |  Итого: $total",
                color = palette.textSecondary,
                fontSize = 13.sp
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickModuleToggle(
                    title = "Пилюля",
                    active = SettingsStore.overlayEnabled,
                    palette = palette,
                    modifier = Modifier.weight(1f)
                ) {
                    if (!Settings.canDrawOverlays(context)) {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                    } else {
                        SettingsStore.overlayEnabled = !SettingsStore.overlayEnabled
                        SettingsStore.save(context)
                    }
                }

                val voiceTitle = SettingsStore.wakeWord.replaceFirstChar { it.uppercase() }.ifBlank { "Марчик" }
                QuickModuleToggle(
                    title = voiceTitle,
                    active = SettingsStore.voiceAssistantEnabled,
                    palette = palette,
                    modifier = Modifier.weight(1f)
                ) {
                    SettingsStore.voiceAssistantEnabled = !SettingsStore.voiceAssistantEnabled
                    SettingsStore.save(context)
                }
            }

            Button(
                onClick = {
                    if (SettingsStore.isCarConnected || HardwareInfo.isHeadUnit()) {
                        Toast.makeText(context, "Вы уже нашли своё авто!", Toast.LENGTH_LONG).show()
                    } else {
                        val lat = SettingsStore.parkedLat
                        val lon = SettingsStore.parkedLon
                        if (lat != null && lon != null) {
                            val geoUri = Uri.parse("geo:$lat,$lon?q=$lat,$lon(Мой автомобиль)")
                            val mapIntent = Intent(Intent.ACTION_VIEW, geoUri)
                            try {
                                context.startActivity(mapIntent)
                            } catch (_: Exception) {
                                Toast.makeText(context, "Навигатор не найден ($lat, $lon)", Toast.LENGTH_LONG).show()
                            }
                        } else {
                            Toast.makeText(context, "Координаты парковки ещё не записаны", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
            ) {
                Icon(Icons.Default.DirectionsCar, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Найти автомобиль", fontWeight = FontWeight.SemiBold)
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
    Surface(
        modifier = modifier.clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        color = if (active) palette.accentSecondary.copy(alpha = 0.2f) else palette.bgPrimary,
        border = androidx.compose.foundation.BorderStroke(1.dp, if (active) palette.accentSecondary else palette.cardBorder)
    ) {
        Text(
            text = if (active) "$title: ВКЛ" else "$title: ВЫКЛ",
            color = if (active) palette.accentSecondary else palette.textSecondary,
            fontSize = 12.sp,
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
    val tabs = listOf("Кривая", "Оверлей/Голос", "Смартфон", "Экран/Темы", "Pro и ID")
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
                Text("Настройки", color = palette.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Закрыть", tint = palette.textPrimary)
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
        border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) palette.accent else palette.cardBorder)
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
    val isCustomMode = SettingsStore.activePreset == "Свой"

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Тихий", "Город", "Трасса", "Свой").forEach { preset ->
            val active = SettingsStore.activePreset == preset
            Surface(
                modifier = Modifier.weight(1f).clickable { SettingsStore.applyPreset(preset, context) },
                shape = RoundedCornerShape(12.dp),
                color = if (active) palette.accent else palette.cardBg,
                border = androidx.compose.foundation.BorderStroke(1.dp, if (active) palette.accent else palette.cardBorder)
            ) {
                Text(
                    preset,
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
            text = if (isCustomMode) "Тяните точки" else "Фиксированный профиль",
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
        Text("Плавность реакции: ${SettingsStore.smoothingSeconds} сек.", color = palette.textPrimary, fontSize = 14.sp)
        Slider(
            value = SettingsStore.smoothingSeconds.toFloat(),
            onValueChange = { SettingsStore.smoothingSeconds = it.roundToInt(); SettingsStore.save(context) },
            valueRange = 1f..8f,
            steps = 6
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Безопасный старт ГУ (до ${SettingsStore.safeStartVolume})",
                color = palette.textPrimary,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Switch(checked = SettingsStore.safeStartEnabled, onCheckedChange = { SettingsStore.safeStartEnabled = it; SettingsStore.save(context) })
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Умный светофор (тише на 0 км/ч)",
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.cardBg, RoundedCornerShape(16.dp))
            .border(1.dp, palette.cardBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Плавающая панель (Пилюля)", color = palette.textPrimary, fontWeight = FontWeight.Bold)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Показывать поверх всех окон",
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

        // Режим панели: Пилюля (свободная) / Виджет (во весь край)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OverlayDockMode.entries.forEach { mode ->
                val active = SettingsStore.overlayDockMode == mode
                Surface(
                    modifier = Modifier.weight(1f).clickable {
                        SettingsStore.overlayDockMode = mode
                        if (mode == OverlayDockMode.DOCK_BAR) {
                            SettingsStore.overlayPinned = true
                        }
                        SettingsStore.save(context)
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = if (active) palette.accent else palette.bgPrimary,
                    border = androidx.compose.foundation.BorderStroke(1.dp, if (active) palette.accent else palette.cardBorder)
                ) {
                    Text(
                        text = mode.title,
                        color = if (active) Color.White else palette.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            }
        }
        
        // Ориентация пилюли: Вертикальная / Горизонтальная
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OverlayOrientation.entries.forEach { orient ->
                val active = SettingsStore.overlayOrientation == orient
                Surface(
                    modifier = Modifier.weight(1f).clickable {
                        SettingsStore.overlayOrientation = orient
                        SettingsStore.overlaySnapAnchor = if (orient == OverlayOrientation.HORIZONTAL) SnapAnchor.BOTTOM else SnapAnchor.LEFT
                        SettingsStore.save(context)
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = if (active) palette.accent else palette.bgPrimary,
                    border = androidx.compose.foundation.BorderStroke(1.dp, if (active) palette.accent else palette.cardBorder)
                ) {
                    Text(
                        text = orient.title,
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
            text = "Размер панели: ${(SettingsStore.overlayScale * 100).roundToInt()}%",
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

        // График жёсткой привязки пилюли к краю/центру
        Text(
            text = "Жёсткая привязка позиции:",
            color = palette.textPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .background(palette.bgPrimary, RoundedCornerShape(12.dp))
                .border(1.dp, palette.cardBorder, RoundedCornerShape(12.dp))
                .padding(8.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawLine(
                    color = Color.Gray.copy(alpha = 0.35f),
                    start = Offset(0f, h / 2f),
                    end = Offset(w, h / 2f),
                    strokeWidth = 2f
                )
                drawLine(
                    color = Color.Gray.copy(alpha = 0.35f),
                    start = Offset(w / 2f, 0f),
                    end = Offset(w / 2f, h),
                    strokeWidth = 2f
                )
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
                            SettingsStore.save(context)
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) palette.accent else palette.cardBg,
                        border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) palette.accent else palette.cardBorder)
                    ) {
                        Text(
                            text = anchor.title,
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
                text = "Управление свайпами (влево / вправо)",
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

        Text(
            text = "Тяните за верхнюю ручку (или используйте закреп 📌/🔓 внизу пилюли). Нажатие на цифру громкости открывает системный слайдер.",
            color = palette.textSecondary,
            fontSize = 11.sp
        )

        HorizontalDivider(color = palette.cardBorder)

        Text("Офлайн-голосовой ассистент", color = palette.textPrimary, fontWeight = FontWeight.Bold)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Голосовое управление без интернета",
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

        OutlinedTextField(
            value = SettingsStore.wakeWord,
            onValueChange = {
                SettingsStore.wakeWord = it
                SettingsStore.save(context)
            },
            textStyle = TextStyle(color = palette.textPrimary, fontSize = 14.sp),
            label = { Text("Имя ассистента (на что отзываться)", color = palette.textSecondary, fontSize = 12.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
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

        val wName = SettingsStore.wakeWord.ifBlank { "марчик" }
        Text(
            text = "Статус: ${SettingsStore.voiceEngineStatus}\nКоманды: «$wName громче», «тише», «мут», «дальше», «назад», «пауза», «играй».\nУслышано: ${SettingsStore.lastVoiceHeard}",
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
        Text("Авто-раздача интернета (без Root)", color = palette.textPrimary, fontWeight = FontWeight.Bold)

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Включать при Bluetooth авто",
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
                text = "Включать при скорости больше 20 км/ч",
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
                    text = if (hasAccessibility) "Служба активна" else "Настройка авто-включения точки доступа:",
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
                    Text("Открыть Доступность", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { openHotspotSettingsDirect(context) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Открыть Точка доступа и модем", fontSize = 12.sp)
                }
            }
        }

        HorizontalDivider(color = palette.cardBorder)

        Text("Маршрутизация звука (Музыка / Гарнитура)", color = palette.textPrimary, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Звонки в гарнитуру, музыка в авто",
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
            "Последняя точка: ${SettingsStore.parkedTime} (${String.format("%.4f", SettingsStore.parkedLat)}, ${String.format("%.4f", SettingsStore.parkedLon)})"
        else "Парковка ещё не фиксировалась (запишется при отключении BT)"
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
        Text("Источник скорости", color = palette.textPrimary, fontWeight = FontWeight.Bold)
        SpeedSourceMode.entries.forEach { mode ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { SettingsStore.speedSourceMode = mode; SettingsStore.save(context) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = SettingsStore.speedSourceMode == mode, onClick = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(mode.title, color = palette.textPrimary, fontSize = 14.sp)
            }
        }

        HorizontalDivider(color = palette.cardBorder)

        Text("Автосмена День / Ночь", color = palette.textPrimary, fontWeight = FontWeight.Bold)
        DayNightAutoMode.entries.forEach { mode ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable {
                    SettingsStore.dayNightAutoMode = mode
                    SettingsStore.save(context)
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = SettingsStore.dayNightAutoMode == mode, onClick = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(mode.title, color = palette.textPrimary, fontSize = 14.sp)
            }
        }

        HorizontalDivider(color = palette.cardBorder)

        Text("Тема оформления", color = palette.textPrimary, fontWeight = FontWeight.Bold)
        AppThemeMode.entries.forEach { theme ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable {
                    SettingsStore.themeMode = theme
                    if (theme == AppThemeMode.AIR_3D) {
                        SettingsStore.dayNightAutoMode = DayNightAutoMode.MANUAL
                    } else if (SettingsStore.dayNightAutoMode == DayNightAutoMode.MANUAL) {
                        SettingsStore.dayNightAutoMode = DayNightAutoMode.SYSTEM
                    }
                    SettingsStore.save(context)
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = SettingsStore.themeMode == theme, onClick = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(theme.title, color = palette.textPrimary, fontSize = 14.sp)
            }
        }

        HorizontalDivider(color = palette.cardBorder)

        Text("Ориентация и масштаб экрана", color = palette.textPrimary, fontWeight = FontWeight.Bold)
        ScreenOverrideMode.entries.forEach { mode ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { SettingsStore.screenOverrideMode = mode; SettingsStore.save(context) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = SettingsStore.screenOverrideMode == mode, onClick = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(mode.title, color = palette.textPrimary, fontSize = 14.sp)
            }
        }

        Text("Масштаб интерфейса: ${(SettingsStore.uiScale * 100).roundToInt()}%", color = palette.textPrimary, fontSize = 14.sp)
        Slider(
            value = SettingsStore.uiScale,
            onValueChange = { SettingsStore.uiScale = it; SettingsStore.save(context) },
            valueRange = 0.8f..1.3f
        )
    }
}

@Composable
private fun ProLicenseTab(palette: SmartPalette, context: Context) {
    val deviceId = remember { HardwareInfo.getDeviceId(context) }
    val platformSummary = remember { HardwareInfo.getPlatformSummary(context) }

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
                text = "PRO ТЕСТОВЫЙ РЕЖИМ АКТИВЕН",
                color = palette.accentSecondary,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        Text(
            text = "ID устройства:",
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
                Toast.makeText(context, "ID скопирован: $deviceId", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Скопировать ID устройства")
        }

        Text(
            text = platformSummary,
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
                Text("Диагностический лог", color = palette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Закрыть", tint = palette.textPrimary)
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
                    Toast.makeText(context, "Отчёт скопирован в буфер", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Скопировать весь лог")
            }
        }
    }
}
