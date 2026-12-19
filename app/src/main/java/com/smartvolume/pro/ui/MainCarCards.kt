package com.smartvolume.pro.ui

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.CarFinderHelper
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.network.HotspotController
import com.smartvolume.pro.projection.CarProjectionManager
import com.smartvolume.pro.projection.CarProjectionMode
import java.util.Locale

@Composable
fun CarLocatorCard(
    context: Context,
    cardBg: Color,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color,
    onStateChanged: () -> Unit
) {
    DashboardCard(cardBg = cardBg, cardBorder = cardBorder) {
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
                    imageVector = Icons.Default.LocationOn,
                    contentDescription = "Car Location",
                    tint = accentBlue,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = AppStrings.tr("Поиск автомобиля", "Car Locator"),
                    color = textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            val badgeText = when {
                HardwareInfo.isHeadUnit() -> AppStrings.tr("Магнитола", "Head Unit")
                SettingsStore.isCarConnected -> AppStrings.tr("Авто по BT", "Car BT Online")
                SettingsStore.parkedLat != null -> AppStrings.tr("Точка сохранена", "Saved Spot")
                else -> AppStrings.tr("Ожидание", "Standby")
            }
            val badgeColor = when {
                HardwareInfo.isHeadUnit() || SettingsStore.isCarConnected -> accentGreen
                SettingsStore.parkedLat != null -> accentBlue
                else -> textSecondary
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = badgeColor.copy(alpha = 0.15f)
            ) {
                Text(
                    text = badgeText,
                    color = badgeColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Button(
            onClick = {
                CarFinderHelper.findMyCar(context)
                onStateChanged()
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accentBlue)
        ) {
            Icon(
                imageVector = Icons.Default.LocationOn,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = AppStrings.tr("Найти автомобиль", "Find My Car"),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }

        val infoLine = when {
            SettingsStore.lastParkingStatusText.isNotBlank() -> SettingsStore.lastParkingStatusText
            HardwareInfo.isHeadUnit() -> AppStrings.tr(
                "Устройство определено как автомагнитола",
                "Device detected as car head unit"
            )
            SettingsStore.parkedLat != null && SettingsStore.parkedLon != null -> {
                val coords = String.format(Locale.US, "%.5f, %.5f", SettingsStore.parkedLat, SettingsStore.parkedLon)
                AppStrings.tr(
                    "Последняя стоянка (${SettingsStore.parkedTime}): $coords",
                    "Last parking (${SettingsStore.parkedTime}): $coords"
                )
            }
            else -> AppStrings.tr(
                "При отключении Bluetooth авто координаты сохраняются автоматически",
                "Coordinates are saved automatically when car Bluetooth disconnects"
            )
        }

        Spacer(Modifier.height(6.dp))
        Text(
            text = infoLine,
            color = textSecondary,
            fontSize = 12.sp
        )
    }
}

@Composable
fun HeadUnitProjectionCard(
    context: Context,
    revisionTick: Int,
    cardBg: Color,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color,
    accentAmber: Color,
    onStateChanged: () -> Unit
) {
    DashboardCard(cardBg = cardBg, cardBorder = cardBorder) {
        val isPro = SettingsStore.isProActive
        val isProjectionConnected = CarProjectionManager.isCarProjectionConnected
        val statusMsg = CarProjectionManager.carProjectionStatusText.ifBlank {
            if (isPro) {
                AppStrings.tr(
                    "Встроенный PRO-ресивер готов (USB / Кабель iPhone / Wi-Fi)",
                    "Built-in PRO Receiver ready (USB / iPhone Cable / Wi-Fi)"
                )
            } else {
                AppStrings.tr(
                    "Ожидание телефона по USB кабелю или Bluetooth + Wi-Fi",
                    "Waiting for phone via USB cable or Bluetooth + Wi-Fi"
                )
            }
        }
        var autoConnectProjection by remember(revisionTick) {
            mutableStateOf(CarProjectionManager.autoConnectCarProjection)
        }
        var projectionMode by remember(revisionTick) {
            mutableStateOf(CarProjectionManager.preferredProjectionMode)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.Smartphone,
                    contentDescription = "Projection",
                    tint = if (isProjectionConnected) accentGreen else accentBlue,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = AppStrings.tr(
                                "Проекция смартфона (AA / CarPlay)",
                                "Phone Projection (AA / CarPlay)"
                            ),
                            color = textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (isPro) {
                            Surface(
                                shape = RoundedCornerShape(5.dp),
                                color = accentAmber.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = "PRO BUILT-IN",
                                    color = accentAmber,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = statusMsg,
                        color = if (isProjectionConnected) accentGreen else textSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            IconButton(onClick = {
                CarProjectionManager.refreshStatusSummary(context)
                onStateChanged()
            }) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh Projection",
                    tint = textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    CarProjectionManager.connectAndroidAuto(context, isAuto = false)
                    onStateChanged()
                },
                colors = ButtonDefaults.buttonColors(containerColor = accentBlue),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.DirectionsCar,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Android Auto",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Button(
                onClick = {
                    val ok = CarProjectionManager.connectCarPlay(context, isAuto = false)
                    if (!ok) {
                        Toast.makeText(
                            context,
                            AppStrings.tr(
                                "В FREE-версии штатный CarPlay не найден. Активируйте PRO для встроенного CarPlay без доп. устройств.",
                                "No native CarPlay in FREE version. Activate PRO for built-in CarPlay."
                            ),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    onStateChanged()
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.Smartphone,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Apple CarPlay",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Button(
            onClick = {
                CarProjectionManager.connectIphoneMirror(context, isAuto = false)
                onStateChanged()
            },
            colors = ButtonDefaults.buttonColors(containerColor = accentGreen),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Default.Cast,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (isPro) {
                    AppStrings.tr(
                        "iPhone по кабелю / AirPlay (встроенный экран без донглов)",
                        "iPhone via USB Cable / AirPlay (Built-in Screen)"
                    )
                } else {
                    AppStrings.tr(
                        "Зеркало iPhone (AirPlay для навигатора без CarPlay)",
                        "iPhone Mirror (AirPlay Navigation without CarPlay)"
                    )
                },
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        DividerLine(cardBorder)

        SettingSwitchRow(
            title = AppStrings.tr("Автоподключение проекции", "Auto-connect Projection"),
            subtitle = AppStrings.tr(
                "Автоматически запускать при подключении по USB или Bluetooth + Wi-Fi",
                "Automatically launch when phone connects via USB or Bluetooth + Wi-Fi"
            ),
            checked = autoConnectProjection,
            textPrimary = textPrimary,
            textSecondary = textSecondary
        ) { enabled ->
            autoConnectProjection = enabled
            CarProjectionManager.setAutoConnect(context, enabled)
            if (enabled) {
                CarProjectionManager.evaluateAutoConnect(context, "USER_TOGGLE")
            }
            onStateChanged()
        }

        if (autoConnectProjection) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    CarProjectionMode.AUTO to AppStrings.tr("Авто", "Auto"),
                    CarProjectionMode.ANDROID_AUTO to "Android Auto",
                    CarProjectionMode.CARPLAY to "CarPlay",
                    CarProjectionMode.IPHONE_MIRROR to AppStrings.tr("Зеркало iOS", "iOS Mirror")
                ).forEach { (mode, label) ->
                    val selected = projectionMode == mode
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) accentBlue else cardBorder.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, if (selected) accentBlue else cardBorder),
                        modifier = Modifier.clickable {
                            projectionMode = mode
                            CarProjectionManager.setPreferredMode(context, mode)
                            onStateChanged()
                        }
                    ) {
                        Text(
                            text = label,
                            color = if (selected) Color.White else textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PhoneScreenCastCard(
    context: Context,
    targetHuIp: String,
    onTargetHuIpChange: (String) -> Unit,
    isScreenStreaming: Boolean,
    screenStreamStatus: String,
    cardBg: Color,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color,
    accentAmber: Color,
    accentRed: Color,
    createCaptureIntent: () -> Intent,
    onLaunchCapture: (Intent) -> Unit,
    onStopStreaming: () -> Unit,
    onRequirePro: () -> Unit
) {
    DashboardCard(cardBg = cardBg, cardBorder = cardBorder) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Cast,
                contentDescription = "Screen Cast",
                tint = if (isScreenStreaming) accentGreen else accentBlue,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = AppStrings.tr(
                        "Трансляция экрана на магнитолу",
                        "Cast Screen to Head Unit"
                    ),
                    color = textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = screenStreamStatus,
                    color = if (isScreenStreaming) accentGreen else textSecondary,
                    fontSize = 11.sp
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = targetHuIp,
            onValueChange = onTargetHuIpChange,
            label = {
                Text(
                    AppStrings.tr(
                        "IP адрес магнитолы (из QR-кода)",
                        "Head unit IP address (from QR)"
                    )
                )
            },
            singleLine = true,
            enabled = !isScreenStreaming,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = textPrimary,
                unfocusedTextColor = textPrimary,
                focusedLabelColor = accentBlue,
                unfocusedLabelColor = textSecondary,
                focusedBorderColor = accentBlue,
                unfocusedBorderColor = cardBorder,
                cursorColor = accentBlue
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(10.dp))

        Button(
            onClick = {
                if (!SettingsStore.isProActive) {
                    Toast.makeText(
                        context,
                        AppStrings.tr(
                            "Трансляция экрана доступна только в PRO-версии",
                            "Screen casting is available in PRO version only"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                    onRequirePro()
                    return@Button
                }
                if (isScreenStreaming) {
                    onStopStreaming()
                } else {
                    onLaunchCapture(createCaptureIntent())
                }
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = when {
                    !SettingsStore.isProActive -> accentAmber
                    isScreenStreaming -> accentRed
                    else -> accentBlue
                }
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = when {
                    !SettingsStore.isProActive -> Icons.Default.Lock
                    isScreenStreaming -> Icons.Default.Close
                    else -> Icons.Default.Cast
                },
                contentDescription = null,
                tint = if (!SettingsStore.isProActive) Color.Black else Color.White,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = when {
                    !SettingsStore.isProActive -> AppStrings.tr("Доступно в PRO", "PRO Feature")
                    isScreenStreaming -> AppStrings.tr("Остановить трансляцию", "Stop Casting")
                    else -> AppStrings.tr("Транслировать экран", "Start Screen Cast")
                },
                color = if (!SettingsStore.isProActive) Color.Black else Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
fun QuickTogglesCard(
    context: Context,
    hasOverlayPermission: Boolean,
    hasMicPermission: Boolean,
    cardBg: Color,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color,
    accentAmber: Color,
    onRequestPermissions: () -> Unit,
    onStateChanged: () -> Unit
) {
    DashboardCard(cardBg = cardBg, cardBorder = cardBorder) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = AppStrings.tr("Окно управления", "Control Window"),
                    color = textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (hasOverlayPermission) {
                        AppStrings.tr("Плавающая панель поверх всех окон", "Floating overlay controls")
                    } else {
                        AppStrings.tr("Нажмите, чтобы разрешить показ поверх окон", "Tap to grant overlay permission")
                    },
                    color = if (hasOverlayPermission) textSecondary else accentAmber,
                    fontSize = 11.sp
                )
            }
            Switch(
                checked = SettingsStore.isOverlayVisible,
                onCheckedChange = { enabled ->
                    if (enabled && !hasOverlayPermission) {
                        openOverlayPermission(context)
                    }
                    SettingsStore.isOverlayVisible = enabled
                    SettingsStore.save(context)
                    restartDriveService(context)
                    onStateChanged()
                }
            )
        }

        DividerLine(cardBorder)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = "Voice",
                    tint = accentBlue,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = AppStrings.tr(
                            "Голосовой помощник («${SettingsStore.voiceWakeWord}»)",
                            "Voice Assistant (\"${SettingsStore.voiceWakeWord}\")"
                        ),
                        color = textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = SettingsStore.voiceEngineStatus,
                        color = textSecondary,
                        fontSize = 11.sp
                    )
                    if (SettingsStore.lastVoiceHeardText.isNotBlank()) {
                        Text(
                            text = AppStrings.tr(
                                "Распознано: «${SettingsStore.lastVoiceHeardText}»",
                                "Heard: \"${SettingsStore.lastVoiceHeardText}\""
                            ),
                            color = accentBlue,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Switch(
                checked = SettingsStore.voiceAssistantEnabled,
                onCheckedChange = { enabled ->
                    SettingsStore.voiceAssistantEnabled = enabled
                    SettingsStore.save(context)
                    onStateChanged()
                    if (enabled && !hasMicPermission) {
                        onRequestPermissions()
                    } else {
                        restartDriveService(context, reloadVoice = enabled)
                    }
                }
            )
        }

        if (!HardwareInfo.isHeadUnit()) {
            DividerLine(cardBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.WifiTethering,
                        contentDescription = "Hotspot",
                        tint = accentGreen,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = AppStrings.tr("Раздача Wi-Fi в авто", "Car Wi-Fi Hotspot"),
                            color = textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = SettingsStore.hotspotStatusText,
                            color = textSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        HotspotController.triggerHotspotToggle(context)
                        onStateChanged()
                    },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = AppStrings.tr("Переключить", "Toggle"),
                        color = accentBlue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
