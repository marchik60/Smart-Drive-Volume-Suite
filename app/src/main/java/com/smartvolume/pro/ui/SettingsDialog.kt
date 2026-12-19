package com.smartvolume.pro.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.AudioControlMethod
import com.smartvolume.pro.data.BackupManager
import com.smartvolume.pro.data.CarFinderHelper
import com.smartvolume.pro.data.NavAnchorPoint
import com.smartvolume.pro.data.OverlayOrientation
import com.smartvolume.pro.data.PresetMode
import com.smartvolume.pro.data.ProLicenseManager
import com.smartvolume.pro.data.ScreenOrientationMode
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.SnapAnchor
import com.smartvolume.pro.data.SpeedSourceMode
import com.smartvolume.pro.data.ThemeScheduleMode
import com.smartvolume.pro.data.VoiceLanguage
import com.smartvolume.pro.network.HotspotController
import com.smartvolume.pro.pro.ProDriveFeaturesManager
import com.smartvolume.pro.service.HotspotAccessibilityService
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@Composable
fun SettingsModalDialog(
    context: Context,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    hasOverlayPermission: Boolean,
    hasMediaNotificationAccess: Boolean,
    hasWriteSettingsPermission: Boolean,
    hasBtConnectPermission: Boolean,
    hasMicPermission: Boolean,
    hasAccessibilityService: Boolean,
    onRequestAllPermissions: () -> Unit,
    onOrientationUpdated: (ScreenOrientationMode) -> Unit,
    onThemeUpdated: () -> Unit,
    onDismiss: () -> Unit,
    isNight: Boolean,
    cardBg: Color,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color,
    accentAmber: Color
) {
    val clipboard = LocalClipboardManager.current
    var dialogUiRevision by remember { mutableIntStateOf(0) }
    var isProState by remember { mutableStateOf(SettingsStore.isProActive) }
    val isPro = isProState && dialogUiRevision >= 0

    var freeNoticeMessage by remember { mutableStateOf("") }
    var wakeWordInput by remember { mutableStateOf(SettingsStore.voiceWakeWord) }
    var carBluetoothNameInput by remember { mutableStateOf(SettingsStore.carBluetoothName) }
    var valetPinInput by remember { mutableStateOf(SettingsStore.valetPinCode) }
    var licenseInput by remember { mutableStateOf(SettingsStore.savedLicenseKey) }
    var licenseFeedback by remember { mutableStateOf("") }
    var newAnchorName by remember { mutableStateOf("") }
    var valetUnlockPinInput by remember { mutableStateOf("") }
    var autoStartOnBoot by remember { mutableStateOf(SettingsStore.autoStartOnBoot) }
    var speedLimitKmh by remember { mutableIntStateOf(SettingsStore.speedLimitKmh) }

    LaunchedEffect(wakeWordInput) {
        val trimmed = wakeWordInput.trim()
        if (trimmed.isNotEmpty() && trimmed != SettingsStore.voiceWakeWord) {
            delay(650L)
            SettingsStore.voiceWakeWord = trimmed
            SettingsStore.save(context)
            if (SettingsStore.voiceAssistantEnabled) {
                restartDriveService(context, reloadVoice = true)
            }
        }
    }

    val chipColors = FilterChipDefaults.filterChipColors(
        containerColor = if (isNight) Color(0xFF1E293B) else Color(0xFFF1F5F9),
        labelColor = textPrimary,
        selectedContainerColor = accentBlue,
        selectedLabelColor = Color.White
    )

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = textPrimary,
        unfocusedTextColor = textPrimary,
        focusedLabelColor = accentBlue,
        unfocusedLabelColor = textSecondary,
        focusedBorderColor = accentBlue,
        unfocusedBorderColor = cardBorder,
        cursorColor = accentBlue
    )

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val ok = BackupManager.importBackupFromUri(context, uri)
            freeNoticeMessage = if (ok) {
                isProState = SettingsStore.isProActive
                wakeWordInput = SettingsStore.voiceWakeWord
                carBluetoothNameInput = SettingsStore.carBluetoothName
                valetPinInput = SettingsStore.valetPinCode
                licenseInput = SettingsStore.savedLicenseKey
                autoStartOnBoot = SettingsStore.autoStartOnBoot
                speedLimitKmh = SettingsStore.speedLimitKmh
                SettingsStore.resolveIsNight(context)
                onOrientationUpdated(SettingsStore.screenOrientationMode)
                onThemeUpdated()
                AppStrings.tr("Профиль настроек успешно загружен из файла!", "Settings backup imported successfully!")
            } else {
                AppStrings.tr("Ошибка чтения файла настроек.", "Failed to read backup file.")
            }
            dialogUiRevision++
        }
    }

    fun requireProOrWarn(action: () -> Unit) {
        if (isProState || SettingsStore.isProActive) {
            freeNoticeMessage = ""
            action()
            dialogUiRevision++
        } else {
            freeNoticeMessage = AppStrings.tr(
                "У Вас FREE версия. Эта функция доступна в PRO — активируйте её во вкладке PRO / ID.",
                "You have the FREE version. This feature requires PRO — activate it in the PRO / ID tab."
            )
            dialogUiRevision++
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            shape = RoundedCornerShape(20.dp),
            color = cardBg,
            border = BorderStroke(1.dp, cardBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = AppStrings.tr("Настройки", "Settings"),
                            color = textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isPro) accentAmber.copy(alpha = 0.22f) else cardBorder
                        ) {
                            Text(
                                text = if (isPro) "PRO" else "FREE",
                                color = if (isPro) accentAmber else textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = textPrimary
                        )
                    }
                }

                val tabs = listOf(
                    AppStrings.tr("Звук", "Audio"),
                    AppStrings.tr("Голос", "Voice"),
                    AppStrings.tr("Окно", "Overlay"),
                    AppStrings.tr("Авто и Wi-Fi", "Car & Wi-Fi"),
                    AppStrings.tr("Безопасность", "Safety"),
                    AppStrings.tr("Система", "System"),
                    "PRO / ID",
                    AppStrings.tr("Лог", "Log")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tabs.forEachIndexed { idx, title ->
                        val isProTab = idx == 6
                        FilterChip(
                            selected = selectedTab == idx,
                            onClick = {
                                freeNoticeMessage = ""
                                onSelectTab(idx)
                            },
                            colors = chipColors,
                            label = {
                                Text(
                                    text = title,
                                    fontSize = 12.sp,
                                    fontWeight = if (isProTab) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    color = when {
                                        selectedTab == idx -> Color.White
                                        isProTab -> accentAmber
                                        else -> textPrimary
                                    }
                                )
                            }
                        )
                    }
                }

                if (freeNoticeMessage.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accentAmber.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, accentAmber.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = freeNoticeMessage,
                                color = textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            )
                            if (!isPro && selectedTab != 6) {
                                OutlinedButton(
                                    onClick = {
                                        freeNoticeMessage = ""
                                        onSelectTab(6)
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "PRO / ID",
                                        color = accentAmber,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (selectedTab) {
                        // 0. ЗВУК
                        0 -> {
                            Text(
                                text = AppStrings.tr("Способ управления громкостью (аудиопоток)", "Audio Control Stream"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AudioControlMethod.entries.forEach { method ->
                                    val label = VolumeController.getAudioMethodFullLabel(method)
                                    FilterChip(
                                        selected = SettingsStore.audioControlMethod == method,
                                        onClick = {
                                            applyAudioControlMethod(context, method)
                                            onThemeUpdated()
                                            dialogUiRevision++
                                        },
                                        colors = chipColors,
                                        label = { Text(label, fontSize = 12.sp) }
                                    )
                                }
                            }

                            Text(
                                text = AppStrings.tr("Базовые профили автогромкости", "Base Speed Volume Presets"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    PresetMode.CITY to AppStrings.tr("Город", "City"),
                                    PresetMode.HIGHWAY to AppStrings.tr("Трасса", "Highway"),
                                    PresetMode.QUIET to AppStrings.tr("Комфорт", "Quiet")
                                ).forEach { (mode, label) ->
                                    FilterChip(
                                        selected = SettingsStore.activePreset == mode,
                                        onClick = {
                                            SettingsStore.applyPreset(mode)
                                            SettingsStore.save(context)
                                            dialogUiRevision++
                                        },
                                        colors = chipColors,
                                        label = { Text(label) }
                                    )
                                }
                            }

                            ProSectionDivider(accentAmber = accentAmber)

                            InteractiveSpeedCurveEditor(
                                context = context,
                                isPro = isPro,
                                onProBlocked = { requireProOrWarn {} },
                                onCurveModified = { dialogUiRevision++ },
                                cardBorder = cardBorder,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentBlue = accentBlue,
                                accentGreen = accentGreen
                            )

                            SettingSlider(
                                label = AppStrings.tr(
                                    "Плавность реакции: ${SettingsStore.smoothingSeconds} сек",
                                    "Smoothing delay: ${SettingsStore.smoothingSeconds} sec"
                                ),
                                value = SettingsStore.smoothingSeconds.toFloat(),
                                range = 1f..6f,
                                textColor = textPrimary
                            ) { v ->
                                requireProOrWarn {
                                    SettingsStore.smoothingSeconds = v.roundToInt()
                                    SettingsStore.save(context)
                                }
                            }

                            SettingSlider(
                                label = AppStrings.tr(
                                    "Коррекция спидометра: ${SettingsStore.speedCalibrationPercent}%",
                                    "Speed calibration: ${SettingsStore.speedCalibrationPercent}%"
                                ),
                                value = SettingsStore.speedCalibrationPercent.toFloat(),
                                range = -20f..20f,
                                textColor = textPrimary
                            ) { v ->
                                requireProOrWarn {
                                    SettingsStore.speedCalibrationPercent = v.roundToInt()
                                    SettingsStore.save(context)
                                }
                            }

                            ProSwitchRow(
                                title = AppStrings.tr("Безопасный старт", "Safe Start Volume"),
                                subtitle = AppStrings.tr(
                                    "Ограничивать громкость при запуске до ${SettingsStore.safeStartVolume}",
                                    "Limit startup volume to ${SettingsStore.safeStartVolume}"
                                ),
                                checked = isPro && SettingsStore.safeStartEnabled,
                                isPro = isPro,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentAmber = accentAmber
                            ) { desired ->
                                requireProOrWarn {
                                    SettingsStore.safeStartEnabled = desired
                                    SettingsStore.save(context)
                                }
                            }

                            if (isPro && SettingsStore.safeStartEnabled) {
                                SettingSlider(
                                    label = AppStrings.tr(
                                        "Уровень безопасного старта: ${SettingsStore.safeStartVolume}",
                                        "Safe start level: ${SettingsStore.safeStartVolume}"
                                    ),
                                    value = SettingsStore.safeStartVolume.toFloat(),
                                    range = 2f..25f,
                                    textColor = textSecondary
                                ) {
                                    SettingsStore.safeStartVolume = it.roundToInt()
                                    SettingsStore.save(context)
                                    dialogUiRevision++
                                }
                            }

                            ProSwitchRow(
                                title = AppStrings.tr("Адаптивный бас (Dynamic Loudness / EQ)", "Dynamic Bass & Loudness"),
                                subtitle = AppStrings.tr(
                                    "Подъём низких частот (+2…4 дБ на 60–120 Гц) на скорости 90–120 км/ч",
                                    "Boost low frequencies (+2..4 dB) at highway speeds"
                                ),
                                checked = isPro && SettingsStore.dynamicBassEnabled,
                                isPro = isPro,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentAmber = accentAmber
                            ) { desired ->
                                requireProOrWarn {
                                    SettingsStore.dynamicBassEnabled = desired
                                    SettingsStore.save(context)
                                }
                            }

                            ProSwitchRow(
                                title = AppStrings.tr("Приглушение под антирадары", "Radar Detector Ducking"),
                                subtitle = AppStrings.tr(
                                    "Снижать музыку на 3 сек при оповещении Стрелка, HudSpeed, Mapcam",
                                    "Lower music for 3s on Strelka, HudSpeed, Mapcam alerts"
                                ),
                                checked = isPro && SettingsStore.radarDuckingEnabled,
                                isPro = isPro,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentAmber = accentAmber
                            ) { desired ->
                                requireProOrWarn {
                                    SettingsStore.radarDuckingEnabled = desired
                                    SettingsStore.save(context)
                                }
                            }

                            Text(
                                text = AppStrings.tr("Источник скорости", "Speed Source"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    SpeedSourceMode.HYBRID to "CAN + GPS",
                                    SpeedSourceMode.GPS_ONLY to "GPS",
                                    SpeedSourceMode.CAN_ONLY to "CAN"
                                ).forEach { (src, label) ->
                                    FilterChip(
                                        selected = isPro && SettingsStore.speedSourceMode == src,
                                        onClick = {
                                            requireProOrWarn {
                                                SettingsStore.speedSourceMode = src
                                                SettingsStore.save(context)
                                            }
                                        },
                                        colors = chipColors,
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }

                        // 1. ГОЛОС
                        1 -> {
                            SettingSwitchRow(
                                title = AppStrings.tr("Включить голосового помощника", "Enable Voice Assistant"),
                                subtitle = AppStrings.tr("Офлайн-распознавание команд без интернета", "Offline voice command recognition"),
                                checked = SettingsStore.voiceAssistantEnabled,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) { enabled ->
                                SettingsStore.voiceAssistantEnabled = enabled
                                SettingsStore.save(context)
                                dialogUiRevision++
                                if (enabled && !hasMicPermission) {
                                    onRequestAllPermissions()
                                } else {
                                    restartDriveService(context, reloadVoice = enabled)
                                }
                            }

                            OutlinedTextField(
                                value = wakeWordInput,
                                onValueChange = { newValue ->
                                    wakeWordInput = newValue
                                    val trimmed = newValue.trim()
                                    if (trimmed.isNotEmpty()) {
                                        SettingsStore.voiceWakeWord = trimmed
                                        SettingsStore.save(context)
                                    }
                                },
                                label = {
                                    Text(
                                        AppStrings.tr(
                                            "Собственное имя ассистента (Марчик, Техно, Джарвис...)",
                                            "Custom Assistant Wake Name"
                                        )
                                    )
                                },
                                colors = textFieldColors,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    VoiceLanguage.SYSTEM to AppStrings.tr("Система", "System"),
                                    VoiceLanguage.RU to "Русский",
                                    VoiceLanguage.EN to "English"
                                ).forEach { (langMode, label) ->
                                    FilterChip(
                                        selected = SettingsStore.voiceLanguage == langMode,
                                        onClick = {
                                            SettingsStore.voiceLanguage = langMode
                                            SettingsStore.save(context)
                                            dialogUiRevision++
                                            restartDriveService(context, reloadVoice = true)
                                        },
                                        colors = chipColors,
                                        label = { Text(label) }
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = cardBorder.copy(alpha = 0.25f),
                                border = BorderStroke(1.dp, cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    var micLevelTick by remember { mutableFloatStateOf(SettingsStore.currentMicLevel) }
                                    var micGainState by remember(dialogUiRevision) {
                                        mutableFloatStateOf(SettingsStore.micGain)
                                    }

                                    LaunchedEffect(SettingsStore.voiceAssistantEnabled, selectedTab) {
                                        while (selectedTab == 1) {
                                            micLevelTick = SettingsStore.currentMicLevel
                                            delay(90L)
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = AppStrings.tr(
                                                "Усиление микрофона (130% - 200% без искажений): ${(micGainState * 100).roundToInt()}%",
                                                "Microphone gain (130% - 200%): ${(micGainState * 100).roundToInt()}%"
                                            ),
                                            color = textPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 8.dp)
                                        )
                                        Text(
                                            text = "${(micLevelTick * 100).roundToInt()}%",
                                            color = if (micLevelTick > 0.75f) accentAmber else accentGreen,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(cardBorder)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(micLevelTick.coerceIn(0f, 1f))
                                                .height(8.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(if (micLevelTick > 0.8f) accentAmber else accentGreen)
                                        )
                                    }

                                    Slider(
                                        value = micGainState,
                                        onValueChange = { v ->
                                            val clamped = v.coerceIn(1.0f, 4.0f)
                                            micGainState = clamped
                                            SettingsStore.micGain = clamped
                                        },
                                        onValueChangeFinished = {
                                            SettingsStore.save(context)
                                            dialogUiRevision++
                                        },
                                        valueRange = 1.0f..4.0f
                                    )

                                    SettingSwitchRow(
                                        title = AppStrings.tr("Шумоподавление (Noise Suppressor)", "Noise Suppressor"),
                                        subtitle = AppStrings.tr("Подавление шума дороги и вентилятора печки", "Suppress road & cabin fan noise"),
                                        checked = SettingsStore.micNoiseSuppression,
                                        textPrimary = textPrimary,
                                        textSecondary = textSecondary
                                    ) { enabled ->
                                        SettingsStore.micNoiseSuppression = enabled
                                        SettingsStore.save(context)
                                        dialogUiRevision++
                                        restartDriveService(context, reloadVoice = true)
                                    }

                                    SettingSwitchRow(
                                        title = AppStrings.tr("Эхоподавление музыки (AEC)", "Acoustic Echo Canceler"),
                                        subtitle = AppStrings.tr("Вычитание музыки магнитолы из сигнала микрофона", "Cancel head-unit music from mic input"),
                                        checked = SettingsStore.micEchoCanceler,
                                        textPrimary = textPrimary,
                                        textSecondary = textSecondary
                                    ) { enabled ->
                                        SettingsStore.micEchoCanceler = enabled
                                        SettingsStore.save(context)
                                        dialogUiRevision++
                                        restartDriveService(context, reloadVoice = true)
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!granted) {
                                        onRequestAllPermissions()
                                    } else {
                                        SettingsStore.voiceAssistantEnabled = true
                                        SettingsStore.save(context)
                                        dialogUiRevision++
                                        restartDriveService(context, reloadVoice = true)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (hasMicPermission) {
                                        AppStrings.tr("Перезапустить микрофон (${SettingsStore.voiceEngineStatus})", "Restart Mic")
                                    } else {
                                        AppStrings.tr("Разрешить и включить микрофон", "Grant & Enable Microphone")
                                    },
                                    color = accentBlue,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (hasMediaNotificationAccess) {
                                        AppStrings.tr("Управление плеерами (MediaSession): ВКЛ", "MediaSession Control: ON")
                                    } else {
                                        AppStrings.tr("Разрешить управление плеерами (Яндекс Музыка)", "Grant MediaSession Access")
                                    },
                                    color = if (hasMediaNotificationAccess) accentGreen else accentBlue,
                                    fontSize = 12.sp
                                )
                            }

                            ProSectionDivider(accentAmber = accentAmber)

                            ProSwitchRow(
                                title = AppStrings.tr("Онлайн-помощник с озвучкой (TTS)", "Online Voice Assistant (TTS)"),
                                subtitle = AppStrings.tr(
                                    "Ответы на произвольные вопросы, погода и поиск фактов голосом",
                                    "Answers to general questions, weather & search via TTS"
                                ),
                                checked = isPro && SettingsStore.onlineAssistantEnabled,
                                isPro = isPro,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentAmber = accentAmber
                            ) { desired ->
                                requireProOrWarn {
                                    SettingsStore.onlineAssistantEnabled = desired
                                    SettingsStore.save(context)
                                }
                            }

                            ProSwitchRow(
                                title = AppStrings.tr(
                                    "Озвучивание входящих уведомлений (TTS)",
                                    "Read Incoming Notifications Aloud (TTS)"
                                ),
                                subtitle = AppStrings.tr(
                                    "Зачитывает сообщения мессенджеров и банков в дороге с приглушением музыки",
                                    "Speaks messenger & banking notifications on the road with music ducking"
                                ),
                                checked = isPro && SettingsStore.messengerTtsEnabled,
                                isPro = isPro,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentAmber = accentAmber
                            ) { desired ->
                                requireProOrWarn {
                                    if (desired && !hasMediaNotificationAccess) {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                            )
                                        }
                                    }
                                    SettingsStore.messengerTtsEnabled = desired
                                    SettingsStore.save(context)
                                }
                            }

                            if (isPro && SettingsStore.messengerTtsEnabled) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = cardBorder.copy(alpha = 0.25f),
                                    border = BorderStroke(1.dp, cardBorder)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = AppStrings.tr(
                                                "Режим зачитывания сообщений:",
                                                "Notification Speech Mode:"
                                            ),
                                            color = textPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            listOf(
                                                0 to AppStrings.tr("Полный текст", "Full Text"),
                                                1 to AppStrings.tr("Только отправитель", "Sender Only"),
                                                2 to AppStrings.tr("По запросу («прочитай»)", "On Voice Request")
                                            ).forEach { (modeId, modeLabel) ->
                                                FilterChip(
                                                    selected = SettingsStore.voiceNotificationsReadMode == modeId,
                                                    onClick = {
                                                        SettingsStore.voiceNotificationsReadMode = modeId
                                                        SettingsStore.messengerTtsReadText = (modeId == 0)
                                                        SettingsStore.save(context)
                                                        dialogUiRevision++
                                                    },
                                                    colors = chipColors,
                                                    label = { Text(modeLabel, fontSize = 11.sp) }
                                                )
                                            }
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                ProDriveFeaturesManager.speakNotificationSample(
                                                    context,
                                                    AppStrings.tr(
                                                        "Telegram. Сообщение от Кариши: Буду дома через 10 минут.",
                                                        "Telegram. Message from Karisha: I will be home in 10 minutes."
                                                    )
                                                )
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = AppStrings.tr(
                                                    "🔊 Проверить озвучку уведомления",
                                                    "🔊 Test Notification Voice"
                                                ),
                                                color = accentBlue,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                }
                            }

                            ProSwitchRow(
                                title = AppStrings.tr("«Карусель плееров» (Радио ↔ Музыка)", "Player Carousel (Radio ↔ Music)"),
                                subtitle = AppStrings.tr(
                                    "Команда «Переключи на радио / на музыку» для ГУ FYT/Teyes",
                                    "Say \"Switch to radio / music\" on FYT/Teyes head units"
                                ),
                                checked = isPro && SettingsStore.playerCarouselEnabled,
                                isPro = isPro,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentAmber = accentAmber
                            ) { desired ->
                                requireProOrWarn {
                                    SettingsStore.playerCarouselEnabled = desired
                                    SettingsStore.save(context)
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = cardBorder.copy(alpha = 0.25f),
                                border = BorderStroke(1.dp, cardBorder)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = AppStrings.tr(
                                            "Голосовые «якоря» навигатора («Поехали домой / на дачу»)",
                                            "Voice Navigation Anchors (\"Go home / work\")"
                                        ),
                                        color = textPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = newAnchorName,
                                            onValueChange = { newAnchorName = it },
                                            label = { Text(AppStrings.tr("Название (Домой, Работа...)", "Name (Home, Work...)")) },
                                            colors = textFieldColors,
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                requireProOrWarn {
                                                    val lat = SettingsStore.lastLatitude
                                                    val lon = SettingsStore.lastLongitude
                                                    val name = newAnchorName.trim()
                                                    when {
                                                        name.isBlank() -> {
                                                            freeNoticeMessage = AppStrings.tr(
                                                                "Введите название точки (например, Домой или Работа).",
                                                                "Enter anchor name (e.g. Home or Work)."
                                                            )
                                                        }
                                                        lat == null || lon == null -> {
                                                            freeNoticeMessage = AppStrings.tr(
                                                                "Ожидание GPS-координат для сохранения якоря...",
                                                                "Waiting for GPS fix to save anchor..."
                                                            )
                                                        }
                                                        else -> {
                                                            SettingsStore.navAnchors.removeAll { it.name.equals(name, ignoreCase = true) }
                                                            SettingsStore.navAnchors.add(NavAnchorPoint(name, lat, lon))
                                                            SettingsStore.save(context)
                                                            newAnchorName = ""
                                                        }
                                                    }
                                                }
                                            }
                                        ) {
                                            Text(AppStrings.tr("Сохранить GPS", "Save GPS"), color = accentBlue, fontSize = 11.sp)
                                        }
                                    }

                                    if (SettingsStore.navAnchors.isNotEmpty()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            SettingsStore.navAnchors.toList().forEach { anchor ->
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    FilterChip(
                                                        selected = isPro,
                                                        onClick = {
                                                            requireProOrWarn {
                                                                ProDriveFeaturesManager.launchNavigationToAnchor(context, anchor.name)
                                                            }
                                                        },
                                                        colors = chipColors,
                                                        label = { Text("📍 ${anchor.name}", fontSize = 11.sp) }
                                                    )
                                                    IconButton(
                                                        onClick = {
                                                            requireProOrWarn {
                                                                SettingsStore.navAnchors.removeAll {
                                                                    it.name.equals(anchor.name, ignoreCase = true)
                                                                }
                                                                SettingsStore.save(context)
                                                            }
                                                        },
                                                        modifier = Modifier.size(24.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Close,
                                                            contentDescription = "Delete Anchor",
                                                            tint = textSecondary,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (SettingsStore.geoNotes.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            requireProOrWarn {
                                                ProDriveFeaturesManager.shareNotesToTelegram(context)
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = AppStrings.tr(
                                                "В Telegram (${SettingsStore.geoNotes.size})",
                                                "Share (${SettingsStore.geoNotes.size})"
                                            ),
                                            color = accentBlue,
                                            fontSize = 12.sp
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            requireProOrWarn {
                                                SettingsStore.geoNotes.clear()
                                                SettingsStore.save(context)
                                            }
                                        }
                                    ) {
                                        Text(
                                            text = AppStrings.tr("Очистить", "Clear"),
                                            color = accentBlue,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }

                        // 2. ОКНО УПРАВЛЕНИЯ
                        2 -> {
                            SettingSwitchRow(
                                title = AppStrings.tr("Включить окно управления", "Enable Control Window"),
                                subtitle = AppStrings.tr("Плавающая панель управления звуком и треками", "Floating volume & media bar"),
                                checked = SettingsStore.isOverlayVisible,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                if (it && !hasOverlayPermission) {
                                    openOverlayPermission(context)
                                }
                                SettingsStore.isOverlayVisible = it
                                SettingsStore.save(context)
                                restartDriveService(context)
                                dialogUiRevision++
                            }

                            Text(
                                text = AppStrings.tr("Ориентация панели", "Panel Orientation"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = SettingsStore.overlayOrientation == OverlayOrientation.VERTICAL,
                                    onClick = {
                                        SettingsStore.overlayOrientation = OverlayOrientation.VERTICAL
                                        SettingsStore.save(context)
                                        restartDriveService(context)
                                        dialogUiRevision++
                                    },
                                    colors = chipColors,
                                    label = { Text(AppStrings.tr("Вертикально", "Vertical")) }
                                )
                                FilterChip(
                                    selected = SettingsStore.overlayOrientation == OverlayOrientation.HORIZONTAL,
                                    onClick = {
                                        SettingsStore.overlayOrientation = OverlayOrientation.HORIZONTAL
                                        SettingsStore.save(context)
                                        restartDriveService(context)
                                        dialogUiRevision++
                                    },
                                    colors = chipColors,
                                    label = { Text(AppStrings.tr("Горизонтально", "Horizontal")) }
                                )
                            }

                            ProSectionDivider(accentAmber = accentAmber)

                            ProSwitchRow(
                                title = AppStrings.tr("Бегущая строка текущего трека", "Scrolling Track Marquee"),
                                subtitle = AppStrings.tr(
                                    "Показывать исполнителя и название песни в плавающей панели",
                                    "Show current track & artist in floating bar"
                                ),
                                checked = isPro && SettingsStore.showTrackTicker,
                                isPro = isPro,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentAmber = accentAmber
                            ) { desired ->
                                requireProOrWarn {
                                    SettingsStore.showTrackTicker = desired
                                    SettingsStore.save(context)
                                    restartDriveService(context)
                                }
                            }

                            ProSwitchRow(
                                title = AppStrings.tr("Свайпы для переключения треков", "Swipe to Skip Tracks"),
                                subtitle = AppStrings.tr("Свайп влево/вправо по окну управления", "Swipe left/right on floating bar"),
                                checked = isPro && SettingsStore.overlaySwipesEnabled,
                                isPro = isPro,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentAmber = accentAmber
                            ) { desired ->
                                requireProOrWarn {
                                    SettingsStore.overlaySwipesEnabled = desired
                                    SettingsStore.save(context)
                                }
                            }

                            SettingSlider(
                                label = AppStrings.tr(
                                    "Масштаб окна: ${(SettingsStore.overlayScale * 100).roundToInt()}%",
                                    "Scale: ${(SettingsStore.overlayScale * 100).roundToInt()}%"
                                ),
                                value = SettingsStore.overlayScale,
                                range = 0.7f..1.5f,
                                textColor = textPrimary
                            ) { v ->
                                requireProOrWarn {
                                    SettingsStore.overlayScale = v
                                    SettingsStore.save(context)
                                    restartDriveService(context)
                                }
                            }

                            SettingSlider(
                                label = AppStrings.tr(
                                    "Размер значков: ${SettingsStore.overlayIconSizeDp} dp",
                                    "Icon Size: ${SettingsStore.overlayIconSizeDp} dp"
                                ),
                                value = SettingsStore.overlayIconSizeDp.toFloat(),
                                range = 22f..64f,
                                textColor = textPrimary
                            ) { v ->
                                requireProOrWarn {
                                    SettingsStore.overlayIconSizeDp = v.roundToInt().coerceIn(22, 64)
                                    SettingsStore.save(context)
                                    restartDriveService(context)
                                }
                            }

                            SettingSlider(
                                label = AppStrings.tr(
                                    "Интервал между значками: ${SettingsStore.overlayButtonSpacingDp} dp",
                                    "Icon Spacing: ${SettingsStore.overlayButtonSpacingDp} dp"
                                ),
                                value = SettingsStore.overlayButtonSpacingDp.toFloat(),
                                range = 0f..24f,
                                textColor = textPrimary
                            ) { v ->
                                requireProOrWarn {
                                    SettingsStore.overlayButtonSpacingDp = v.roundToInt().coerceIn(0, 24)
                                    SettingsStore.save(context)
                                    restartDriveService(context)
                                }
                            }

                            SettingSlider(
                                label = AppStrings.tr(
                                    "Прозрачность: ${(SettingsStore.overlayAlpha * 100).roundToInt()}%",
                                    "Opacity: ${(SettingsStore.overlayAlpha * 100).roundToInt()}%"
                                ),
                                value = SettingsStore.overlayAlpha,
                                range = 0.4f..1.0f,
                                textColor = textPrimary
                            ) { v ->
                                requireProOrWarn {
                                    SettingsStore.overlayAlpha = v
                                    SettingsStore.save(context)
                                    restartDriveService(context)
                                }
                            }

                            ProSwitchRow(
                                title = AppStrings.tr("Закрепить позицию окна", "Pin Window Position"),
                                subtitle = AppStrings.tr("Заблокировать случайное перетаскивание", "Lock accidental dragging"),
                                checked = isPro && SettingsStore.overlayLocked,
                                isPro = isPro,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentAmber = accentAmber
                            ) { desired ->
                                requireProOrWarn {
                                    SettingsStore.overlayLocked = desired
                                    SettingsStore.save(context)
                                    restartDriveService(context)
                                }
                            }

                            Text(
                                text = AppStrings.tr("Магнитная привязка к краю экрана", "Screen Edge Snap"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    null to AppStrings.tr("Свободно", "Free"),
                                    SnapAnchor.LEFT to AppStrings.tr("Слева", "Left"),
                                    SnapAnchor.RIGHT to AppStrings.tr("Справа", "Right"),
                                    SnapAnchor.TOP to AppStrings.tr("Сверху", "Top"),
                                    SnapAnchor.BOTTOM to AppStrings.tr("Снизу", "Bottom")
                                ).forEach { (anchor, label) ->
                                    FilterChip(
                                        selected = isPro && SettingsStore.overlaySnapAnchor == anchor,
                                        onClick = {
                                            requireProOrWarn {
                                                SettingsStore.overlaySnapAnchor = anchor
                                                SettingsStore.save(context)
                                                restartDriveService(context)
                                            }
                                        },
                                        colors = chipColors,
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }

                        // 3. АВТО И WI-FI
                        3 -> {
                            SettingSwitchRow(
                                title = AppStrings.tr("Авто-фиксация парковки по Bluetooth", "Auto-Save Parking on BT Disconnect"),
                                subtitle = AppStrings.tr(
                                    "Запоминать координаты и время стоянки при отключении от магнитолы",
                                    "Save parking coordinates & time when disconnecting from car BT"
                                ),
                                checked = SettingsStore.autoParkingSaveEnabled,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                SettingsStore.autoParkingSaveEnabled = it
                                SettingsStore.save(context)
                                dialogUiRevision++
                            }

                            OutlinedTextField(
                                value = carBluetoothNameInput,
                                onValueChange = {
                                    carBluetoothNameInput = it
                                    SettingsStore.carBluetoothName = it
                                    if (it.isBlank()) SettingsStore.targetCarBtAddress = ""
                                    SettingsStore.save(context)
                                },
                                label = { Text(AppStrings.tr("Имя Bluetooth авто (фильтр)", "Car Bluetooth Name Filter")) },
                                colors = textFieldColors,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            val pairedDevices = remember(
                                selectedTab,
                                SettingsStore.isCarConnected,
                                hasBtConnectPermission
                            ) {
                                HotspotController.getPairedBluetoothDevices(context)
                            }
                            if (pairedDevices.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    pairedDevices.forEach { (name, addr) ->
                                        FilterChip(
                                            selected = SettingsStore.targetCarBtAddress == addr,
                                            onClick = {
                                                SettingsStore.targetCarBtAddress = addr
                                                SettingsStore.carBluetoothName = name
                                                carBluetoothNameInput = name
                                                SettingsStore.save(context)
                                                CarFinderHelper.isCarBluetoothActive(context)
                                                HotspotController.evaluateAutoHotspotTriggers(context, "BT_SELECTED")
                                                dialogUiRevision++
                                            },
                                            colors = chipColors,
                                            label = { Text(name, fontSize = 11.sp) }
                                        )
                                    }
                                }
                            }

                            ProSectionDivider(accentAmber = accentAmber)

                            ProSwitchRow(
                                title = AppStrings.tr("Авто-раздача Wi-Fi по Bluetooth", "Auto Hotspot on Bluetooth"),
                                subtitle = AppStrings.tr(
                                    "Включать точку доступа при подключении телефона к магнитоле",
                                    "Start Wi-Fi hotspot when phone connects to car Bluetooth"
                                ),
                                checked = isPro && SettingsStore.autoHotspotOnBt,
                                isPro = isPro,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentAmber = accentAmber
                            ) { desired ->
                                requireProOrWarn {
                                    SettingsStore.autoHotspotOnBt = desired
                                    SettingsStore.save(context)
                                    if (desired) {
                                        CarFinderHelper.isCarBluetoothActive(context)
                                        HotspotController.evaluateAutoHotspotTriggers(context, "SETTINGS_BT_ON")
                                    }
                                }
                            }

                            ProSwitchRow(
                                title = AppStrings.tr("Авто-раздача при скорости > 20 км/ч", "Auto Hotspot at > 20 km/h"),
                                subtitle = AppStrings.tr(
                                    "Резервный запуск раздачи Wi-Fi в начале движения",
                                    "Backup hotspot trigger when driving starts"
                                ),
                                checked = isPro && SettingsStore.autoHotspotOnSpeed20,
                                isPro = isPro,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentAmber = accentAmber
                            ) { desired ->
                                requireProOrWarn {
                                    SettingsStore.autoHotspotOnSpeed20 = desired
                                    SettingsStore.save(context)
                                    if (desired) {
                                        HotspotController.evaluateAutoHotspotTriggers(context, "SETTINGS_SPEED_ON")
                                    }
                                }
                            }

                            ProSwitchRow(
                                title = AppStrings.tr("Звонки в гарнитуру (Split Audio)", "Route Calls to Headset"),
                                subtitle = AppStrings.tr(
                                    "Переводить вызовы на Bluetooth-гарнитуру отдельно от музыки",
                                    "Keep phone calls on Bluetooth headset separate from media"
                                ),
                                checked = isPro && SettingsStore.splitAudioRoutingEnabled,
                                isPro = isPro,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentAmber = accentAmber
                            ) { desired ->
                                requireProOrWarn {
                                    SettingsStore.splitAudioRoutingEnabled = desired
                                    SettingsStore.save(context)
                                }
                            }

                            ProSwitchRow(
                                title = AppStrings.tr("Авто-доктор магнитолы (Watchdog после сна)", "Head Unit Sleep Watchdog"),
                                subtitle = AppStrings.tr(
                                    "Проверка GPS, BT и автоперезапуск плеера после выхода ГУ из сна",
                                    "Verify GPS/BT & restart player after head unit deep sleep"
                                ),
                                checked = isPro && SettingsStore.headUnitWatchdogEnabled,
                                isPro = isPro,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentAmber = accentAmber
                            ) { desired ->
                                requireProOrWarn {
                                    SettingsStore.headUnitWatchdogEnabled = desired
                                    SettingsStore.save(context)
                                }
                            }

                            val a11yActive = hasAccessibilityService || HotspotAccessibilityService.instance != null
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (a11yActive) {
                                        AppStrings.tr(
                                            "Спец. возможности Android (Авто-Wi-Fi): ВКЛ",
                                            "Android Accessibility (Auto-Hotspot): ON"
                                        )
                                    } else {
                                        AppStrings.tr(
                                            "Спец. возможности Android (для авто-точки доступа)",
                                            "Android Accessibility (for auto-hotspot)"
                                        )
                                    },
                                    color = if (a11yActive) accentGreen else accentBlue,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        // 4. БЕЗОПАСНОСТЬ
                        4 -> {
                            OutlinedButton(
                                onClick = {
                                    CarFinderHelper.findMyCar(context)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = AppStrings.tr("Открыть сохранённую точку парковки на карте", "Open Parked Location on Map"),
                                    color = accentBlue,
                                    fontSize = 12.sp
                                )
                            }

                            ProSectionDivider(accentAmber = accentAmber)

                            ProSwitchRow(
                                title = AppStrings.tr("Голосовой «Лимитатор» (+20 км/ч)", "Voice Speed Limiter (+20 km/h)"),
                                subtitle = AppStrings.tr(
                                    "Команда «Лимит $speedLimitKmh»: сигнал при подходе к порогу штрафа",
                                    "Say \"Limit $speedLimitKmh\": alert near fine threshold"
                                ),
                                checked = isPro && SettingsStore.speedLimiterEnabled,
                                isPro = isPro,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentAmber = accentAmber
                            ) { desired ->
                                requireProOrWarn {
                                    SettingsStore.speedLimiterEnabled = desired
                                    SettingsStore.save(context)
                                }
                            }

                            if (isPro && SettingsStore.speedLimiterEnabled) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(40, 60, 90, 110).forEach { lim ->
                                        FilterChip(
                                            selected = speedLimitKmh == lim,
                                            onClick = {
                                                speedLimitKmh = lim
                                                SettingsStore.speedLimitKmh = lim
                                                SettingsStore.save(context)
                                                dialogUiRevision++
                                            },
                                            colors = chipColors,
                                            label = { Text("$lim км/ч", fontSize = 11.sp) }
                                        )
                                    }
                                }
                            }

                            ProSwitchRow(
                                title = AppStrings.tr("Режим «Автомойка / Сервис» (Valet Guard)", "Valet Guard Mode"),
                                subtitle = AppStrings.tr(
                                    "Потолок громкости = 5, защита своим PIN-кодом и тревога при выезде > 300 м",
                                    "Cap volume at 5, custom PIN lock & alert if car moves > 300m"
                                ),
                                checked = isPro && SettingsStore.isValetModeActive,
                                isPro = isPro,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentAmber = accentAmber
                            ) { desired ->
                                requireProOrWarn {
                                    if (!desired && SettingsStore.isValetModeActive) {
                                        if (valetUnlockPinInput == SettingsStore.valetPinCode) {
                                            valetUnlockPinInput = ""
                                            ProDriveFeaturesManager.toggleValetMode(context, false)
                                        } else {
                                            freeNoticeMessage = AppStrings.tr(
                                                "Введите ваш PIN-код Valet Guard ниже для отключения режима.",
                                                "Enter your Valet Guard PIN below to disable."
                                            )
                                        }
                                    } else {
                                        if (valetPinInput.length !in 4..6) {
                                            freeNoticeMessage = AppStrings.tr(
                                                "Задайте свой PIN-код (от 4 до 6 цифр) перед включением режима «Автомойка».",
                                                "Set a custom PIN code (4-6 digits) before enabling Valet Guard."
                                            )
                                        } else {
                                            SettingsStore.valetPinCode = valetPinInput
                                            SettingsStore.save(context)
                                            ProDriveFeaturesManager.toggleValetMode(context, desired)
                                        }
                                    }
                                }
                            }

                            if (isPro) {
                                if (SettingsStore.isValetModeActive) {
                                    OutlinedTextField(
                                        value = valetUnlockPinInput,
                                        onValueChange = { if (it.length <= 6) valetUnlockPinInput = it.filter(Char::isDigit) },
                                        label = {
                                            Text(
                                                AppStrings.tr(
                                                    "Введите ваш PIN для отключения Valet Guard",
                                                    "Enter your PIN to unlock Valet Guard"
                                                )
                                            )
                                        },
                                        colors = textFieldColors,
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    OutlinedTextField(
                                        value = valetPinInput,
                                        onValueChange = { raw ->
                                            val digits = raw.filter(Char::isDigit).take(6)
                                            valetPinInput = digits
                                            if (digits.length in 4..6) {
                                                SettingsStore.valetPinCode = digits
                                                SettingsStore.save(context)
                                            }
                                        },
                                        label = {
                                            Text(
                                                AppStrings.tr(
                                                    "Свой PIN-код режима «Автомойка» (4–6 цифр)",
                                                    "Custom Valet Guard PIN Code (4–6 digits)"
                                                )
                                            )
                                        },
                                        colors = textFieldColors,
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            ProSwitchRow(
                                title = AppStrings.tr("«Чёрный ящик» скорости (буфер 15 мин)", "15-Min Telemetry Black Box"),
                                subtitle = AppStrings.tr(
                                    "Запись скорости/GPS при резком торможении или по команде «Запиши инцидент»",
                                    "Record speed/GPS on hard braking or \"Record incident\""
                                ),
                                checked = isPro && SettingsStore.blackBoxEnabled,
                                isPro = isPro,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentAmber = accentAmber
                            ) { desired ->
                                requireProOrWarn {
                                    SettingsStore.blackBoxEnabled = desired
                                    SettingsStore.save(context)
                                }
                            }

                            if (isPro && SettingsStore.blackBoxEnabled) {
                                OutlinedButton(
                                    onClick = { ProDriveFeaturesManager.exportBlackBoxIncident(context) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = AppStrings.tr("Выгрузить трек Чёрного ящика сейчас", "Export Black Box Track Now"),
                                        color = accentBlue,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            ProSwitchRow(
                                title = AppStrings.tr("Диктофон «Разговор с инспектором»", "Hidden Inspector Audio Recorder"),
                                subtitle = AppStrings.tr(
                                    "Фоновая запись по команде «Включи запись» / «Останови запись»",
                                    "Background audio capture via \"Start / Stop recording\""
                                ),
                                checked = isPro && SettingsStore.inspectorRecorderEnabled,
                                isPro = isPro,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentAmber = accentAmber
                            ) { desired ->
                                requireProOrWarn {
                                    SettingsStore.inspectorRecorderEnabled = desired
                                    if (!desired) ProDriveFeaturesManager.stopInspectorRecording()
                                    SettingsStore.save(context)
                                }
                            }

                            if (isPro) {
                                InspectorDictaphoneRecordsBlock(
                                    isFeatureEnabled = SettingsStore.inspectorRecorderEnabled,
                                    isNight = isNight,
                                    cardBorder = cardBorder,
                                    textPrimary = textPrimary,
                                    textSecondary = textSecondary,
                                    accentBlue = accentBlue
                                )
                            }

                            ProSwitchRow(
                                title = AppStrings.tr("Контроль усталости («Антисон»)", "Night Fatigue Monitor (Anti-Sleep)"),
                                subtitle = AppStrings.tr(
                                    "Звуковой контроль при ночной езде > 70 км/ч дольше 2 часов без отдыха",
                                    "Alert after 2h continuous night driving > 70 km/h"
                                ),
                                checked = isPro && SettingsStore.antiSleepEnabled,
                                isPro = isPro,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentAmber = accentAmber
                            ) { desired ->
                                requireProOrWarn {
                                    SettingsStore.antiSleepEnabled = desired
                                    SettingsStore.save(context)
                                }
                            }

                            ProSwitchRow(
                                title = AppStrings.tr("Погодный контроль гололёда и шин", "Weather Ice & Tire Pressure Alert"),
                                subtitle = AppStrings.tr(
                                    "Предупреждение при температуре < +2 °C или резком похолодании",
                                    "Warn when outdoor temp drops below +2 °C"
                                ),
                                checked = isPro && SettingsStore.weatherIceAlertEnabled,
                                isPro = isPro,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentAmber = accentAmber
                            ) { desired ->
                                requireProOrWarn {
                                    SettingsStore.weatherIceAlertEnabled = desired
                                    SettingsStore.save(context)
                                    if (desired) {
                                        ProDriveFeaturesManager.checkWeatherAndIceRisk(
                                            context,
                                            SettingsStore.lastLatitude,
                                            SettingsStore.lastLongitude
                                        )
                                    }
                                }
                            }
                        }

                        // 5. СИСТЕМА И БЭКАП
                        5 -> {
                            Text(
                                text = AppStrings.tr("Тема оформления", "Theme Schedule"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    ThemeScheduleMode.AUTO to AppStrings.tr("Авто (Свет / GPS / Система)", "Auto (Light / GPS / System)"),
                                    ThemeScheduleMode.BY_SUN to AppStrings.tr("По солнцу (GPS)", "By Sun (GPS)"),
                                    ThemeScheduleMode.BY_TIME to AppStrings.tr("По времени", "By Time"),
                                    ThemeScheduleMode.MANUAL to AppStrings.tr("Вручную", "Manual")
                                ).forEach { (mode, label) ->
                                    FilterChip(
                                        selected = SettingsStore.themeScheduleMode == mode,
                                        onClick = {
                                            SettingsStore.themeScheduleMode = mode
                                            SettingsStore.resolveIsNight(context)
                                            SettingsStore.save(context)
                                            onThemeUpdated()
                                            dialogUiRevision++
                                        },
                                        colors = chipColors,
                                        label = { Text(label) }
                                    )
                                }
                            }

                            if (SettingsStore.themeScheduleMode == ThemeScheduleMode.MANUAL) {
                                SettingSwitchRow(
                                    title = AppStrings.tr("Тёмная тема", "Dark Theme"),
                                    subtitle = AppStrings.tr("Ночной режим интерфейса", "Night cockpit interface"),
                                    checked = SettingsStore.manualDarkTheme,
                                    textPrimary = textPrimary,
                                    textSecondary = textSecondary
                                ) {
                                    SettingsStore.manualDarkTheme = it
                                    SettingsStore.resolveIsNight(context)
                                    SettingsStore.save(context)
                                    onThemeUpdated()
                                    dialogUiRevision++
                                }
                            }

                            Text(
                                text = AppStrings.tr("Ориентация экрана", "Screen Orientation"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    ScreenOrientationMode.AUTO to AppStrings.tr("Авто", "Auto"),
                                    ScreenOrientationMode.LANDSCAPE to AppStrings.tr("Альбом", "Landscape"),
                                    ScreenOrientationMode.PORTRAIT to AppStrings.tr("Портрет", "Portrait")
                                ).forEach { (ori, label) ->
                                    FilterChip(
                                        selected = SettingsStore.screenOrientationMode == ori,
                                        onClick = {
                                            SettingsStore.screenOrientationMode = ori
                                            SettingsStore.save(context)
                                            onOrientationUpdated(ori)
                                            dialogUiRevision++
                                        },
                                        colors = chipColors,
                                        label = { Text(label) }
                                    )
                                }
                            }

                            SettingSwitchRow(
                                title = AppStrings.tr("Автозапуск при включении зажигания", "Auto-Start on Boot"),
                                subtitle = AppStrings.tr(
                                    "Запускать фоновую службу при старте системы",
                                    "Start background service when device boots"
                                ),
                                checked = autoStartOnBoot,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                autoStartOnBoot = it
                                SettingsStore.autoStartOnBoot = it
                                SettingsStore.save(context)
                                dialogUiRevision++
                            }

                            DividerLine(cardBorder)

                            Text(
                                text = AppStrings.tr("Экспорт и импорт полного профиля настроек", "Full Settings Backup & Restore"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = AppStrings.tr(
                                    "Сохраняет кривые звука, якоря навигации, привязанные BT-устройства и имя ассистента в один файл для переноса за 5 секунд после перепрошивки ГУ или смены телефона",
                                    "Exports sound curves, nav anchors, paired BT & wake word into one file for 5-sec transfer"
                                ),
                                color = textSecondary,
                                fontSize = 11.sp
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        BackupManager.exportAndShareBackup(context, preferTelegram = true)
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = AppStrings.tr("Экспорт в Telegram", "Export to Telegram"),
                                        color = accentBlue,
                                        fontSize = 12.sp
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        importBackupLauncher.launch(arrayOf("application/json", "*/*"))
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = AppStrings.tr("Импорт из файла", "Import File"),
                                        color = accentBlue,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            DividerLine(cardBorder)

                            OutlinedButton(
                                onClick = { onRequestAllPermissions() },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = AppStrings.tr("Запросить разрешения (GPS, микрофон, BT)", "Request Permissions"),
                                    color = accentBlue,
                                    fontSize = 12.sp
                                )
                            }

                            if (!hasWriteSettingsPermission) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(
                                                    Settings.ACTION_MANAGE_WRITE_SETTINGS,
                                                    Uri.parse("package:${context.packageName}")
                                                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                            )
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = AppStrings.tr("Разрешить изменение системных настроек", "Allow Modify System Settings"),
                                        color = accentBlue,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }

                        // 6. PRO / ID
                        6 -> {
                            val deviceId = remember { ProLicenseManager.getDeviceId(context) }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = accentBlue.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, accentBlue.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = AppStrings.tr("Режим тестировщика", "Tester Mode"),
                                        color = accentBlue,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        FilterChip(
                                            selected = !isProState,
                                            onClick = {
                                                SettingsStore.testerForceProMode = false
                                                SettingsStore.isProUnlocked = false
                                                SettingsStore.proPromoUntilMs = 0L
                                                ProLicenseManager.setTesterProMode(context, enabled = false)
                                                SettingsStore.save(context)
                                                isProState = false
                                                onThemeUpdated()
                                                dialogUiRevision++
                                            },
                                            colors = chipColors,
                                            label = {
                                                Text(
                                                    text = AppStrings.tr("FREE версия", "FREE Version"),
                                                    fontWeight = FontWeight.Bold
                                                )
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                        FilterChip(
                                            selected = isProState,
                                            onClick = {
                                                SettingsStore.testerForceProMode = true
                                                SettingsStore.isProUnlocked = true
                                                ProLicenseManager.setTesterProMode(context, enabled = true)
                                                SettingsStore.save(context)
                                                isProState = true
                                                onThemeUpdated()
                                                dialogUiRevision++
                                            },
                                            colors = chipColors,
                                            label = {
                                                Text(
                                                    text = AppStrings.tr("PRO версия", "PRO Version"),
                                                    fontWeight = FontWeight.Bold
                                                )
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = cardBorder.copy(alpha = 0.28f),
                                border = BorderStroke(1.dp, cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text(
                                            text = AppStrings.tr("ID вашего устройства:", "Your Device ID:"),
                                            color = textSecondary,
                                            fontSize = 11.sp
                                        )
                                        Text(
                                            text = deviceId,
                                            color = textPrimary,
                                            fontSize = 16.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(deviceId))
                                            licenseFeedback = AppStrings.tr("ID устройства скопирован!", "Device ID copied!")
                                        }
                                    ) {
                                        Text(AppStrings.tr("Копировать ID", "Copy ID"), color = accentBlue, fontSize = 12.sp)
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = accentAmber.copy(alpha = 0.10f),
                                border = BorderStroke(1.dp, accentAmber.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Star,
                                            contentDescription = null,
                                            tint = accentAmber,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = AppStrings.tr(
                                                "Smart Drive Suite PRO — единоразовая оплата навсегда",
                                                "Smart Drive Suite PRO — One-Time Lifetime Purchase"
                                            ),
                                            color = accentAmber,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    }

                                    Text(
                                        text = AppStrings.tr(
                                            "• 200 ₽ (разово) — 1 устройство: Телефон ИЛИ Автомагнитола\n" +
                                                "• 300 ₽ (разово) — 2 устройства (Duo): Телефон + Автомагнитола\n\n" +
                                                "Открывает все PRO-модули: встроенный ресивер Android Auto и Apple CarPlay (в том числе по обычному кабелю iPhone без донглов), свой график громкости, Безопасный старт, Адаптивный бас, приглушение под антирадары, Лимитатор (+20 км/ч), Якоря навигации, Карусель радио/музыки, Valet Guard со своим PIN, Чёрный ящик, скрытый диктофон, Антисон, контроль гололёда и Watchdog магнитолы.",
                                            "• 200 ₽ (one-time) — 1 device: Phone OR Car Head Unit\n" +
                                                "• 300 ₽ (one-time) — 2 devices (Duo): Phone + Car Head Unit"
                                        ),
                                        color = textPrimary,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = licenseInput,
                                onValueChange = { licenseInput = it },
                                label = { Text(AppStrings.tr("Ключ активации PRO (SDS1-... или SDS2-...)", "PRO Activation Key")) },
                                colors = textFieldColors,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Button(
                                onClick = {
                                    val activated = ProLicenseManager.activateKey(context, licenseInput)
                                    isProState = activated || SettingsStore.isProActive
                                    licenseFeedback = if (activated) {
                                        AppStrings.tr(
                                            "PRO версия успешно активирована навсегда!",
                                            "PRO version permanently activated!"
                                        )
                                    } else {
                                        AppStrings.tr(
                                            "Неверный ключ для ID $deviceId",
                                            "Invalid key for ID $deviceId"
                                        )
                                    }
                                    onThemeUpdated()
                                    dialogUiRevision++
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = accentAmber)
                            ) {
                                Text(
                                    text = AppStrings.tr("Активировать ключ PRO", "Activate PRO Key"),
                                    color = Color.Black,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            if (licenseFeedback.isNotBlank()) {
                                Text(
                                    text = licenseFeedback,
                                    color = if (isPro) accentGreen else accentAmber,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        // 7. ЛОГ
                        7 -> {
                            val logItems = AppLog.entries
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { clipboard.setText(AnnotatedString(AppLog.exportText())) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = AppStrings.tr(
                                            "Копировать (${logItems.size})",
                                            "Copy (${logItems.size})"
                                        ),
                                        color = accentBlue,
                                        fontSize = 12.sp
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        AppLog.clear()
                                        dialogUiRevision++
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = AppStrings.tr("Очистить", "Clear"),
                                        color = accentBlue,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF070D19),
                                border = BorderStroke(1.dp, cardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(340.dp)
                            ) {
                                if (logItems.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = AppStrings.tr("Журнал событий пуст", "Event log is empty"),
                                            color = Color(0xFF94A3B8),
                                            fontSize = 13.sp
                                        )
                                    }
                                } else {
                                    LazyColumn(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        items(logItems.asReversed()) { entry ->
                                            val lineColor = when {
                                                entry.contains("[ERR/") -> Color(0xFFF87171)
                                                entry.contains("[WARN/") -> Color(0xFFFBBF24)
                                                else -> Color(0xFFE2E8F0)
                                            }
                                            Text(
                                                text = entry,
                                                color = lineColor,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                lineHeight = 15.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                Button(
                    onClick = {
                        SettingsStore.save(context)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accentGreen)
                ) {
                    Text(
                        text = AppStrings.tr("Готово", "Done"),
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
