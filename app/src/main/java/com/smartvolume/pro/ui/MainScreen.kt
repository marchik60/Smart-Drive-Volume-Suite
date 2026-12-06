package com.smartvolume.pro.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.smartvolume.pro.audio.MediaControlManager
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppLanguage
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.CarFinderHelper
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.OverlayOrientation
import com.smartvolume.pro.data.PresetMode
import com.smartvolume.pro.data.ScreenOrientationMode
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.SnapAnchor
import com.smartvolume.pro.data.SpeedSourceMode
import com.smartvolume.pro.data.ThemeScheduleMode
import com.smartvolume.pro.data.VoiceLanguage
import com.smartvolume.pro.network.HotspotController
import com.smartvolume.pro.service.SmartDriveService
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun MainScreen(
    openSettingsRequestId: Int = 0,
    onRequestPermissions: () -> Unit = {},
    openSettingsOnLaunch: Boolean = false
) {
    // ...
    var showSettingsDialog by remember {
        mutableStateOf(openSettingsRequestId > 0 || openSettingsOnLaunch)
    }

    LaunchedEffect(openSettingsRequestId) {
        if (openSettingsRequestId > 0) {
            showSettingsDialog = true
        }
    }

    val context = LocalContext.current
    val isNight = SettingsStore.isNightActive
    val initialSettings = openSettingsInitially || openSettingsOnLaunch

    val bgPrimary = if (isNight) Color(0xFF070D19) else Color(0xFFF1F5F9)
    val cardBg = if (isNight) Color(0xFF0F172A) else Color(0xFFFFFFFF)
    val cardBorder = if (isNight) Color(0xFF1E293B) else Color(0xFFE2E8F0)
    val textPrimary = if (isNight) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textSecondary = if (isNight) Color(0xFF94A3B8) else Color(0xFF475569)
    val accentBlue = if (isNight) Color(0xFF38BDF8) else Color(0xFF2563EB)
    val accentGreen = if (isNight) Color(0xFF34D399) else Color(0xFF059669)
    val accentAmber = if (isNight) Color(0xFFFBBF24) else Color(0xFFD97706)

    var showSettingsDialog by remember { mutableStateOf(initialSettings) }
    var selectedTab by remember { mutableIntStateOf(0) }

    // Реактивные статусы системных разрешений (обновляются в ON_RESUME)
    var hasOverlayPermission by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasMediaNotificationAccess by remember {
        mutableStateOf(MediaControlManager.isNotificationListenerEnabled(context))
    }
    var hasWriteSettingsPermission by remember { mutableStateOf(Settings.System.canWrite(context)) }
    var hasBtConnectPermission by remember {
        mutableStateOf(HotspotController.hasBluetoothPermission(context))
    }

    DisposableEffect(context) {
        val lifecycleOwner = context as? LifecycleOwner
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlayPermission = Settings.canDrawOverlays(context)
                hasMediaNotificationAccess = MediaControlManager.isNotificationListenerEnabled(context)
                hasWriteSettingsPermission = Settings.System.canWrite(context)
                hasBtConnectPermission = HotspotController.hasBluetoothPermission(context)
                CarFinderHelper.isCarBluetoothActive(context)
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose {
            lifecycleOwner?.lifecycle?.removeObserver(observer)
        }
    }

    val bgLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        restartDriveService(context)
    }

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasBtConnectPermission = HotspotController.hasBluetoothPermission(context)
        restartDriveService(context)

        val fineGranted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (fineGranted && !HardwareInfo.isHeadUnit() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hasBg = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasBg) {
                bgLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }
        }
    }

    val requestAllPermissions = {
        onRequestPermissions()
        val needed = buildList {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isNotEmpty()) {
            permissionsLauncher.launch(needed.toTypedArray())
        } else if (!HardwareInfo.isHeadUnit() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hasBg = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasBg) {
                bgLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }
        }
    }

    LaunchedEffect(initialSettings) {
        if (initialSettings) {
            showSettingsDialog = true
        }
    }

    LaunchedEffect(Unit) {
        requestAllPermissions()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = bgPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Верхняя панель заголовка
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Smart Drive Suite v. 2.0",
                        color = textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${SettingsStore.audioControlMethod.name} • 0..${SettingsStore.maxVolumeSteps}",
                        color = accentBlue,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier.clickable {
                            SettingsStore.appLanguage = when (SettingsStore.appLanguage) {
                                AppLanguage.AUTO -> AppLanguage.RU
                                AppLanguage.RU -> AppLanguage.EN
                                AppLanguage.EN -> AppLanguage.AUTO
                            }
                            SettingsStore.save(context)
                        }
                    ) {
                        Text(
                            text = SettingsStore.appLanguage.name,
                            color = textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accentBlue.copy(alpha = 0.15f),
                        border = BorderStroke(1.dp, accentBlue.copy(alpha = 0.45f)),
                        modifier = Modifier.clickable { showSettingsDialog = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Settings",
                                tint = accentBlue,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = AppStrings.tr("Настройки", "Settings"),
                                color = accentBlue,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Карточка спидометра и автогромкости
            DashboardCard(cardBg = cardBg, cardBorder = cardBorder) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = accentGreen.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "${SettingsStore.activeSpeedSource} • ${SettingsStore.connectedSatellites} SAT",
                                color = accentGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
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

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = AppStrings.tr("Автогромкость", "Auto Volume"),
                            color = textSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Switch(
                            checked = SettingsStore.isEnabled,
                            onCheckedChange = {
                                SettingsStore.isEnabled = it
                                SettingsStore.save(context)
                            }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    SpeedGauge3D(
                        speedKmh = SettingsStore.currentSpeedKmh,
                        accentColor = accentBlue,
                        trackColor = cardBorder,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary
                    )

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val displayVol = VolumeController.getDisplayVolume(context)
                        Text(
                            text = if (SettingsStore.isMuted || displayVol == 0) "MUTE" else "$displayVol",
                            color = if (SettingsStore.isMuted) accentAmber else textPrimary,
                            fontSize = 38.sp,
                            fontWeight = FontWeight.ExtraBold
                        )

                        val boostSign = if (SettingsStore.currentVolumeBoost >= 0) "+" else ""
                        Text(
                            text = AppStrings.tr(
                                "База: ${SettingsStore.baseVolume}  ($boostSign${SettingsStore.currentVolumeBoost})",
                                "Base: ${SettingsStore.baseVolume}  ($boostSign${SettingsStore.currentVolumeBoost})"
                            ),
                            color = accentBlue,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledCircleButton(
                                text = "−",
                                bg = accentBlue.copy(alpha = 0.16f),
                                fg = accentBlue
                            ) {
                                VolumeController.stepVolume(context, -1, showUi = true)
                            }

                            Surface(
                                shape = CircleShape,
                                color = if (SettingsStore.isMuted) accentAmber.copy(alpha = 0.2f) else cardBorder.copy(alpha = 0.5f),
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable { VolumeController.toggleMute(context) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (SettingsStore.isMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                        contentDescription = "Mute",
                                        tint = if (SettingsStore.isMuted) accentAmber else textPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            FilledCircleButton(
                                text = "+",
                                bg = accentBlue.copy(alpha = 0.16f),
                                fg = accentBlue
                            ) {
                                VolumeController.stepVolume(context, 1, showUi = true)
                            }
                        }
                    }
                }
            }

            // Карточка поиска автомобиля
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
                    onClick = { CarFinderHelper.findMyCar(context) },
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
                        "При подключении по Bluetooth координаты определяются автоматически",
                        "Coordinates are saved automatically when connected via Bluetooth"
                    )
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = infoLine,
                    color = textSecondary,
                    fontSize = 12.sp
                )
            }

            // Карточка быстрых модулей (Окно управления, Голос, Раздача Wi-Fi)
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
                        checked = SettingsStore.overlayEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled && !hasOverlayPermission) {
                                openOverlayPermission(context)
                            }
                            SettingsStore.overlayEnabled = enabled
                            SettingsStore.save(context)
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
                                    "Голосовой помощник (${SettingsStore.resolveVoiceLocaleTag()})",
                                    "Voice Assistant (${SettingsStore.resolveVoiceLocaleTag()})"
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
                            if (SettingsStore.lastVoiceHeard.isNotBlank()) {
                                Text(
                                    text = AppStrings.tr(
                                        "Распознано: «${SettingsStore.lastVoiceHeard}»",
                                        "Heard: \"${SettingsStore.lastVoiceHeard}\""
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
                        onCheckedChange = {
                            SettingsStore.voiceAssistantEnabled = it
                            SettingsStore.save(context)
                            restartDriveService(context)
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
                            onClick = { HotspotController.triggerHotspotToggle(context) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = AppStrings.tr("Переключить", "Toggle"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    if (showSettingsDialog) {
        SettingsModalDialog(
            context = context,
            selectedTab = selectedTab,
            onSelectTab = { selectedTab = it },
            hasOverlayPermission = hasOverlayPermission,
            hasMediaNotificationAccess = hasMediaNotificationAccess,
            hasWriteSettingsPermission = hasWriteSettingsPermission,
            hasBtConnectPermission = hasBtConnectPermission,
            onRequestAllPermissions = requestAllPermissions,
            onDismiss = { showSettingsDialog = false },
            cardBg = cardBg,
            cardBorder = cardBorder,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            accentBlue = accentBlue,
            accentGreen = accentGreen
        )
    }
}

@Composable
private fun SettingsModalDialog(
    context: Context,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    hasOverlayPermission: Boolean,
    hasMediaNotificationAccess: Boolean,
    hasWriteSettingsPermission: Boolean,
    hasBtConnectPermission: Boolean,
    onRequestAllPermissions: () -> Unit,
    onDismiss: () -> Unit,
    cardBg: Color,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color
) {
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
                    Text(
                        text = AppStrings.tr("Настройки Smart Drive Suite", "Smart Drive Suite Settings"),
                        color = textPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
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
                    AppStrings.tr("Окно", "Overlay"),
                    AppStrings.tr("Голос", "Voice"),
                    AppStrings.tr("Авто и Wi-Fi", "Car & Wi-Fi"),
                    AppStrings.tr("Pro и ID", "Pro & ID")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tabs.forEachIndexed { idx, title ->
                        FilterChip(
                            selected = selectedTab == idx,
                            onClick = { onSelectTab(idx) },
                            label = { Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                        )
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
                            Text(
                                text = AppStrings.tr("Профиль кривой скорости", "Speed Curve Preset"),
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
                                    PresetMode.QUIET to AppStrings.tr("Комфорт", "Quiet"),
                                    PresetMode.CUSTOM to AppStrings.tr("Свой", "Custom")
                                ).forEach { (mode, label) ->
                                    FilterChip(
                                        selected = SettingsStore.activePreset == mode,
                                        onClick = {
                                            SettingsStore.applyPreset(mode)
                                            SettingsStore.save(context)
                                        },
                                        label = { Text(label) }
                                    )
                                }
                            }

                            SettingSlider(
                                label = AppStrings.tr(
                                    "Порог 1: ${SettingsStore.speedStep1} км/ч → +${SettingsStore.boostStep1}",
                                    "Step 1: ${SettingsStore.speedStep1} km/h → +${SettingsStore.boostStep1}"
                                ),
                                value = SettingsStore.speedStep1.toFloat(),
                                range = 15f..80f,
                                textColor = textPrimary
                            ) {
                                SettingsStore.speedStep1 = it.roundToInt()
                                SettingsStore.activePreset = PresetMode.CUSTOM
                                SettingsStore.save(context)
                            }

                            SettingSlider(
                                label = AppStrings.tr(
                                    "Прибавка 1: +${SettingsStore.boostStep1}",
                                    "Boost 1: +${SettingsStore.boostStep1}"
                                ),
                                value = SettingsStore.boostStep1.toFloat(),
                                range = 0f..8f,
                                textColor = textSecondary
                            ) {
                                SettingsStore.boostStep1 = it.roundToInt()
                                SettingsStore.activePreset = PresetMode.CUSTOM
                                SettingsStore.save(context)
                            }

                            SettingSlider(
                                label = AppStrings.tr(
                                    "Порог 2: ${SettingsStore.speedStep2} км/ч → +${SettingsStore.boostStep2}",
                                    "Step 2: ${SettingsStore.speedStep2} km/h → +${SettingsStore.boostStep2}"
                                ),
                                value = SettingsStore.speedStep2.toFloat(),
                                range = 40f..130f,
                                textColor = textPrimary
                            ) {
                                SettingsStore.speedStep2 = it.roundToInt()
                                SettingsStore.activePreset = PresetMode.CUSTOM
                                SettingsStore.save(context)
                            }

                            SettingSlider(
                                label = AppStrings.tr(
                                    "Прибавка 2: +${SettingsStore.boostStep2}",
                                    "Boost 2: +${SettingsStore.boostStep2}"
                                ),
                                value = SettingsStore.boostStep2.toFloat(),
                                range = 0f..12f,
                                textColor = textSecondary
                            ) {
                                SettingsStore.boostStep2 = it.roundToInt()
                                SettingsStore.activePreset = PresetMode.CUSTOM
                                SettingsStore.save(context)
                            }

                            SettingSlider(
                                label = AppStrings.tr(
                                    "Порог 3: ${SettingsStore.speedStep3} км/ч → +${SettingsStore.boostStep3}",
                                    "Step 3: ${SettingsStore.speedStep3} km/h → +${SettingsStore.boostStep3}"
                                ),
                                value = SettingsStore.speedStep3.toFloat(),
                                range = 70f..180f,
                                textColor = textPrimary
                            ) {
                                SettingsStore.speedStep3 = it.roundToInt()
                                SettingsStore.activePreset = PresetMode.CUSTOM
                                SettingsStore.save(context)
                            }

                            SettingSlider(
                                label = AppStrings.tr(
                                    "Прибавка 3: +${SettingsStore.boostStep3}",
                                    "Boost 3: +${SettingsStore.boostStep3}"
                                ),
                                value = SettingsStore.boostStep3.toFloat(),
                                range = 0f..16f,
                                textColor = textSecondary
                            ) {
                                SettingsStore.boostStep3 = it.roundToInt()
                                SettingsStore.activePreset = PresetMode.CUSTOM
                                SettingsStore.save(context)
                            }

                            SettingSlider(
                                label = AppStrings.tr(
                                    "Плавность реакции: ${SettingsStore.smoothingSeconds} сек",
                                    "Smoothing delay: ${SettingsStore.smoothingSeconds} sec"
                                ),
                                value = SettingsStore.smoothingSeconds.toFloat(),
                                range = 1f..6f,
                                textColor = textPrimary
                            ) {
                                SettingsStore.smoothingSeconds = it.roundToInt()
                                SettingsStore.save(context)
                            }

                            SettingSlider(
                                label = AppStrings.tr(
                                    "Коррекция спидометра: ${SettingsStore.speedCalibrationPercent}%",
                                    "Speed calibration: ${SettingsStore.speedCalibrationPercent}%"
                                ),
                                value = SettingsStore.speedCalibrationPercent.toFloat(),
                                range = -20f..20f,
                                textColor = textPrimary
                            ) {
                                SettingsStore.speedCalibrationPercent = it.roundToInt()
                                SettingsStore.save(context)
                            }

                            SettingSwitchRow(
                                title = AppStrings.tr("Безопасный старт", "Safe Start Volume"),
                                subtitle = AppStrings.tr(
                                    "Ограничивать громкость при запуске до ${SettingsStore.safeStartVolume}",
                                    "Limit startup volume to ${SettingsStore.safeStartVolume}"
                                ),
                                checked = SettingsStore.safeStartEnabled,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                SettingsStore.safeStartEnabled = it
                                SettingsStore.save(context)
                            }

                            if (SettingsStore.safeStartEnabled) {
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
                                }
                            }

                            SettingSwitchRow(
                                title = AppStrings.tr("Умный светофор", "Traffic Light Mute"),
                                subtitle = AppStrings.tr(
                                    "Приглушать звук на −2 при остановке в пути дольше 5 сек",
                                    "Lower volume by −2 when stopped in traffic for >5 sec"
                                ),
                                checked = SettingsStore.trafficLightMuteEnabled,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                SettingsStore.trafficLightMuteEnabled = it
                                SettingsStore.save(context)
                            }

                            Text(
                                text = AppStrings.tr("Источник скорости", "Speed Source"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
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
                                        selected = SettingsStore.speedSourceMode == src,
                                        onClick = {
                                            SettingsStore.speedSourceMode = src
                                            SettingsStore.save(context)
                                        },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }

                        1 -> {
                            SettingSwitchRow(
                                title = AppStrings.tr("Включить окно управления", "Enable Control Window"),
                                subtitle = AppStrings.tr("Плавающая панель управления звуком и треками", "Floating volume & media bar"),
                                checked = SettingsStore.overlayEnabled,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                if (it && !hasOverlayPermission) {
                                    openOverlayPermission(context)
                                }
                                SettingsStore.overlayEnabled = it
                                SettingsStore.save(context)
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
                                    },
                                    label = { Text(AppStrings.tr("Вертикально", "Vertical")) }
                                )
                                FilterChip(
                                    selected = SettingsStore.overlayOrientation == OverlayOrientation.HORIZONTAL,
                                    onClick = {
                                        SettingsStore.overlayOrientation = OverlayOrientation.HORIZONTAL
                                        SettingsStore.save(context)
                                    },
                                    label = { Text(AppStrings.tr("Горизонтально", "Horizontal")) }
                                )
                            }

                            SettingSlider(
                                label = AppStrings.tr(
                                    "Масштаб окна: ${(SettingsStore.overlayScale * 100).roundToInt()}%",
                                    "Scale: ${(SettingsStore.overlayScale * 100).roundToInt()}%"
                                ),
                                value = SettingsStore.overlayScale,
                                range = 0.7f..1.5f,
                                textColor = textPrimary
                            ) {
                                SettingsStore.overlayScale = it
                                SettingsStore.save(context)
                            }

                            SettingSlider(
                                label = AppStrings.tr(
                                    "Прозрачность: ${(SettingsStore.overlayAlpha * 100).roundToInt()}%",
                                    "Opacity: ${(SettingsStore.overlayAlpha * 100).roundToInt()}%"
                                ),
                                value = SettingsStore.overlayAlpha,
                                range = 0.4f..1.0f,
                                textColor = textPrimary
                            ) {
                                SettingsStore.overlayAlpha = it
                                SettingsStore.save(context)
                            }

                            SettingSwitchRow(
                                title = AppStrings.tr("Свайпы для переключения треков", "Swipe to Skip Tracks"),
                                subtitle = AppStrings.tr("Свайп влево/вправо по окну управления", "Swipe left/right on floating bar"),
                                checked = SettingsStore.overlaySwipesEnabled,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                SettingsStore.overlaySwipesEnabled = it
                                SettingsStore.save(context)
                            }

                            SettingSwitchRow(
                                title = AppStrings.tr("Закрепить позицию окна", "Pin Window Position"),
                                subtitle = AppStrings.tr("Заблокировать случайное перетаскивание", "Lock accidental dragging"),
                                checked = SettingsStore.overlayPinned,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                SettingsStore.overlayPinned = it
                                SettingsStore.save(context)
                            }

                            Text(
                                text = AppStrings.tr("Привязка к краю экрана", "Screen Edge Snap"),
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
                                    null to AppStrings.tr("Свободно", "Free"),
                                    SnapAnchor.LEFT to AppStrings.tr("Слева", "Left"),
                                    SnapAnchor.RIGHT to AppStrings.tr("Справа", "Right"),
                                    SnapAnchor.TOP to AppStrings.tr("Сверху", "Top"),
                                    SnapAnchor.BOTTOM to AppStrings.tr("Снизу", "Bottom")
                                ).forEach { (anchor, label) ->
                                    FilterChip(
                                        selected = SettingsStore.overlaySnapAnchor == anchor,
                                        onClick = {
                                            SettingsStore.overlaySnapAnchor = anchor
                                            SettingsStore.save(context)
                                        },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }

                        2 -> {
                            SettingSwitchRow(
                                title = AppStrings.tr("Включить голосового помощника", "Enable Voice Assistant"),
                                subtitle = AppStrings.tr("Офлайн-распознавание команд без интернета", "Offline voice command recognition"),
                                checked = SettingsStore.voiceAssistantEnabled,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                SettingsStore.voiceAssistantEnabled = it
                                SettingsStore.save(context)
                                restartDriveService(context)
                            }

                            Text(
                                text = AppStrings.tr("Язык голосового ассистента", "Voice Assistant Language"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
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
                                            restartDriveService(context, reloadVoice = true)
                                        },
                                        label = { Text(label) }
                                    )
                                }
                            }

                            SettingSwitchRow(
                                title = AppStrings.tr("Активация по имени (Wake-Word)", "Require Wake-Word"),
                                subtitle = AppStrings.tr(
                                    "Выполнять команды только после имени «${SettingsStore.wakeWord}»",
                                    "Trigger only after saying \"${SettingsStore.wakeWord}\""
                                ),
                                checked = SettingsStore.voiceRequireWakeWord,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                SettingsStore.voiceRequireWakeWord = it
                                SettingsStore.save(context)
                            }

                            OutlinedTextField(
                                value = SettingsStore.wakeWord,
                                onValueChange = {
                                    SettingsStore.wakeWord = it
                                    SettingsStore.save(context)
                                },
                                label = { Text(AppStrings.tr("Имя ассистента", "Assistant Wake Name")) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedButton(
                                onClick = {
                                    try {
                                        context.startActivity(
                                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        )
                                    } catch (_: Exception) { }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (hasMediaNotificationAccess) {
                                        AppStrings.tr(
                                            "Управление Яндекс Музыкой (MediaSession): ВКЛ",
                                            "Yandex Music MediaSession Control: ON"
                                        )
                                    } else {
                                        AppStrings.tr(
                                            "Разрешить управление плеерами (Яндекс Музыка)",
                                            "Grant MediaSession Player Access"
                                        )
                                    },
                                    fontSize = 12.sp
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = accentBlue.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, accentBlue.copy(alpha = 0.25f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = AppStrings.tr("Поддерживаемые команды:", "Supported Voice Commands:"),
                                        color = accentBlue,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        text = AppStrings.tr(
                                            "• «Воспроизведи музыку» / «Включи музыку» / «Play»\n" +
                                                "• «Стоп» / «Пауза» / «Останови» / «Stop»\n" +
                                                "• «Громче» / «Тише» / «Без звука» / «Включи звук»\n" +
                                                "• «Следующий трек» / «Предыдущий трек»\n" +
                                                "• «Найти автомобиль» / «Где машина»\n" +
                                                "• «Точка доступа» / «Раздай интернет»",
                                            "• \"Play music\" / \"Resume\" / \"Play\"\n" +
                                                "• \"Stop\" / \"Pause\"\n" +
                                                "• \"Volume up\" / \"Volume down\" / \"Mute\" / \"Unmute\"\n" +
                                                "• \"Next track\" / \"Previous track\"\n" +
                                                "• \"Find car\"\n" +
                                                "• \"Hotspot\""
                                        ),
                                        color = textPrimary,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }

                        3 -> {
                            SettingSwitchRow(
                                title = AppStrings.tr("Авто-раздача Wi-Fi по Bluetooth", "Auto Hotspot on Bluetooth"),
                                subtitle = AppStrings.tr(
                                    "Включать точку доступа при подключении телефона к магнитоле",
                                    "Start Wi-Fi hotspot when phone connects to car Bluetooth"
                                ),
                                checked = SettingsStore.autoHotspotOnBt,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                SettingsStore.autoHotspotOnBt = it
                                SettingsStore.save(context)
                            }

                            SettingSwitchRow(
                                title = AppStrings.tr("Авто-раздача при скорости > 20 км/ч", "Auto Hotspot at > 20 km/h"),
                                subtitle = AppStrings.tr(
                                    "Резервный запуск раздачи Wi-Fi в начале движения",
                                    "Backup hotspot trigger when driving starts"
                                ),
                                checked = SettingsStore.autoHotspotOnSpeed20,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                SettingsStore.autoHotspotOnSpeed20 = it
                                SettingsStore.save(context)
                            }

                            SettingSwitchRow(
                                title = AppStrings.tr("Звонки в гарнитуру (Split Audio)", "Route Calls to Headset"),
                                subtitle = AppStrings.tr(
                                    "Переводить вызовы на Bluetooth-гарнитуру отдельно от музыки",
                                    "Keep phone calls on Bluetooth headset separate from media"
                                ),
                                checked = SettingsStore.splitAudioRoutingEnabled,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                SettingsStore.splitAudioRoutingEnabled = it
                                SettingsStore.save(context)
                            }

                            OutlinedTextField(
                                value = SettingsStore.carBluetoothName,
                                onValueChange = {
                                    SettingsStore.carBluetoothName = it
                                    if (it.isBlank()) SettingsStore.targetCarBtAddress = ""
                                    SettingsStore.save(context)
                                },
                                label = { Text(AppStrings.tr("Имя Bluetooth авто (фильтр)", "Car Bluetooth Name Filter")) },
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
                                Text(
                                    text = AppStrings.tr("Сопряжённые устройства Bluetooth:", "Paired Bluetooth Devices:"),
                                    color = textSecondary,
                                    fontSize = 12.sp
                                )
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
                                                SettingsStore.save(context)
                                                CarFinderHelper.isCarBluetoothActive(context)
                                            },
                                            label = { Text(name, fontSize = 11.sp) }
                                        )
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    try {
                                        context.startActivity(
                                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        )
                                    } catch (_: Exception) { }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = AppStrings.tr(
                                        "Открыть Спец. возможности (для авто-точки доступа)",
                                        "Open Accessibility Settings (for auto-hotspot)"
                                    ),
                                    fontSize = 12.sp
                                )
                            }
                        }

                        4 -> {
                            Text(
                                text = "Smart Drive Suite v. 2.0",
                                color = textPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = HardwareInfo.getPlatformSummary(context),
                                color = textSecondary,
                                fontSize = 13.sp
                            )

                            DividerLine(cardBorder)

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
                                    ThemeScheduleMode.BY_TIME to AppStrings.tr("По времени", "By Time"),
                                    ThemeScheduleMode.BY_SUN to AppStrings.tr("По солнцу", "By Sun"),
                                    ThemeScheduleMode.MANUAL to AppStrings.tr("Вручную", "Manual")
                                ).forEach { (mode, label) ->
                                    FilterChip(
                                        selected = SettingsStore.themeScheduleMode == mode,
                                        onClick = {
                                            SettingsStore.themeScheduleMode = mode
                                            SettingsStore.save(context)
                                        },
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
                                    SettingsStore.save(context)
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
                                        },
                                        label = { Text(label) }
                                    )
                                }
                            }

                            SettingSwitchRow(
                                title = AppStrings.tr("Автозапуск при включении", "Auto-Start on Boot"),
                                subtitle = AppStrings.tr(
                                    "Запускать фоновую службу при старте системы",
                                    "Start background service when device boots"
                                ),
                                checked = SettingsStore.autoStartOnBoot,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            ) {
                                SettingsStore.autoStartOnBoot = it
                                SettingsStore.save(context)
                            }

                            OutlinedButton(
                                onClick = { onRequestAllPermissions() },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = AppStrings.tr("Запросить разрешения (GPS, микрофон, BT)", "Request Permissions (GPS, Mic, BT)"),
                                    fontSize = 12.sp
                                )
                            }

                            if (!hasWriteSettingsPermission) {
                                OutlinedButton(
                                    onClick = {
                                        try {
                                            val intent = Intent(
                                                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                                                Uri.parse("package:${context.packageName}")
                                            ).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            context.startActivity(intent)
                                        } catch (_: Exception) { }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = AppStrings.tr(
                                            "Разрешить изменение системных настроек",
                                            "Allow Modify System Settings"
                                        ),
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    try {
                                        val intent = Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.fromParts("package", context.packageName, null)
                                        ).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(intent)
                                    } catch (_: Exception) { }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = AppStrings.tr("Настройки приложения в Android", "App System Settings"),
                                    fontSize = 12.sp
                                )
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

@Composable
private fun DashboardCard(
    cardBg: Color,
    cardBorder: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            content = content
        )
    }
}

@Composable
private fun DividerLine(color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
            .height(1.dp)
            .background(color)
    )
}

@Composable
private fun FilledCircleButton(
    text: String,
    bg: Color,
    fg: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.45f), CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun SpeedGauge3D(
    speedKmh: Float,
    accentColor: Color,
    trackColor: Color,
    textPrimary: Color,
    textSecondary: Color
) {
    val clampedSpeed = speedKmh.coerceIn(0f, 180f)
    val sweepFraction = clampedSpeed / 180f

    Box(
        modifier = Modifier.size(138.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 12.dp.toPx()
            val inset = strokeWidth / 2f + 4.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)

            drawArc(
                color = trackColor,
                startAngle = 140f,
                sweepAngle = 260f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )

            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.65f),
                        accentColor,
                        Color(0xFF34D399)
                    )
                ),
                startAngle = 140f,
                sweepAngle = 260f * sweepFraction,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "${speedKmh.roundToInt()}",
                color = textPrimary,
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = AppStrings.tr("км/ч", "km/h"),
                color = textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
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
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                color = textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = textSecondary,
                fontSize = 11.sp
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    textColor: Color,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            color = textColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range
        )
    }
}

private fun openOverlayPermission(context: Context) {
    try {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) { }
}

private fun restartDriveService(context: Context, reloadVoice: Boolean = false) {
    try {
        val intent = Intent(context, SmartDriveService::class.java).apply {
            if (reloadVoice) action = SmartDriveService.ACTION_RELOAD_VOICE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.startForegroundService(context, intent)
        } else {
            context.startService(intent)
        }
    } catch (_: Exception) { }
}
