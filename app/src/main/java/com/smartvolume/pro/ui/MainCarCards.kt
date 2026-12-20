package com.smartvolume.pro.ui

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Splitscreen
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.CarFinderHelper
import com.smartvolume.pro.data.DashboardLayoutManager
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.network.HotspotController
import com.smartvolume.pro.projection.CarProjectionManager
import com.smartvolume.pro.projection.CarProjectionMode
import com.smartvolume.pro.service.MediaNotificationListener
import java.util.Locale

@Composable
fun NavigationHudCard(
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
        val pipSupported = remember { DashboardLayoutManager.isPipSupported(context) }
        val hud = DashboardLayoutManager.navHud
        val hasNotifAccess = remember(revisionTick) {
            MediaNotificationListener.isNotificationAccessGranted(context)
        }
        var selectedNavPkg by remember(revisionTick) {
            mutableStateOf(SettingsStore.preferredNavigatorPackage)
        }
        var windowOpenMode by remember(revisionTick) {
            mutableStateOf(SettingsStore.navigatorWindowOpenMode)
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
                    imageVector = Icons.Default.Explore,
                    contentDescription = "Navigation",
                    tint = if (hud.active) accentGreen else accentBlue,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = AppStrings.tr("Навигатор и манёвры", "Navigation & HUD"),
                        color = textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = AppStrings.tr(
                            "Выбор навигатора, формат окна и подсказки манёвров",
                            "Navigator app, window mode & turn-by-turn HUD"
                        ),
                        color = textSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = (if (pipSupported) accentBlue else accentGreen).copy(alpha = 0.16f)
            ) {
                Text(
                    text = if (windowOpenMode == "OVERLAY_POPUP") "POPUP / HUD" else "SPLIT / HUD",
                    color = if (pipSupported) accentBlue else accentGreen,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Выбор основного навигатора
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "ru.yandex.yandexnavi" to "Яндекс Навигатор",
                "ru.yandex.yandexmaps" to "Яндекс Карты",
                "ru.dublgis.dgismobile" to "2ГИС",
                "com.google.android.apps.maps" to "Google Карты"
            ).forEach { (pkg, title) ->
                val active = selectedNavPkg == pkg
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (active) accentBlue else cardBorder.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, if (active) accentBlue else cardBorder),
                    modifier = Modifier.clickable {
                        selectedNavPkg = pkg
                        SettingsStore.preferredNavigatorPackage = pkg
                        SettingsStore.save(context)
                        onStateChanged()
                    }
                ) {
                    Text(
                        text = title,
                        color = if (active) Color.White else textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Выбор способа открытия: Разделить экран или Окно поверх (Overlay Popup)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val isSplit = windowOpenMode == "SPLIT"
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isSplit) accentBlue.copy(alpha = 0.18f) else cardBorder.copy(alpha = 0.25f),
                border = BorderStroke(1.dp, if (isSplit) accentBlue else cardBorder),
                modifier = Modifier
                    .weight(1f)
                    .clickable {
                        windowOpenMode = "SPLIT"
                        SettingsStore.navigatorWindowOpenMode = "SPLIT"
                        SettingsStore.save(context)
                        onStateChanged()
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Splitscreen,
                        contentDescription = null,
                        tint = if (isSplit) accentBlue else textSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = AppStrings.tr("Разделить экран", "Split Screen"),
                        color = if (isSplit) accentBlue else textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val isPopup = windowOpenMode == "OVERLAY_POPUP"
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isPopup) accentBlue.copy(alpha = 0.18f) else cardBorder.copy(alpha = 0.25f),
                border = BorderStroke(1.dp, if (isPopup) accentBlue else cardBorder),
                modifier = Modifier
                    .weight(1f)
                    .clickable {
                        windowOpenMode = "OVERLAY_POPUP"
                        SettingsStore.navigatorWindowOpenMode = "OVERLAY_POPUP"
                        SettingsStore.save(context)
                        onStateChanged()
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PictureInPictureAlt,
                        contentDescription = null,
                        tint = if (isPopup) accentBlue else textSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = AppStrings.tr("Окно в виджете", "Overlay Window"),
                        color = if (isPopup) accentBlue else textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Живой HUD-блок подсказок (работает всегда при активном маршруте)
        if (hud.active) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = accentBlue.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, accentBlue.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(accentBlue.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = hud.maneuverArrow,
                            fontSize = 24.sp
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (hud.distanceText.isNotBlank()) {
                                Text(
                                    text = hud.distanceText,
                                    color = accentBlue,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                            if (hud.etaText.isNotBlank()) {
                                Text(
                                    text = "• ${hud.etaText}",
                                    color = accentGreen,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Text(
                            text = hud.instructionText,
                            color = textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (hud.appName.isNotBlank()) {
                            Text(
                                text = hud.appName,
                                color = textSecondary,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        } else if (!pipSupported && !hasNotifAccess) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = accentAmber.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, accentAmber.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = AppStrings.tr(
                        "Включите доступ к уведомлениям в Настройках, чтобы видеть стрелки поворотов на этом экране.",
                        "Enable Notification Access in Settings to display turn arrows here."
                    ),
                    color = textPrimary,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(10.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
        }

        Button(
            onClick = {
                val ok = DashboardLayoutManager.launchNavigatorWindow(
                    context = context,
                    openMode = windowOpenMode
                )
                if (!ok) {
                    Toast.makeText(
                        context,
                        AppStrings.tr("Навигатор не установлен на устройстве", "Navigator app not installed"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                onStateChanged()
            },
            colors = ButtonDefaults.buttonColors(containerColor = accentBlue),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = if (windowOpenMode == "OVERLAY_POPUP") Icons.Default.PictureInPictureAlt else Icons.Default.Splitscreen,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (windowOpenMode == "OVERLAY_POPUP") {
                    AppStrings.tr("Открыть навигатор в окне поверх", "Open Navigator in Overlay Window")
                } else {
                    AppStrings.tr("Открыть навигатор (разделить экран)", "Open Navigator (Split Screen)")
                },
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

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
                    "Штатные ссылки + встроенный PRO-ресивер (USB / Кабель iPhone / Wi-Fi)",
                    "Native links + Built-in PRO Receiver (USB / iPhone Cable / Wi-Fi)"
                )
            } else {
                AppStrings.tr(
                    "FREE: быстрый запуск штатных Android Auto и Apple CarPlay",
                    "FREE: quick launch for native Android Auto & Apple CarPlay"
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
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = (if (isPro) accentAmber else accentBlue).copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = if (isPro) "PRO" else "FREE",
                                color = if (isPro) accentAmber else accentBlue,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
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

        // FREE и PRO: две кнопки-ссылки на штатные Android Auto и Apple CarPlay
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
                                "Штатный CarPlay на магнитоле не найден.",
                                "Native CarPlay app not found on head unit."
                            ),
                            Toast.LENGTH_SHORT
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

        // ТОЛЬКО В PRO: под основными кнопками — наш встроенный движок проекции без донглов
        if (isPro) {
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = accentAmber.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, accentAmber.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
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
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = AppStrings.tr(
                                "Встроенный PRO-ресивер (без донглов)",
                                "Built-in PRO Projection Engine (No Dongle)"
                            ),
                            color = accentAmber,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    Button(
                        onClick = {
                            CarProjectionManager.connectIphoneMirror(context, isAuto = false)
                            onStateChanged()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accentGreen),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Cast,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = AppStrings.tr(
                                "iPhone по кабелю / AirPlay • Встроенный экран",
                                "iPhone USB Cable / AirPlay • Built-in Screen"
                            ),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    SettingSwitchRow(
                        title = AppStrings.tr("Автоподключение проекции", "Auto-connect Projection"),
                        subtitle = AppStrings.tr(
                            "Автозапуск при подключении USB кабеля или Bluetooth + Wi-Fi",
                            "Auto-launch on USB cable or Bluetooth + Wi-Fi"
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
                                CarProjectionMode.IPHONE_MIRROR to AppStrings.tr("iPhone USB/AirPlay", "iPhone USB/AirPlay")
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
