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
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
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
    val revisionTick = mainUiRevision
    val isNight = remember(revisionTick) { SettingsStore.resolveIsNight(context) }

    val bgPrimary = if (isNight) Color(0xFF070D19) else Color(0xFFF1F5F9)
    val cardBg = if (isNight) Color(0xFF0F172A) else Color(0xFFFFFFFF)
    val cardBorder = if (isNight) Color(0xFF1E293B) else Color(0xFFE2E8F0)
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
        SettingsStore.maxVolumeSteps = VolumeController.getMaxVolumeSteps(context)
        VolumeController.getDisplayVolume(context)
        mainUiRevision++
        if (showSplash) {
            delay(2350L)
            showSplash = false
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
                SettingsStore.maxVolumeSteps = VolumeController.getMaxVolumeSteps(context)
                VolumeController.getDisplayVolume(context)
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

    LaunchedEffect(openSettingsRequestId) {
        if (openSettingsRequestId > 0) {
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
                                        imageVector = Icons.Default.ExitToApp,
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
                                onDismissRequest = { audioMenuExpanded = false }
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

                if (SettingsStore.isWeatherIceAlertActive && SettingsStore.weatherWarningText.length > 6) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accentAmber.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, accentAmber.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "❄️ ${SettingsStore.weatherWarningText}",
                            color = accentAmber,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                DashboardCard(cardBg = cardBg, cardBorder = cardBorder) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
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

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val displayVol = SettingsStore.currentDisplayVolume
                        Text(
                            text = if (SettingsStore.isMuted || displayVol == 0) "MUTE" else "$displayVol",
                            color = if (SettingsStore.isMuted) accentAmber else textPrimary,
                            fontSize = 42.sp,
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
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledCircleButton(
                                text = "−",
                                bg = accentBlue.copy(alpha = 0.16f),
                                fg = accentBlue
                            ) {
                                VolumeController.stepVolume(context, -1, showUi = true)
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
                                mainUiRevision++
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
            onThemeUpdated = { mainUiRevision++ },
            onDismiss = {
                ProDriveFeaturesManager.stopInspectorPlayback()
                restartDriveService(context)
                mainUiRevision++
                showSettingsDialog = false
            },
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
    val isPro = remember(dialogUiRevision) { SettingsStore.isProActive }

    var freeNoticeMessage by remember { mutableStateOf("") }
    var licenseInput by remember { mutableStateOf(SettingsStore.savedLicenseKey) }
    var licenseFeedback by remember { mutableStateOf("") }
    var newAnchorName by remember { mutableStateOf("") }
    var valetUnlockPinInput by remember { mutableStateOf("") }
    var autoStartOnBoot by remember { mutableStateOf(SettingsStore.autoStartOnBoot) }
    var speedLimitKmh by remember { mutableIntStateOf(SettingsStore.speedLimitKmh) }

    // Локальные состояния ползунков для плавного движения пальцем
    var scaleSlider by remember { mutableFloatStateOf(SettingsStore.overlayScale) }
    var iconSizeSlider by remember { mutableIntStateOf(SettingsStore.overlayIconSizeDp) }
    var spacingSlider by remember { mutableIntStateOf(SettingsStore.overlayButtonSpacingDp) }
    var alphaSlider by remember { mutableFloatStateOf(SettingsStore.overlayAlpha) }
    var smoothingSlider by remember { mutableIntStateOf(SettingsStore.smoothingSeconds) }
    var calibrationSlider by remember { mutableIntStateOf(SettingsStore.speedCalibrationPercent) }
    var safeStartVolSlider by remember { mutableIntStateOf(SettingsStore.safeStartVolume) }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val ok = BackupManager.importBackupFromUri(context, uri)
            freeNoticeMessage = if (ok) {
                scaleSlider = SettingsStore.overlayScale
                iconSizeSlider = SettingsStore.overlayIconSizeDp
                spacingSlider = SettingsStore.overlayButtonSpacingDp
                alphaSlider = SettingsStore.overlayAlpha
                smoothingSlider = SettingsStore.smoothingSeconds
                calibrationSlider = SettingsStore.speedCalibrationPercent
                safeStartVolSlider = SettingsStore.safeStartVolume
                onThemeUpdated()
                AppStrings.tr("Профиль настроек успешно загружен из файла!", "Settings backup imported successfully!")
            } else {
                AppStrings.tr("Ошибка чтения файла настроек.", "Failed to read backup file.")
            }
            dialogUiRevision++
        }
    }

    fun requireProOrWarn(action: () -> Unit) {
        if (SettingsStore.isProActive) {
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
                            label = {
                                Text(
                                    text = title,
                                    fontSize = 12.sp,
                                    fontWeight = if (isProTab) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    color = if (isProTab && selectedTab != idx) accentAmber else Color.Unspecified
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
                                    Text("PRO / ID", fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
                               
