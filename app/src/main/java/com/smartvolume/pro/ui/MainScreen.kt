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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.AudioControlMethod
import com.smartvolume.pro.data.BackupManager
import com.smartvolume.pro.data.CarFinderHelper
import com.smartvolume.pro.data.HardwareInfo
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
import com.smartvolume.pro.projection.CarProjectionManager
import com.smartvolume.pro.projection.CarProjectionMode
import com.smartvolume.pro.service.HotspotAccessibilityService
import com.smartvolume.pro.service.MediaNotificationListener
import com.smartvolume.pro.service.SmartDriveService
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

@Composable
fun MainScreen(
    openSettingsRequestId: Int = 0,
    onRequestPermissions: () -> Unit = {},
    onExitApp: () -> Unit = {},
    openSettingsOnLaunch: Boolean = false
) {
    val context = LocalContext.current
    var mainUiRevision by remember { mutableIntStateOf(0) }
    var liveTelemetryTick by remember { mutableIntStateOf(0) }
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

    var hasOverlayPermission by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasMediaNotificationAccess by remember {
        mutableStateOf(
            MediaNotificationListener.isConnected ||
                MediaControlManager.isNotificationListenerEnabled(context)
        )
    }
    var hasWriteSettingsPermission by remember { mutableStateOf(Settings.System.canWrite(context)) }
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
            delay(2350L)
            showSplash = false
        }
    }

    // Живое обновление спидометра, спутников, громкости и погоды в реальном времени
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
                hasOverlayPermission = Settings.canDrawOverlays(context)
                hasMediaNotificationAccess = MediaNotificationListener.isConnected ||
                    MediaControlManager.isNotificationListenerEnabled(context)
                hasWriteSettingsPermission = Settings.System.canWrite(context)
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
        onDispose {
            lifecycleOwner?.lifecycle?.removeObserver(observer)
        }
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

    LaunchedEffect(Unit) {
        delay(350L)
        requestAllPermissions()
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
                // 3D-ВИДЖЕТ ПОГОДЫ И КОНТРОЛЯ ГОЛОЛЁДА (ИНТЕРНЕТ / CAN-ШИНА)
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
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) accentBlue else cardBorder
                                ),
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
                // КАРТОЧКА ПРОЕКЦИИ: ТОЛЬКО ДЛЯ АВТОМАГНИТОЛ (ГУ)
                // На обычных телефонах скрывается, чтобы не занимать место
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
                }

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

        AnimatedVisibility(
            visible = showSplash,
            enter = fadeIn(),
            exit = fadeOut(animationSpec = tween(durationMillis = 320))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF040812),
                                Color(0xFF0B1324),
                                Color(0xFF070D19)
                            )
                        )
                    )
                    .clickable { showSplash = false }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.44f)
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(74.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            Color(0xFF38BDF8).copy(alpha = 0.28f),
                                            Color(0xFF1D4ED8).copy(alpha = 0.12f)
                                        )
                                    )
                                )
                                .border(2.dp, Color(0xFF38BDF8), RoundedCornerShape(22.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.VolumeUp,
                                contentDescription = "Logo",
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(40.dp)
                            )
                        }

                        Spacer(Modifier.height(12.dp))

                        Text(
                            text = "Smart Drive Suite",
                            color = Color.White,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center
                        )

                        Spacer(Modifier.height(4.dp))

                        Text(
                            text = "v. 2.0",
                            color = Color(0xFF38BDF8),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(Modifier.height(6.dp))

                        Text(
                            text = HardwareInfo.getPlatformSummary(context),
                            color = Color(0xFF94A3B8),
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    SplashCar3DScene(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.56f)
                    )
                }
            }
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
            hasMicPermission = hasMicPermission,
            hasAccessibilityService = hasAccessibilityService,
            onRequestAllPermissions = requestAllPermissions,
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

// =========================================================================
// 3D-ВИДЖЕТ ПОГОДЫ И КОНТРОЛЯ ГОЛОЛЁДА
// Интернет (при наличии сети) -> CAN-шина (без интернета) -> Риск гололёда <= +2°C
// =========================================================================
@Composable
private fun Weather3DCard(
    liveTick: Int,
    isNight: Boolean,
    cardBg: Color,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color,
    accentAmber: Color,
    onRefreshClick: () -> Unit
) {
    val hasInternet = if (liveTick >= 0) {
        SettingsStore.hasInternetConnection && SettingsStore.hasInternetWeather
    } else {
        false
    }
    val canTemp = if (liveTick >= 0) SettingsStore.canOutsideTempC else null
    val effectiveTemp: Float? = if (hasInternet) SettingsStore.weatherTempC else canTemp
    val isIceRisk = effectiveTemp != null && effectiveTemp <= 2.0f

    val borderStrokeColor = when {
        isIceRisk -> accentAmber.copy(alpha = 0.72f)
        hasInternet -> accentBlue.copy(alpha = 0.45f)
        else -> cardBorder
    }

    val cardBrush = if (isNight) {
        Brush.linearGradient(
            colors = listOf(
                Color(0xFF0E1B33),
                Color(0xFF132646),
                cardBg
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color(0xFFE0F2FE),
                Color(0xFFF0F9FF),
                cardBg
            )
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        border = BorderStroke(1.2.dp, borderStrokeColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(cardBrush)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Weather3DAnimatedIcon(
                        weatherCode = if (hasInternet) SettingsStore.weatherCode else if (isIceRisk) 71 else 1,
                        isDay = if (hasInternet) SettingsStore.weatherIsDay else !isNight,
                        isIceRisk = isIceRisk
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val tempString = if (effectiveTemp != null) {
                            String.format(Locale.US, "%+.1f°C", effectiveTemp)
                        } else {
                            "--.-°C"
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = tempString,
                                color = if (isIceRisk) accentAmber else textPrimary,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.ExtraBold
                            )

                            val sourceBadge = when {
                                hasInternet -> AppStrings.tr("Онлайн", "Online")
                                canTemp != null -> "CAN-шина"
                                else -> AppStrings.tr("Ожидание", "Standby")
                            }
                            val badgeColor = when {
                                hasInternet -> accentBlue
                                canTemp != null -> accentGreen
                                else -> textSecondary
                            }
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                color = badgeColor.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = sourceBadge,
                                    color = badgeColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }

                        val conditionTitle = when {
                            hasInternet && SettingsStore.weatherConditionText.isNotBlank() ->
                                SettingsStore.weatherConditionText
                            canTemp != null -> AppStrings.tr(
                                "Датчик наружной температуры автомобиля",
                                "Vehicle exterior temperature sensor"
                            )
                            else -> AppStrings.tr(
                                "Нет сети и данных CAN • Включите GPS или Wi-Fi",
                                "No network or CAN data • Enable GPS or Wi-Fi"
                            )
                        }

                        Text(
                            text = conditionTitle,
                            color = textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (hasInternet) {
                            val feelsStr = String.format(Locale.US, "%+.0f°", SettingsStore.weatherFeelsLikeC)
                            Text(
                                text = AppStrings.tr(
                                    "Ощущается $feelsStr • Ветер ${SettingsStore.weatherWindKmh} км/ч",
                                    "Feels like $feelsStr • Wind ${SettingsStore.weatherWindKmh} km/h"
                                ),
                                color = textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                IconButton(onClick = onRefreshClick) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh Weather",
                        tint = accentBlue,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (isIceRisk) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = accentAmber.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, accentAmber.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "❄️ " + SettingsStore.weatherWarningText.ifBlank {
                            AppStrings.tr(
                                "Риск гололёда! Будьте осторожны на поворотах, мостах и эстакадах.",
                                "Black ice risk! Drive carefully on bridges, overpasses and turns."
                            )
                        },
                        color = accentAmber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun Weather3DAnimatedIcon(
    weatherCode: Int,
    isDay: Boolean,
    isIceRisk: Boolean
) {
    val infinite = rememberInfiniteTransition(label = "weather_3d_anim")
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "weather_pulse"
    )
    val dropPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "precip_drop"
    )

    val floatOffset = sin(pulse) * 2.5f
    val isRain = weatherCode in listOf(51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82)
    val isSnow = isIceRisk || weatherCode in listOf(71, 73, 75, 77, 85, 86)
    val isThunder = weatherCode in listOf(95, 96, 99)
    val isCloudy = weatherCode in listOf(2, 3, 45, 48) || isRain || isSnow || isThunder
    val showSunOrMoon = weatherCode in listOf(0, 1, 2)

    Canvas(modifier = Modifier.size(64.dp)) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.48f + floatOffset

        // 3D-свечение фона сферы
        val glowColor = when {
            isSnow -> Color(0xFF38BDF8)
            isThunder -> Color(0xFFA855F7)
            isRain -> Color(0xFF0EA5E9)
            isDay -> Color(0xFFFBBF24)
            else -> Color(0xFF60A5FA)
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glowColor.copy(alpha = 0.34f), Color.Transparent),
                center = Offset(cx, cy),
                radius = w * 0.52f
            ),
            radius = w * 0.52f,
            center = Offset(cx, cy)
        )

        // Объёмное Солнце или Луна
        if (showSunOrMoon) {
            val orbCenter = if (isCloudy) Offset(cx - w * 0.14f, cy - h * 0.12f) else Offset(cx, cy)
            val orbR = if (isCloudy) w * 0.21f else w * 0.27f

            if (isDay) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFEF08A),
                            Color(0xFFFBBF24),
                            Color(0xFFD97706)
                        ),
                        center = Offset(orbCenter.x - orbR * 0.28f, orbCenter.y - orbR * 0.28f),
                        radius = orbR * 1.35f
                    ),
                    radius = orbR,
                    center = orbCenter
                )
            } else {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFF1F5F9),
                            Color(0xFF93C5FD),
                            Color(0xFF3B82F6)
                        ),
                        center = Offset(orbCenter.x - orbR * 0.25f, orbCenter.y - orbR * 0.25f),
                        radius = orbR * 1.3f
                    ),
                    radius = orbR,
                    center = orbCenter
                )
            }
        }

        // Объёмное 3D-облако с бликом и тенью снизу
        if (isCloudy) {
            val cloudY = cy + h * 0.06f
            val cloudBrush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFFFFFFF),
                    Color(0xFFE2E8F0),
                    Color(0xFF94A3B8)
                ),
                startY = cloudY - h * 0.24f,
                endY = cloudY + h * 0.22f
            )

            drawCircle(brush = cloudBrush, radius = w * 0.18f, center = Offset(cx - w * 0.16f, cloudY))
            drawCircle(brush = cloudBrush, radius = w * 0.23f, center = Offset(cx + w * 0.02f, cloudY - h * 0.06f))
            drawCircle(brush = cloudBrush, radius = w * 0.16f, center = Offset(cx + w * 0.20f, cloudY + h * 0.02f))
            drawRoundRect(
                brush = cloudBrush,
                topLeft = Offset(cx - w * 0.30f, cloudY - h * 0.02f),
                size = Size(w * 0.60f, h * 0.20f),
                cornerRadius = CornerRadius(h * 0.10f, h * 0.10f)
            )
        }

        // Анимированные капли дождя
        if (isRain || isThunder) {
            val offsets = listOf(-0.18f, 0f, 0.18f)
            offsets.forEachIndexed { idx, dx ->
                val phase = (dropPhase + idx * 0.33f) % 1f
                val startY = cy + h * 0.22f + phase * (h * 0.18f)
                val x = cx + w * dx
                drawLine(
                    color = Color(0xFF38BDF8).copy(alpha = 1f - phase * 0.7f),
                    start = Offset(x, startY),
                    end = Offset(x - w * 0.04f, startY + h * 0.10f),
                    strokeWidth = 2.4.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }

        // Анимированные снежинки / кристаллы льда
        if (isSnow && !isRain) {
            val offsets = listOf(-0.18f, 0f, 0.18f)
            offsets.forEachIndexed { idx, dx ->
                val phase = (dropPhase + idx * 0.33f) % 1f
                val y = cy + h * 0.22f + phase * (h * 0.20f)
                val x = cx + w * dx + sin((phase * 2.0 * PI).toFloat()) * 2.dp.toPx()
                drawCircle(
                    color = Color(0xFFE0F2FE).copy(alpha = 1f - phase * 0.65f),
                    radius = 2.6.dp.toPx(),
                    center = Offset(x, y)
                )
            }
        }

        // Молния при грозе
        if (isThunder) {
            val bolt = Path().apply {
                moveTo(cx + w * 0.02f, cy + h * 0.14f)
                lineTo(cx - w * 0.06f, cy + h * 0.28f)
                lineTo(cx + w * 0.02f, cy + h * 0.28f)
                lineTo(cx - w * 0.04f, cy + h * 0.43f)
            }
            drawPath(
                path = bolt,
                color = Color(0xFFFBBF24),
                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

@Composable
private fun SplashCar3DScene(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "splash_drive_loop")

    val roadProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "road_progress"
    )

    val skylineProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "skyline_progress"
    )

    val wheelAngleDeg by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 460, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wheel_rotation"
    )

    val suspensionPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 460, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "suspension_bounce"
    )

    val blinkTimeline = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        blinkTimeline.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 2150, easing = FastOutSlowInEasing)
        )
    }

    val t = blinkTimeline.value
    fun gaussianPulse(center: Float, width: Float): Float {
        val d = (t - center) / width
        return exp(-d * d)
    }

    val flash1 = gaussianPulse(center = 0.34f, width = 0.055f) * 0.88f
    val flash2 = gaussianPulse(center = 0.56f, width = 0.068f) * 1.0f
    val blinkIntensity = max(flash1, flash2).coerceIn(0f, 1f)
    val carDriveShift = (t * 26f).coerceIn(0f, 26f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 10f || h <= 10f) return@Canvas

        val horizonY = h * 0.24f
        val roadTopY = h * 0.34f
        val roadBotY = h * 0.86f
        val roadHeight = (roadBotY - roadTopY).coerceAtLeast(20f)

        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF040812),
                    Color(0xFF0B162C),
                    Color(0xFF102240)
                ),
                startY = 0f,
                endY = roadTopY
            ),
            topLeft = Offset.Zero,
            size = Size(w, roadTopY)
        )

        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF38BDF8).copy(alpha = 0.22f + blinkIntensity * 0.12f),
                    Color(0xFF1D4ED8).copy(alpha = 0.08f),
                    Color.Transparent
                ),
                center = Offset(w * 0.62f, horizonY),
                radius = max(w * 0.55f, h * 0.45f)
            ),
            topLeft = Offset.Zero,
            size = Size(w, roadTopY)
        )

        val blockStep = 64.dp.toPx()
        val skylineCount = (w / blockStep).toInt() + 4
        val skylineOffset = skylineProgress * blockStep
        for (i in 0 until skylineCount) {
            val bx = i * blockStep - skylineOffset
            val hFactor = ((i * 37) % 5) * 0.032f + 0.04f
            val bh = h * hFactor
            drawRect(
                color = Color(0xFF0E1B33).copy(alpha = 0.85f),
                topLeft = Offset(bx, horizonY - bh),
                size = Size(blockStep * 0.82f, bh + (roadTopY - horizonY))
            )
            if (i % 2 == 0) {
                drawCircle(
                    color = Color(0xFF38BDF8).copy(alpha = 0.45f),
                    radius = 1.6.dp.toPx(),
                    center = Offset(bx + blockStep * 0.4f, horizonY - bh + 5.dp.toPx())
                )
            }
        }

        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    Color(0xFF38BDF8).copy(alpha = 0.45f),
                    Color(0xFF7DD3FC).copy(alpha = 0.85f),
                    Color(0xFF38BDF8).copy(alpha = 0.45f),
                    Color.Transparent
                )
            ),
            start = Offset(0f, horizonY),
            end = Offset(w, horizonY),
            strokeWidth = 1.5.dp.toPx()
        )

        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF0B1324),
                    Color(0xFF14213B),
                    Color(0xFF0D172B),
                    Color(0xFF080E1B)
                ),
                startY = roadTopY,
                endY = roadBotY
            ),
            topLeft = Offset(0f, roadTopY),
            size = Size(w, roadHeight)
        )

        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF0A1120),
                    Color(0xFF050811)
                ),
                startY = roadBotY,
                endY = h
            ),
            topLeft = Offset(0f, roadBotY),
            size = Size(w, h - roadBotY)
        )

        val guardrailY = roadTopY - 6.dp.toPx()
        drawLine(
            color = Color(0xFF38BDF8).copy(alpha = 0.55f),
            start = Offset(0f, guardrailY),
            end = Offset(w, guardrailY),
            strokeWidth = 2.dp.toPx()
        )
        drawLine(
            color = Color(0xFF1E293B),
            start = Offset(0f, roadTopY),
            end = Offset(w, roadTopY),
            strokeWidth = 2.dp.toPx()
        )

        val postPeriod = 115.dp.toPx()
        val postCount = (w / postPeriod).toInt() + 3
        val postShift = roadProgress * postPeriod
        for (i in 0 until postCount) {
            val px = i * postPeriod - postShift
            drawLine(
                color = Color(0xFF475569),
                start = Offset(px, guardrailY),
                end = Offset(px, roadTopY),
                strokeWidth = 2.dp.toPx()
            )
            if (i % 2 == 0) {
                val poleTopY = roadTopY - h * 0.20f
                drawLine(
                    color = Color(0xFF334155).copy(alpha = 0.75f),
                    start = Offset(px, roadTopY),
                    end = Offset(px, poleTopY),
                    strokeWidth = 2.dp.toPx()
                )
                drawCircle(
                    color = Color(0xFFBAE6FD).copy(alpha = 0.85f),
                    radius = 2.5.dp.toPx(),
                    center = Offset(px + 6.dp.toPx(), poleTopY)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF38BDF8).copy(alpha = 0.16f),
                            Color.Transparent
                        ),
                        center = Offset(px + 6.dp.toPx(), roadTopY + roadHeight * 0.25f),
                        radius = 36.dp.toPx()
                    ),
                    radius = 36.dp.toPx(),
                    center = Offset(px + 6.dp.toPx(), roadTopY + roadHeight * 0.25f)
                )
            }
        }

        val laneDividerY = roadTopY + roadHeight * 0.44f
        val dashPeriod = 92.dp.toPx()
        val dashLength = 46.dp.toPx()
        val dashCount = (w / dashPeriod).toInt() + 3
        val dashShift = roadProgress * dashPeriod

        for (i in 0 until dashCount) {
            val dx1 = i * dashPeriod - dashShift
            val dx2 = dx1 + dashLength
            drawLine(
                color = Color(0xFF7DD3FC).copy(alpha = 0.72f),
                start = Offset(dx1, laneDividerY),
                end = Offset(dx2, laneDividerY),
                strokeWidth = 3.5.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        val streakY1 = roadTopY + roadHeight * 0.22f
        val streakY2 = roadTopY + roadHeight * 0.78f
        val streakPeriod = 150.dp.toPx()
        val streakShift = ((roadProgress * 1.35f) % 1f) * streakPeriod
        val streakCount = (w / streakPeriod).toInt() + 3
        for (i in 0 until streakCount) {
            val sx = i * streakPeriod - streakShift
            drawLine(
                color = Color(0xFF38BDF8).copy(alpha = 0.20f),
                start = Offset(sx, streakY1),
                end = Offset(sx + 28.dp.toPx(), streakY1),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFF38BDF8).copy(alpha = 0.24f),
                start = Offset(sx + 55.dp.toPx(), streakY2),
                end = Offset(sx + 34.dp.toPx(), streakY2),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFF38BDF8).copy(alpha = 0.45f),
                    Color(0xFF34D399).copy(alpha = 0.90f),
                    Color(0xFF38BDF8).copy(alpha = 0.45f)
                )
            ),
            start = Offset(0f, roadBotY),
            end = Offset(w, roadBotY),
            strokeWidth = 2.5.dp.toPx()
        )
        val reflectorPeriod = 76.dp.toPx()
        val reflectorShift = roadProgress * reflectorPeriod
        val reflectorCount = (w / reflectorPeriod).toInt() + 4
        for (i in 0 until reflectorCount) {
            val rx = i * reflectorPeriod - reflectorShift
            drawRoundRect(
                color = Color(0xFF38BDF8).copy(alpha = 0.55f),
                topLeft = Offset(rx, roadBotY + 5.dp.toPx()),
                size = Size(14.dp.toPx(), 3.dp.toPx()),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            )
        }

        val u = min(w * 0.34f, roadHeight * 0.88f)
        val bounceY = sin(suspensionPhase) * (1.8.dp.toPx())
        val cx = w * 0.41f + carDriveShift * 0.45f
        val cy = roadTopY + roadHeight * 0.54f + bounceY

        fun pt(dx: Float, dy: Float): Offset = Offset(cx + dx * u, cy + dy * u)

        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF38BDF8).copy(alpha = 0.38f + blinkIntensity * 0.24f),
                    Color(0xFF0EA5E9).copy(alpha = 0.14f),
                    Color.Transparent
                ),
                center = pt(0.05f, 0.28f),
                radius = 1.28f * u
            ),
            topLeft = pt(-1.22f, 0.08f),
            size = Size(2.54f * u, 0.42f * u)
        )
        drawOval(
            color = Color(0xFF020617).copy(alpha = 0.90f),
            topLeft = pt(-1.08f, 0.14f),
            size = Size(2.22f * u, 0.25f * u)
        )

        drawPerspectiveWheel(
            center = pt(0.98f, 0.19f),
            rx = 0.10f * u,
            ry = 0.15f * u,
            wheelAngleDeg = wheelAngleDeg,
            isNearSide = false
        )

        val bodyPath = Path().apply {
            moveTo(pt(-1.04f, 0.17f).x, pt(-1.04f, 0.17f).y)
            lineTo(pt(-1.08f, -0.04f).x, pt(-1.08f, -0.04f).y)
            cubicTo(
                pt(-0.98f, -0.14f).x, pt(-0.98f, -0.14f).y,
                pt(-0.84f, -0.36f).x, pt(-0.84f, -0.36f).y,
                pt(-0.68f, -0.43f).x, pt(-0.68f, -0.43f).y
            )
            cubicTo(
                pt(-0.42f, -0.47f).x, pt(-0.42f, -0.47f).y,
                pt(0.06f, -0.46f).x, pt(0.06f, -0.46f).y,
                pt(0.32f, -0.40f).x, pt(0.32f, -0.40f).y
            )
            lineTo(pt(0.75f, -0.13f).x, pt(0.75f, -0.13f).y)
            cubicTo(
                pt(0.95f, -0.10f).x, pt(0.95f, -0.10f).y,
                pt(1.08f, -0.07f).x, pt(1.08f, -0.07f).y,
                pt(1.13f, -0.01f).x, pt(1.13f, -0.01f).y
            )
            lineTo(pt(1.11f, 0.18f).x, pt(1.11f, 0.18f).y)
            lineTo(pt(0.84f, 0.26f).x, pt(0.84f, 0.26f).y)
            lineTo(pt(0.45f, 0.25f).x, pt(0.45f, 0.25f).y)
            lineTo(pt(-0.95f, 0.19f).x, pt(-0.95f, 0.19f).y)
            close()
        }

        drawPath(
            path = bodyPath,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF0F294A),
                    Color(0xFF1D4ED8),
                    Color(0xFF0EA5E9),
                    Color(0xFF0B1730)
                ),
                start = pt(-1.05f, -0.45f),
                end = pt(1.10f, 0.26f)
            )
        )

        val hoodAndRoofHighlight = Path().apply {
            moveTo(pt(-0.66f, -0.42f).x, pt(-0.66f, -0.42f).y)
            cubicTo(
                pt(-0.35f, -0.46f).x, pt(-0.35f, -0.46f).y,
                pt(0.05f, -0.45f).x, pt(0.05f, -0.45f).y,
                pt(0.30f, -0.39f).x, pt(0.30f, -0.39f).y
            )
            lineTo(pt(0.73f, -0.13f).x, pt(0.73f, -0.13f).y)
            lineTo(pt(1.11f, -0.02f).x, pt(1.11f, -0.02f).y)
            lineTo(pt(0.66f, 0.04f).x, pt(0.66f, 0.04f).y)
            lineTo(pt(0.20f, -0.14f).x, pt(0.20f, -0.14f).y)
            lineTo(pt(-0.18f, -0.41f).x, pt(-0.18f, -0.41f).y)
            close()
        }
        drawPath(
            path = hoodAndRoofHighlight,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF7DD3FC).copy(alpha = 0.55f),
                    Color(0xFF38BDF8).copy(alpha = 0.25f),
                    Color.Transparent
                ),
                start = pt(-0.40f, -0.45f),
                end = pt(1.05f, 0.04f)
            )
        )

        val windshieldPath = Path().apply {
            moveTo(pt(-0.14f, -0.40f).x, pt(-0.14f, -0.40f).y)
            lineTo(pt(0.29f, -0.38f).x, pt(0.29f, -0.38f).y)
            lineTo(pt(0.70f, -0.13f).x, pt(0.70f, -0.13f).y)
            lineTo(pt(0.22f, -0.15f).x, pt(0.22f, -0.15f).y)
            close()
        }
        drawPath(
            path = windshieldPath,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF060B16),
                    Color(0xFF0F2544),
                    Color(0xFF1E3A5F)
                ),
                start = pt(-0.10f, -0.40f),
                end = pt(0.68f, -0.13f)
            )
        )
        val glassReflection = Path().apply {
            moveTo(pt(0.02f, -0.39f).x, pt(0.02f, -0.39f).y)
            lineTo(pt(0.14f, -0.39f).x, pt(0.14f, -0.39f).y)
            lineTo(pt(0.42f, -0.14f).x, pt(0.42f, -0.14f).y)
            lineTo(pt(0.29f, -0.14f).x, pt(0.29f, -0.14f).y)
            close()
        }
        drawPath(
            path = glassReflection,
            color = Color.White.copy(alpha = 0.18f)
        )

        val sideWindowPath = Path().apply {
            moveTo(pt(-0.66f, -0.38f).x, pt(-0.66f, -0.38f).y)
            lineTo(pt(-0.22f, -0.40f).x, pt(-0.22f, -0.40f).y)
            lineTo(pt(0.12f, -0.15f).x, pt(0.12f, -0.15f).y)
            lineTo(pt(-0.82f, -0.11f).x, pt(-0.82f, -0.11f).y)
            close()
        }
        drawPath(
            path = sideWindowPath,
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF050A14), Color(0xFF0E223D)),
                startY = pt(-0.40f, -0.40f).y,
                endY = pt(-0.11f, -0.11f).y
            )
        )
        drawLine(
            color = Color(0xFF070D19),
            start = pt(-0.44f, -0.39f),
            end = pt(-0.41f, -0.13f),
            strokeWidth = 3.5.dp.toPx()
        )

        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFF38BDF8).copy(alpha = 0.35f),
                    Color(0xFF7DD3FC).copy(alpha = 0.90f),
                    Color(0xFF38BDF8).copy(alpha = 0.45f)
                )
            ),
            start = pt(-0.98f, -0.05f),
            end = pt(0.55f, 0.04f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )

        drawLine(
            color = Color(0xFFF87171),
            start = pt(-1.05f, -0.05f),
            end = pt(-0.94f, -0.08f),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round
        )

        drawRoundRect(
            color = Color(0xFF1E40AF),
            topLeft = pt(0.06f, -0.18f),
            size = Size(0.13f * u, 0.075f * u),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        )
        drawLine(
            color = Color(0xFFFBBF24),
            start = pt(0.08f, -0.145f),
            end = pt(0.17f, -0.145f),
            strokeWidth = 1.8.dp.toPx(),
            cap = StrokeCap.Round
        )

        val grillePath = Path().apply {
            moveTo(pt(0.76f, 0.05f).x, pt(0.76f, 0.05f).y)
            lineTo(pt(1.03f, 0.00f).x, pt(1.03f, 0.00f).y)
            lineTo(pt(1.00f, 0.16f).x, pt(1.00f, 0.16f).y)
            lineTo(pt(0.78f, 0.20f).x, pt(0.78f, 0.20f).y)
            close()
        }
        drawPath(
            path = grillePath,
            color = Color(0xFF050914)
        )
        drawPath(
            path = grillePath,
            color = Color(0xFF38BDF8).copy(alpha = 0.70f),
            style = Stroke(width = 1.6.dp.toPx(), join = StrokeJoin.Round)
        )

        drawPath(
            path = bodyPath,
            color = Color(0xFF38BDF8).copy(alpha = 0.55f),
            style = Stroke(width = 1.4.dp.toPx(), join = StrokeJoin.Round)
        )

        drawPerspectiveWheel(
            center = pt(-0.72f, 0.17f),
            rx = 0.15f * u,
            ry = 0.18f * u,
            wheelAngleDeg = wheelAngleDeg,
            isNearSide = true
        )
        drawPerspectiveWheel(
            center = pt(0.17f, 0.21f),
            rx = 0.175f * u,
            ry = 0.205f * u,
            wheelAngleDeg = wheelAngleDeg,
            isNearSide = true
        )

        val leftHeadlightCenter = pt(0.65f, 0.05f)
        val rightHeadlightCenter = pt(1.07f, -0.02f)

        val beamAlpha = 0.16f + blinkIntensity * 0.58f
        val beamReach = (1.35f + blinkIntensity * 1.15f) * u

        val leftBeamPath = Path().apply {
            moveTo(leftHeadlightCenter.x, leftHeadlightCenter.y - 0.015f * u)
            lineTo(leftHeadlightCenter.x + beamReach * 1.15f, leftHeadlightCenter.y + 0.08f * u)
            lineTo(leftHeadlightCenter.x + beamReach * 0.95f, leftHeadlightCenter.y + 0.34f * u)
            lineTo(leftHeadlightCenter.x - 0.02f * u, leftHeadlightCenter.y + 0.03f * u)
            close()
        }
        drawPath(
            path = leftBeamPath,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFFE0F2FE).copy(alpha = beamAlpha),
                    Color(0xFF38BDF8).copy(alpha = beamAlpha * 0.45f),
                    Color.Transparent
                ),
                start = leftHeadlightCenter,
                end = Offset(
                    leftHeadlightCenter.x + beamReach * 1.05f,
                    leftHeadlightCenter.y + 0.22f * u
                )
            )
        )

        val rightBeamPath = Path().apply {
            moveTo(rightHeadlightCenter.x, rightHeadlightCenter.y - 0.015f * u)
            lineTo(rightHeadlightCenter.x + beamReach * 1.25f, rightHeadlightCenter.y + 0.04f * u)
            lineTo(rightHeadlightCenter.x + beamReach * 1.05f, rightHeadlightCenter.y + 0.28f * u)
            lineTo(rightHeadlightCenter.x, rightHeadlightCenter.y + 0.02f * u)
            close()
        }
        drawPath(
            path = rightBeamPath,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFFE0F2FE).copy(alpha = beamAlpha * 0.95f),
                    Color(0xFF38BDF8).copy(alpha = beamAlpha * 0.42f),
                    Color.Transparent
                ),
                start = rightHeadlightCenter,
                end = Offset(
                    rightHeadlightCenter.x + beamReach * 1.15f,
                    rightHeadlightCenter.y + 0.16f * u
                )
            )
        )

        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF7DD3FC).copy(alpha = 0.14f + blinkIntensity * 0.32f),
                    Color(0xFF38BDF8).copy(alpha = 0.06f + blinkIntensity * 0.14f),
                    Color.Transparent
                ),
                center = pt(1.58f, 0.22f),
                radius = 0.85f * u
            ),
            topLeft = pt(0.85f, 0.08f),
            size = Size(1.45f * u, 0.28f * u)
        )

        val leftHeadlightPath = Path().apply {
            moveTo(pt(0.55f, 0.05f).x, pt(0.55f, 0.05f).y)
            lineTo(pt(0.74f, 0.03f).x, pt(0.74f, 0.03f).y)
            lineTo(pt(0.72f, 0.08f).x, pt(0.72f, 0.08f).y)
            lineTo(pt(0.57f, 0.08f).x, pt(0.57f, 0.08f).y)
            close()
        }
        val rightHeadlightPath = Path().apply {
            moveTo(pt(1.03f, -0.01f).x, pt(1.03f, -0.01f).y)
            lineTo(pt(1.12f, -0.04f).x, pt(1.12f, -0.04f).y)
            lineTo(pt(1.11f, 0.01f).x, pt(1.11f, 0.01f).y)
            lineTo(pt(1.03f, 0.03f).x, pt(1.03f, 0.03f).y)
            close()
        }

        val lampCoreColor = if (blinkIntensity > 0.15f) Color.White else Color(0xFFBAE6FD)
        drawPath(path = leftHeadlightPath, color = lampCoreColor)
        drawPath(path = rightHeadlightPath, color = lampCoreColor)

        if (blinkIntensity > 0.03f) {
            listOf(leftHeadlightCenter to 1.0f, rightHeadlightCenter to 0.88f).forEach { (lampPos, scale) ->
                val haloRadius = (0.16f + blinkIntensity * 0.24f) * u * scale
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.95f * blinkIntensity),
                            Color(0xFF7DD3FC).copy(alpha = 0.65f * blinkIntensity),
                            Color(0xFF38BDF8).copy(alpha = 0.22f * blinkIntensity),
                            Color.Transparent
                        ),
                        center = lampPos,
                        radius = haloRadius
                    ),
                    radius = haloRadius,
                    center = lampPos
                )

                val flareHalfW = (0.32f + blinkIntensity * 0.48f) * u * scale
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFF7DD3FC).copy(alpha = 0.85f * blinkIntensity),
                            Color.White.copy(alpha = 0.98f * blinkIntensity),
                            Color(0xFF7DD3FC).copy(alpha = 0.85f * blinkIntensity),
                            Color.Transparent
                        ),
                        startX = lampPos.x - flareHalfW,
                        endX = lampPos.x + flareHalfW
                    ),
                    start = Offset(lampPos.x - flareHalfW, lampPos.y),
                    end = Offset(lampPos.x + flareHalfW, lampPos.y),
                    strokeWidth = (2.5f + blinkIntensity * 3.5f).dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

private fun DrawScope.drawPerspectiveWheel(
    center: Offset,
    rx: Float,
    ry: Float,
    wheelAngleDeg: Float,
    isNearSide: Boolean
) {
    drawOval(
        color = Color(0xFF050811),
        topLeft = Offset(center.x - rx, center.y - ry),
        size = Size(rx * 2f, ry * 2f)
    )
    drawOval(
        color = Color(0xFF1E293B),
        topLeft = Offset(center.x - rx, center.y - ry),
        size = Size(rx * 2f, ry * 2f),
        style = Stroke(width = 2.dp.toPx())
    )

    if (!isNearSide) return

    val rimRx = rx * 0.66f
    val rimRy = ry * 0.66f
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF334155), Color(0xFF0F172A)),
            center = center,
            radius = max(rimRx, rimRy)
        ),
        topLeft = Offset(center.x - rimRx, center.y - rimRy),
        size = Size(rimRx * 2f, rimRy * 2f)
    )
    drawOval(
        color = Color(0xFF38BDF8).copy(alpha = 0.75f),
        topLeft = Offset(center.x - rimRx, center.y - rimRy),
        size = Size(rimRx * 2f, rimRy * 2f),
        style = Stroke(width = 1.5.dp.toPx())
    )

    drawArc(
        color = Color(0xFFFBBF24).copy(alpha = 0.85f),
        startAngle = 195f,
        sweepAngle = 55f,
        useCenter = false,
        topLeft = Offset(center.x - rimRx * 0.78f, center.y - rimRy * 0.78f),
        size = Size(rimRx * 1.56f, rimRy * 1.56f),
        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
    )

    val radBase = (wheelAngleDeg * PI / 180.0).toFloat()
    for (i in 0 until 5) {
        val angle = radBase + (i * (2.0 * PI / 5.0)).toFloat()
        val endX = center.x + cos(angle) * rimRx * 0.92f
        val endY = center.y + sin(angle) * rimRy * 0.92f
        drawLine(
            color = Color(0xFFCBD5E1),
            start = center,
            end = Offset(endX, endY),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
    }

    drawCircle(
        color = Color(0xFF38BDF8),
        radius = rx * 0.16f,
        center = center
    )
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
    hasMicPermission: Boolean,
    hasAccessibilityService: Boolean,
    onRequestAllPermissions: () -> Unit,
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
                SettingsStore.resolveIsNight(context)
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
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            if (!isPro && selectedTab != 6) {
                                OutlinedButton(
                                    onClick = {
                                        freeNoticeMessage = ""
                                        onSelectTab(6)
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("PRO / ID", color = accentAmber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
                        // ==========================================
                        // 0. ЗВУК
                        // ==========================================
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

                        // ==========================================
                        // 1. ГОЛОС
                        // ==========================================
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
                                                .background(
                                                    if (micLevelTick > 0.8f) accentAmber else accentGreen
                                                )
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
                                    Unit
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

                        // ==========================================
                        // 2. ОКНО УПРАВЛЕНИЯ
                        // ==========================================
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

                        // ==========================================
                        // 3. АВТО И WI-FI
                        // ==========================================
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
                                    Unit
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

                        // ==========================================
                        // 4. БЕЗОПАСНОСТЬ
                        // ==========================================
                        4 -> {
                            OutlinedButton(
                                onClick = {
                                    CarFinderHelper.findMyCar(context)
                                    Unit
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
                                    onClick = {
                                        ProDriveFeaturesManager.exportBlackBoxIncident(context)
                                    },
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
                                val recordsVersion = SettingsStore.inspectorRecordsVersion
                                val isRecNow = SettingsStore.isInspectorRecordingNow
                                val playingPath = SettingsStore.playingInspectorRecordPath

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            if (SettingsStore.isInspectorRecordingNow) {
                                                ProDriveFeaturesManager.stopInspectorRecording()
                                            } else {
                                                if (!SettingsStore.inspectorRecorderEnabled) {
                                                    SettingsStore.inspectorRecorderEnabled = true
                                                    SettingsStore.save(context)
                                                }
                                                ProDriveFeaturesManager.startInspectorRecording(context)
                                            }
                                            dialogUiRevision++
                                        },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = if (isRecNow) {
                                                AppStrings.tr("⏹ Остановить запись", "⏹ Stop Recording")
                                            } else {
                                                AppStrings.tr("⏺ Начать запись", "⏺ Start Recording")
                                            },
                                            color = if (isRecNow) accentAmber else accentBlue,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            ProDriveFeaturesManager.openInspectorRecordsFolder(context)
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.FolderOpen,
                                            contentDescription = "Records Folder",
                                            tint = accentBlue,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = AppStrings.tr("Папка", "Folder"),
                                            color = accentBlue,
                                            fontSize = 12.sp
                                        )
                                    }
                                }

                                if (isRecNow) {
                                    Text(
                                        text = AppStrings.tr(
                                            "● Идёт запись в Music/SmartDriveSuite/Records...",
                                            "● Recording to Music/SmartDriveSuite/Records..."
                                        ),
                                        color = accentAmber,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                val recentRecords = remember(recordsVersion, isRecNow, dialogUiRevision) {
                                    ProDriveFeaturesManager.getLastInspectorRecordings(context, limit = 5)
                                }

                                if (recentRecords.isNotEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = cardBorder.copy(alpha = 0.22f),
                                        border = BorderStroke(1.dp, cardBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = AppStrings.tr(
                                                    "Сохранённые записи (${recentRecords.size}):",
                                                    "Saved recordings (${recentRecords.size}):"
                                                ),
                                                color = textPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )

                                            recentRecords.forEach { rec ->
                                                val isPlayingThis = playingPath == rec.file.absolutePath
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Column(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .padding(end = 6.dp)
                                                    ) {
                                                        Text(
                                                            text = rec.file.name,
                                                            color = if (isPlayingThis) accentGreen else textPrimary,
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = "${rec.displayDateTime} • ${rec.sizeKb} КБ",
                                                            color = textSecondary,
                                                            fontSize = 10.sp
                                                        )
                                                    }

                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                    ) {
                                                        IconButton(
                                                            onClick = {
                                                                ProDriveFeaturesManager.togglePlayInspectorRecording(context, rec.file)
                                                                dialogUiRevision++
                                                            },
                                                            modifier = Modifier.size(32.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = if (isPlayingThis) Icons.Default.Stop else Icons.Default.PlayArrow,
                                                                contentDescription = "Play/Stop",
                                                                tint = if (isPlayingThis) accentAmber else accentBlue,
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                        }

                                                        IconButton(
                                                            onClick = {
                                                                ProDriveFeaturesManager.shareInspectorRecording(context, rec.file)
                                                            },
                                                            modifier = Modifier.size(32.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.Share,
                                                                contentDescription = "Share",
                                                                tint = textSecondary,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                        }

                                                        IconButton(
                                                            onClick = {
                                                                ProDriveFeaturesManager.deleteInspectorRecording(context, rec.file)
                                                                dialogUiRevision++
                                                            },
                                                            modifier = Modifier.size(32.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.Delete,
                                                                contentDescription = "Delete",
                                                                tint = Color(0xFFF87171),
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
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

                        // ==========================================
                        // 5. СИСТЕМА И БЭКАП
                        // ==========================================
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
                                    ThemeScheduleMode.BY_SUN to AppStrings.tr("По солнцу", "By Sun"),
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
                                        Unit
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

                        // ==========================================
                        // 6. PRO / ID
                        // ==========================================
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

                        // ==========================================
                        // 7. ЛОГ
                        // ==========================================
                        7 -> {
                            val logItems = AppLog.entries
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(AppLog.exportText()))
                                    },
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

@Composable
private fun ProSectionDivider(accentAmber: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.5.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, accentAmber.copy(alpha = 0.75f))
                    )
                )
        )
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = accentAmber.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, accentAmber.copy(alpha = 0.7f)),
            modifier = Modifier.padding(horizontal = 10.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = accentAmber,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = "PRO",
                    color = accentAmber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp
                )
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.5.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(accentAmber.copy(alpha = 0.75f), Color.Transparent)
                    )
                )
        )
    }
}

@Composable
private fun ProSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    isPro: Boolean,
    textPrimary: Color,
    textSecondary: Color,
    accentAmber: Color,
    onToggleAttempt: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggleAttempt(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!isPro) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "PRO",
                        tint = accentAmber,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Text(
                    text = title,
                    color = textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = subtitle,
                color = textSecondary,
                fontSize = 11.sp
            )
        }
        Switch(
            checked = if (isPro) checked else false,
            onCheckedChange = { desired -> onToggleAttempt(desired) }
        )
    }
}

@Composable
private fun InteractiveSpeedCurveEditor(
    context: Context,
    isPro: Boolean,
    onProBlocked: () -> Unit,
    onCurveModified: () -> Unit,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color
) {
    var selectedNode by remember { mutableIntStateOf(1) }

    val maxSpeedAxis = 160f
    val maxBoostAxis = 16f

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cardBorder.copy(alpha = 0.22f),
        border = BorderStroke(1.dp, cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = AppStrings.tr("Свой график: Скорость → Громкость", "Custom Curve: Speed → Volume"),
                    color = textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isPro) {
                        AppStrings.tr("Тяните точки 1–3", "Drag points 1–3")
                    } else {
                        AppStrings.tr("Редактирование в PRO", "Edit in PRO")
                    },
                    color = textSecondary,
                    fontSize = 11.sp
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val pointsSummary = listOf(
                    Triple(1, SettingsStore.speedThreshold1, SettingsStore.speedBoost1),
                    Triple(2, SettingsStore.speedThreshold2, SettingsStore.speedBoost2),
                    Triple(3, SettingsStore.speedThreshold3, SettingsStore.speedBoost3)
                )
                pointsSummary.forEach { (idx, spd, bst) ->
                    val active = selectedNode == idx
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (active) accentBlue.copy(alpha = 0.22f) else cardBorder.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, if (active) accentBlue else cardBorder),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { selectedNode = idx }
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = AppStrings.tr("Точка $idx", "Pt $idx"),
                                color = if (active) accentBlue else textSecondary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "$spd км/ч → +$bst",
                                color = textPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF070D19).copy(alpha = 0.65f))
                    .padding(12.dp)
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(isPro) {
                            detectTapGestures { offset ->
                                if (!isPro) {
                                    onProBlocked()
                                    return@detectTapGestures
                                }
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val pts = listOf(
                                    1 to Offset((SettingsStore.speedThreshold1 / maxSpeedAxis) * w, h - (SettingsStore.speedBoost1 / maxBoostAxis) * h),
                                    2 to Offset((SettingsStore.speedThreshold2 / maxSpeedAxis) * w, h - (SettingsStore.speedBoost2 / maxBoostAxis) * h),
                                    3 to Offset((SettingsStore.speedThreshold3 / maxSpeedAxis) * w, h - (SettingsStore.speedBoost3 / maxBoostAxis) * h)
                                )
                                val nearest = pts.minByOrNull { hypot(it.second.x - offset.x, it.second.y - offset.y) }
                                if (nearest != null) {
                                    selectedNode = nearest.first
                                }
                            }
                        }
                        .pointerInput(isPro) {
                            var draggedIdx = 1
                            detectDragGestures(
                                onDragStart = { startOffset ->
                                    if (!isPro) {
                                        onProBlocked()
                                        return@detectDragGestures
                                    }
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val pts = listOf(
                                        1 to Offset((SettingsStore.speedThreshold1 / maxSpeedAxis) * w, h - (SettingsStore.speedBoost1 / maxBoostAxis) * h),
                                        2 to Offset((SettingsStore.speedThreshold2 / maxSpeedAxis) * w, h - (SettingsStore.speedBoost2 / maxBoostAxis) * h),
                                        3 to Offset((SettingsStore.speedThreshold3 / maxSpeedAxis) * w, h - (SettingsStore.speedBoost3 / maxBoostAxis) * h)
                                    )
                                    draggedIdx = pts.minByOrNull {
                                        hypot(it.second.x - startOffset.x, it.second.y - startOffset.y)
                                    }?.first ?: 1
                                    selectedNode = draggedIdx
                                },
                                onDrag = { change, _ ->
                                    if (!isPro) return@detectDragGestures
                                    change.consume()
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val pos = change.position
                                    val rawSpeed = ((pos.x / w) * maxSpeedAxis).roundToInt()
                                    val rawBoost = (((h - pos.y) / h) * maxBoostAxis).roundToInt()

                                    when (draggedIdx) {
                                        1 -> {
                                            SettingsStore.speedThreshold1 = rawSpeed.coerceIn(15, SettingsStore.speedThreshold2 - 10)
                                            SettingsStore.speedBoost1 = rawBoost.coerceIn(0, 14)
                                        }
                                        2 -> {
                                            SettingsStore.speedThreshold2 = rawSpeed.coerceIn(SettingsStore.speedThreshold1 + 10, SettingsStore.speedThreshold3 - 10)
                                            SettingsStore.speedBoost2 = rawBoost.coerceIn(0, 15)
                                        }
                                        3 -> {
                                            SettingsStore.speedThreshold3 = rawSpeed.coerceIn(SettingsStore.speedThreshold2 + 10, 160)
                                            SettingsStore.speedBoost3 = rawBoost.coerceIn(0, 16)
                                        }
                                    }
                                    SettingsStore.activePreset = PresetMode.CUSTOM
                                    SettingsStore.save(context)
                                    onCurveModified()
                                }
                            )
                        }
                ) {
                    val w = size.width
                    val h = size.height

                    for (i in 0..4) {
                        val y = h * (i / 4f)
                        drawLine(
                            color = Color.White.copy(alpha = 0.12f),
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 1.dp.toPx()
                        )
                        val x = w * (i / 4f)
                        drawLine(
                            color = Color.White.copy(alpha = 0.12f),
                            start = Offset(x, 0f),
                            end = Offset(x, h),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    val p0 = Offset(0f, h)
                    val p1 = Offset(
                        (SettingsStore.speedThreshold1 / maxSpeedAxis) * w,
                        h - (SettingsStore.speedBoost1 / maxBoostAxis) * h
                    )
                    val p2 = Offset(
                        (SettingsStore.speedThreshold2 / maxSpeedAxis) * w,
                        h - (SettingsStore.speedBoost2 / maxBoostAxis) * h
                    )
                    val p3 = Offset(
                        (SettingsStore.speedThreshold3 / maxSpeedAxis) * w,
                        h - (SettingsStore.speedBoost3 / maxBoostAxis) * h
                    )
                    val pEnd = Offset(w, p3.y)

                    val fillPath = Path().apply {
                        moveTo(p0.x, h)
                        lineTo(p0.x, p0.y)
                        lineTo(p1.x, p1.y)
                        lineTo(p2.x, p2.y)
                        lineTo(p3.x, p3.y)
                        lineTo(pEnd.x, pEnd.y)
                        lineTo(pEnd.x, h)
                        close()
                    }
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                accentBlue.copy(alpha = 0.35f),
                                accentBlue.copy(alpha = 0.02f)
                            )
                        )
                    )

                    val linePath = Path().apply {
                        moveTo(p0.x, p0.y)
                        lineTo(p1.x, p1.y)
                        lineTo(p2.x, p2.y)
                        lineTo(p3.x, p3.y)
                        lineTo(pEnd.x, pEnd.y)
                    }
                    drawPath(
                        path = linePath,
                        color = accentBlue,
                        style = Stroke(
                            width = 3.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )

                    val curX = ((SettingsStore.currentSpeedKmh.toFloat().coerceIn(0f, maxSpeedAxis)) / maxSpeedAxis) * w
                    drawLine(
                        color = accentGreen.copy(alpha = 0.75f),
                        start = Offset(curX, 0f),
                        end = Offset(curX, h),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    )

                    listOf(1 to p1, 2 to p2, 3 to p3).forEach { (idx, pt) ->
                        val isSel = selectedNode == idx
                        drawCircle(
                            color = if (isSel) accentGreen else accentBlue,
                            radius = if (isSel) 10.dp.toPx() else 7.dp.toPx(),
                            center = pt
                        )
                        drawCircle(
                            color = Color.White,
                            radius = if (isSel) 4.dp.toPx() else 3.dp.toPx(),
                            center = pt
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = AppStrings.tr("Скорость:", "Speed:"),
                        color = textSecondary,
                        fontSize = 11.sp
                    )
                    SmallStepChip("−5") {
                        if (!isPro) {
                            onProBlocked()
                        } else {
                            adjustSelectedPoint(context, selectedNode, -5, 0)
                            onCurveModified()
                        }
                    }
                    SmallStepChip("+5") {
                        if (!isPro) {
                            onProBlocked()
                        } else {
                            adjustSelectedPoint(context, selectedNode, 5, 0)
                            onCurveModified()
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = AppStrings.tr("Громк.:", "Boost:"),
                        color = textSecondary,
                        fontSize = 11.sp
                    )
                    SmallStepChip("−1") {
                        if (!isPro) {
                            onProBlocked()
                        } else {
                            adjustSelectedPoint(context, selectedNode, 0, -1)
                            onCurveModified()
                        }
                    }
                    SmallStepChip("+1") {
                        if (!isPro) {
                            onProBlocked()
                        } else {
                            adjustSelectedPoint(context, selectedNode, 0, 1)
                            onCurveModified()
                        }
                    }
                }
            }
        }
    }
}

private fun adjustSelectedPoint(
    context: Context,
    nodeIdx: Int,
    deltaSpeed: Int,
    deltaBoost: Int
) {
    when (nodeIdx) {
        1 -> {
            SettingsStore.speedThreshold1 = (SettingsStore.speedThreshold1 + deltaSpeed).coerceIn(15, SettingsStore.speedThreshold2 - 10)
            SettingsStore.speedBoost1 = (SettingsStore.speedBoost1 + deltaBoost).coerceIn(0, 14)
        }
        2 -> {
            SettingsStore.speedThreshold2 = (SettingsStore.speedThreshold2 + deltaSpeed).coerceIn(SettingsStore.speedThreshold1 + 10, SettingsStore.speedThreshold3 - 10)
            SettingsStore.speedBoost2 = (SettingsStore.speedBoost2 + deltaBoost).coerceIn(0, 15)
        }
        3 -> {
            SettingsStore.speedThreshold3 = (SettingsStore.speedThreshold3 + deltaSpeed).coerceIn(SettingsStore.speedThreshold2 + 10, 160)
            SettingsStore.speedBoost3 = (SettingsStore.speedBoost3 + deltaBoost).coerceIn(0, 16)
        }
    }
    SettingsStore.activePreset = PresetMode.CUSTOM
    SettingsStore.save(context)
}

@Composable
private fun SmallStepChip(label: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = Color(0xFF38BDF8).copy(alpha = 0.16f),
        border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.4f)),
        modifier = Modifier.clickable { onClick() }
    ) {
        Text(
            text = label,
            color = Color(0xFF38BDF8),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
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
    var sliderPos by remember(value) { mutableFloatStateOf(value.coerceIn(range.start, range.endInclusive)) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            color = textColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        Slider(
            value = sliderPos,
            onValueChange = { next ->
                sliderPos = next
                onValueChange(next)
            },
            valueRange = range
        )
    }
}

private fun applyAudioControlMethod(context: Context, method: AudioControlMethod) {
    SettingsStore.audioControlMethod = method
    val newMax = VolumeController.getMaxVolumeSteps(context)
    SettingsStore.maxVolumeSteps = newMax
    val current = VolumeController.readCurrentSystemVolume(context, forceFresh = true).coerceIn(0, newMax)
    SettingsStore.baseVolume = (current - SettingsStore.currentVolumeBoost).coerceIn(0, newMax)
    SettingsStore.currentDisplayVolume = if (SettingsStore.isMuted) 0 else current
    SettingsStore.save(context)
    AppLog.i("AUDIO", "Режим аудиопотока переключён на ${method.name} (0..$newMax)")
}

private fun openOverlayPermission(context: Context) {
    runCatching {
        context.startActivity(
            Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }
}

private fun restartDriveService(context: Context, reloadVoice: Boolean = false) {
    if (!reloadVoice) {
        SmartDriveService.requestLiveOverlayUpdate()
    }
    runCatching {
        val intent = Intent(context, SmartDriveService::class.java).apply {
            action = if (reloadVoice) {
                SmartDriveService.ACTION_RELOAD_VOICE
            } else {
                SmartDriveService.ACTION_REFRESH_UI
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.startForegroundService(context, intent)
        } else {
            context.startService(intent)
        }
    }
}
