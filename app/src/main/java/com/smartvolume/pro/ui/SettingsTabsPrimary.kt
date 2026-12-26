package com.smartvolume.pro.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.AudioControlMethod
import com.smartvolume.pro.data.OverlayOrientation
import com.smartvolume.pro.data.PresetMode
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.SnapAnchor
import com.smartvolume.pro.data.SpeedSourceMode
import com.smartvolume.pro.pro.ProDriveFeaturesManager
import com.smartvolume.pro.service.MediaNotificationListener
import kotlin.math.roundToInt

data class SettingsTabStyle(
    val isNight: Boolean,
    val cardBg: Color,
    val cardBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accentBlue: Color,
    val accentGreen: Color,
    val accentAmber: Color
) {
    @Composable
    fun chipColors(): SelectableChipColors = FilterChipDefaults.filterChipColors(
        containerColor = if (isNight) Color(0xFF132038) else Color(0xFFE2E8F0),
        labelColor = textPrimary,
        selectedContainerColor = accentBlue,
        selectedLabelColor = Color.White
    )

    @Composable
    fun textFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = textPrimary,
        unfocusedTextColor = textPrimary,
        disabledTextColor = textSecondary,
        focusedBorderColor = accentBlue,
        unfocusedBorderColor = cardBorder,
        disabledBorderColor = cardBorder.copy(alpha = 0.5f),
        focusedLabelColor = accentBlue,
        unfocusedLabelColor = textSecondary,
        disabledLabelColor = textSecondary,
        cursorColor = accentBlue
    )
}

@Composable
fun AudioSettingsTab(
    context: Context,
    isPro: Boolean,
    style: SettingsTabStyle,
    requireProOrWarn: (() -> Unit) -> Unit,
    onThemeUpdated: () -> Unit,
    onUiChanged: () -> Unit
) {
    val chipColors = style.chipColors()
    var localTick by remember { mutableIntStateOf(0) }

    val maxSystemVol = remember(
        localTick,
        SettingsStore.maxVolumeSteps,
        SettingsStore.audioControlMethod,
        SettingsStore.learnedVolumeSource
    ) {
        maxOf(
            VolumeController.getMaxVolumeSteps(context),
            SettingsStore.maxVolumeSteps
        ).coerceAtLeast(15)
    }
    var baseVol by remember(SettingsStore.baseVolume, maxSystemVol) {
        mutableIntStateOf(SettingsStore.baseVolume.coerceIn(0, maxSystemVol))
    }
    var safeStartVol by remember(SettingsStore.safeStartVolume, maxSystemVol) {
        mutableIntStateOf(SettingsStore.safeStartVolume.coerceIn(1, maxSystemVol))
    }
    var smoothingSec by remember(SettingsStore.smoothingSeconds) {
        mutableIntStateOf(SettingsStore.smoothingSeconds)
    }

    Text(
        text = AppStrings.tr("Язык интерфейса и источник скорости", "Language & Speed Source"),
        color = style.textPrimary,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = SettingsStore.appLanguage == "ru" && localTick >= 0,
            onClick = {
                SettingsStore.appLanguage = "ru"
                SettingsStore.save(context)
                onThemeUpdated()
                localTick++
                onUiChanged()
            },
            colors = chipColors,
            label = { Text("Русский") }
        )
        FilterChip(
            selected = SettingsStore.appLanguage == "en" && localTick >= 0,
            onClick = {
                SettingsStore.appLanguage = "en"
                SettingsStore.save(context)
                onThemeUpdated()
                localTick++
                onUiChanged()
            },
            colors = chipColors,
            label = { Text("English") }
        )
        listOf(
            SpeedSourceMode.HYBRID to AppStrings.tr("GPS + CAN", "GPS + CAN"),
            SpeedSourceMode.GPS_ONLY to "GPS",
            SpeedSourceMode.CAN_ONLY to "CAN"
        ).forEach { (src, label) ->
            FilterChip(
                selected = SettingsStore.speedSourceMode == src && localTick >= 0,
                onClick = {
                    SettingsStore.speedSourceMode = src
                    SettingsStore.save(context)
                    localTick++
                    onUiChanged()
                },
                colors = chipColors,
                label = { Text(label) }
            )
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = style.accentBlue.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, style.accentBlue.copy(alpha = 0.38f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = null,
                    tint = style.accentBlue,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = AppStrings.tr(
                        "Универсальный движок синхронизации звука ГУ",
                        "Universal Head-Unit Audio Sync Engine"
                    ),
                    color = style.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    AudioControlMethod.NO_ROOT_AUTO to AppStrings.tr("Без Root (98–99%)", "No Root (98–99%)"),
                    AudioControlMethod.ROOT_FULL_SCAN to AppStrings.tr("Есть Root (100%)", "With Root (100%)")
                ).forEach { (method, label) ->
                    FilterChip(
                        selected = SettingsStore.audioControlMethod == method && localTick >= 0,
                        onClick = {
                            VolumeController.resetLearnedAudioSync(context)
                            SettingsStore.audioControlMethod = method
                            val resolvedMax = VolumeController.getMaxVolumeSteps(context)
                            SettingsStore.maxVolumeSteps = resolvedMax
                            val currentVol = VolumeController.readCurrentSystemVolume(context).coerceIn(0, resolvedMax)
                            SettingsStore.currentDisplayVolume = currentVol
                            SettingsStore.baseVolume = (currentVol - SettingsStore.currentVolumeBoost).coerceIn(0, resolvedMax)
                            SettingsStore.save(context)
                            applyAudioControlMethod(context, method)
                            localTick++
                            onUiChanged()
                        },
                        colors = chipColors,
                        label = {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    )
                }
            }

            val modeHint = if (SettingsStore.audioControlMethod == AudioControlMethod.ROOT_FULL_SCAN) {
                AppStrings.tr(
                    "Режим Root: сканирует getprop, Settings, dumpsys audio/broadcasts и системные службы для 100% привязки.",
                    "Root mode: scans getprop, Settings, dumpsys audio/broadcasts & system services for 100% binding."
                )
            } else {
                AppStrings.tr(
                    "Режим без Root: перебирает AudioManager, аппаратные MediaKey, Settings и MCU-интенты магнитолы.",
                    "No-Root mode: probes AudioManager, hardware MediaKeys, Settings & head-unit MCU intents."
                )
            }

            Text(
                text = modeHint,
                color = style.textSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )

            val statusLine = when {
                VolumeController.isCalibratingNow -> VolumeController.calibrationStatusText.ifBlank {
                    AppStrings.tr("Выполняется сканирование служб (+1 / −1)...", "Scanning services (+1 / −1)...")
                }
                SettingsStore.learnedVolumeSource.isNotBlank() -> AppStrings.tr(
                    "Найдено: ${SettingsStore.learnedVolumeSource} (шкала 0..$maxSystemVol)",
                    "Found: ${SettingsStore.learnedVolumeSource} (scale 0..$maxSystemVol)"
                )
                else -> AppStrings.tr(
                    "Нажмите авто-сканирование для поиска канала громкости и цифр ГУ (0..$maxSystemVol)",
                    "Tap auto-scan to detect head-unit volume channel & digits (0..$maxSystemVol)"
                )
            }

            Text(
                text = statusLine,
                color = if (VolumeController.isCalibratingNow) style.accentAmber else style.accentGreen,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium
            )

            Button(
                onClick = {
                    VolumeController.runAutoCalibrationProbe(context) { _, _ ->
                        localTick++
                        onUiChanged()
                    }
                    localTick++
                    onUiChanged()
                },
                enabled = !VolumeController.isCalibratingNow,
                colors = ButtonDefaults.buttonColors(containerColor = style.accentBlue),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (VolumeController.isCalibratingNow) {
                        AppStrings.tr("Идёт сканирование служб ГУ...", "Scanning Head-Unit Services...")
                    } else {
                        AppStrings.tr("Авто-сканирование и синхронизация (+1 / −1)", "Auto-Scan & Sync Volume (+1 / −1)")
                    },
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        }
    }

    SettingSwitchRow(
        title = AppStrings.tr("Автогромкость от скорости", "Auto Speed Volume"),
        subtitle = AppStrings.tr(
            "Плавное повышение и снижение громкости мультимедиа при разгоне и торможении",
            "Smoothly adjust media volume based on driving speed"
        ),
        checked = SettingsStore.isEnabled && localTick >= 0,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary
    ) {
        SettingsStore.isEnabled = it
        SettingsStore.save(context)
        localTick++
        onUiChanged()
    }

    Text(
        text = AppStrings.tr("Профиль кривой громкости", "Volume Curve Preset"),
        color = style.textPrimary,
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
            PresetMode.QUIET to AppStrings.tr("Тихий", "Quiet"),
            PresetMode.CITY to AppStrings.tr("Город", "City"),
            PresetMode.HIGHWAY to AppStrings.tr("Трасса", "Highway"),
            PresetMode.CUSTOM to AppStrings.tr("Свой [PRO]", "Custom [PRO]")
        ).forEach { (preset, label) ->
            FilterChip(
                selected = SettingsStore.activePreset == preset && localTick >= 0,
                onClick = {
                    if (preset == PresetMode.CUSTOM) {
                        requireProOrWarn {
                            SettingsStore.applyPreset(PresetMode.CUSTOM)
                            SettingsStore.save(context)
                            localTick++
                            onUiChanged()
                        }
                    } else {
                        SettingsStore.applyPreset(preset)
                        SettingsStore.save(context)
                        localTick++
                        onUiChanged()
                    }
                },
                colors = chipColors,
                label = { Text(label) }
            )
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = style.cardBorder.copy(alpha = 0.24f),
        border = BorderStroke(1.dp, style.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = AppStrings.tr(
                    "Базовая громкость на стоянке: $baseVol (из $maxSystemVol)",
                    "Base Volume (Stopped): $baseVol (of $maxSystemVol)"
                ),
                color = style.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Slider(
                value = baseVol.toFloat(),
                onValueChange = { raw ->
                    val next = raw.roundToInt().coerceIn(0, maxSystemVol)
                    baseVol = next
                    SettingsStore.baseVolume = next
                },
                onValueChangeFinished = {
                    VolumeController.setBaseVolumeDirect(context, baseVol, showUi = false)
                    localTick++
                    onUiChanged()
                },
                valueRange = 0f..maxSystemVol.toFloat()
            )

            Text(
                text = AppStrings.tr(
                    "Плавность изменения громкости: ${smoothingSec} сек",
                    "Volume Smoothing: ${smoothingSec} sec"
                ),
                color = style.textSecondary,
                fontSize = 12.sp
            )
            Slider(
                value = smoothingSec.toFloat(),
                onValueChange = { raw ->
                    val next = raw.roundToInt().coerceIn(1, 6)
                    smoothingSec = next
                    SettingsStore.smoothingSeconds = next
                },
                onValueChangeFinished = {
                    SettingsStore.save(context)
                    localTick++
                    onUiChanged()
                },
                valueRange = 1f..6f
            )
        }
    }

    ProSectionDivider(accentAmber = style.accentAmber)

    InteractiveSpeedCurveEditor(
        context = context,
        isPro = isPro,
        onProBlocked = { requireProOrWarn {} },
        onCurveModified = {
            localTick++
            onUiChanged()
        },
        cardBorder = style.cardBorder,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentBlue = style.accentBlue,
        accentGreen = style.accentGreen
    )

    ProSwitchRow(
        title = AppStrings.tr("Безопасный старт (защита от резкого звука)", "Safe Start Volume Limit"),
        subtitle = AppStrings.tr(
            "Ограничивать громкость до $safeStartVol при запуске двигателя или подключении авто",
            "Cap initial volume at $safeStartVol when ignition turns on"
        ),
        checked = isPro && SettingsStore.safeStartEnabled && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.safeStartEnabled = desired
            SettingsStore.save(context)
            localTick++
        }
    }

    if (isPro && SettingsStore.safeStartEnabled && localTick >= 0) {
        Text(
            text = AppStrings.tr("Потолок при старте: $safeStartVol", "Safe Start Cap: $safeStartVol"),
            color = style.textSecondary,
            fontSize = 12.sp
        )
        Slider(
            value = safeStartVol.toFloat(),
            onValueChange = { raw ->
                val next = raw.roundToInt().coerceIn(1, maxSystemVol)
                safeStartVol = next
                SettingsStore.safeStartVolume = next
            },
            onValueChangeFinished = {
                SettingsStore.save(context)
                localTick++
            },
            valueRange = 1f..maxSystemVol.toFloat()
        )
    }

    ProSwitchRow(
        title = AppStrings.tr("Динамический бас (тонкомпенсация)", "Dynamic Bass Compensation"),
        subtitle = AppStrings.tr(
            "Усиление низких частот на малой скорости",
            "Enhance bass frequencies at low speeds"
        ),
        checked = isPro && SettingsStore.dynamicBassEnabled && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.dynamicBassEnabled = desired
            SettingsStore.save(context)
            localTick++
        }
    }

    ProSwitchRow(
        title = AppStrings.tr("Приглушать музыку при подсказках навигатора и камер", "Audio Ducking on Nav & Radars"),
        subtitle = AppStrings.tr(
            "Снижать громкость музыки во время голосовых предупреждений",
            "Duck media volume during navigation or radar alerts"
        ),
        checked = isPro && SettingsStore.radarDuckingEnabled && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.radarDuckingEnabled = desired
            SettingsStore.save(context)
            localTick++
        }
    }
}

@Composable
fun VoiceSettingsTab(
    context: Context,
    isPro: Boolean,
    hasMicPermission: Boolean,
    hasMediaNotificationAccess: Boolean,
    style: SettingsTabStyle,
    onRequestAllPermissions: () -> Unit,
    requireProOrWarn: (() -> Unit) -> Unit,
    onNotice: (String) -> Unit,
    onUiChanged: () -> Unit
) {
    val chipColors = style.chipColors()
    val textFieldColors = style.textFieldColors()
    var localTick by remember { mutableIntStateOf(0) }
    var wakeWordInput by remember(SettingsStore.voiceWakeWord) {
        mutableStateOf(SettingsStore.voiceWakeWord)
    }

    SettingSwitchRow(
        title = AppStrings.tr("Голосовой ассистент без рук", "Hands-Free Voice Assistant"),
        subtitle = AppStrings.tr(
            "Постоянное прослушивание ключевого слова «${SettingsStore.voiceWakeWord}»",
            "Always-on wake word listener (\"${SettingsStore.voiceWakeWord}\")"
        ),
        checked = SettingsStore.voiceAssistantEnabled && localTick >= 0,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary
    ) { enabled ->
        SettingsStore.voiceAssistantEnabled = enabled
        SettingsStore.save(context)
        localTick++
        onUiChanged()
        if (enabled && !hasMicPermission) {
            onRequestAllPermissions()
        } else {
            restartDriveService(context, reloadVoice = enabled)
        }
    }

    SettingSwitchRow(
        title = AppStrings.tr("Голосовая озвучка ответов (TTS)", "Spoken Voice Feedback (TTS)"),
        subtitle = AppStrings.tr(
            "Озвучивать подтверждения команд и предупреждения",
            "Speak command confirmations and safety alerts"
        ),
        checked = SettingsStore.voiceTtsFeedback && localTick >= 0,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary
    ) {
        SettingsStore.voiceTtsFeedback = it
        SettingsStore.save(context)
        localTick++
        onUiChanged()
    }

    OutlinedTextField(
        value = wakeWordInput,
        onValueChange = { wakeWordInput = it },
        label = {
            Text(
                AppStrings.tr(
                    "Своё имя ассистента (слово активации)",
                    "Custom Assistant Wake Word"
                )
            )
        },
        colors = textFieldColors,
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf("Марчик", "Джарвис", "Штурман", "Алиса", "Driver").forEach { presetName ->
            FilterChip(
                selected = wakeWordInput.equals(presetName, ignoreCase = true),
                onClick = { wakeWordInput = presetName },
                colors = chipColors,
                label = { Text(presetName, fontSize = 11.sp) }
            )
        }
    }

    Button(
        onClick = {
            val cleaned = wakeWordInput.trim().lowercase().ifEmpty { "марчик" }
            wakeWordInput = cleaned
            SettingsStore.voiceWakeWord = cleaned
            SettingsStore.save(context)
            restartDriveService(context, reloadVoice = SettingsStore.voiceAssistantEnabled)
            onNotice(
                AppStrings.tr(
                    "Имя ассистента обновлено: «$cleaned»",
                    "Assistant wake word updated: \"$cleaned\""
                )
            )
            localTick++
            onUiChanged()
        },
        colors = ButtonDefaults.buttonColors(containerColor = style.accentBlue),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = AppStrings.tr("Сохранить имя ассистента", "Save Assistant Wake Word"),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
        )
    }

    DividerLine(style.cardBorder)

    val notifGranted = hasMediaNotificationAccess || MediaNotificationListener.isNotificationAccessGranted(context)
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
            text = if (notifGranted) {
                AppStrings.tr(
                    "Доступ к уведомлениям (Треки / Навигатор HUD / Сообщения): ВКЛ",
                    "Notification Access (Tracks / Nav HUD / Messages): ON"
                )
            } else {
                AppStrings.tr(
                    "Включить доступ к уведомлениям (для треков, HUD и сообщений)",
                    "Enable Notification Access (for Tracks, HUD & Messages)"
                )
            },
            color = if (notifGranted) style.accentGreen else style.accentAmber,
            fontSize = 12.sp
        )
    }

    ProSectionDivider(accentAmber = style.accentAmber)

    ProSwitchRow(
        title = AppStrings.tr("Голосовая карусель плееров и радио", "Voice Media & Radio Carousel"),
        subtitle = AppStrings.tr(
            "Команда «Следующий плеер» / «Радио» переключает установленные плееры",
            "Say \"Next player\" or \"Radio\" to cycle media apps"
        ),
        checked = isPro && SettingsStore.playerCarouselEnabled && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.playerCarouselEnabled = desired
            SettingsStore.save(context)
            localTick++
        }
    }

    if (isPro && SettingsStore.playerCarouselEnabled && localTick >= 0) {
        val availableApps = remember(localTick) {
            ProDriveFeaturesManager.getInstalledAudioAppsForCarousel(context)
        }
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = style.cardBorder.copy(alpha = 0.20f),
            border = BorderStroke(1.dp, style.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val countText = if (SettingsStore.playerCarouselPackages.isEmpty()) {
                        AppStrings.tr("все", "all")
                    } else {
                        SettingsStore.playerCarouselPackages.size.toString()
                    }
                    Text(
                        text = AppStrings.tr(
                            "Приложения в карусели ($countText):",
                            "Carousel Apps ($countText):"
                        ),
                        color = style.textPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedButton(
                        onClick = {
                            ProDriveFeaturesManager.switchPlayerCarousel(context, null)
                        }
                    ) {
                        Text(
                            text = AppStrings.tr("Следующий ▶", "Next ▶"),
                            color = style.accentBlue,
                            fontSize = 11.sp
                        )
                    }
                }

                if (availableApps.isEmpty()) {
                    Text(
                        text = AppStrings.tr(
                            "Установленные плееры и радио не найдены",
                            "No installed media or radio apps found"
                        ),
                        color = style.textSecondary,
                        fontSize = 11.sp
                    )
                } else {
                    Text(
                        text = AppStrings.tr(
                            "Отметьте нужные плееры и радио (если ничего не выбрано — листаются все):",
                            "Select media & radio apps to cycle (if none selected, all are cycled):"
                        ),
                        color = style.textSecondary,
                        fontSize = 11.sp
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        availableApps.forEach { app ->
                            val isSelected = app.packageName in SettingsStore.playerCarouselPackages
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    val updated = SettingsStore.playerCarouselPackages.toMutableList()
                                    if (isSelected) {
                                        updated.remove(app.packageName)
                                    } else {
                                        updated.add(app.packageName)
                                    }
                                    SettingsStore.playerCarouselPackages = updated
                                    SettingsStore.save(context)
                                    localTick++
                                },
                                colors = chipColors,
                                label = {
                                    Text(
                                        text = if (app.isRadio) "📻 ${app.label}" else "🎵 ${app.label}",
                                        fontSize = 11.5.sp
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = style.cardBorder.copy(alpha = 0.22f),
        border = BorderStroke(1.dp, style.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val w = SettingsStore.resolveAssistantDisplayName()
            Text(
                text = AppStrings.tr("Примеры голосовых команд:", "Voice Command Examples:"),
                color = style.accentBlue,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = AppStrings.tr(
                    "• «$w, громче / тише / звук 12 / без звука»\n" +
                        "• «$w, следующий трек / пауза / продолжить»\n" +
                        "• «$w, следующий плеер / включи радио» [PRO]\n" +
                        "• «$w, прочитай / ответь» (ответ на сообщение голосом) [PRO]\n" +
                        "• «$w, навигатор / домой / лимит 60 / запиши инцидент» [PRO]",
                    "• \"$w, volume up / down / volume 12 / mute\"\n" +
                        "• \"$w, next track / pause / resume\"\n" +
                        "• \"$w, next player / radio\" [PRO]\n" +
                        "• \"$w, read / reply\" (voice reply to messages) [PRO]\n" +
                        "• \"$w, navigator / go home / limit 60 / record incident\" [PRO]"
                ),
                color = style.textSecondary,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
        }
    }
}

@Composable
fun OverlaySettingsTab(
    context: Context,
    isPro: Boolean,
    hasOverlayPermission: Boolean,
    style: SettingsTabStyle,
    requireProOrWarn: (() -> Unit) -> Unit,
    onUiChanged: () -> Unit
) {
    val chipColors = style.chipColors()
    var localTick by remember { mutableIntStateOf(0) }
    var scalePercent by remember(SettingsStore.overlayScale) {
        mutableFloatStateOf(SettingsStore.overlayScale * 100f)
    }
    var opacityPercent by remember(SettingsStore.overlayAlpha) {
        mutableFloatStateOf(SettingsStore.overlayAlpha * 100f)
    }
    var autoHideSec by remember(SettingsStore.overlayAutoHideSeconds) {
        mutableIntStateOf(SettingsStore.overlayAutoHideSeconds.coerceIn(2, 30))
    }

    SettingSwitchRow(
        title = AppStrings.tr("Показывать плавающее окно управления", "Show Floating Control Bar"),
        subtitle = if (hasOverlayPermission) {
            AppStrings.tr(
                "Компактный виджет громкости, треков и микрофона поверх других приложений",
                "Compact volume, media & mic bar over other apps"
            )
        } else {
            AppStrings.tr(
                "Требуется разрешение «Поверх других окон»",
                "Requires \"Display over other apps\" permission"
            )
        },
        checked = SettingsStore.isOverlayVisible && localTick >= 0,
        textPrimary = style.textPrimary,
        textSecondary = if (hasOverlayPermission) style.textSecondary else style.accentAmber
    ) { enabled ->
        if (enabled && !hasOverlayPermission) {
            openOverlayPermission(context)
        }
        SettingsStore.isOverlayVisible = enabled
        SettingsStore.save(context)
        restartDriveService(context)
        localTick++
        onUiChanged()
    }

    if (!hasOverlayPermission) {
        OutlinedButton(
            onClick = { openOverlayPermission(context) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = AppStrings.tr("Открыть разрешение «Поверх других окон»", "Grant Overlay Permission"),
                color = style.accentAmber,
                fontSize = 12.sp
            )
        }
    }

    SettingSwitchRow(
        title = AppStrings.tr("Выезжающая шторка у края экрана", "Edge-Sliding Drawer Mode"),
        subtitle = AppStrings.tr(
            "Панель сворачивается в аккуратный язычок у выбранного края и выезжает по нажатию или свайпу",
            "Collapses into a sleek edge tab and slides out on tap or swipe"
        ),
        checked = SettingsStore.overlayEdgeDrawerEnabled && localTick >= 0,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary
    ) { enabled ->
        SettingsStore.overlayEdgeDrawerEnabled = enabled
        if (enabled && SettingsStore.overlaySnapAnchor == null) {
            SettingsStore.overlaySnapAnchor = SnapAnchor.RIGHT
        }
        SettingsStore.save(context)
        restartDriveService(context)
        localTick++
        onUiChanged()
    }

    Text(
        text = AppStrings.tr("Край экрана и прилипание", "Screen Edge & Snap Anchor"),
        color = style.textPrimary,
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
            null to AppStrings.tr("Свободно", "Free"),
            SnapAnchor.LEFT to AppStrings.tr("Слева", "Left"),
            SnapAnchor.RIGHT to AppStrings.tr("Справа", "Right"),
            SnapAnchor.TOP to AppStrings.tr("Сверху", "Top"),
            SnapAnchor.BOTTOM to AppStrings.tr("Снизу", "Bottom")
        ).forEach { (anchor, label) ->
            FilterChip(
                selected = SettingsStore.overlaySnapAnchor == anchor && localTick >= 0,
                onClick = {
                    SettingsStore.overlaySnapAnchor = anchor
                    if (anchor == SnapAnchor.TOP || anchor == SnapAnchor.BOTTOM) {
                        SettingsStore.overlayOrientation = OverlayOrientation.HORIZONTAL
                    } else if (anchor == SnapAnchor.LEFT || anchor == SnapAnchor.RIGHT) {
                        SettingsStore.overlayOrientation = OverlayOrientation.VERTICAL
                    }
                    SettingsStore.save(context)
                    restartDriveService(context)
                    localTick++
                    onUiChanged()
                },
                colors = chipColors,
                label = { Text(label, fontSize = 12.sp) }
            )
        }
    }

    Text(
        text = AppStrings.tr("Ориентация плавающей панели", "Floating Bar Orientation"),
        color = style.textPrimary,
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
            OverlayOrientation.HORIZONTAL to AppStrings.tr("Горизонтальная", "Horizontal"),
            OverlayOrientation.VERTICAL to AppStrings.tr("Вертикальная", "Vertical")
        ).forEach { (orient, label) ->
            FilterChip(
                selected = SettingsStore.overlayOrientation == orient && localTick >= 0,
                onClick = {
                    SettingsStore.overlayOrientation = orient
                    SettingsStore.save(context)
                    restartDriveService(context)
                    localTick++
                    onUiChanged()
                },
                colors = chipColors,
                label = { Text(label, fontSize = 12.sp) }
            )
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = style.cardBorder.copy(alpha = 0.24f),
        border = BorderStroke(1.dp, style.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (SettingsStore.overlayEdgeDrawerEnabled) {
                Text(
                    text = AppStrings.tr(
                        "Автоскрытие шторки в язычок: $autoHideSec сек",
                        "Drawer Auto-Collapse Delay: $autoHideSec sec"
                    ),
                    color = style.accentBlue,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Slider(
                    value = autoHideSec.toFloat(),
                    onValueChange = { raw ->
                        autoHideSec = raw.roundToInt().coerceIn(2, 30)
                    },
                    onValueChangeFinished = {
                        SettingsStore.overlayAutoHideSeconds = autoHideSec
                        SettingsStore.save(context)
                        restartDriveService(context)
                        localTick++
                        onUiChanged()
                    },
                    valueRange = 2f..30f
                )
            }

            Text(
                text = AppStrings.tr(
                    "Масштаб окна: ${scalePercent.roundToInt()}%",
                    "Overlay Scale: ${scalePercent.roundToInt()}%"
                ),
                color = style.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Slider(
                value = scalePercent,
                onValueChange = { scalePercent = it },
                onValueChangeFinished = {
                    SettingsStore.overlayScale = (scalePercent / 100f).coerceIn(0.6f, 2.5f)
                    SettingsStore.save(context)
                    restartDriveService(context)
                    localTick++
                    onUiChanged()
                },
                valueRange = 60f..220f
            )

            Text(
                text = AppStrings.tr(
                    "Непрозрачность: ${opacityPercent.roundToInt()}%",
                    "Opacity: ${opacityPercent.roundToInt()}%"
                ),
                color = style.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Slider(
                value = opacityPercent,
                onValueChange = { opacityPercent = it },
                onValueChangeFinished = {
                    SettingsStore.overlayAlpha = (opacityPercent / 100f).coerceIn(0.25f, 1.0f)
                    SettingsStore.save(context)
                    restartDriveService(context)
                    localTick++
                    onUiChanged()
                },
                valueRange = 25f..100f
            )
        }
    }

    SettingSwitchRow(
        title = AppStrings.tr("Заблокировать перетаскивание окна", "Lock Overlay Position"),
        subtitle = AppStrings.tr(
            "Защита от случайного сдвига панели во время езды по неровностям",
            "Prevent accidental dragging while driving"
        ),
        checked = SettingsStore.overlayLocked && localTick >= 0,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary
    ) {
        SettingsStore.overlayLocked = it
        SettingsStore.save(context)
        restartDriveService(context)
        localTick++
        onUiChanged()
    }

    SettingSwitchRow(
        title = AppStrings.tr("Бегущая строка текущего трека", "Show Track Ticker"),
        subtitle = AppStrings.tr(
            "Отображать название композиции внутри плавающей панели",
            "Show active song title inside floating bar"
        ),
        checked = SettingsStore.showTrackTicker && localTick >= 0,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary
    ) {
        SettingsStore.showTrackTicker = it
        SettingsStore.save(context)
        restartDriveService(context)
        localTick++
        onUiChanged()
    }

    SettingSwitchRow(
        title = AppStrings.tr("Жесты свайпа по плавающей панели", "Overlay Swipe Gestures"),
        subtitle = AppStrings.tr(
            "Свайпы для быстрого переключения треков и громкости",
            "Swipe gestures on bar to change tracks and volume"
        ),
        checked = SettingsStore.overlaySwipesEnabled && localTick >= 0,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary
    ) {
        SettingsStore.overlaySwipesEnabled = it
        SettingsStore.save(context)
        restartDriveService(context)
        localTick++
        onUiChanged()
    }

    OutlinedButton(
        onClick = {
            SettingsStore.overlayX = 60
            SettingsStore.overlayY = 220
            SettingsStore.overlaySnapAnchor = null
            SettingsStore.save(context)
            restartDriveService(context)
            localTick++
            onUiChanged()
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = AppStrings.tr("Сбросить координаты окна в угол экрана", "Reset Overlay Coordinates"),
            color = style.accentBlue,
            fontSize = 12.sp
        )
    }
}
