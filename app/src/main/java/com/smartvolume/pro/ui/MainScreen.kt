package com.smartvolume.pro.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.smartvolume.pro.audio.MediaControlManager
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.CarFinderHelper
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.ScreenOrientationMode
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.network.HotspotController
import com.smartvolume.pro.pro.ProDriveFeaturesManager
import com.smartvolume.pro.projection.CarProjectionManager
import com.smartvolume.pro.projection.PhoneScreenSender
import com.smartvolume.pro.projection.UniversalMirrorEngine
import com.smartvolume.pro.service.HotspotAccessibilityService
import com.smartvolume.pro.service.MediaNotificationListener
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

    val bgPrimary = if (isNight) Color(0xFF040812) else Color(0xFFEEF2F6)
    val cardBg = if (isNight) Color(0xFF0D1526) else Color(0xFFFFFFFF)
    val cardBorder = if (isNight) Color(0xFF1D2C46) else Color(0xFFD8E1EB)
    val textPrimary = if (isNight) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textSecondary = if (isNight) Color(0xFF94A3B8) else Color(0xFF475569)
    val accentBlue = if (isNight) Color(0xFF38BDF8) else Color(0xFF2563EB)
    val accentGreen = if (isNight) Color(0xFF34D399) else Color(0xFF059669)
    val accentAmber = if (isNight) Color(0xFFFBBF24) else Color(0xFFD97706)
    val accentRed = if (isNight) Color(0xFFF87171) else Color(0xFFDC2626)

    val openedDirectlyToSettings = openSettingsRequestId > 0 || openSettingsOnLaunch
    var showSplash by remember { mutableStateOf(!openedDirectlyToSettings) }
    var showSettingsDialog by remember { mutableStateOf(openedDirectlyToSettings) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var initialPermissionsAsked by remember { mutableStateOf(false) }
    var vehicleSetupDone by remember { mutableStateOf(SettingsStore.vehicleSetupCompleted) }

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

    LaunchedEffect(showSplash, vehicleSetupDone) {
        if (!showSplash && vehicleSetupDone && !initialPermissionsAsked) {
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
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                val isWideCockpit = maxWidth >= 680.dp && maxWidth > maxHeight

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MainTopHeader(
                        context = context,
                        revisionTick = revisionTick,
                        cardBg = cardBg,
                        cardBorder = cardBorder,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accentBlue = accentBlue,
                        accentAmber = accentAmber,
                        accentRed = accentRed,
                        onOpenProTab = {
                            selectedTab = 6
                            showSettingsDialog = true
                        },
                        onOpenSettings = { showSettingsDialog = true },
                        onStateChanged = { mainUiRevision++ },
                        onExitApp = onExitApp
                    )

                    if (isWideCockpit) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(0.52f),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                TelemetryAndVolumeCard(
                                    context = context,
                                    liveTick = liveTelemetryTick,
                                    isNight = isNight,
                                    cardBorder = cardBorder,
                                    textPrimary = textPrimary,
                                    textSecondary = textSecondary,
                                    accentBlue = accentBlue,
                                    accentGreen = accentGreen,
                                    accentAmber = accentAmber,
                                    onOpenCustomCurve = {
                                        selectedTab = 0
                                        showSettingsDialog = true
                                    },
                                    onOpenSafetyLimiter = {
                                        selectedTab = 4
                                        showSettingsDialog = true
                                    },
                                    onStateChanged = {
                                        liveTelemetryTick++
                                        mainUiRevision++
                                    }
                                )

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
                            }

                            Column(
                                modifier = Modifier.weight(0.48f),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                QuickTogglesCard(
                                    context = context,
                                    hasOverlayPermission = hasOverlayPermission,
                                    hasMicPermission = hasMicPermission,
                                    cardBg = cardBg,
                                    cardBorder = cardBorder,
                                    textPrimary = textPrimary,
                                    textSecondary = textSecondary,
                                    accentBlue = accentBlue,
                                    accentGreen = accentGreen,
                                    accentAmber = accentAmber,
                                    onRequestPermissions = requestAllPermissions,
                                    onStateChanged = { mainUiRevision++ }
                                )

                                if (HardwareInfo.isHeadUnit()) {
                                    HeadUnitProjectionCard(
                                        context = context,
                                        revisionTick = revisionTick,
                                        cardBg = cardBg,
                                        cardBorder = cardBorder,
                                        textPrimary = textPrimary,
                                        textSecondary = textSecondary,
                                        accentBlue = accentBlue,
                                        accentGreen = accentGreen,
                                        accentAmber = accentAmber,
                                        onStateChanged = { mainUiRevision++ }
                                    )
                                } else {
                                    PhoneScreenCastCard(
                                        context = context,
                                        targetHuIp = targetHuIp,
                                        onTargetHuIpChange = { targetHuIp = it },
                                        isScreenStreaming = isScreenStreaming,
                                        screenStreamStatus = screenStreamStatus,
                                        cardBg = cardBg,
                                        cardBorder = cardBorder,
                                        textPrimary = textPrimary,
                                        textSecondary = textSecondary,
                                        accentBlue = accentBlue,
                                        accentGreen = accentGreen,
                                        accentAmber = accentAmber,
                                        accentRed = accentRed,
                                        createCaptureIntent = { phoneScreenSender.createCaptureIntent() },
                                        onLaunchCapture = { intent -> screenCaptureLauncher.launch(intent) },
                                        onStopStreaming = { phoneScreenSender.stopStreaming() },
                                        onRequirePro = {
                                            selectedTab = 6
                                            showSettingsDialog = true
                                        }
                                    )
                                }

                                CarLocatorCard(
                                    context = context,
                                    cardBg = cardBg,
                                    cardBorder = cardBorder,
                                    textPrimary = textPrimary,
                                    textSecondary = textSecondary,
                                    accentBlue = accentBlue,
                                    accentGreen = accentGreen,
                                    onStateChanged = { mainUiRevision++ }
                                )
                            }
                        }
                    } else {
                        TelemetryAndVolumeCard(
                            context = context,
                            liveTick = liveTelemetryTick,
                            isNight = isNight,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            accentBlue = accentBlue,
                            accentGreen = accentGreen,
                            accentAmber = accentAmber,
                            onOpenCustomCurve = {
                                selectedTab = 0
                                showSettingsDialog = true
                            },
                            onOpenSafetyLimiter = {
                                selectedTab = 4
                                showSettingsDialog = true
                            },
                            onStateChanged = {
                                liveTelemetryTick++
                                mainUiRevision++
                            }
                        )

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

                        QuickTogglesCard(
                            context = context,
                            hasOverlayPermission = hasOverlayPermission,
                            hasMicPermission = hasMicPermission,
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            accentBlue = accentBlue,
                            accentGreen = accentGreen,
                            accentAmber = accentAmber,
                            onRequestPermissions = requestAllPermissions,
                            onStateChanged = { mainUiRevision++ }
                        )

                        if (HardwareInfo.isHeadUnit()) {
                            HeadUnitProjectionCard(
                                context = context,
                                revisionTick = revisionTick,
                                cardBg = cardBg,
                                cardBorder = cardBorder,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentBlue = accentBlue,
                                accentGreen = accentGreen,
                                accentAmber = accentAmber,
                                onStateChanged = { mainUiRevision++ }
                            )
                        } else {
                            PhoneScreenCastCard(
                                context = context,
                                targetHuIp = targetHuIp,
                                onTargetHuIpChange = { targetHuIp = it },
                                isScreenStreaming = isScreenStreaming,
                                screenStreamStatus = screenStreamStatus,
                                cardBg = cardBg,
                                cardBorder = cardBorder,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentBlue = accentBlue,
                                accentGreen = accentGreen,
                                accentAmber = accentAmber,
                                accentRed = accentRed,
                                createCaptureIntent = { phoneScreenSender.createCaptureIntent() },
                                onLaunchCapture = { intent -> screenCaptureLauncher.launch(intent) },
                                onStopStreaming = { phoneScreenSender.stopStreaming() },
                                onRequirePro = {
                                    selectedTab = 6
                                    showSettingsDialog = true
                                }
                            )
                        }

                        CarLocatorCard(
                            context = context,
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            accentBlue = accentBlue,
                            accentGreen = accentGreen,
                            onStateChanged = { mainUiRevision++ }
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                }
            }
        }

        SplashOverlayScreen(
            visible = showSplash,
            context = context,
            onDismiss = { showSplash = false }
        )

        VehicleFirstRunSetupDialog(
            context = context,
            splashVisible = showSplash,
            isNight = isNight,
            onCompleted = {
                vehicleSetupDone = true
                mainUiRevision++
            }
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
                vehicleSetupDone = SettingsStore.vehicleSetupCompleted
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
