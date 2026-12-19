package com.smartvolume.pro.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.AudioControlMethod
import com.smartvolume.pro.data.NavAnchorPoint
import com.smartvolume.pro.data.OverlayOrientation
import com.smartvolume.pro.data.PresetMode
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.SnapAnchor
import com.smartvolume.pro.data.SpeedSourceMode
import com.smartvolume.pro.data.VoiceLanguage
import com.smartvolume.pro.pro.ProDriveFeaturesManager
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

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
        containerColor = if (isNight) Color(0xFF1E293B) else Color(0xFFF1F5F9),
        labelColor = textPrimary,
        selectedContainerColor = accentBlue,
        selectedLabelColor = Color.White
    )

    @Composable
    fun textFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = textPrimary,
        unfocusedTextColor = textPrimary,
        focusedLabelColor = accentBlue,
        unfocusedLabelColor = textSecondary,
        focusedBorderColor = accentBlue,
        unfocusedBorderColor = cardBorder,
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

    Text(
        text = AppStrings.tr("Способ управления громкостью (аудиопоток)", "Audio Control Stream"),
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
        AudioControlMethod.entries.forEach { method ->
            val label = VolumeController.getAudioMethodFullLabel(method)
            FilterChip(
                selected = SettingsStore.audioControlMethod == method && localTick >= 0,
                onClick = {
                    applyAudioControlMethod(context, method)
                    onThemeUpdated()
                    localTick++
                    onUiChanged()
                },
                colors = chipColors,
                label = { Text(label, fontSize = 12.sp) }
            )
        }
    }

    Text(
        text = AppStrings.tr("Базовые профили автогромкости", "Base Speed Volume Presets"),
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
            PresetMode.CITY to AppStrings.tr("Город", "City"),
            PresetMode.HIGHWAY to AppStrings.tr("Трасса", "Highway"),
            PresetMode.QUIET to AppStrings.tr("Комфорт", "Quiet")
        ).forEach { (mode, label) ->
            FilterChip(
                selected = SettingsStore.activePreset == mode && localTick >= 0,
                onClick = {
                    SettingsStore.applyPreset(mode)
                    SettingsStore.save(context)
                    localTick++
                    onUiChanged()
                },
                colors = chipColors,
                label = { Text(label) }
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

    SettingSlider(
        label = AppStrings.tr(
            "Плавность реакции: ${SettingsStore.smoothingSeconds} сек",
            "Smoothing delay: ${SettingsStore.smoothingSeconds} sec"
        ),
        value = SettingsStore.smoothingSeconds.toFloat(),
        range = 1f..6f,
        textColor = style.textPrimary
    ) { v ->
        requireProOrWarn {
            SettingsStore.smoothingSeconds = v.roundToInt()
            SettingsStore.save(context)
            localTick++
        }
    }

    SettingSlider(
        label = AppStrings.tr(
            "Коррекция спидометра: ${SettingsStore.speedCalibrationPercent}%",
            "Speed calibration: ${SettingsStore.speedCalibrationPercent}%"
        ),
        value = SettingsStore.speedCalibrationPercent.toFloat(),
        range = -20f..20f,
        textColor = style.textPrimary
    ) { v ->
        requireProOrWarn {
            SettingsStore.speedCalibrationPercent = v.roundToInt()
            SettingsStore.save(context)
            localTick++
        }
    }

    ProSwitchRow(
        title = AppStrings.tr("Безопасный старт", "Safe Start Volume"),
        subtitle = AppStrings.tr(
            "Ограничивать громкость при запуске до ${SettingsStore.safeStartVolume}",
            "Limit startup volume to ${SettingsStore.safeStartVolume}"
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
        SettingSlider(
            label = AppStrings.tr(
                "Уровень безопасного старта: ${SettingsStore.safeStartVolume}",
                "Safe start level: ${SettingsStore.safeStartVolume}"
            ),
            value = SettingsStore.safeStartVolume.toFloat(),
            range = 2f..25f,
            textColor = style.textSecondary
        ) {
            SettingsStore.safeStartVolume = it.roundToInt()
            SettingsStore.save(context)
            localTick++
            onUiChanged()
        }
    }

    ProSwitchRow(
        title = AppStrings.tr("Адаптивный бас (Dynamic Loudness / EQ)", "Dynamic Bass & Loudness"),
        subtitle = AppStrings.tr(
            "Подъём низких частот (+2…4 дБ на 60–120 Гц) на скорости 90–120 км/ч",
            "Boost low frequencies (+2..4 dB) at highway speeds"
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
        title = AppStrings.tr("Приглушение под антирадары", "Radar Detector Ducking"),
        subtitle = AppStrings.tr(
            "Снижать музыку на 3 сек при оповещении Стрелка, HudSpeed, Mapcam",
            "Lower music for 3s on Strelka, HudSpeed, Mapcam alerts"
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

    Text(
        text = AppStrings.tr("Источник скорости", "Speed Source"),
        color = style.textPrimary,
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
                selected = isPro && SettingsStore.speedSourceMode == src && localTick >= 0,
                onClick = {
                    requireProOrWarn {
                        SettingsStore.speedSourceMode = src
                        SettingsStore.save(context)
                        localTick++
                    }
                },
                colors = chipColors,
                label = { Text(label) }
            )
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
    var newAnchorName by remember { mutableStateOf("") }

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

    SettingSwitchRow(
        title = AppStrings.tr("Включить голосового помощника", "Enable Voice Assistant"),
        subtitle = AppStrings.tr("Офлайн-распознавание команд без интернета", "Offline voice command recognition"),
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
                selected = SettingsStore.voiceLanguage == langMode && localTick >= 0,
                onClick = {
                    SettingsStore.voiceLanguage = langMode
                    SettingsStore.save(context)
                    localTick++
                    onUiChanged()
                    restartDriveService(context, reloadVoice = true)
                },
                colors = chipColors,
                label = { Text(label) }
            )
        }
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = style.cardBorder.copy(alpha = 0.25f),
        border = BorderStroke(1.dp, style.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            var micLevelTick by remember { mutableFloatStateOf(SettingsStore.currentMicLevel) }
            var micGainState by remember(localTick) {
                mutableFloatStateOf(SettingsStore.micGain)
            }

            LaunchedEffect(SettingsStore.voiceAssistantEnabled) {
                while (true) {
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
                    color = style.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )
                Text(
                    text = "${(micLevelTick * 100).roundToInt()}%",
                    color = if (micLevelTick > 0.75f) style.accentAmber else style.accentGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(style.cardBorder)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(micLevelTick.coerceIn(0f, 1f))
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (micLevelTick > 0.8f) style.accentAmber else style.accentGreen)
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
                    localTick++
                    onUiChanged()
                },
                valueRange = 1.0f..4.0f
            )

            SettingSwitchRow(
                title = AppStrings.tr("Шумоподавление (Noise Suppressor)", "Noise Suppressor"),
                subtitle = AppStrings.tr("Подавление шума дороги и вентилятора печки", "Suppress road & cabin fan noise"),
                checked = SettingsStore.micNoiseSuppression && localTick >= 0,
                textPrimary = style.textPrimary,
                textSecondary = style.textSecondary
            ) { enabled ->
                SettingsStore.micNoiseSuppression = enabled
                SettingsStore.save(context)
                localTick++
                onUiChanged()
                restartDriveService(context, reloadVoice = true)
            }

            SettingSwitchRow(
                title = AppStrings.tr("Эхоподавление музыки (AEC)", "Acoustic Echo Canceler"),
                subtitle = AppStrings.tr("Вычитание музыки магнитолы из сигнала микрофона", "Cancel head-unit music from mic input"),
                checked = SettingsStore.micEchoCanceler && localTick >= 0,
                textPrimary = style.textPrimary,
                textSecondary = style.textSecondary
            ) { enabled ->
                SettingsStore.micEchoCanceler = enabled
                SettingsStore.save(context)
                localTick++
                onUiChanged()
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
                localTick++
                onUiChanged()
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
            color = style.accentBlue,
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
            color = if (hasMediaNotificationAccess) style.accentGreen else style.accentBlue,
            fontSize = 12.sp
        )
    }

    ProSectionDivider(accentAmber = style.accentAmber)

    ProSwitchRow(
        title = AppStrings.tr("Онлайн-помощник с озвучкой (TTS)", "Online Voice Assistant (TTS)"),
        subtitle = AppStrings.tr(
            "Ответы на произвольные вопросы, погода и поиск фактов голосом",
            "Answers to general questions, weather & search via TTS"
        ),
        checked = isPro && SettingsStore.onlineAssistantEnabled && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.onlineAssistantEnabled = desired
            SettingsStore.save(context)
            localTick++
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
        checked = isPro && SettingsStore.messengerTtsEnabled && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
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
            localTick++
        }
    }

    if (isPro && SettingsStore.messengerTtsEnabled && localTick >= 0) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = style.cardBorder.copy(alpha = 0.25f),
            border = BorderStroke(1.dp, style.cardBorder)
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
                    color = style.textPrimary,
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
                                localTick++
                                onUiChanged()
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
                        color = style.accentBlue,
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

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = style.cardBorder.copy(alpha = 0.25f),
        border = BorderStroke(1.dp, style.cardBorder)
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
                color = style.textPrimary,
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
                                name.isBlank() -> onNotice(
                                    AppStrings.tr(
                                        "Введите название точки (например, Домой или Работа).",
                                        "Enter anchor name (e.g. Home or Work)."
                                    )
                                )
                                lat == null || lon == null -> onNotice(
                                    AppStrings.tr(
                                        "Ожидание GPS-координат для сохранения якоря...",
                                        "Waiting for GPS fix to save anchor..."
                                    )
                                )
                                else -> {
                                    SettingsStore.navAnchors.removeAll { it.name.equals(name, ignoreCase = true) }
                                    SettingsStore.navAnchors.add(NavAnchorPoint(name, lat, lon))
                                    SettingsStore.save(context)
                                    newAnchorName = ""
                                    localTick++
                                }
                            }
                        }
                    }
                ) {
                    Text(AppStrings.tr("Сохранить GPS", "Save GPS"), color = style.accentBlue, fontSize = 11.sp)
                }
            }

            if (SettingsStore.navAnchors.isNotEmpty() && localTick >= 0) {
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
                                        localTick++
                                    }
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Delete Anchor",
                                    tint = style.textSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (SettingsStore.geoNotes.isNotEmpty() && localTick >= 0) {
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
                    color = style.accentBlue,
                    fontSize = 12.sp
                )
            }
            OutlinedButton(
                onClick = {
                    requireProOrWarn {
                        SettingsStore.geoNotes.clear()
                        SettingsStore.save(context)
                        localTick++
                    }
                }
            ) {
                Text(
                    text = AppStrings.tr("Очистить", "Clear"),
                    color = style.accentBlue,
                    fontSize = 12.sp
                )
            }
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

    SettingSwitchRow(
        title = AppStrings.tr("Включить окно управления", "Enable Control Window"),
        subtitle = AppStrings.tr("Плавающая панель управления звуком и треками", "Floating volume & media bar"),
        checked = SettingsStore.isOverlayVisible && localTick >= 0,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary
    ) {
        if (it && !hasOverlayPermission) {
            openOverlayPermission(context)
        }
        SettingsStore.isOverlayVisible = it
        SettingsStore.save(context)
        restartDriveService(context)
        localTick++
        onUiChanged()
    }

    Text(
        text = AppStrings.tr("Ориентация панели", "Panel Orientation"),
        color = style.textPrimary,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = SettingsStore.overlayOrientation == OverlayOrientation.VERTICAL && localTick >= 0,
            onClick = {
                SettingsStore.overlayOrientation = OverlayOrientation.VERTICAL
                SettingsStore.save(context)
                restartDriveService(context)
                localTick++
                onUiChanged()
            },
            colors = chipColors,
            label = { Text(AppStrings.tr("Вертикально", "Vertical")) }
        )
        FilterChip(
            selected = SettingsStore.overlayOrientation == OverlayOrientation.HORIZONTAL && localTick >= 0,
            onClick = {
                SettingsStore.overlayOrientation = OverlayOrientation.HORIZONTAL
                SettingsStore.save(context)
                restartDriveService(context)
                localTick++
                onUiChanged()
            },
            colors = chipColors,
            label = { Text(AppStrings.tr("Горизонтально", "Horizontal")) }
        )
    }

    ProSectionDivider(accentAmber = style.accentAmber)

    ProSwitchRow(
        title = AppStrings.tr("Бегущая строка текущего трека", "Scrolling Track Marquee"),
        subtitle = AppStrings.tr(
            "Показывать исполнителя и название песни в плавающей панели",
            "Show current track & artist in floating bar"
        ),
        checked = isPro && SettingsStore.showTrackTicker && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.showTrackTicker = desired
            SettingsStore.save(context)
            restartDriveService(context)
            localTick++
        }
    }

    ProSwitchRow(
        title = AppStrings.tr("Свайпы для переключения треков", "Swipe to Skip Tracks"),
        subtitle = AppStrings.tr("Свайп влево/вправо по окну управления", "Swipe left/right on floating bar"),
        checked = isPro && SettingsStore.overlaySwipesEnabled && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.overlaySwipesEnabled = desired
            SettingsStore.save(context)
            localTick++
        }
    }

    SettingSlider(
        label = AppStrings.tr(
            "Масштаб окна: ${(SettingsStore.overlayScale * 100).roundToInt()}%",
            "Scale: ${(SettingsStore.overlayScale * 100).roundToInt()}%"
        ),
        value = SettingsStore.overlayScale,
        range = 0.7f..1.5f,
        textColor = style.textPrimary
    ) { v ->
        requireProOrWarn {
            SettingsStore.overlayScale = v
            SettingsStore.save(context)
            restartDriveService(context)
            localTick++
        }
    }

    SettingSlider(
        label = AppStrings.tr(
            "Размер значков: ${SettingsStore.overlayIconSizeDp} dp",
            "Icon Size: ${SettingsStore.overlayIconSizeDp} dp"
        ),
        value = SettingsStore.overlayIconSizeDp.toFloat(),
        range = 22f..64f,
        textColor = style.textPrimary
    ) { v ->
        requireProOrWarn {
            SettingsStore.overlayIconSizeDp = v.roundToInt().coerceIn(22, 64)
            SettingsStore.save(context)
            restartDriveService(context)
            localTick++
        }
    }

    SettingSlider(
        label = AppStrings.tr(
            "Интервал между значками: ${SettingsStore.overlayButtonSpacingDp} dp",
            "Icon Spacing: ${SettingsStore.overlayButtonSpacingDp} dp"
        ),
        value = SettingsStore.overlayButtonSpacingDp.toFloat(),
        range = 0f..24f,
        textColor = style.textPrimary
    ) { v ->
        requireProOrWarn {
            SettingsStore.overlayButtonSpacingDp = v.roundToInt().coerceIn(0, 24)
            SettingsStore.save(context)
            restartDriveService(context)
            localTick++
        }
    }

    SettingSlider(
        label = AppStrings.tr(
            "Прозрачность: ${(SettingsStore.overlayAlpha * 100).roundToInt()}%",
            "Opacity: ${(SettingsStore.overlayAlpha * 100).roundToInt()}%"
        ),
        value = SettingsStore.overlayAlpha,
        range = 0.4f..1.0f,
        textColor = style.textPrimary
    ) { v ->
        requireProOrWarn {
            SettingsStore.overlayAlpha = v
            SettingsStore.save(context)
            restartDriveService(context)
            localTick++
        }
    }

    ProSwitchRow(
        title = AppStrings.tr("Закрепить позицию окна", "Pin Window Position"),
        subtitle = AppStrings.tr("Заблокировать случайное перетаскивание", "Lock accidental dragging"),
        checked = isPro && SettingsStore.overlayLocked && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.overlayLocked = desired
            SettingsStore.save(context)
            restartDriveService(context)
            localTick++
        }
    }

    Text(
        text = AppStrings.tr("Магнитная привязка к краю экрана", "Screen Edge Snap"),
        color = style.textPrimary,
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
                selected = isPro && SettingsStore.overlaySnapAnchor == anchor && localTick >= 0,
                onClick = {
                    requireProOrWarn {
                        SettingsStore.overlaySnapAnchor = anchor
                        SettingsStore.save(context)
                        restartDriveService(context)
                        localTick++
                    }
                },
                colors = chipColors,
                label = { Text(label) }
            )
        }
    }
}
