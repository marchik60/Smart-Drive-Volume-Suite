package com.smartvolume.pro.ui

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.*
import com.smartvolume.pro.network.HotspotController
import com.smartvolume.pro.service.SmartDriveService
import com.smartvolume.pro.voice.OfflineVoiceEngine
import com.smartvolume.pro.voice.SpeechEngineCheckResult
import kotlin.math.roundToInt

@Composable
fun MainScreen(
    openSettingsInitially: Boolean = false,
    onRequestPermissions: () -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isNight = SettingsStore.isNightActive

    val isLandscape = when (SettingsStore.screenOrientationMode) {
        ScreenOrientationMode.LANDSCAPE -> true
        ScreenOrientationMode.PORTRAIT -> false
        ScreenOrientationMode.AUTO -> configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    }

    val bgGradient = if (isNight) {
        Brush.verticalGradient(listOf(Color(0xFF04070F), Color(0xFF0A1120)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFE2E8F0), Color(0xFFF8FAFC)))
    }
    val cardBg = if (isNight) Color(0xFF0F172A) else Color.White
    val cardBorder = if (isNight) Color(0xFF1E293B) else Color(0xFFE2E8F0)
    val textPrimary = if (isNight) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textSecondary = if (isNight) Color(0xFF94A3B8) else Color(0xFF64748B)
    val accentBlue = if (isNight) Color(0xFF38BDF8) else Color(0xFF2563EB)
    val softFill = if (isNight) Color(0xFF1E293B) else Color(0xFFF8FAFC)

    var showSettings by remember { mutableStateOf(openSettingsInitially) }
    var showLogs by remember { mutableStateOf(false) }
    var showSplashPreview by remember { mutableStateOf(false) }
    var speechCheckDialog by remember { mutableStateOf<SpeechEngineCheckResult?>(null) }

    LaunchedEffect(Unit) {
        VolumeController.autoDetectAndInit(context)
        HotspotController.startMonitoring(context)
        OfflineVoiceEngine.checkSpeechCapabilities(context) { result ->
            if (!result.isRecognizerAvailable || !result.isTtsAndLanguageReady) {
                speechCheckDialog = result
            }
        }
    }

    LaunchedEffect(openSettingsInitially) {
        if (openSettingsInitially) showSettings = true
    }

    if (showSplashPreview) {
        SplashScreen(onFinished = { showSplashPreview = false })
        return
    }

    val speedKmh = SettingsStore.currentSpeedKmh.roundToInt()
    val boost = SettingsStore.currentVolumeBoost
    val baseVol = SettingsStore.baseVolume
    val totalVol = VolumeController.getDisplayVolume(context)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgGradient)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Верхняя панель с 3D-кнопками
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFF2563EB), Color(0xFF06B6D4)))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                                       Column {
                        Text(
                            text = "Smart Drive Suite v. 2.0",
                            color = textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${SettingsStore.audioControlMethod.name} • 0..${SettingsStore.maxVolumeSteps}",
                            color = accentBlue,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TactileButton3D(
                        onClick = { showLogs = true },
                        isNight = isNight,
                        cornerRadius = 12.dp,
                        modifier = Modifier.height(38.dp).padding(horizontal = 2.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Terminal, contentDescription = null, tint = textSecondary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(AppStrings.tr("Лог", "Log"), color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    TactileButton3D(
                        onClick = { showSettings = true },
                        isNight = isNight,
                        cornerRadius = 12.dp,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = null, tint = textPrimary, modifier = Modifier.size(20.dp))
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Карточка №1: 3D-спидометр и модули управления
            val speedAndTogglesCard: @Composable (Modifier) -> Unit = { mod ->
                Card3D(
                    isNight = isNight,
                    modifier = mod
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when (SettingsStore.activeSpeedSource) {
                                            "CAN" -> Color(0xFF10B981)
                                            "GPS" -> Color(0xFF38BDF8)
                                            else -> Color(0xFFF59E0B)
                                        }
                                    )
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = AppStrings.translateSpeedSource(SettingsStore.activeSpeedSource),
                                color = when (SettingsStore.activeSpeedSource) {
                                    "CAN" -> Color(0xFF10B981)
                                    "GPS" -> accentBlue
                                    else -> Color(0xFFF59E0B)
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                       Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = accentBlue.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, accentBlue.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = "v. 2.0",
                                color = accentBlue,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // 3D-шкала спидометра по центру
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Speedometer3DGauge(
                            speedKmh = speedKmh,
                            unitLabel = AppStrings.tr("км/ч", "km/h"),
                            isNight = isNight,
                            accentBlue = accentBlue,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            modifier = Modifier.size(if (isLandscape) 152.dp else 174.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TactileButton3D(
                            onClick = {
                                if (!Settings.canDrawOverlays(context)) {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            Uri.parse("package:${context.packageName}")
                                        )
                                    )
                                } else {
                                    SettingsStore.overlayEnabled = !SettingsStore.overlayEnabled
                                    SettingsStore.save(context)
                                }
                            },
                            isNight = isNight,
                            accentColor = if (SettingsStore.overlayEnabled) accentBlue else null,
                            cornerRadius = 14.dp,
                            modifier = Modifier.weight(1f).height(42.dp)
                        ) {
                            Text(
                                text = AppStrings.tr(
                                    if (SettingsStore.overlayEnabled) "Окно: ВКЛ" else "Окно: ВЫКЛ",
                                    if (SettingsStore.overlayEnabled) "Window: ON" else "Window: OFF"
                                ),
                                color = if (SettingsStore.overlayEnabled) Color.White else textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }

                        val wakeDisplay = SettingsStore.wakeWord.replaceFirstChar { it.uppercase() }.ifBlank {
                            AppStrings.tr("Марчик", "Marchik")
                        }
                        TactileButton3D(
                            onClick = {
                                val nextState = !SettingsStore.voiceAssistantEnabled
                                if (nextState) {
                                    onRequestPermissions()
                                    OfflineVoiceEngine.checkSpeechCapabilities(context) { res ->
                                        if (!res.isRecognizerAvailable || !res.isTtsAndLanguageReady) {
                                            speechCheckDialog = res
                                        }
                                    }
                                }
                                SettingsStore.voiceAssistantEnabled = nextState
                                SettingsStore.save(context)
                            },
                            isNight = isNight,
                            accentColor = if (SettingsStore.voiceAssistantEnabled) Color(0xFF10B981) else null,
                            cornerRadius = 14.dp,
                            modifier = Modifier.weight(1f).height(42.dp)
                        ) {
                            Text(
                                text = "$wakeDisplay: ${if (SettingsStore.voiceAssistantEnabled) AppStrings.tr("ВКЛ", "ON") else AppStrings.tr("ВЫКЛ", "OFF")}",
                                color = if (SettingsStore.voiceAssistantEnabled) Color.White else textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Карточка №2: 3D-управление звуком ("+" / "-" / MUTE) и пресеты
            val controlCard: @Composable (Modifier) -> Unit = { mod ->
                Card3D(
                    isNight = isNight,
                    modifier = mod
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = AppStrings.tr("Автогромкость", "Auto Volume"),
                            color = textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Switch(
                            checked = SettingsStore.isEnabled,
                            onCheckedChange = {
                                SettingsStore.isEnabled = it
                                VolumeController.applyTargetVolume(context, VolumeController.getDisplayVolume(context), showSystemUi = false)
                                SettingsStore.save(context)
                            }
                        )
                    }

                    // 3D-переключатель режимов
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PresetMode.values().forEach { mode ->
                            val selected = SettingsStore.activePreset == mode
                            TactileButton3D(
                                onClick = {
                                    SettingsStore.applyPreset(mode)
                                    SettingsStore.save(context)
                                },
                                isNight = isNight,
                                accentColor = if (selected) accentBlue else null,
                                cornerRadius = 13.dp,
                                modifier = Modifier.weight(1f).height(38.dp)
                            ) {
                                Text(
                                    text = AppStrings.presetName(mode),
                                    color = if (selected) Color.White else textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // 3D-блок ручной регулировки громкости ("-" / Уровень / "+" / MUTE)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TactileButton3D(
                            onClick = { VolumeController.stepVolume(context, -1, showUi = true) },
                            isNight = isNight,
                            cornerRadius = 16.dp,
                            modifier = Modifier.size(54.dp)
                        ) {
                            Icon(Icons.Rounded.Remove, contentDescription = "-", tint = textPrimary, modifier = Modifier.size(28.dp))
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (SettingsStore.isMuted) "MUTE" else "$totalVol",
                                color = if (SettingsStore.isMuted) Color(0xFFEF4444) else textPrimary,
                                fontSize = 36.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = AppStrings.tr(
                                    "База: $baseVol  |  Авто: +$boost",
                                    "Base: $baseVol  |  Boost: +$boost"
                                ),
                                color = textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        TactileButton3D(
                            onClick = { VolumeController.stepVolume(context, 1, showUi = true) },
                            isNight = isNight,
                            accentColor = accentBlue,
                            cornerRadius = 16.dp,
                            modifier = Modifier.size(54.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "+", tint = Color.White, modifier = Modifier.size(28.dp))
                        }

                        TactileButton3D(
                            onClick = { VolumeController.toggleMute(context) },
                            isNight = isNight,
                            accentColor = if (SettingsStore.isMuted) Color(0xFFEF4444) else null,
                            cornerRadius = 16.dp,
                            modifier = Modifier.size(54.dp)
                        ) {
                            Icon(
                                imageVector = if (SettingsStore.isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                contentDescription = "Mute",
                                tint = if (SettingsStore.isMuted) Color.White else textPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    // Нижний ряд 3D-кнопок: Найти авто и Выход
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TactileButton3D(
                            onClick = {
                                val lat = SettingsStore.parkedLat
                                val lon = SettingsStore.parkedLon
                                if (lat != null && lon != null) {
                                    val uri = Uri.parse("geo:$lat,$lon?q=$lat,$lon(Car)")
                                    context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                } else {
                                    AppLog.i("PARK", AppStrings.tr("Координаты парковки ещё не сохранены", "Parking spot not saved yet"))
                                }
                            },
                            isNight = isNight,
                            accentColor = accentBlue,
                            cornerRadius = 14.dp,
                            modifier = Modifier.weight(1.35f).height(44.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.DirectionsCar, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (SettingsStore.parkedTime.isNotEmpty())
                                        AppStrings.tr("Авто (${SettingsStore.parkedTime})", "Car (${SettingsStore.parkedTime})")
                                    else
                                        AppStrings.tr("Найти авто", "Find Car"),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }

                        TactileButton3D(
                            onClick = {
                                context.stopService(Intent(context, SmartDriveService::class.java))
                                (context as? Activity)?.finishAffinity()
                            },
                            isNight = isNight,
                            cornerRadius = 14.dp,
                            modifier = Modifier.weight(0.65f).height(44.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = AppStrings.tr("Выход", "Exit"),
                                    color = Color(0xFFEF4444),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            }

            if (isLandscape) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    speedAndTogglesCard(Modifier.weight(1f).fillMaxHeight())
                    controlCard(Modifier.weight(1.1f).fillMaxHeight())
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    speedAndTogglesCard(Modifier.weight(1.02f).fillMaxWidth())
                    controlCard(Modifier.weight(0.98f).fillMaxWidth())
                }
            }
        }
    }

    speechCheckDialog?.let { info ->
        AlertDialog(
            onDismissRequest = { speechCheckDialog = null },
            title = {
                Text(
                    text = AppStrings.tr("Требуется голосовой компонент", "Voice Component Required"),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = AppStrings.tr(
                            "На устройстве не обнаружены компоненты для голосового управления:",
                            "Required voice control components are missing on this device:"
                        )
                    )
                    Text(
                        text = info.missingDetails,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFEF4444)
                    )
                    Text(
                        text = if (info.hasInternet)
                            AppStrings.tr("Скачать и установить языковой пакет сейчас?", "Download and install language pack now?")
                        else
                            AppStrings.tr("Подключите интернет и установите голосовой пакет в настройках Android.", "Connect internet and install TTS voice data in Android settings.")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        speechCheckDialog = null
                        OfflineVoiceEngine.openInstallVoiceData(context)
                    }
                ) {
                    Text(AppStrings.tr("Открыть настройки речи", "Open Speech Settings"))
                }
            },
            dismissButton = {
                TextButton(onClick = { speechCheckDialog = null }) {
                    Text(AppStrings.tr("Позже", "Later"))
                }
            }
        )
    }

    if (showSettings) {
        SettingsModalDialog(
            isNight = isNight,
            onPreviewSplash = {
                showSettings = false
                showSplashPreview = true
            },
            onDismiss = { showSettings = false }
        )
    }

    if (showLogs) {
        LogsModalDialog(
            isNight = isNight,
            onDismiss = { showLogs = false }
        )
    }
}

@Composable
private fun SpeedBoostCurveChart(
    isNight: Boolean,
    accentBlue: Color,
    textSecondary: Color
) {
    val gridColor = if (isNight) Color(0xFF1E293B) else Color(0xFFE2E8F0)
    val fillAreaColor = accentBlue.copy(alpha = 0.18f)
    val maxSpeedAxis = 150f
    val maxBoostAxis = 12f

    val s1 = SettingsStore.speedStep1.toFloat()
    val b1 = SettingsStore.boostStep1.toFloat()
    val s2 = SettingsStore.speedStep2.toFloat()
    val b2 = SettingsStore.boostStep2.toFloat()
    val s3 = SettingsStore.speedStep3.toFloat()
    val b3 = SettingsStore.boostStep3.toFloat()
    val curSpd = SettingsStore.currentSpeedKmh.coerceIn(0f, maxSpeedAxis)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isNight) Color(0xFF070B14) else Color(0xFFF8FAFC))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = AppStrings.tr("График усиления от скорости", "Speed-to-Volume Curve"),
                color = textSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "0 → ${SettingsStore.speedStep1} → ${SettingsStore.speedStep2} → ${SettingsStore.speedStep3} км/ч",
                color = accentBlue,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(8.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(145.dp)
        ) {
            val w = size.width
            val h = size.height
            val padLeft = 12f
            val padRight = 12f
            val padTop = 14f
            val padBottom = 18f
            val chartW = w - padLeft - padRight
            val chartH = h - padTop - padBottom

            fun xOf(spd: Float): Float = padLeft + (spd.coerceIn(0f, maxSpeedAxis) / maxSpeedAxis) * chartW
            fun yOf(bst: Float): Float = padTop + chartH - (bst.coerceIn(0f, maxBoostAxis) / maxBoostAxis) * chartH

            for (step in listOf(0f, 3f, 6f, 9f, 12f)) {
                val y = yOf(step)
                drawLine(gridColor, Offset(padLeft, y), Offset(w - padRight, y), strokeWidth = 1.5f)
            }
            for (spd in listOf(30f, 60f, 90f, 120f)) {
                val x = xOf(spd)
                drawLine(gridColor, Offset(x, padTop), Offset(x, h - padBottom), strokeWidth = 1.5f)
            }

            val pts = listOf(
                Offset(xOf(0f), yOf(0f)),
                Offset(xOf(s1), yOf(b1)),
                Offset(xOf(s2), yOf(b2)),
                Offset(xOf(s3), yOf(b3)),
                Offset(xOf(maxSpeedAxis), yOf(b3))
            )

            val fillPath = Path().apply {
                moveTo(pts.first().x, h - padBottom)
                pts.forEach { lineTo(it.x, it.y) }
                lineTo(pts.last().x, h - padBottom)
                close()
            }
            drawPath(fillPath, color = fillAreaColor)

            val linePath = Path().apply {
                moveTo(pts.first().x, pts.first().y)
                pts.drop(1).forEach { lineTo(it.x, it.y) }
            }
            drawPath(linePath, color = accentBlue, style = Stroke(width = 4.5f, cap = StrokeCap.Round))

            pts.drop(1).dropLast(1).forEach { pt ->
                drawCircle(color = Color.White, radius = 8f, center = pt)
                drawCircle(color = accentBlue, radius = 5.5f, center = pt)
            }

            val curX = xOf(curSpd)
            drawLine(
                color = Color(0xFF10B981),
                start = Offset(curX, padTop),
                end = Offset(curX, h - padBottom),
                strokeWidth = 2.5f
            )
        }
    }
}

@Composable
private fun SettingsModalDialog(
    isNight: Boolean,
    onPreviewSplash: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val cardBg = if (isNight) Color(0xFF0F172A) else Color.White
    val textPrimary = if (isNight) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textSecondary = if (isNight) Color(0xFF94A3B8) else Color(0xFF64748B)
    val accentBlue = if (isNight) Color(0xFF38BDF8) else Color(0xFF2563EB)
    val borderCol = if (isNight) Color(0xFF1E293B) else Color(0xFFE2E8F0)
    val softFill = if (isNight) Color(0xFF1E293B) else Color(0xFFF8FAFC)

    var selectedTab by remember { mutableStateOf(0) }
    var wakeWordInput by remember { mutableStateOf(SettingsStore.wakeWord) }

    fun confirmWakeWord() {
        val cleaned = wakeWordInput.trim().ifBlank { "марчик" }
        wakeWordInput = cleaned
        SettingsStore.wakeWord = cleaned
        SettingsStore.voiceRequireWakeWord = true
        SettingsStore.save(context)
        focusManager.clearFocus()
        Toast.makeText(
            context,
            AppStrings.tr("Имя ассистента сохранено: «$cleaned»", "Assistant name saved: \"$cleaned\""),
            Toast.LENGTH_SHORT
        ).show()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(24.dp),
            color = cardBg,
            border = BorderStroke(1.dp, borderCol)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = AppStrings.tr("Настройки", "Settings"),
                        color = textPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = null, tint = textPrimary)
                    }
                }

                val tabs = listOf(
                    AppStrings.tr("Кривая", "Curve"),
                    AppStrings.tr("Окно/Голос", "Window/Voice"),
                    AppStrings.tr("Смартфон", "Phone"),
                    AppStrings.tr("Экран/Язык", "Screen/Lang"),
                    AppStrings.tr("Pro и ID", "Pro & ID")
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        tabs.take(3).forEachIndexed { idx, title ->
                            TabChip(
                                title = title,
                                selected = selectedTab == idx,
                                accentBlue = accentBlue,
                                textPrimary = textPrimary,
                                borderCol = borderCol,
                                modifier = Modifier.weight(1f),
                                onClick = { selectedTab = idx }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        tabs.drop(3).forEachIndexed { idx, title ->
                            val realIdx = idx + 3
                            TabChip(
                                title = title,
                                selected = selectedTab == realIdx,
                                accentBlue = accentBlue,
                                textPrimary = textPrimary,
                                borderCol = borderCol,
                                modifier = Modifier.weight(1f),
                                onClick = { selectedTab = realIdx }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (selectedTab) {
                        0 -> {
                            SpeedBoostCurveChart(
                                isNight = isNight,
                                accentBlue = accentBlue,
                                textSecondary = textSecondary
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CurvePointCard(
                                    title = AppStrings.tr("Точка 1", "Point 1"),
                                    speed = SettingsStore.speedStep1,
                                    boost = SettingsStore.boostStep1,
                                    accentBlue = accentBlue,
                                    textPrimary = textPrimary,
                                    softFill = softFill,
                                    borderCol = borderCol,
                                    modifier = Modifier.weight(1f),
                                    onSpeedDelta = { d ->
                                        SettingsStore.speedStep1 = (SettingsStore.speedStep1 + d).coerceIn(15, SettingsStore.speedStep2 - 10)
                                        SettingsStore.activePreset = PresetMode.CUSTOM
                                        SettingsStore.save(context)
                                    },
                                    onBoostDelta = { d ->
                                        SettingsStore.boostStep1 = (SettingsStore.boostStep1 + d).coerceIn(0, 8)
                                        SettingsStore.activePreset = PresetMode.CUSTOM
                                        SettingsStore.save(context)
                                    }
                                )
                                CurvePointCard(
                                    title = AppStrings.tr("Точка 2", "Point 2"),
                                    speed = SettingsStore.speedStep2,
                                    boost = SettingsStore.boostStep2,
                                    accentBlue = accentBlue,
                                    textPrimary = textPrimary,
                                    softFill = softFill,
                                    borderCol = borderCol,
                                    modifier = Modifier.weight(1f),
                                    onSpeedDelta = { d ->
                                        SettingsStore.speedStep2 = (SettingsStore.speedStep2 + d).coerceIn(SettingsStore.speedStep1 + 10, SettingsStore.speedStep3 - 10)
                                        SettingsStore.activePreset = PresetMode.CUSTOM
                                        SettingsStore.save(context)
                                    },
                                    onBoostDelta = { d ->
                                        SettingsStore.boostStep2 = (SettingsStore.boostStep2 + d).coerceIn(1, 10)
                                        SettingsStore.activePreset = PresetMode.CUSTOM
                                        SettingsStore.save(context)
                                    }
                                )
                                CurvePointCard(
                                    title = AppStrings.tr("Точка 3", "Point 3"),
                                    speed = SettingsStore.speedStep3,
                                    boost = SettingsStore.boostStep3,
                                    accentBlue = accentBlue,
                                    textPrimary = textPrimary,
                                    softFill = softFill,
                                    borderCol = borderCol,
                                    modifier = Modifier.weight(1f),
                                    onSpeedDelta = { d ->
                                        SettingsStore.speedStep3 = (SettingsStore.speedStep3 + d).coerceIn(SettingsStore.speedStep2 + 10, 150)
                                        SettingsStore.activePreset = PresetMode.CUSTOM
                                        SettingsStore.save(context)
                                    },
                                    onBoostDelta = { d ->
                                        SettingsStore.boostStep3 = (SettingsStore.boostStep3 + d).coerceIn(2, 12)
                                        SettingsStore.activePreset = PresetMode.CUSTOM
                                        SettingsStore.save(context)
                                    }
                                )
                            }

                            Text(
                                text = AppStrings.tr("Плавность реакции: ${SettingsStore.smoothingSeconds} сек", "Smoothing: ${SettingsStore.smoothingSeconds} sec"),
                                color = textPrimary,
                                fontSize = 14.sp
                            )
                            Slider(
                                value = SettingsStore.smoothingSeconds.toFloat(),
                                onValueChange = {
                                    SettingsStore.smoothingSeconds = it.roundToInt().coerceIn(1, 8)
                                    SettingsStore.save(context)
                                },
                                valueRange = 1f..8f,
                                steps = 6
                            )

                            SettingSwitchRow(
                                title = AppStrings.tr("Безопасный старт", "Safe Start"),
                                subtitle = AppStrings.tr("Ограничить громкость при запуске (${SettingsStore.safeStartVolume})", "Limit startup volume (${SettingsStore.safeStartVolume})"),
                                checked = SettingsStore.safeStartEnabled,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                SettingsStore.safeStartEnabled = it
                                SettingsStore.save(context)
                            }

                            SettingSwitchRow(
                                title = AppStrings.tr("Умный светофор", "Smart Traffic Light"),
                                subtitle = AppStrings.tr("Приглушать на -2 при полной остановке", "Dim by -2 when stopped"),
                                checked = SettingsStore.trafficLightMuteEnabled,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                SettingsStore.trafficLightMuteEnabled = it
                                SettingsStore.save(context)
                            }
                        }

                        1 -> {
                            Text(
                                text = AppStrings.tr("Окно управления", "Control Window"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OverlayOrientation.values().forEach { ori ->
                                    val sel = SettingsStore.overlayOrientation == ori
                                    TabChip(
                                        title = if (ori == OverlayOrientation.VERTICAL)
                                            AppStrings.tr("Вертикальное", "Vertical")
                                        else
                                            AppStrings.tr("Горизонтальное", "Horizontal"),
                                        selected = sel,
                                        accentBlue = accentBlue,
                                        textPrimary = textPrimary,
                                        borderCol = borderCol,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            SettingsStore.overlayOrientation = ori
                                            SettingsStore.overlaySnapAnchor = null
                                            SettingsStore.save(context)
                                        }
                                    )
                                }
                            }

                            Text(
                                text = AppStrings.tr("Масштаб окна: ${(SettingsStore.overlayScale * 100).roundToInt()}%", "Window Scale: ${(SettingsStore.overlayScale * 100).roundToInt()}%"),
                                color = textPrimary,
                                fontSize = 14.sp
                            )
                            Slider(
                                value = SettingsStore.overlayScale,
                                onValueChange = {
                                    SettingsStore.overlayScale = it
                                    SettingsStore.save(context)
                                },
                                valueRange = 0.7f..1.6f
                            )

                            Text(
                                text = AppStrings.tr("Прозрачность: ${(SettingsStore.overlayAlpha * 100).roundToInt()}%", "Opacity: ${(SettingsStore.overlayAlpha * 100).roundToInt()}%"),
                                color = textPrimary,
                                fontSize = 14.sp
                            )
                            Slider(
                                value = SettingsStore.overlayAlpha,
                                onValueChange = {
                                    SettingsStore.overlayAlpha = it
                                    SettingsStore.save(context)
                                },
                                valueRange = 0.35f..1.0f
                            )

                            SettingSwitchRow(
                                title = AppStrings.tr("Свайпы по окну управления", "Control Window Swipes"),
                                subtitle = AppStrings.tr("Переключение треков свайпом влево/вправо", "Swipe left/right to switch tracks"),
                                checked = SettingsStore.overlaySwipesEnabled,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                SettingsStore.overlaySwipesEnabled = it
                                SettingsStore.save(context)
                            }

                            Text(
                                text = AppStrings.tr("Закрепить у края экрана", "Pin to Screen Edge"),
                                color = textPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            val anchors = if (SettingsStore.overlayOrientation == OverlayOrientation.VERTICAL) {
                                listOf(
                                    SnapAnchor.LEFT to AppStrings.tr("Слева", "Left"),
                                    SnapAnchor.CENTER_V to AppStrings.tr("По центру", "Center"),
                                    SnapAnchor.RIGHT to AppStrings.tr("Справа", "Right")
                                )
                            } else {
                                listOf(
                                    SnapAnchor.TOP to AppStrings.tr("Сверху", "Top"),
                                    SnapAnchor.CENTER_H to AppStrings.tr("По центру", "Center"),
                                    SnapAnchor.BOTTOM to AppStrings.tr("Снизу", "Bottom")
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                anchors.forEach { (anc, label) ->
                                    TabChip(
                                        title = label,
                                        selected = SettingsStore.overlaySnapAnchor == anc,
                                        accentBlue = accentBlue,
                                        textPrimary = textPrimary,
                                        borderCol = borderCol,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            SettingsStore.overlaySnapAnchor = anc
                                            SettingsStore.overlayPinned = true
                                            SettingsStore.save(context)
                                        }
                                    )
                                }
                            }

                            HorizontalDivider(color = borderCol)

                            Text(
                                text = AppStrings.tr("Голосовой помощник", "Voice Assistant"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold
                            )

                            OutlinedTextField(
                                value = wakeWordInput,
                                onValueChange = { wakeWordInput = it },
                                label = {
                                    Text(
                                        text = AppStrings.tr("Имя ассистента (слово-активатор)", "Assistant Name (Wake Word)"),
                                        color = textSecondary
                                    )
                                },
                                textStyle = TextStyle(
                                    color = textPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                singleLine = true,
                                trailingIcon = {
                                    IconButton(onClick = { confirmWakeWord() }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = AppStrings.tr("Подтвердить имя", "Confirm name"),
                                            tint = Color(0xFF10B981)
                                        )
                                    }
                                },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { confirmWakeWord() }),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = textPrimary,
                                    unfocusedTextColor = textPrimary,
                                    cursorColor = accentBlue,
                                    focusedBorderColor = accentBlue,
                                    unfocusedBorderColor = borderCol,
                                    focusedContainerColor = softFill,
                                    unfocusedContainerColor = softFill
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Text(
                                text = AppStrings.tr(
                                    "Ассистент отзывается только при обращении по имени «${SettingsStore.wakeWord}».",
                                    "Assistant responds only when called by name \"${SettingsStore.wakeWord}\"."
                                ),
                                color = textSecondary,
                                fontSize = 12.sp
                            )

                            Text(
                                text = AppStrings.tr("Статус: ${SettingsStore.voiceEngineStatus}", "Status: ${SettingsStore.voiceEngineStatus}"),
                                color = accentBlue,
                                fontSize = 13.sp
                            )
                        }

                        2 -> {
                            Text(
                                text = AppStrings.tr("Автоматизация смартфона (Раздача Wi-Fi)", "Smartphone Hotspot Automation"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold
                            )

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = softFill,
                                border = BorderStroke(1.dp, borderCol),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = AppStrings.tr("Статус: ${SettingsStore.hotspotStatusText}", "Status: ${SettingsStore.hotspotStatusText}"),
                                        color = accentBlue,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { HotspotController.startHotspot(context, isAutoTrigger = false) },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(AppStrings.tr("Включить раздачу сейчас", "Start Hotspot Now"), fontSize = 12.sp)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                context.startActivity(
                                                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                )
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(AppStrings.tr("Авто-клик без Root", "Hands-free Helper"), fontSize = 12.sp)
                                        }
                                    }
                                }
                            }

                            SettingSwitchRow(
                                title = AppStrings.tr("Точка доступа при подключении Bluetooth", "Hotspot on Bluetooth Connect"),
                                subtitle = AppStrings.tr("Автоматически раздавать Wi-Fi для магнитолы", "Auto-enable Wi-Fi hotspot for head unit"),
                                checked = SettingsStore.autoHotspotOnBt,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                SettingsStore.autoHotspotOnBt = it
                                HotspotController.startMonitoring(context)
                                SettingsStore.save(context)
                            }
                            SettingSwitchRow(
                                title = AppStrings.tr("Точка доступа при скорости > 20 км/ч", "Hotspot at Speed > 20 km/h"),
                                subtitle = AppStrings.tr("Запуск раздачи Wi-Fi при начале движения", "Start hotspot when driving starts"),
                                checked = SettingsStore.autoHotspotOnSpeed20,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                SettingsStore.autoHotspotOnSpeed20 = it
                                SettingsStore.save(context)
                            }
                            SettingSwitchRow(
                                title = AppStrings.tr("Разделение звука при звонке", "Split Call Audio Routing"),
                                subtitle = AppStrings.tr("Переводить вызов на Bluetooth-гарнитуру", "Route calls to Bluetooth headset"),
                                checked = SettingsStore.splitAudioRoutingEnabled,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                SettingsStore.splitAudioRoutingEnabled = it
                                SettingsStore.save(context)
                            }
                        }

                        3 -> {
                            Text(
                                text = AppStrings.tr("Язык интерфейса / Language", "Interface Language / Язык"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                AppLanguage.values().forEach { lang ->
                                    val label = when (lang) {
                                        AppLanguage.AUTO -> AppStrings.tr("Авто", "Auto")
                                        AppLanguage.RU -> "Русский"
                                        AppLanguage.EN -> "English"
                                    }
                                    TabChip(
                                        title = label,
                                        selected = SettingsStore.appLanguage == lang,
                                        accentBlue = accentBlue,
                                        textPrimary = textPrimary,
                                        borderCol = borderCol,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            SettingsStore.appLanguage = lang
                                            SettingsStore.save(context)
                                        }
                                    )
                                }
                            }

                            HorizontalDivider(color = borderCol)

                            Text(
                                text = AppStrings.tr("Источник скорости", "Speed Source"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            SpeedSourceMode.values().forEach { mode ->
                                val label = when (mode) {
                                    SpeedSourceMode.HYBRID -> AppStrings.tr("Гибрид (GPS + CAN)", "Hybrid (GPS + CAN)")
                                    SpeedSourceMode.GPS_ONLY -> AppStrings.tr("Только GPS", "GPS Only")
                                    SpeedSourceMode.CAN_ONLY -> AppStrings.tr("Только CAN (FYT/DUDU)", "CAN Only (FYT/DUDU)")
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            SettingsStore.speedSourceMode = mode
                                            SettingsStore.save(context)
                                        }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = SettingsStore.speedSourceMode == mode,
                                        onClick = {
                                            SettingsStore.speedSourceMode = mode
                                            SettingsStore.save(context)
                                        }
                                    )
                                    Text(label, color = textPrimary, fontSize = 14.sp)
                                }
                            }

                            HorizontalDivider(color = borderCol)

                            Text(
                                text = AppStrings.tr("Тема оформления (День / Ночь)", "Theme (Day / Night)"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            ThemeScheduleMode.values().forEach { tMode ->
                                val label = when (tMode) {
                                    ThemeScheduleMode.MANUAL -> AppStrings.tr("Вручную", "Manual")
                                    ThemeScheduleMode.BY_TIME -> AppStrings.tr("По времени (07:00 / 20:00)", "By Schedule (07:00 / 20:00)")
                                    ThemeScheduleMode.BY_SUN -> AppStrings.tr("По восходу и закату (GPS)", "By Sunrise & Sunset (GPS)")
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            SettingsStore.themeScheduleMode = tMode
                                            SettingsStore.save(context)
                                        }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = SettingsStore.themeScheduleMode == tMode,
                                        onClick = {
                                            SettingsStore.themeScheduleMode = tMode
                                            SettingsStore.save(context)
                                        }
                                    )
                                    Text(label, color = textPrimary, fontSize = 14.sp)
                                }
                            }
                            if (SettingsStore.themeScheduleMode == ThemeScheduleMode.MANUAL) {
                                SettingSwitchRow(
                                    title = AppStrings.tr("Тёмная тема", "Dark Theme"),
                                    subtitle = "",
                                    checked = SettingsStore.manualDarkTheme,
                                    textPrimary = textPrimary,
                                    textSecondary = textSecondary
                                ) {
                                    SettingsStore.manualDarkTheme = it
                                    SettingsStore.save(context)
                                }
                            }

                            HorizontalDivider(color = borderCol)

                            Text(
                                text = AppStrings.tr("Ориентация экрана", "Screen Orientation"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            ScreenOrientationMode.values().forEach { oMode ->
                                val label = when (oMode) {
                                    ScreenOrientationMode.AUTO -> AppStrings.tr("Авто (по системе)", "Auto (System)")
                                    ScreenOrientationMode.LANDSCAPE -> AppStrings.tr("Альбомная (Магнитола)", "Landscape (Head Unit)")
                                    ScreenOrientationMode.PORTRAIT -> AppStrings.tr("Портретная (Смартфон)", "Portrait (Smartphone)")
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            SettingsStore.screenOrientationMode = oMode
                                            SettingsStore.save(context)
                                        }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = SettingsStore.screenOrientationMode == oMode,
                                        onClick = {
                                            SettingsStore.screenOrientationMode = oMode
                                            SettingsStore.save(context)
                                        }
                                    )
                                    Text(label, color = textPrimary, fontSize = 14.sp)
                                }
                            }

                            OutlinedButton(
                                onClick = onPreviewSplash,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(AppStrings.tr("Показать 3D-заставку с лазером", "Preview 3D Laser Splash"))
                            }
                        }

                        4 -> {
                            Text(
                                text = "Smart Drive Suite v1.3 3D",
                                color = textPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = HardwareInfo.getPlatformSummary(context),
                                color = textSecondary,
                                fontSize = 13.sp
                            )
                            Text(
                                text = AppStrings.tr(
                                    "Активный канал звука: ${SettingsStore.audioControlMethod.name} (шкала 0..${SettingsStore.maxVolumeSteps})",
                                    "Active audio bus: ${SettingsStore.audioControlMethod.name} (scale 0..${SettingsStore.maxVolumeSteps})"
                                ),
                                color = accentBlue,
                                fontSize = 13.sp
                            )
                            Text(
                                text = AppStrings.tr(
                                    "Спутников GPS в фиксации: ${SettingsStore.connectedSatellites}",
                                    "GPS satellites fixed: ${SettingsStore.connectedSatellites}"
                                ),
                                color = textSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CurvePointCard(
    title: String,
    speed: Int,
    boost: Int,
    accentBlue: Color,
    textPrimary: Color,
    softFill: Color,
    borderCol: Color,
    modifier: Modifier = Modifier,
    onSpeedDelta: (Int) -> Unit,
    onBoostDelta: (Int) -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = softFill,
        border = BorderStroke(1.dp, borderCol)
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(title, color = accentBlue, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "−",
                    color = accentBlue,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onSpeedDelta(-5) }.padding(horizontal = 6.dp)
                )
                Text("${speed}км", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "+",
                    color = accentBlue,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onSpeedDelta(5) }.padding(horizontal = 6.dp)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "−",
                    color = accentBlue,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onBoostDelta(-1) }.padding(horizontal = 6.dp)
                )
                Text("+$boost", color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    text = "+",
                    color = accentBlue,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onBoostDelta(1) }.padding(horizontal = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun TabChip(
    title: String,
    selected: Boolean,
    accentBlue: Color,
    textPrimary: Color,
    borderCol: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) accentBlue else Color.Transparent,
        border = BorderStroke(1.dp, if (selected) accentBlue else borderCol)
    ) {
        Box(
            modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = title,
                color = if (selected) Color.White else textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    textPrimary: Color,
    textSecondary: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            if (subtitle.isNotEmpty()) {
                Text(subtitle, color = textSecondary, fontSize = 12.sp)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun LogsModalDialog(isNight: Boolean, onDismiss: () -> Unit) {
    val cardBg = if (isNight) Color(0xFF0F172A) else Color.White
    val textPrimary = if (isNight) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textSecondary = if (isNight) Color(0xFF94A3B8) else Color(0xFF64748B)
    val borderCol = if (isNight) Color(0xFF1E293B) else Color(0xFFE2E8F0)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.8f),
            shape = RoundedCornerShape(24.dp),
            color = cardBg,
            border = BorderStroke(1.dp, borderCol)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = AppStrings.tr("Журнал событий", "Event Log"),
                        color = textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = null, tint = textPrimary)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AppLog.entries.reversed().forEach { line ->
                        Text(text = line.toString(), color = textSecondary, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
