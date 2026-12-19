package com.smartvolume.pro.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.smartvolume.pro.audio.MediaControlManager
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.AudioControlMethod
import com.smartvolume.pro.data.CarFinderHelper
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.PresetMode
import com.smartvolume.pro.data.ScreenOrientationMode
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.network.HotspotController
import com.smartvolume.pro.pro.ProDriveFeaturesManager
import com.smartvolume.pro.projection.CarProjectionManager
import com.smartvolume.pro.projection.CarProjectionMode
import com.smartvolume.pro.projection.PhoneScreenSender
import com.smartvolume.pro.projection.UniversalMirrorEngine
import com.smartvolume.pro.service.HotspotAccessibilityService
import com.smartvolume.pro.service.MediaNotificationListener
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun MainScreen(
    openSettingsRequestId: Int = 0,
    onRequestPermissions: () -> Unit = {},
    onOrientationChanged: (ScreenOrientationMode) -> Unit = {},
    onExitApp: () -> Unit = {},
    openSettingsOnLaunch: Boolean = false
) {
    val context = LocalContext.current
    var mainUiRevision by remember { mutableIntStateOf(0) }
    var liveTelemetryTick by remember { mutableIntStateOf(0) }

    val senderPrefs = remember(context) {
        context.getSharedPreferences("smart_drive_sender_prefs", Context.MODE_PRIVATE)
    }

    var isScreenStreaming by remember { mutableStateOf(false) }
    var screenStreamStatus by remember {
        mutableStateOf(
            AppStrings.tr(
                "Готов к трансляции экрана на магнитолу (PRO)",
                "Ready to cast screen to head unit (PRO)"
            )
        )
    }
    var targetHuIp by remember {
        mutableStateOf(senderPrefs.getString("last_hu_ip", "192.168.43.1") ?: "192.168.43.1")
    }

    val phoneScreenSender = remember(context) {
        PhoneScreenSender(context) { running, status ->
            isScreenStreaming = running
            screenStreamStatus = status
        }
    }

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val cleanIp = targetHuIp.trim()
            if (cleanIp.isNotEmpty()) {
                senderPrefs.edit().putString("last_hu_ip", cleanIp).apply()
                phoneScreenSender.startStreaming(
                    resultCode = result.resultCode,
                    resultData = data,
                    targetHost = cleanIp,
                    targetPort = UniversalMirrorEngine.DIRECT_H264_TCP_PORT
                )
            } else {
                screenStreamStatus = AppStrings.tr("Укажите IP магнитолы", "Enter head unit IP")
            }
        } else {
            screenStreamStatus = AppStrings.tr("Захват экрана отменён", "Screen capture cancelled")
        }
    }

    DisposableEffect(phoneScreenSender) {
        onDispose { phoneScreenSender.stopStreaming() }
    }

    val revisionTick = mainUiRevision
    val isNight = remember(revisionTick) { SettingsStore.resolveIsNight(context) }

    val bgPrimary = if (isNight) Color(0xFF070D19) else Color(0xFFF1F5F9)
    val cardBg = if (isNight) Color(0xFF0F172A) else Color(0xFFFFFFFF)
    val cardBorder = if (isNight) Color(0xFF1E293B) else Color(0xFFE2E8F0)
    val textPrimary = if (isNight) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textSecondary = if (isNight) Color(0xFFCBD5E1) else Color(0xFF475569)
    val accentBlue = if (isNight) Color(0xFF38BDF8) else Color(0xFF2563EB)
    val accentGreen = if (isNight) Color(0xFF34D399) else Color(0xFF059669)
    val accentAmber = if (isNight) Color(0xFFFBBF24) else Color(0xFFD97706)
    val accentRed = if (isNight) Color(0xFFF87171) else Color(0xFFDC2626)

    val openedDirectlyToSettings = openSettingsRequestId > 0 || openSettingsOnLaunch
    var showSplash by remember { mutableStateOf(!openedDirectlyToSettings) }
    var showSettingsDialog by remember { mutableStateOf(openedDirectlyToSettings) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var audioMenuExpanded by remember { mutableStateOf(false) }
    var initialPermissionsAsked by remember { mutableStateOf(false) }

    var hasOverlayPermission by remember { mutableStateOf(android.provider.Settings.canDrawOverlays(context)) }
    var hasMediaNotificationAccess by remember {
        mutableStateOf(
            MediaNotificationListener.isConnected ||
                MediaControlManager.isNotificationListenerEnabled(context)
        )
    }
    var hasWriteSettingsPermission by remember { mutableStateOf(android.provider.Settings.System.canWrite(context)) }
    var hasBtConnectPermission by remember {
        mutableStateOf(HotspotController.hasBluetoothPermission(context))
    }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAccessibilityService by remember {
        mutableStateOf(HotspotAccessibilityService.instance != null)
    }

    LaunchedEffect(Unit) {
        CarProjectionManager.ensurePrefsLoaded(context)
        CarProjectionManager.refreshStatusSummary(context)
        SettingsStore.maxVolumeSteps = VolumeController.getMaxVolumeSteps(context)
        VolumeController.getDisplayVolume(context)
        ProDriveFeaturesManager.checkWeatherAndIceRisk(
            context,
            SettingsStore.lastLatitude,
            SettingsStore.lastLongitude
        )
        mainUiRevision++
        if (showSplash) {
            delay(2750L)
            showSplash = false
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(850L)
            val prevVol = SettingsStore.currentDisplayVolume
            val curVol = VolumeController.getDisplayVolume(context)
            if (curVol != prevVol && !SettingsStore.isMuted) {
                val maxSteps = VolumeController.getMaxVolumeSteps(context)
                SettingsStore.baseVolume = (curVol - SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
            }
            liveTelemetryTick++
        }
    }

    DisposableEffect(context) {
        val lifecycleOwner = context as? LifecycleOwner
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlayPermission = android.provider.Settings.canDrawOverlays(context)
                hasMediaNotificationAccess = MediaNotificationListener.isConnected ||
                    MediaControlManager.isNotificationListenerEnabled(context)
                hasWriteSettingsPermission = android.provider.Settings.System.canWrite(context)
                hasBtConnectPermission = HotspotController.hasBluetoothPermission(context)
                hasAccessibilityService = HotspotAccessibilityService.instance != null

                val nowHasMic = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (nowHasMic && !hasMicPermission && SettingsStore.voiceAssistantEnabled) {
                    restartDriveService(context, reloadVoice = true)
                }
                hasMicPermission = nowHasMic

                if (!HardwareInfo.isHeadUnit()) {
                    runCatching { CarFinderHelper.isCarBluetoothActive(context) }
                }
                CarProjectionManager.refreshStatusSummary(context)
                SettingsStore.maxVolumeSteps = VolumeController.getMaxVolumeSteps(context)
                VolumeController.getDisplayVolume(context)
                ProDriveFeaturesManager.checkWeatherAndIceRisk(
                    context,
                    SettingsStore.lastLatitude,
                    SettingsStore.lastLongitude
                )
                mainUiRevision++
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasBtConnectPermission = HotspotController.hasBluetoothPermission(context)
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        hasMicPermission = micGranted
        restartDriveService(context, reloadVoice = micGranted && SettingsStore.voiceAssistantEnabled)
        mainUiRevision++
    }

    val requestAllPermissions: () -> Unit = {
        onRequestPermissions()
        runCatching {
            val needed = buildList {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                    add(Manifest.permission.ACCESS_FINE_LOCATION)
                }
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    add(Manifest.permission.RECORD_AUDIO)
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
                ) {
                    add(Manifest.permission.BLUETOOTH_CONNECT)
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            if (needed.isNotEmpty()) {
                permissionsLauncher.launch(needed.toTypedArray())
            } else {
                hasMicPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (hasMicPermission && SettingsStore.voiceAssistantEnabled) {
                    restartDriveService(context, reloadVoice = true)
                }
            }
        }
        Unit
    }

    LaunchedEffect(openSettingsRequestId, openSettingsOnLaunch) {
        if (openSettingsRequestId > 0 || openSettingsOnLaunch) {
            showSplash = false
            showSettingsDialog = true
        }
    }

    LaunchedEffect(showSplash) {
        if (!showSplash && !initialPermissionsAsked) {
            initialPermissionsAsked = true
            delay(200L)
            requestAllPermissions()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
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
                // =========================================================
                // ВЕРХНЯЯ ШАПКА ПРИЛОЖЕНИЯ
                // =========================================================
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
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
                                text = "Smart Drive Suite",
                                color = textPrimary,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (SettingsStore.isProActive) accentAmber.copy(alpha = 0.22f) else cardBorder,
                                modifier = Modifier.clickable {
                                    selectedTab = 6
                                    showSettingsDialog = true
                                }
                            ) {
                                Text(
                                    text = if (SettingsStore.isProActive || revisionTick < 0) "PRO" else "FREE",
                                    color = if (SettingsStore.isProActive) accentAmber else textSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = cardBg,
                                border = BorderStroke(1.dp, cardBorder),
                                modifier = Modifier.clickable {
                                    SettingsStore.appLanguage = if (SettingsStore.appLanguage == "ru") "en" else "ru"
                                    SettingsStore.save(context)
                                    mainUiRevision++
                                }
                            ) {
                                Text(
                                    text = SettingsStore.appLanguage.uppercase(Locale.US),
                                    color = textPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = accentRed.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, accentRed.copy(alpha = 0.45f)),
                                modifier = Modifier.clickable { onExitApp() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                        contentDescription = "Exit",
                                        tint = accentRed,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = AppStrings.tr("Выход", "Exit"),
                                        color = accentRed,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val modePrefix = VolumeController.getAudioMethodShortLabel(SettingsStore.audioControlMethod)
                        val audioModeLabel = "$modePrefix • 0..${SettingsStore.maxVolumeSteps}"

                        Box {
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = accentBlue.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, accentBlue.copy(alpha = 0.35f)),
                                modifier = Modifier.clickable { audioMenuExpanded = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = audioModeLabel,
                                        color = accentBlue,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                    Icon(
                                        imageVector = Icons.Default.ArrowDropDown,
                                        contentDescription = "Select Audio Stream",
                                        tint = accentBlue,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = audioMenuExpanded,
                                onDismissRequest = { audioMenuExpanded = false },
                                modifier = Modifier.background(cardBg)
                            ) {
                                AudioControlMethod.entries.forEach { method ->
                                    val title = VolumeController.getAudioMethodFullLabel(method)
                                    val isSelected = SettingsStore.audioControlMethod == method
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (isSelected) "✓ $title" else title,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isSelected) accentBlue else textPrimary,
                                                fontSize = 13.sp
                                            )
                                        },
                                        onClick = {
                                            audioMenuExpanded = false
                                            applyAudioControlMethod(context, method)
                                            mainUiRevision++
                                        }
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = accentBlue.copy(alpha = 0.15f),
                            border = BorderStroke(1.dp, accentBlue.copy(alpha = 0.45f)),
                            modifier = Modifier.clickable { showSettingsDialog = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = "Settings",
                                    tint = accentBlue,
                                    modifier = Modifier.size(15.dp)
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

                // =========================================================
                // 3D-ВИДЖЕТ ПОГОДЫ И КОНТРОЛЯ ГОЛОЛЁДА
                // =========================================================
                Weather3DCard(
                    liveTick = liveTelemetryTick,
                    isNight = isNight,
                    cardBg = cardBg,
                    cardBorder = cardBorder,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    accentBlue = accentBlue,
                    accentGreen = accentGreen,
                    accentAmber = accentAmber,
                    onRefreshClick = {
                        ProDriveFeaturesManager.checkWeatherAndIceRisk(
                            context,
                            SettingsStore.lastLatitude,
                            SettingsStore.lastLongitude
                        )
                        liveTelemetryTick++
                        mainUiRevision++
                    }
                )

                // =========================================================
                // СПИДОМЕТР, ГРОМКОСТЬ И ПРОФИЛИ ЗВУКА
                // =========================================================
                DashboardCard(cardBg = cardBg, cardBorder = cardBorder) {
                    val liveTick = liveTelemetryTick
                    val currentSpeed = if (liveTick >= 0) SettingsStore.currentSpeedKmh else 0
                    val activeSrc = if (liveTick >= 0) SettingsStore.activeSpeedSource else "GPS"
                    val sats = if (liveTick >= 0) SettingsStore.connectedSatellites else 0
                    val hasFix = if (liveTick >= 0) SettingsStore.hasGpsFix else false

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val satBadgeColor = when {
                                sats <= 0 -> textSecondary
                                hasFix -> accentGreen
                                else -> accentAmber
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = satBadgeColor.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = "$activeSrc • $sats SAT",
                                    color = satBadgeColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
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
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = AppStrings.tr("Автогромкость", "Auto Volume"),
                                color = textSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                            Switch(
                                checked = SettingsStore.isEnabled,
                                onCheckedChange = {
                                    SettingsStore.isEnabled = it
                                    SettingsStore.save(context)
                                    mainUiRevision++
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
                            speedKmh = currentSpeed.toFloat(),
                            accentColor = accentBlue,
                            trackColor = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary
                        )

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val displayVol = if (liveTick >= 0) SettingsStore.currentDisplayVolume else 0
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
                                    liveTelemetryTick++
                                    mainUiRevision++
                                }

                                Surface(
                                    shape = CircleShape,
                                    color = if (SettingsStore.isMuted) accentAmber.copy(alpha = 0.2f) else cardBorder.copy(alpha = 0.5f),
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            VolumeController.toggleMute(context)
                                            liveTelemetryTick++
                                            mainUiRevision++
                                        }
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
                                    liveTelemetryTick++
                                    mainUiRevision++
                                }
                            }
                        }
                    }

                    DividerLine(cardBorder)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = AppStrings.tr("Профиль звука:", "Sound Profile:"),
                            color = textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${SettingsStore.speedThreshold1}→+${SettingsStore.speedBoost1} | ${SettingsStore.speedThreshold2}→+${SettingsStore.speedBoost2} | ${SettingsStore.speedThreshold3}→+${SettingsStore.speedBoost3}",
                            color = accentBlue,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(Modifier.height(6.dp))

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
                            PresetMode.CUSTOM to AppStrings.tr("Свой (PRO)", "Custom (PRO)")
                        ).forEach { (mode, label) ->
                            val selected = SettingsStore.activePreset == mode
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) accentBlue else cardBorder.copy(alpha = 0.35f),
                                border = BorderStroke(1.dp, if (selected) accentBlue else cardBorder),
                                modifier = Modifier.clickable {
                                    if (mode == PresetMode.CUSTOM) {
                                        selectedTab = 0
                                        showSettingsDialog = true
                                    } else {
                                        SettingsStore.applyPreset(mode)
                                        SettingsStore.save(context)
                                        mainUiRevision++
                                    }
                                }
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) Color.White else textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }

                // =========================================================
                // ПОИСК АВТОМОБИЛЯ
                // =========================================================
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
                            mainUiRevision++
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

                // =========================================================
                // ПРОЕКЦИЯ СМАРТФОНА (ГУ) ИЛИ ТРАНСЛЯЦИЯ ЭКРАНА (ТЕЛЕФОН)
                // =========================================================
                if (HardwareInfo.isHeadUnit()) {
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
                                mainUiRevision++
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
                                    mainUiRevision++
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
                                    mainUiRevision++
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
                                mainUiRevision++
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
                            mainUiRevision++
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
                                            mainUiRevision++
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
                } else {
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
                            onValueChange = { targetHuIp = it },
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
                                    selectedTab = 6
                                    showSettingsDialog = true
                                    return@Button
                                }
                                if (isScreenStreaming) {
                                    phoneScreenSender.stopStreaming()
                                } else {
                                    screenCaptureLauncher.launch(phoneScreenSender.createCaptureIntent())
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

                // =========================================================
                // БЫСТРЫЕ ПЕРЕКЛЮЧАТЕЛИ: ОКНО, ГОЛОС, WI-FI
                // =========================================================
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
                                mainUiRevision++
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
                                mainUiRevision++
                                if (enabled && !hasMicPermission) {
                                    requestAllPermissions()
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
                                    mainUiRevision++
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

                Spacer(Modifier.height(12.dp))
            }
        }

        // Вынесенная реалистичная 3D-заставка
        SplashOverlayScreen(
            visible = showSplash,
            context = context,
            onDismiss = { showSplash = false }
        )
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
            hasMicPermission = hasMicPermission,
            hasAccessibilityService = hasAccessibilityService,
            onRequestAllPermissions = requestAllPermissions,
            onOrientationUpdated = onOrientationChanged,
            onThemeUpdated = {
                restartDriveService(context)
                mainUiRevision++
            },
            onDismiss = {
                ProDriveFeaturesManager.stopInspectorPlayback()
                restartDriveService(context)
                mainUiRevision++
                showSettingsDialog = false
            },
            isNight = isNight,
            cardBg = cardBg,
            cardBorder = cardBorder,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            accentBlue = accentBlue,
            accentGreen = accentGreen,
            accentAmber = accentAmber
        )
    }
}
