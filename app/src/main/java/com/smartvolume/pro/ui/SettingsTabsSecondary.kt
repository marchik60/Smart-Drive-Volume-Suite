package com.smartvolume.pro.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.BackupManager
import com.smartvolume.pro.data.CarFinderHelper
import com.smartvolume.pro.data.ProLicenseManager
import com.smartvolume.pro.data.ScreenOrientationMode
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.ThemeScheduleMode
import com.smartvolume.pro.data.VehicleBodyType
import com.smartvolume.pro.network.HotspotController
import com.smartvolume.pro.pro.ProDriveFeaturesManager
import com.smartvolume.pro.service.HotspotAccessibilityService
import kotlin.math.roundToInt

@Composable
fun CarWifiSettingsTab(
    context: Context,
    isPro: Boolean,
    hasBtConnectPermission: Boolean,
    hasAccessibilityService: Boolean,
    style: SettingsTabStyle,
    requireProOrWarn: (() -> Unit) -> Unit,
    onUiChanged: () -> Unit
) {
    val chipColors = style.chipColors()
    val textFieldColors = style.textFieldColors()
    var localTick by remember { mutableIntStateOf(0) }
    var selectedBody by remember {
        mutableStateOf(SettingsStore.vehicleBodyType)
    }
    LaunchedEffect(Unit) {
        selectedBody = SettingsStore.vehicleBodyType
    }
    var carBluetoothNameInput by remember(SettingsStore.carBluetoothName) {
        mutableStateOf(SettingsStore.carBluetoothName)
    }

    // Блок выбора кузова транспорта для заставки
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = style.cardBorder.copy(alpha = 0.22f),
        border = BorderStroke(1.dp, style.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                    Icon(
                        imageVector = Icons.Default.DirectionsCar,
                        contentDescription = null,
                        tint = style.accentBlue,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = AppStrings.tr("Кузов транспорта в заставке", "Splash Vehicle Body Type"),
                        color = style.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = style.accentBlue.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = AppStrings.vehicleBodyName(selectedBody),
                        color = style.accentBlue,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            // Живое векторное превью выбранного кузова (нажатие переключает на следующий кузов)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF040A17), Color(0xFF0B1C38))
                        )
                    )
                    .clickable {
                        val all = VehicleBodyType.entries
                        val next = all[(all.indexOf(selectedBody) + 1) % all.size]
                        selectedBody = next
                        SettingsStore.vehicleBodyType = next
                        SettingsStore.save(context)
                        localTick++
                        onUiChanged()
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val vW = (size.width * 0.62f).coerceIn(170f, 320f)
                    val vH = vW * 0.36f
                    val vLeft = (size.width - vW) * 0.42f
                    val vTop = (size.height - vH) * 0.56f
                    drawLine(
                        color = Color(0xFF38BDF8).copy(alpha = 0.45f),
                        start = Offset(0f, vTop + vH),
                        end = Offset(size.width, vTop + vH),
                        strokeWidth = 2f
                    )
                    DrawDetailedVehicle(
                        bodyType = selectedBody,
                        left = vLeft,
                        top = vTop,
                        width = vW,
                        height = vH,
                        wheelRotation = 25f,
                        canvasWidth = size.width
                    )
                }
            }

            // Горизонтальный список всех 13 типов транспорта с увеличенной зоной касания
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VehicleBodyType.entries.forEach { body ->
                    val isSelected = selectedBody == body
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) {
                            style.accentBlue.copy(alpha = 0.24f)
                        } else {
                            style.cardBorder.copy(alpha = 0.30f)
                        },
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) style.accentBlue else style.cardBorder
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                selectedBody = body
                                SettingsStore.vehicleBodyType = body
                                SettingsStore.save(context)
                                localTick++
                                onUiChanged()
                            }
                    ) {
                        Text(
                            text = AppStrings.vehicleBodyName(body),
                            color = if (isSelected) style.accentBlue else style.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        )
                    }
                }
            }
        }
    }

    SettingSwitchRow(
        title = AppStrings.tr("Авто-фиксация парковки по Bluetooth", "Auto-Save Parking on BT Disconnect"),
        subtitle = AppStrings.tr(
            "Запоминать координаты и время стоянки при отключении от магнитолы",
            "Save parking coordinates & time when disconnecting from car BT"
        ),
        checked = SettingsStore.autoParkingSaveEnabled && localTick >= 0,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary
    ) {
        SettingsStore.autoParkingSaveEnabled = it
        SettingsStore.save(context)
        localTick++
        onUiChanged()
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

    val pairedDevices = remember(SettingsStore.isCarConnected, hasBtConnectPermission) {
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
                    selected = SettingsStore.targetCarBtAddress == addr && localTick >= 0,
                    onClick = {
                        SettingsStore.targetCarBtAddress = addr
                        SettingsStore.carBluetoothName = name
                        carBluetoothNameInput = name
                        SettingsStore.save(context)
                        CarFinderHelper.isCarBluetoothActive(context)
                        HotspotController.evaluateAutoHotspotTriggers(context, "BT_SELECTED")
                        localTick++
                        onUiChanged()
                    },
                    colors = chipColors,
                    label = { Text(name, fontSize = 11.sp) }
                )
            }
        }
    }

    ProSectionDivider(accentAmber = style.accentAmber)

    ProSwitchRow(
        title = AppStrings.tr("Авто-раздача Wi-Fi по Bluetooth", "Auto Hotspot on Bluetooth"),
        subtitle = AppStrings.tr(
            "Включать точку доступа при подключении телефона к магнитоле",
            "Start Wi-Fi hotspot when phone connects to car Bluetooth"
        ),
        checked = isPro && SettingsStore.autoHotspotOnBt && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.autoHotspotOnBt = desired
            SettingsStore.save(context)
            if (desired) {
                CarFinderHelper.isCarBluetoothActive(context)
                HotspotController.evaluateAutoHotspotTriggers(context, "SETTINGS_BT_ON")
            }
            localTick++
        }
    }

    ProSwitchRow(
        title = AppStrings.tr("Авто-раздача при скорости > 20 км/ч", "Auto Hotspot at > 20 km/h"),
        subtitle = AppStrings.tr(
            "Резервный запуск раздачи Wi-Fi в начале движения",
            "Backup hotspot trigger when driving starts"
        ),
        checked = isPro && SettingsStore.autoHotspotOnSpeed20 && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.autoHotspotOnSpeed20 = desired
            SettingsStore.save(context)
            if (desired) {
                HotspotController.evaluateAutoHotspotTriggers(context, "SETTINGS_SPEED_ON")
            }
            localTick++
        }
    }

    ProSwitchRow(
        title = AppStrings.tr("Звонки в гарнитуру (Split Audio)", "Route Calls to Headset"),
        subtitle = AppStrings.tr(
            "Переводить вызовы на Bluetooth-гарнитуру отдельно от музыки",
            "Keep phone calls on Bluetooth headset separate from media"
        ),
        checked = isPro && SettingsStore.splitAudioRoutingEnabled && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.splitAudioRoutingEnabled = desired
            SettingsStore.save(context)
            localTick++
        }
    }

    ProSwitchRow(
        title = AppStrings.tr("Авто-доктор магнитолы (Watchdog после сна)", "Head Unit Sleep Watchdog"),
        subtitle = AppStrings.tr(
            "Проверка GPS, BT и автоперезапуск плеера после выхода ГУ из сна",
            "Verify GPS/BT & restart player after head unit deep sleep"
        ),
        checked = isPro && SettingsStore.headUnitWatchdogEnabled && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.headUnitWatchdogEnabled = desired
            SettingsStore.save(context)
            localTick++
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
            color = if (a11yActive) style.accentGreen else style.accentBlue,
            fontSize = 12.sp
        )
    }
}

@Composable
fun SafetySettingsTab(
    context: Context,
    isPro: Boolean,
    style: SettingsTabStyle,
    requireProOrWarn: (() -> Unit) -> Unit,
    onNotice: (String) -> Unit,
    onUiChanged: () -> Unit
) {
    val chipColors = style.chipColors()
    val textFieldColors = style.textFieldColors()
    var localTick by remember { mutableIntStateOf(0) }
    var speedLimitKmh by remember(SettingsStore.speedLimitKmh) {
        mutableIntStateOf(SettingsStore.speedLimitKmh)
    }
    var speedLimitOffsetKmh by remember(SettingsStore.speedLimitOffsetKmh) {
        mutableIntStateOf(SettingsStore.speedLimitOffsetKmh)
    }
    var valetPinInput by remember(SettingsStore.valetPinCode) {
        mutableStateOf(SettingsStore.valetPinCode)
    }
    var valetUnlockPinInput by remember { mutableStateOf("") }

    OutlinedButton(
        onClick = { CarFinderHelper.findMyCar(context) },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = AppStrings.tr("Открыть сохранённую точку парковки на карте", "Open Parked Location on Map"),
            color = style.accentBlue,
            fontSize = 12.sp
        )
    }

    ProSectionDivider(accentAmber = style.accentAmber)

    ProSwitchRow(
        title = AppStrings.tr(
            "Голосовой «Лимитатор» (+$speedLimitOffsetKmh км/ч)",
            "Voice Speed Limiter (+$speedLimitOffsetKmh km/h)"
        ),
        subtitle = AppStrings.tr(
            "Команда «Лимит $speedLimitKmh»: тревога при пороге ${speedLimitKmh + speedLimitOffsetKmh} км/ч",
            "Say \"Limit $speedLimitKmh\": alert at ${speedLimitKmh + speedLimitOffsetKmh} km/h threshold"
        ),
        checked = isPro && SettingsStore.speedLimiterEnabled && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.speedLimiterEnabled = desired
            SettingsStore.save(context)
            localTick++
        }
    }

    if (isPro && SettingsStore.speedLimiterEnabled && localTick >= 0) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = style.cardBorder.copy(alpha = 0.25f),
            border = BorderStroke(1.dp, style.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = null,
                            tint = style.accentAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = AppStrings.tr("Базовый лимит знака:", "Base Road Speed Limit:"),
                            color = style.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = AppStrings.tr(
                            "Порог: ${speedLimitKmh + speedLimitOffsetKmh} км/ч",
                            "Threshold: ${speedLimitKmh + speedLimitOffsetKmh} km/h"
                        ),
                        color = style.accentAmber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(20, 40, 60, 80, 90, 110, 130).forEach { lim ->
                        FilterChip(
                            selected = speedLimitKmh == lim,
                            onClick = {
                                speedLimitKmh = lim
                                SettingsStore.speedLimitKmh = lim
                                SettingsStore.save(context)
                                localTick++
                                onUiChanged()
                            },
                            colors = chipColors,
                            label = { Text("$lim км/ч", fontSize = 11.sp) }
                        )
                    }
                }

                DividerLine(style.cardBorder)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = AppStrings.tr(
                            "Допуск превышения: +$speedLimitOffsetKmh км/ч",
                            "Speed Offset Tolerance: +$speedLimitOffsetKmh km/h"
                        ),
                        color = style.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = style.cardBorder.copy(alpha = 0.55f),
                            modifier = Modifier.clickable {
                                val next = (speedLimitOffsetKmh - 1).coerceIn(0, 40)
                                speedLimitOffsetKmh = next
                                SettingsStore.speedLimitOffsetKmh = next
                                SettingsStore.save(context)
                                localTick++
                                onUiChanged()
                            }
                        ) {
                            Box(modifier = Modifier.padding(6.dp)) {
                                Icon(
                                    imageVector = Icons.Default.Remove,
                                    contentDescription = "-1",
                                    tint = style.textPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = style.accentBlue.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, style.accentBlue.copy(alpha = 0.55f))
                        ) {
                            Text(
                                text = "+$speedLimitOffsetKmh",
                                color = style.accentBlue,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = style.cardBorder.copy(alpha = 0.55f),
                            modifier = Modifier.clickable {
                                val next = (speedLimitOffsetKmh + 1).coerceIn(0, 40)
                                speedLimitOffsetKmh = next
                                SettingsStore.speedLimitOffsetKmh = next
                                SettingsStore.save(context)
                                localTick++
                                onUiChanged()
                            }
                        ) {
                            Box(modifier = Modifier.padding(6.dp)) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "+1",
                                    tint = style.textPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(0, 5, 10, 15, 20).forEach { offsetPreset ->
                        FilterChip(
                            selected = speedLimitOffsetKmh == offsetPreset,
                            onClick = {
                                speedLimitOffsetKmh = offsetPreset
                                SettingsStore.speedLimitOffsetKmh = offsetPreset
                                SettingsStore.save(context)
                                localTick++
                                onUiChanged()
                            },
                            colors = chipColors,
                            label = { Text("+$offsetPreset км/ч", fontSize = 11.sp) }
                        )
                    }
                }

                Slider(
                    value = speedLimitOffsetKmh.toFloat(),
                    onValueChange = { raw ->
                        val next = raw.roundToInt().coerceIn(0, 40)
                        speedLimitOffsetKmh = next
                        SettingsStore.speedLimitOffsetKmh = next
                    },
                    onValueChangeFinished = {
                        SettingsStore.save(context)
                        localTick++
                        onUiChanged()
                    },
                    valueRange = 0f..40f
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
        checked = isPro && SettingsStore.isValetModeActive && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            if (!desired && SettingsStore.isValetModeActive) {
                if (valetUnlockPinInput == SettingsStore.valetPinCode) {
                    valetUnlockPinInput = ""
                    ProDriveFeaturesManager.toggleValetMode(context, false)
                    localTick++
                } else {
                    onNotice(
                        AppStrings.tr(
                            "Введите ваш PIN-код Valet Guard ниже для отключения режима.",
                            "Enter your Valet Guard PIN below to disable."
                        )
                    )
                }
            } else {
                if (valetPinInput.length !in 4..6) {
                    onNotice(
                        AppStrings.tr(
                            "Задайте свой PIN-код (от 4 до 6 цифр) перед включением режима «Автомойка».",
                            "Set a custom PIN code (4-6 digits) before enabling Valet Guard."
                        )
                    )
                } else {
                    SettingsStore.valetPinCode = valetPinInput
                    SettingsStore.save(context)
                    ProDriveFeaturesManager.toggleValetMode(context, desired)
                    localTick++
                }
            }
        }
    }

    if (isPro) {
        if (SettingsStore.isValetModeActive && localTick >= 0) {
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
        checked = isPro && SettingsStore.blackBoxEnabled && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.blackBoxEnabled = desired
            SettingsStore.save(context)
            localTick++
        }
    }

    if (isPro && SettingsStore.blackBoxEnabled && localTick >= 0) {
        OutlinedButton(
            onClick = { ProDriveFeaturesManager.exportBlackBoxIncident(context) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = AppStrings.tr("Выгрузить трек Чёрного ящика сейчас", "Export Black Box Track Now"),
                color = style.accentBlue,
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
        checked = isPro && SettingsStore.inspectorRecorderEnabled && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.inspectorRecorderEnabled = desired
            if (!desired) ProDriveFeaturesManager.stopInspectorRecording()
            SettingsStore.save(context)
            localTick++
        }
    }

    if (isPro && localTick >= 0) {
        InspectorDictaphoneRecordsBlock(
            isFeatureEnabled = SettingsStore.inspectorRecorderEnabled,
            isNight = style.isNight,
            cardBorder = style.cardBorder,
            textPrimary = style.textPrimary,
            textSecondary = style.textSecondary,
            accentBlue = style.accentBlue
        )
    }

    ProSwitchRow(
        title = AppStrings.tr("Контроль усталости («Антисон»)", "Night Fatigue Monitor (Anti-Sleep)"),
        subtitle = AppStrings.tr(
            "Звуковой контроль при ночной езде > 70 км/ч дольше 2 часов без отдыха",
            "Alert after 2h continuous night driving > 70 km/h"
        ),
        checked = isPro && SettingsStore.antiSleepEnabled && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
    ) { desired ->
        requireProOrWarn {
            SettingsStore.antiSleepEnabled = desired
            SettingsStore.save(context)
            localTick++
        }
    }

    ProSwitchRow(
        title = AppStrings.tr("Погодный контроль гололёда и шин", "Weather Ice & Tire Pressure Alert"),
        subtitle = AppStrings.tr(
            "Предупреждение при температуре < +2 °C или резком похолодании",
            "Warn when outdoor temp drops below +2 °C"
        ),
        checked = isPro && SettingsStore.weatherIceAlertEnabled && localTick >= 0,
        isPro = isPro,
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary,
        accentAmber = style.accentAmber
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
            localTick++
        }
    }
}

@Composable
fun SystemBackupSettingsTab(
    context: Context,
    hasWriteSettingsPermission: Boolean,
    style: SettingsTabStyle,
    onRequestAllPermissions: () -> Unit,
    onLaunchImportBackup: () -> Unit,
    onOrientationUpdated: (ScreenOrientationMode) -> Unit,
    onThemeUpdated: () -> Unit,
    onUiChanged: () -> Unit
) {
    val chipColors = style.chipColors()
    var localTick by remember { mutableIntStateOf(0) }
    var autoStartOnBoot by remember(SettingsStore.autoStartOnBoot) {
        mutableStateOf(SettingsStore.autoStartOnBoot)
    }

    Text(
        text = AppStrings.tr("Тема оформления", "Theme Schedule"),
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
            ThemeScheduleMode.AUTO to AppStrings.tr("Авто (Свет / GPS / Система)", "Auto (Light / GPS / System)"),
            ThemeScheduleMode.BY_SUN to AppStrings.tr("По солнцу (GPS)", "By Sun (GPS)"),
            ThemeScheduleMode.BY_TIME to AppStrings.tr("По времени", "By Time"),
            ThemeScheduleMode.MANUAL to AppStrings.tr("Вручную", "Manual")
        ).forEach { (mode, label) ->
            FilterChip(
                selected = SettingsStore.themeScheduleMode == mode && localTick >= 0,
                onClick = {
                    SettingsStore.themeScheduleMode = mode
                    SettingsStore.resolveIsNight(context)
                    SettingsStore.save(context)
                    onThemeUpdated()
                    localTick++
                    onUiChanged()
                },
                colors = chipColors,
                label = { Text(label) }
            )
        }
    }

    if (SettingsStore.themeScheduleMode == ThemeScheduleMode.MANUAL && localTick >= 0) {
        SettingSwitchRow(
            title = AppStrings.tr("Тёмная тема", "Dark Theme"),
            subtitle = AppStrings.tr("Ночной режим интерфейса", "Night cockpit interface"),
            checked = SettingsStore.manualDarkTheme,
            textPrimary = style.textPrimary,
            textSecondary = style.textSecondary
        ) {
            SettingsStore.manualDarkTheme = it
            SettingsStore.resolveIsNight(context)
            SettingsStore.save(context)
            onThemeUpdated()
            localTick++
            onUiChanged()
        }
    }

    Text(
        text = AppStrings.tr("Ориентация экрана", "Screen Orientation"),
        color = style.textPrimary,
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
                selected = SettingsStore.screenOrientationMode == ori && localTick >= 0,
                onClick = {
                    SettingsStore.screenOrientationMode = ori
                    SettingsStore.save(context)
                    onOrientationUpdated(ori)
                    localTick++
                    onUiChanged()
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
        textPrimary = style.textPrimary,
        textSecondary = style.textSecondary
    ) {
        autoStartOnBoot = it
        SettingsStore.autoStartOnBoot = it
        SettingsStore.save(context)
        localTick++
        onUiChanged()
    }

    DividerLine(style.cardBorder)

    Text(
        text = AppStrings.tr("Экспорт и импорт полного профиля настроек", "Full Settings Backup & Restore"),
        color = style.textPrimary,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp
    )
    Text(
        text = AppStrings.tr(
            "Сохраняет кривые звука, якоря навигации, привязанные BT-устройства и имя ассистента в один файл для переноса за 5 секунд после перепрошивки ГУ или смены телефона",
            "Exports sound curves, nav anchors, paired BT & wake word into one file for 5-sec transfer"
        ),
        color = style.textSecondary,
        fontSize = 11.sp
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = { BackupManager.exportAndShareBackup(context, preferTelegram = true) },
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = AppStrings.tr("Экспорт в Telegram", "Export to Telegram"),
                color = style.accentBlue,
                fontSize = 12.sp
            )
        }
        OutlinedButton(
            onClick = onLaunchImportBackup,
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = AppStrings.tr("Импорт из файла", "Import File"),
                color = style.accentBlue,
                fontSize = 12.sp
            )
        }
    }

    DividerLine(style.cardBorder)

    OutlinedButton(
        onClick = onRequestAllPermissions,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = AppStrings.tr("Запросить разрешения (GPS, микрофон, BT)", "Request Permissions"),
            color = style.accentBlue,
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
                color = style.accentBlue,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
fun ProLicenseSettingsTab(
    context: Context,
    isPro: Boolean,
    style: SettingsTabStyle,
    onProStateChanged: (Boolean) -> Unit,
    onThemeUpdated: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val chipColors = style.chipColors()
    val textFieldColors = style.textFieldColors()
    val deviceId = remember { ProLicenseManager.getDeviceId(context) }

    var licenseInput by remember(SettingsStore.savedLicenseKey) {
        mutableStateOf(SettingsStore.savedLicenseKey)
    }
    var licenseFeedback by remember { mutableStateOf("") }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = style.accentBlue.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, style.accentBlue.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = AppStrings.tr("Режим тестировщика", "Tester Mode"),
                color = style.accentBlue,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = !isPro,
                    onClick = {
                        SettingsStore.testerForceProMode = false
                        SettingsStore.isProUnlocked = false
                        SettingsStore.proPromoUntilMs = 0L
                        ProLicenseManager.setTesterProMode(context, enabled = false)
                        SettingsStore.save(context)
                        onProStateChanged(false)
                        onThemeUpdated()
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
                    selected = isPro,
                    onClick = {
                        SettingsStore.testerForceProMode = true
                        SettingsStore.isProUnlocked = true
                        ProLicenseManager.setTesterProMode(context, enabled = true)
                        SettingsStore.save(context)
                        onProStateChanged(true)
                        onThemeUpdated()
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
        color = style.cardBorder.copy(alpha = 0.28f),
        border = BorderStroke(1.dp, style.cardBorder),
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
                    color = style.textSecondary,
                    fontSize = 11.sp
                )
                Text(
                    text = deviceId,
                    color = style.textPrimary,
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
                Text(AppStrings.tr("Копировать ID", "Copy ID"), color = style.accentBlue, fontSize = 12.sp)
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = style.accentAmber.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, style.accentAmber.copy(alpha = 0.45f)),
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
                    tint = style.accentAmber,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = AppStrings.tr(
                        "Smart Drive Suite PRO — единоразовая оплата навсегда",
                        "Smart Drive Suite PRO — One-Time Lifetime Purchase"
                    ),
                    color = style.accentAmber,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }

            Text(
                text = AppStrings.tr(
                    "• 200 ₽ (разово) — 1 устройство: Телефон ИЛИ Автомагнитола\n" +
                        "• 300 ₽ (разово) — 2 устройства (Duo): Телефон + Автомагнитола\n\n" +
                        "Открывает все PRO-модули: встроенный ресивер Android Auto и Apple CarPlay (в том числе по обычному кабелю iPhone без донглов), свой график громкости, Безопасный старт, Адаптивный бас, приглушение под антирадары, Лимитатор (+0..+40 км/ч), Якоря навигации, Карусель радио/музыки, Valet Guard со своим PIN, Чёрный ящик, скрытый диктофон, Антисон, контроль гололёда и Watchdog магнитолы.",
                    "• 200 ₽ (one-time) — 1 device: Phone OR Car Head Unit\n" +
                        "• 300 ₽ (one-time) — 2 devices (Duo): Phone + Car Head Unit"
                ),
                color = style.textPrimary,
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
            val nextPro = activated || SettingsStore.isProActive
            onProStateChanged(nextPro)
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
        },
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = style.accentAmber)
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
            color = if (isPro) style.accentGreen else style.accentAmber,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun EventLogSettingsTab(style: SettingsTabStyle) {
    val clipboard = LocalClipboardManager.current
    var logRevision by remember { mutableIntStateOf(0) }
    val logItems = if (logRevision >= 0) AppLog.entries else emptyList()

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = { clipboard.setText(AnnotatedString(AppLog.exportText())) },
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = AppStrings.tr("Копировать (${logItems.size})", "Copy (${logItems.size})"),
                color = style.accentBlue,
                fontSize = 12.sp
            )
        }
        OutlinedButton(
            onClick = {
                AppLog.clear()
                logRevision++
            },
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = AppStrings.tr("Очистить", "Clear"),
                color = style.accentBlue,
                fontSize = 12.sp
            )
        }
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF070D19),
        border = BorderStroke(1.dp, style.cardBorder),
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
