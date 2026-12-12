package com.smartvolume.pro.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.billing.BillingManager
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.AudioControlMethod
import com.smartvolume.pro.data.BackupManager
import com.smartvolume.pro.data.OverlayOrientation
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.pro.ProDriveFeaturesManager
import com.smartvolume.pro.service.MediaNotificationListener
import com.smartvolume.pro.service.SmartDriveService
import kotlinx.coroutines.delay

enum class DashboardTab {
    DASHBOARD,
    AUDIO_SPEED,
    VOICE_AI,
    PRO_GUARD,
    OVERLAY,
    SYSTEM
}

@Composable
fun MainScreen() {
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(DashboardTab.DASHBOARD) }
    var currentLang by remember { mutableStateOf(SettingsStore.appLanguage) }
    var isProActive by remember { mutableStateOf(SettingsStore.isProActive) }
    var showProModal by remember { mutableStateOf(false) }

    var liveSpeed by remember { mutableIntStateOf(SettingsStore.currentSpeedKmh) }
    var liveHasGps by remember { mutableStateOf(SettingsStore.hasGpsFix) }
    var liveVolume by remember { mutableIntStateOf(SettingsStore.currentDisplayVolume) }
    var liveBoost by remember { mutableIntStateOf(SettingsStore.currentVolumeBoost) }
    var liveVoltage by remember { mutableStateOf(SettingsStore.currentVehicleVoltage) }
    var liveVoltageSrc by remember { mutableStateOf(SettingsStore.voltageSourceTag) }

    LaunchedEffect(Unit) {
        while (true) {
            liveSpeed = SettingsStore.currentSpeedKmh
            liveHasGps = SettingsStore.hasGpsFix
            liveVolume = SettingsStore.currentDisplayVolume
            liveBoost = SettingsStore.currentVolumeBoost
            liveVoltage = SettingsStore.currentVehicleVoltage
            liveVoltageSrc = SettingsStore.voltageSourceTag
            isProActive = SettingsStore.isProActive
            delay(500L)
        }
    }

    val bgColor = Color(0xFF0B1120)
    val navBgColor = Color(0xFF111827)

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
    ) {
        // Левая навигационная панель (оптимизирована для автомагнитол Teyes 2K и смартфонов)
        Column(
            modifier = Modifier
                .width(190.dp)
                .fillMaxHeight()
                .background(navBgColor)
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "SmartVolume",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (isProActive) "PRO ACTIVE" else "FREE EDITION",
                        color = if (isProActive) Color(0xFF38BDF8) else Color(0xFF94A3B8),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                NavTabButton(
                    label = AppStrings.tr("Главная", "Dashboard"),
                    selected = selectedTab == DashboardTab.DASHBOARD,
                    onClick = { selectedTab = DashboardTab.DASHBOARD }
                )
                NavTabButton(
                    label = AppStrings.tr("Звук и GPS", "Audio & GPS"),
                    selected = selectedTab == DashboardTab.AUDIO_SPEED,
                    onClick = { selectedTab = DashboardTab.AUDIO_SPEED }
                )
                NavTabButton(
                    label = AppStrings.tr("Голос «Марчик»", "Voice «Marchik»"),
                    selected = selectedTab == DashboardTab.VOICE_AI,
                    badge = "PRO",
                    onClick = { selectedTab = DashboardTab.VOICE_AI }
                )
                NavTabButton(
                    label = AppStrings.tr("PRO Охрана", "PRO Guard"),
                    selected = selectedTab == DashboardTab.PRO_GUARD,
                    badge = "PRO",
                    onClick = { selectedTab = DashboardTab.PRO_GUARD }
                )
                NavTabButton(
                    label = AppStrings.tr("Оверлей", "Overlay UI"),
                    selected = selectedTab == DashboardTab.OVERLAY,
                    onClick = { selectedTab = DashboardTab.OVERLAY }
                )
                NavTabButton(
                    label = AppStrings.tr("Система", "System"),
                    selected = selectedTab == DashboardTab.SYSTEM,
                    onClick = { selectedTab = DashboardTab.SYSTEM }
                )
            }

            Column {
                if (!isProActive) {
                    Button(
                        onClick = { showProModal = true },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = AppStrings.tr("Открыть PRO", "Unlock PRO"),
                            color = Color.Black,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                OutlinedButton(
                    onClick = {
                        val nextLang = if (currentLang == "ru") "en" else "ru"
                        currentLang = nextLang
                        SettingsStore.appLanguage = nextLang
                        SettingsStore.save(context)
                        triggerServiceRefresh(context)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, Color(0xFF334155)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = if (currentLang == "ru") "Язык: RU" else "Lang: EN",
                        color = Color(0xFFE2E8F0),
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Основная рабочая область
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (selectedTab) {
                DashboardTab.DASHBOARD -> DashboardTab(
                    liveSpeed = liveSpeed,
                    liveHasGps = liveHasGps,
                    liveVolume = liveVolume,
                    liveBoost = liveBoost,
                    liveVoltage = liveVoltage,
                    liveVoltageSrc = liveVoltageSrc,
                    isPro = isProActive,
                    onOpenProModal = { showProModal = true }
                )
                DashboardTab.AUDIO_SPEED -> AudioSpeedTab()
                DashboardTab.VOICE_AI -> VoiceTab(
                    isPro = isProActive,
                    onOpenProModal = { showProModal = true }
                )
                DashboardTab.PRO_GUARD -> ProGuardTab(
                    isPro = isProActive,
                    liveVoltage = liveVoltage,
                    liveVoltageSrc = liveVoltageSrc,
                    onOpenProModal = { showProModal = true }
                )
                DashboardTab.OVERLAY -> OverlayTab()
                DashboardTab.SYSTEM -> SystemTab(
                    isPro = isProActive,
                    onOpenProModal = { showProModal = true }
                )
            }
        }
    }

    if (showProModal) {
        ProUnlockDialog(
            onDismiss = { showProModal = false },
            onUnlocked = {
                isProActive = SettingsStore.isProActive
                showProModal = false
                triggerServiceRefresh(context)
            }
        )
    }
}

@Composable
private fun NavTabButton(
    label: String,
    selected: Boolean,
    badge: String? = null,
    onClick: () -> Unit
) {
    val bg = if (selected) Color(0xFF1E293B) else Color.Transparent
    val textColor = if (selected) Color(0xFF38BDF8) else Color(0xFFCBD5E1)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (badge != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF0284C7))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(text = badge, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun DashboardTab(
    liveSpeed: Int,
    liveHasGps: Boolean,
    liveVolume: Int,
    liveBoost: Int,
    liveVoltage: Float?,
    liveVoltageSrc: String,
    isPro: Boolean,
    onOpenProModal: () -> Unit
) {
    val context = LocalContext.current
    var serviceEnabled by remember { mutableStateOf(SettingsStore.isEnabled) }
    var overlayVisible by remember { mutableStateOf(SettingsStore.isOverlayVisible) }
    var selectedMethod by remember { mutableStateOf(SettingsStore.audioControlMethod) }
    var methodMenuExpanded by remember { mutableStateOf(false) }

    // Верхняя карточка живой телеметрии
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MetricCard(
            modifier = Modifier.weight(1f),
            title = AppStrings.tr("Скорость GPS", "GPS Speed"),
            value = "$liveSpeed",
            unit = AppStrings.tr("км/ч", "km/h"),
            subtitle = if (liveHasGps) AppStrings.tr("Спутники пойманы", "GPS locked") else AppStrings.tr("Поиск спутников...", "Searching GPS..."),
            accentColor = if (liveHasGps) Color(0xFF22C55E) else Color(0xFFF59E0B)
        )
        MetricCard(
            modifier = Modifier.weight(1f),
            title = AppStrings.tr("Текущая громкость", "Current Volume"),
            value = if (SettingsStore.isMuted) "MUTE" else "$liveVolume",
            unit = "/ ${SettingsStore.maxVolumeSteps}",
            subtitle = AppStrings.tr("База ${SettingsStore.baseVolume} (+$liveBoost от скорости)", "Base ${SettingsStore.baseVolume} (+$liveBoost boost)"),
            accentColor = Color(0xFF38BDF8)
        )
        if (isPro && SettingsStore.voltmeterEnabled) {
            MetricCard(
                modifier = Modifier.weight(1f),
                title = AppStrings.tr("Бортсеть", "Battery"),
                value = liveVoltage?.let { String.format("%.1f", it) } ?: "—",
                unit = "V",
                subtitle = if (liveVoltageSrc.isNotBlank()) "Источник: $liveVoltageSrc" else AppStrings.tr("Ожидание MCU", "Waiting MCU"),
                accentColor = if ((liveVoltage ?: 14f) < SettingsStore.lowVoltageAlertThreshold) Color(0xFFEF4444) else Color(0xFF10B981)
            )
        }
    }

    // Быстрое управление сервисом и методом громкости
    SectionCard(title = AppStrings.tr("Управление и совместимость магнитолы", "Service & Head Unit Compatibility")) {
        SettingSwitchRow(
            title = AppStrings.tr("Автогромкость по скорости (G-ALA)", "Speed-dependent volume (G-ALA)"),
            checked = serviceEnabled,
            onCheckedChange = {
                serviceEnabled = it
                SettingsStore.isEnabled = it
                SettingsStore.save(context)
                triggerServiceRefresh(context)
            }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingSwitchRow(
            title = AppStrings.tr("Плавающая панель поверх всех окон", "Floating overlay control bar"),
            checked = overlayVisible,
            onCheckedChange = {
                if (it && !Settings.canDrawOverlays(context)) {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}")
                    )
                    context.startActivity(intent)
                } else {
                    overlayVisible = it
                    SettingsStore.isOverlayVisible = it
                    SettingsStore.save(context)
                    triggerServiceRefresh(context)
                }
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = AppStrings.tr("Метод регулировки громкости MCU / Android:", "MCU / Android Volume Control Method:"),
            color = Color(0xFF94A3B8),
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.height(6.dp))

        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { methodMenuExpanded = true },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, Color(0xFF38BDF8)),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = VolumeController.getAudioMethodFullLabel(selectedMethod),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            DropdownMenu(
                expanded = methodMenuExpanded,
                onDismissRequest = { methodMenuExpanded = false },
                modifier = Modifier.background(Color(0xFF1E293B))
            ) {
                AudioControlMethod.entries.forEach { method ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = VolumeController.getAudioMethodFullLabel(method),
                                color = if (method == selectedMethod) Color(0xFF38BDF8) else Color.White,
                                fontSize = 13.sp
                            )
                        },
                        onClick = {
                            selectedMethod = method
                            SettingsStore.audioControlMethod = method
                            SettingsStore.save(context)
                            methodMenuExpanded = false
                            triggerServiceRefresh(context)
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Тестовые кнопки проверки связи с MCU прямо с экрана
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    VolumeController.stepVolume(context, -1, showUi = true)
                    liveVolume = VolumeController.getDisplayVolume(context)
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B)),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Тест −1", color = Color.White, fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = {
                    VolumeController.stepVolume(context, +1, showUi = true)
                    liveVolume = VolumeController.getDisplayVolume(context)
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Тест +1", color = Color.White, fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = {
                    VolumeController.toggleMute(context)
                    liveVolume = VolumeController.getDisplayVolume(context)
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF334155)),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Mute", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (!isPro) {
        ProSectionCard(
            title = AppStrings.tr("Возможности SmartVolume PRO", "SmartVolume PRO Features"),
            subtitle = AppStrings.tr(
                "Голосовой ассистент «Марчик», озвучивание Telegram, вольтметр АКБ и видеофиксация Инспектора",
                "Voice assistant «Marchik», Telegram readout, battery voltmeter & Inspector dashcam"
            ),
            badgeText = "PRO",
            badgeColor = Color(0xFFF59E0B)
        ) {
            Button(
                onClick = onOpenProModal,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = AppStrings.tr("Активировать или попробовать PRO", "Activate or Try PRO"),
                    color = Color.Black,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun AudioSpeedTab() {
    val context = LocalContext.current
    var safeStartActive by remember { mutableStateOf(SettingsStore.isSafeStartActive) }
    var safeStartVol by remember { mutableIntStateOf(SettingsStore.safeStartVolume) }

    var t1 by remember { mutableIntStateOf(SettingsStore.speedThreshold1) }
    var b1 by remember { mutableIntStateOf(SettingsStore.speedBoost1) }
    var t2 by remember { mutableIntStateOf(SettingsStore.speedThreshold2) }
    var b2 by remember { mutableIntStateOf(SettingsStore.speedBoost2) }
    var t3 by remember { mutableIntStateOf(SettingsStore.speedThreshold3) }
    var b3 by remember { mutableIntStateOf(SettingsStore.speedBoost3) }

    SectionCard(title = AppStrings.tr("Безопасный старт", "Safe Start Volume")) {
        SettingSwitchRow(
            title = AppStrings.tr("Ограничивать громкость при запуске авто", "Limit volume on engine start"),
            checked = safeStartActive,
            onCheckedChange = {
                safeStartActive = it
                SettingsStore.isSafeStartActive = it
                SettingsStore.save(context)
            }
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = AppStrings.tr("Максимум при старте: $safeStartVol", "Max startup volume: $safeStartVol"),
            color = Color(0xFF38BDF8),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
        Slider(
            value = safeStartVol.toFloat(),
            onValueChange = {
                safeStartVol = it.toInt()
                SettingsStore.safeStartVolume = safeStartVol
                SettingsStore.save(context)
            },
            valueRange = 1f..SettingsStore.maxVolumeSteps.toFloat(),
            colors = SliderDefaults.colors(thumbColor = Color(0xFF38BDF8), activeTrackColor = Color(0xFF38BDF8))
        )
    }

    SectionCard(title = AppStrings.tr("Ступени прибавки громкости по скорости", "Speed Boost Thresholds")) {
        SpeedStageEditor(
            stageLabel = AppStrings.tr("Ступень 1 (Город)", "Stage 1 (City)"),
            speedKmh = t1,
            boostSteps = b1,
            onSpeedChange = {
                t1 = it
                SettingsStore.speedThreshold1 = it
                SettingsStore.save(context)
            },
            onBoostChange = {
                b1 = it
                SettingsStore.speedBoost1 = it
                SettingsStore.save(context)
            }
        )
        HorizontalDivider(color = Color(0xFF1E293B), modifier = Modifier.padding(vertical = 8.dp))
        SpeedStageEditor(
            stageLabel = AppStrings.tr("Ступень 2 (Трасса)", "Stage 2 (Highway)"),
            speedKmh = t2,
            boostSteps = b2,
            onSpeedChange = {
                t2 = it
                SettingsStore.speedThreshold2 = it
                SettingsStore.save(context)
            },
            onBoostChange = {
                b2 = it
                SettingsStore.speedBoost2 = it
                SettingsStore.save(context)
            }
        )
        HorizontalDivider(color = Color(0xFF1E293B), modifier = Modifier.padding(vertical = 8.dp))
        SpeedStageEditor(
            stageLabel = AppStrings.tr("Ступень 3 (Высокая скорость)", "Stage 3 (High Speed)"),
            speedKmh = t3,
            boostSteps = b3,
            onSpeedChange = {
                t3 = it
                SettingsStore.speedThreshold3 = it
                SettingsStore.save(context)
            },
            onBoostChange = {
                b3 = it
                SettingsStore.speedBoost3 = it
                SettingsStore.save(context)
            }
        )
    }
}

@Composable
private fun SpeedStageEditor(
    stageLabel: String,
    speedKmh: Int,
    boostSteps: Int,
    onSpeedChange: (Int) -> Unit,
    onBoostChange: (Int) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = stageLabel, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = "$speedKmh км/ч  →  +$boostSteps",
                color = Color(0xFF38BDF8),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = speedKmh.toFloat(),
            onValueChange = { onSpeedChange(it.toInt()) },
            valueRange = 20f..180f,
            colors = SliderDefaults.colors(thumbColor = Color(0xFF38BDF8), activeTrackColor = Color(0xFF38BDF8))
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = AppStrings.tr("Прибавка шагов:", "Volume boost:"), color = Color(0xFF94A3B8), fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (0..6).forEach { step ->
                    FilterChip(
                        selected = boostSteps == step,
                        onClick = { onBoostChange(step) },
                        label = { Text("+$step", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF0284C7),
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceTab(isPro: Boolean, onOpenProModal: () -> Unit) {
    val context = LocalContext.current
    var voiceEnabled by remember { mutableStateOf(SettingsStore.voiceAssistantEnabled) }
    var wakeWord by remember { mutableStateOf(SettingsStore.voiceWakeWord) }
    var wakeRequired by remember { mutableStateOf(SettingsStore.voiceWakeWordRequired) }
    var ttsFeedback by remember { mutableStateOf(SettingsStore.voiceTtsFeedback) }
    var messengerTtsEnabled by remember { mutableStateOf(SettingsStore.messengerTtsEnabled) }
    var messengerTtsReadText by remember { mutableStateOf(SettingsStore.messengerTtsReadText) }
    var isListening by remember { mutableStateOf(SettingsStore.isVoiceListening) }
    var lastHeard by remember { mutableStateOf(SettingsStore.lastVoiceHeardText) }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasNotifListenerAccess by remember {
        mutableStateOf(MediaNotificationListener.isNotificationAccessGranted(context))
    }

    LaunchedEffect(Unit) {
        while (true) {
            isListening = SettingsStore.isVoiceListening
            lastHeard = SettingsStore.lastVoiceHeardText
            hasNotifListenerAccess = MediaNotificationListener.isNotificationAccessGranted(context)
            delay(600L)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted && isPro) {
            voiceEnabled = true
            SettingsStore.voiceAssistantEnabled = true
            SettingsStore.save(context)
            triggerServiceRefresh(context)
        }
    }

    ProSectionCard(
        title = AppStrings.tr("Голосовой ассистент «Марчик»", "Voice Assistant «Marchik»"),
        subtitle = if (isPro) {
            AppStrings.tr("100% оффлайн управление за рулём без интернета", "100% offline hands-free voice control")
        } else {
            AppStrings.tr("Доступно в PRO версии — откройте для знакомства", "Available in PRO version — tap to unlock")
        },
        badgeText = if (isPro) "PRO ACTIVE" else "PRO",
        badgeColor = if (isPro) Color(0xFF10B981) else Color(0xFFF59E0B)
    ) {
        SettingSwitchRow(
            title = AppStrings.tr("Включить голосовое управление", "Enable voice control"),
            checked = voiceEnabled && isPro,
            onCheckedChange = { checked ->
                if (!isPro) {
                    onOpenProModal()
                    return@SettingSwitchRow
                }
                if (checked && !hasMicPermission) {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    voiceEnabled = checked
                    SettingsStore.voiceAssistantEnabled = checked
                    SettingsStore.save(context)
                    triggerServiceRefresh(context)
                }
            }
        )

        if (isPro && voiceEnabled) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF0F172A))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (isListening) Color(0xFF22C55E) else Color(0xFFF59E0B))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isListening) {
                            AppStrings.tr("Микрофон слушает: скажите «$wakeWord»...", "Listening: say «$wakeWord»...")
                        } else {
                            AppStrings.tr("Инициализация оффлайн-модели Vosk...", "Initializing offline Vosk model...")
                        },
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    if (lastHeard.isNotBlank()) {
                        Text(
                            text = AppStrings.tr("Распознано: «$lastHeard»", "Heard: «$lastHeard»"),
                            color = Color(0xFF38BDF8),
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        SettingSwitchRow(
            title = AppStrings.tr("Требовать имя-активатор перед командой", "Require wake word before command"),
            checked = wakeRequired,
            onCheckedChange = {
                wakeRequired = it
                SettingsStore.voiceWakeWordRequired = it
                SettingsStore.save(context)
            }
        )

        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = wakeWord,
            onValueChange = {
                wakeWord = it
                SettingsStore.voiceWakeWord = it.trim().lowercase().ifBlank { "марчик" }
                SettingsStore.save(context)
            },
            label = { Text(AppStrings.tr("Имя ассистента (по умолчанию: марчик)", "Assistant wake word (default: marchik)"), color = Color(0xFF94A3B8)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = Color(0xFF38BDF8),
                unfocusedBorderColor = Color(0xFF334155)
            )
        )

        Spacer(modifier = Modifier.height(8.dp))
        SettingSwitchRow(
            title = AppStrings.tr("Голосовой ответ подтверждения (TTS)", "Voice confirmation feedback (TTS)"),
            checked = ttsFeedback,
            onCheckedChange = {
                ttsFeedback = it
                SettingsStore.voiceTtsFeedback = it
                SettingsStore.save(context)
            }
        )
    }

    // PRO: Озвучивание уведомлений Telegram и мессенджеров
    ProSectionCard(
        title = AppStrings.tr("Озвучивание уведомлений", "Notification Voice Readout"),
        subtitle = AppStrings.tr(
            "Зачитывает вслух сообщения из Telegram, WhatsApp, VK и Viber в дороге",
            "Reads incoming Telegram, WhatsApp, VK & Viber notifications aloud while driving"
        ),
        badgeText = if (isPro) "PRO" else "PRO LOCKED",
        badgeColor = if (isPro) Color(0xFF38BDF8) else Color(0xFFF59E0B)
    ) {
        SettingSwitchRow(
            title = AppStrings.tr("Озвучивать уведомления", "Speak incoming notifications"),
            checked = messengerTtsEnabled && isPro,
            onCheckedChange = { checked ->
                if (!isPro) {
                    onOpenProModal()
                    return@SettingSwitchRow
                }
                if (checked && !hasNotifListenerAccess) {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }
                }
                messengerTtsEnabled = checked
                SettingsStore.messengerTtsEnabled = checked
                SettingsStore.save(context)
            }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingSwitchRow(
            title = AppStrings.tr("Зачитывать текст сообщения", "Read message text aloud"),
            checked = messengerTtsReadText && isPro,
            onCheckedChange = { checked ->
                if (!isPro) {
                    onOpenProModal()
                    return@SettingSwitchRow
                }
                messengerTtsReadText = checked
                SettingsStore.messengerTtsReadText = checked
                SettingsStore.save(context)
            }
        )

        if (isPro && messengerTtsEnabled && !hasNotifListenerAccess) {
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = AppStrings.tr(
                        "Разрешить доступ к уведомлениям (обязательно)",
                        "Grant Notification Access (Required)"
                    ),
                    color = Color.Black,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                if (!isPro) {
                    onOpenProModal()
                } else {
                    val sample = if (messengerTtsReadText) {
                        AppStrings.tr(
                            "Новое сообщение в Телеграм от Карина. Текст: Буду дома через десять минут",
                            "New message in Telegram from Karina. Text: I will be home in ten minutes"
                        )
                    } else {
                        AppStrings.tr(
                            "Новое сообщение в Телеграм от Карина",
                            "New message in Telegram from Karina"
                        )
                    }
                    ProDriveFeaturesManager.speakText(context, sample, forceSpeak = true)
                }
            },
            modifier = Modifier.fillMaxWidth(),
            border = BorderStroke(1.dp, Color(0xFF334155)),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text(
                text = AppStrings.tr("Проверить озвучивание уведомления", "Test notification readout"),
                color = Color(0xFF38BDF8),
                fontSize = 12.sp
            )
        }
    }

    SectionCard(title = AppStrings.tr("Список голосовых команд", "Voice Commands Cheat Sheet")) {
        val commands = listOf(
            "«Марчик, сделай погромче» / «прибавь звук»" to AppStrings.tr("Громкость +2 шага", "Volume +2 steps"),
            "«Марчик, сделай потише» / «убавь звук»" to AppStrings.tr("Громкость −2 шага", "Volume −2 steps"),
            "«Марчик, громкость 18»" to AppStrings.tr("Точная установка уровня", "Set exact volume level"),
            "«Марчик, выключи звук» / «включи звук»" to AppStrings.tr("Мгновенный Mute / Unmute", "Instant Mute / Unmute"),
            "«Марчик, следующий трек» / «назад»" to AppStrings.tr("Переключение музыки", "Media track switching"),
            "«Марчик, пауза» / «продолжай»" to AppStrings.tr("Пауза / Воспроизведение", "Pause / Resume playback"),
            "«Марчик, какая скорость» / «какое напряжение»" to AppStrings.tr("Озвучит скорость GPS и вольтаж", "Speaks GPS speed & voltage"),
            "«Марчик, нас остановили» / «инспектор»" to AppStrings.tr("Запустит скрытую видеозапись", "Starts emergency video recording")
        )
        commands.forEach { (cmd, desc) ->
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                Text(text = cmd, color = Color(0xFF38BDF8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(text = desc, color = Color(0xFF94A3B8), fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun ProGuardTab(
    isPro: Boolean,
    liveVoltage: Float?,
    liveVoltageSrc: String,
    onOpenProModal: () -> Unit
) {
    val context = LocalContext.current
    var voltmeterEnabled by remember { mutableStateOf(SettingsStore.voltmeterEnabled) }
    var lowVoltThreshold by remember { mutableFloatStateOf(SettingsStore.lowVoltageAlertThreshold) }
    var parkingGuard by remember { mutableStateOf(SettingsStore.parkingGuardEnabled) }
    var valetMode by remember { mutableStateOf(SettingsStore.isValetModeActive) }
    var isRecording by remember { mutableStateOf(SettingsStore.isInspectorRecordingNow) }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && isPro) {
            ProDriveFeaturesManager.triggerEmergencyDashcamRecord(context, "Ручной запуск")
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            isRecording = SettingsStore.isInspectorRecordingNow
            delay(600L)
        }
    }

    // 1. Бортовой вольтметр
    ProSectionCard(
        title = AppStrings.tr("Бортовой вольтметр и защита АКБ", "Onboard Voltmeter & Battery Guard"),
        subtitle = AppStrings.tr("Контроль напряжения бортсети с голосовым предупреждением", "Monitors vehicle voltage with voice warning"),
        badgeText = "PRO",
        badgeColor = Color(0xFF38BDF8)
    ) {
        SettingSwitchRow(
            title = AppStrings.tr("Включить мониторинг напряжения", "Enable voltage monitoring"),
            checked = voltmeterEnabled && isPro,
            onCheckedChange = {
                if (!isPro) {
                    onOpenProModal()
                    return@SettingSwitchRow
                }
                voltmeterEnabled = it
                SettingsStore.voltmeterEnabled = it
                SettingsStore.save(context)
            }
        )
        if (isPro && voltmeterEnabled) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = AppStrings.tr(
                    "Текущее напряжение: ${liveVoltage?.let { "$it V ($liveVoltageSrc)" } ?: "определение..."}",
                    "Current voltage: ${liveVoltage?.let { "$it V ($liveVoltageSrc)" } ?: "detecting..."}"
                ),
                color = Color(0xFF22C55E),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = AppStrings.tr(
                    "Порог тревоги: ${String.format("%.1f", lowVoltThreshold)} V",
                    "Low voltage alert threshold: ${String.format("%.1f", lowVoltThreshold)} V"
                ),
                color = Color(0xFF94A3B8),
                fontSize = 12.sp
            )
            Slider(
                value = lowVoltThreshold,
                onValueChange = {
                    lowVoltThreshold = it
                    SettingsStore.lowVoltageAlertThreshold = it
                    SettingsStore.save(context)
                },
                valueRange = 10.8f..12.6f,
                colors = SliderDefaults.colors(thumbColor = Color(0xFF38BDF8), activeTrackColor = Color(0xFF38BDF8))
            )
        }
    }

    // 2. Видеофиксация «Инспектор»
    ProSectionCard(
        title = AppStrings.tr("Экстренная запись «Инспектор»", "Emergency «Inspector» Dashcam"),
        subtitle = AppStrings.tr("Сохраняет видео в Movies/SmartVolume_Inspector по голосовой команде", "Saves video to Movies/SmartVolume_Inspector on voice trigger"),
        badgeText = "PRO",
        badgeColor = Color(0xFFEF4444)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = {
                    if (!isPro) {
                        onOpenProModal()
                        return@Button
                    }
                    if (!isRecording) {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                            cameraPermLauncher.launch(Manifest.permission.CAMERA)
                        } else {
                            ProDriveFeaturesManager.triggerEmergencyDashcamRecord(context, "Кнопка в приложении")
                        }
                    } else {
                        context.startService(
                            Intent(context, SmartDriveService::class.java).apply {
                                action = SmartDriveService.ACTION_STOP_INSPECTOR_RECORD
                            }
                        )
                    }
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isRecording) Color(0xFFEF4444) else Color(0xFF0284C7)
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = if (isRecording) AppStrings.tr("Остановить запись", "Stop Recording") else AppStrings.tr("Запустить запись", "Start Recording"),
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        if (SettingsStore.lastInspectorVideoName.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = AppStrings.tr("Последний файл: ${SettingsStore.lastInspectorVideoName}", "Last file: ${SettingsStore.lastInspectorVideoName}"),
                color = Color(0xFF94A3B8),
                fontSize = 11.sp
            )
        }
    }

    // 3. Детектор парковки и режим Мойка / Valet
    ProSectionCard(
        title = AppStrings.tr("Детектор парковки и режим «Мойка»", "Parking Guard & Valet Mode"),
        subtitle = AppStrings.tr("Напоминание о фарах/ручнике и ограничение громкости на мойке", "Headlights/handbrake reminder & volume cap for car wash"),
        badgeText = "PRO",
        badgeColor = Color(0xFFF59E0B)
    ) {
        SettingSwitchRow(
            title = AppStrings.tr("Детектор парковки (напоминание при остановке)", "Parking guard reminder"),
            checked = parkingGuard && isPro,
            onCheckedChange = {
                if (!isPro) {
                    onOpenProModal()
                    return@SettingSwitchRow
                }
                parkingGuard = it
                SettingsStore.parkingGuardEnabled = it
                SettingsStore.save(context)
            }
        )
        Spacer(modifier = Modifier.height(6.dp))
        SettingSwitchRow(
            title = AppStrings.tr("Режим «Мойка / Парковщик» (лимит громкости 5)", "Valet / Car Wash mode (max volume 5)"),
            checked = valetMode && isPro,
            onCheckedChange = {
                if (!isPro) {
                    onOpenProModal()
                    return@SettingSwitchRow
                }
                valetMode = it
                SettingsStore.isValetModeActive = it
                SettingsStore.save(context)
            }
        )
    }
}

@Composable
private fun OverlayTab() {
    val context = LocalContext.current
    var orientation by remember { mutableStateOf(SettingsStore.overlayOrientation) }
    var alpha by remember { mutableFloatStateOf(SettingsStore.overlayAlpha) }
    var scale by remember { mutableFloatStateOf(SettingsStore.overlayScale) }
    var spacingDp by remember { mutableIntStateOf(SettingsStore.overlayButtonSpacingDp) }
    var showTicker by remember { mutableStateOf(SettingsStore.showTrackTicker) }
    var speedOverlayVisible by remember { mutableStateOf(SettingsStore.isSpeedOverlayVisible) }
    var locked by remember { mutableStateOf(SettingsStore.overlayLocked) }

    SectionCard(title = AppStrings.tr("Внешний вид плавающей панели", "Floating Control Bar Appearance")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = orientation == OverlayOrientation.HORIZONTAL,
                onClick = {
                    orientation = OverlayOrientation.HORIZONTAL
                    SettingsStore.overlayOrientation = orientation
                    SettingsStore.save(context)
                    triggerServiceRefresh(context)
                },
                label = { Text(AppStrings.tr("Горизонтальная", "Horizontal")) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Color(0xFF0284C7),
                    selectedLabelColor = Color.White
                )
            )
            FilterChip(
                selected = orientation == OverlayOrientation.VERTICAL,
                onClick = {
                    orientation = OverlayOrientation.VERTICAL
                    SettingsStore.overlayOrientation = orientation
                    SettingsStore.save(context)
                    triggerServiceRefresh(context)
                },
                label = { Text(AppStrings.tr("Вертикальная", "Vertical")) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Color(0xFF0284C7),
                    selectedLabelColor = Color.White
                )
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = AppStrings.tr("Масштаб панели: ${(scale * 100).toInt()}%", "Panel scale: ${(scale * 100).toInt()}%"),
            color = Color.White,
            fontSize = 13.sp
        )
        Slider(
            value = scale,
            onValueChange = {
                scale = it
                SettingsStore.overlayScale = it
                SettingsStore.save(context)
                triggerServiceRefresh(context)
            },
            valueRange = 0.65f..2.2f,
            colors = SliderDefaults.colors(thumbColor = Color(0xFF38BDF8), activeTrackColor = Color(0xFF38BDF8))
        )

        Text(
            text = AppStrings.tr("Непрозрачность: ${(alpha * 100).toInt()}%", "Opacity: ${(alpha * 100).toInt()}%"),
            color = Color.White,
            fontSize = 13.sp
        )
        Slider(
            value = alpha,
            onValueChange = {
                alpha = it
                SettingsStore.overlayAlpha = it
                SettingsStore.save(context)
                triggerServiceRefresh(context)
            },
            valueRange = 0.3f..1.0f,
            colors = SliderDefaults.colors(thumbColor = Color(0xFF38BDF8), activeTrackColor = Color(0xFF38BDF8))
        )

        Text(
            text = AppStrings.tr("Отступ между кнопками: $spacingDp dp", "Button spacing: $spacingDp dp"),
            color = Color.White,
            fontSize = 13.sp
        )
        Slider(
            value = spacingDp.toFloat(),
            onValueChange = {
                spacingDp = it.toInt()
                SettingsStore.overlayButtonSpacingDp = spacingDp
                SettingsStore.save(context)
                triggerServiceRefresh(context)
            },
            valueRange = 0f..24f,
            colors = SliderDefaults.colors(thumbColor = Color(0xFF38BDF8), activeTrackColor = Color(0xFF38BDF8))
        )

        SettingSwitchRow(
            title = AppStrings.tr("Бегущая строка текущего трека", "Current track marquee ticker"),
            checked = showTicker,
            onCheckedChange = {
                showTicker = it
                SettingsStore.showTrackTicker = it
                SettingsStore.save(context)
                triggerServiceRefresh(context)
            }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingSwitchRow(
            title = AppStrings.tr("Отдельный виджет скорости GPS", "Separate GPS speed widget"),
            checked = speedOverlayVisible,
            onCheckedChange = {
                speedOverlayVisible = it
                SettingsStore.isSpeedOverlayVisible = it
                SettingsStore.save(context)
                triggerServiceRefresh(context)
            }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingSwitchRow(
            title = AppStrings.tr("Заблокировать перетаскивание (замок)", "Lock overlay position"),
            checked = locked,
            onCheckedChange = {
                locked = it
                SettingsStore.overlayLocked = it
                SettingsStore.save(context)
                triggerServiceRefresh(context)
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedButton(
            onClick = {
                SettingsStore.overlayX = 60
                SettingsStore.overlayY = 220
                SettingsStore.speedOverlayX = 24
                SettingsStore.speedOverlayY = 24
                SettingsStore.overlayLocked = false
                locked = false
                SettingsStore.save(context)
                triggerServiceRefresh(context)
            },
            modifier = Modifier.fillMaxWidth(),
            border = BorderStroke(1.dp, Color(0xFF334155)),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text(
                text = AppStrings.tr("Сбросить позиции панелей в центр", "Reset overlay positions"),
                color = Color(0xFF38BDF8)
            )
        }
    }
}

@Composable
private fun SystemTab(isPro: Boolean, onOpenProModal: () -> Unit) {
    val context = LocalContext.current
    var hasNotifAccess by remember {
        mutableStateOf(MediaNotificationListener.isNotificationAccessGranted(context))
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val ok = BackupManager.writeBackupToUri(context, uri)
            Toast.makeText(
                context,
                if (ok) AppStrings.tr("Настройки сохранены", "Backup saved") else AppStrings.tr("Ошибка сохранения", "Save failed"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val ok = BackupManager.importFromUri(context, uri)
            if (ok) triggerServiceRefresh(context)
            Toast.makeText(
                context,
                if (ok) AppStrings.tr("Настройки восстановлены", "Backup restored") else AppStrings.tr("Ошибка чтения файла", "Restore failed"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            hasNotifAccess = MediaNotificationListener.isNotificationAccessGranted(context)
            delay(1000L)
        }
    }

    SectionCard(title = AppStrings.tr("Системные разрешения магнитолы / Android", "System Permissions")) {
        PermissionRow(
            title = AppStrings.tr("Поверх других окон (Оверлей)", "Display over other apps"),
            granted = Settings.canDrawOverlays(context),
            onGrantClick = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}")
                    )
                )
            }
        )
        Spacer(modifier = Modifier.height(8.dp))
        PermissionRow(
            title = AppStrings.tr("Доступ к уведомлениям (Треки и Telegram)", "Notification Access (Tracks & Telegram)"),
            granted = hasNotifListenerAccessSafe(hasNotifAccess),
            onGrantClick = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
            }
        )
        Spacer(modifier = Modifier.height(8.dp))
        PermissionRow(
            title = AppStrings.tr("Геолокация GPS (Точная)", "Fine GPS Location"),
            granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED,
            onGrantClick = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}")
                    )
                )
            }
        )
        Spacer(modifier = Modifier.height(8.dp))
        PermissionRow(
            title = AppStrings.tr("Микрофон (Ассистент «Марчик»)", "Microphone («Marchik» Assistant)"),
            granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
            onGrantClick = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}")
                    )
                )
            }
        )
    }

    SectionCard(title = AppStrings.tr("Резервная копия настроек (JSON)", "Settings Backup (JSON)")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = { exportLauncher.launch("smartvolume_backup.json") },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(AppStrings.tr("Экспорт настроек", "Export JSON"), color = Color.White, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                modifier = Modifier.weight(1f),
                border = BorderStroke(1.dp, Color(0xFF38BDF8)),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(AppStrings.tr("Импорт настроек", "Import JSON"), color = Color(0xFF38BDF8), fontWeight = FontWeight.Bold)
            }
        }
    }

    SectionCard(title = AppStrings.tr("Журнал диагностики", "Diagnostic Log")) {
        val logs = remember { AppLog.entries.takeLast(12).reversed() }
        if (logs.isEmpty()) {
            Text(AppStrings.tr("Записей пока нет", "No log entries yet"), color = Color(0xFF94A3B8), fontSize = 12.sp)
        } else {
            logs.forEach { line ->
                Text(text = line, color = Color(0xFFCBD5E1), fontSize = 11.sp, modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    }
}

private fun hasNotifListenerAccessSafe(value: Boolean): Boolean = value

@Composable
private fun PermissionRow(title: String, granted: Boolean, onGrantClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0F172A))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(
                text = if (granted) AppStrings.tr("Разрешено", "Granted") else AppStrings.tr("Требуется разрешение", "Permission required"),
                color = if (granted) Color(0xFF22C55E) else Color(0xFFF59E0B),
                fontSize = 11.sp
            )
        }
        if (!granted) {
            Button(
                onClick = onGrantClick,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(AppStrings.tr("Выдать", "Grant"), color = Color.White, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ProUnlockDialog(
    onDismiss: () -> Unit,
    onUnlocked: () -> Unit
) {
    val context = LocalContext.current
    var promoCode by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1E293B),
        title = {
            Text(
                text = AppStrings.tr("SmartVolume PRO", "SmartVolume PRO"),
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = AppStrings.tr(
                        "• Оффлайн голосовой ассистент «Марчик»\n• Озвучивание уведомлений Telegram, WhatsApp, VK и Viber\n• Бортовой вольтметр с оповещением об АКБ\n• Экстренная видеофиксация «Инспектор»\n• Детектор парковки и режим «Мойка»",
                        "• Offline voice assistant «Marchik»\n• Telegram, WhatsApp, VK & Viber voice readout\n• Onboard voltmeter with battery alert\n• Emergency «Inspector» dashcam\n• Parking guard & Valet mode"
                    ),
                    color = Color(0xFFE2E8F0),
                    fontSize = 13.sp
                )

                OutlinedTextField(
                    value = promoCode,
                    onValueChange = {
                        promoCode = it
                        errorText = ""
                    },
                    label = { Text(AppStrings.tr("Промокод или ключ активации", "Promo code or license key"), color = Color(0xFF94A3B8)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFF38BDF8),
                        unfocusedBorderColor = Color(0xFF475569)
                    )
                )

                if (errorText.isNotBlank()) {
                    Text(text = errorText, color = Color(0xFFF87171), fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val code = promoCode.trim().uppercase()
                    if (code.isNotEmpty()) {
                        if (BillingManager.activatePromoCode(context, code)) {
                            onUnlocked()
                        } else {
                            errorText = AppStrings.tr("Неверный промокод", "Invalid promo code")
                        }
                    } else {
                        BillingManager.launchProPurchase(context) {
                            onUnlocked()
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B))
            ) {
                Text(
                    text = if (promoCode.isNotBlank()) AppStrings.tr("Активировать код", "Apply Code") else AppStrings.tr("Купить PRO", "Buy PRO"),
                    color = Color.Black,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(AppStrings.tr("Закрыть", "Close"), color = Color(0xFF94A3B8))
            }
        }
    )
}

@Composable
private fun MetricCard(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    unit: String,
    subtitle: String,
    accentColor: Color
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color(0xFF111827)),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color(0xFF1E293B))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(text = title, color = Color(0xFF94A3B8), fontSize = 12.sp)
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(text = value, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = unit,
                    color = accentColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = subtitle, color = accentColor, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF111827)),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color(0xFF1E293B))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun ProSectionCard(
    title: String,
    subtitle: String,
    badgeText: String,
    badgeColor: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(listOf(badgeColor.copy(alpha = 0.65f), Color(0xFF1E293B))),
                shape = RoundedCornerShape(14.dp)
            ),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF111827)),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(text = subtitle, color = Color(0xFF94A3B8), fontSize = 11.sp)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(badgeColor.copy(alpha = 0.2f))
                        .border(1.dp, badgeColor, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(text = badgeText, color = badgeColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            color = Color(0xFFE2E8F0),
            fontSize = 13.sp,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Color(0xFF0284C7),
                uncheckedThumbColor = Color(0xFF94A3B8),
                uncheckedTrackColor = Color(0xFF1E293B)
            )
        )
    }
}

private fun triggerServiceRefresh(context: Context) {
    val intent = Intent(context, SmartDriveService::class.java).apply {
        action = SmartDriveService.ACTION_REFRESH_UI
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        runCatching { context.startForegroundService(intent) }
    } else {
        runCatching { context.startService(intent) }
    }
}
