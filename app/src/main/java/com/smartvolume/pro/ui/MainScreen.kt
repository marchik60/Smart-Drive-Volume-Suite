package com.smartvolume.pro.ui

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.DashboardBlockItem
import com.smartvolume.pro.data.DashboardBlockType
import com.smartvolume.pro.data.DashboardLayoutManager
import com.smartvolume.pro.data.DashboardLayoutMode
import com.smartvolume.pro.data.ScreenOrientationMode
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.service.SmartDriveService
import kotlinx.coroutines.delay

@Composable
fun MainScreen(
    hasOverlayPermission: Boolean,
    hasMediaNotificationAccess: Boolean,
    hasWriteSettingsPermission: Boolean,
    hasBtConnectPermission: Boolean,
    hasMicPermission: Boolean,
    hasAccessibilityService: Boolean,
    isScreenStreaming: Boolean,
    screenStreamStatus: String,
    createCaptureIntent: () -> Intent,
    onStartScreenCapture: (Intent) -> Unit,
    onStopScreenCapture: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOrientationUpdated: (ScreenOrientationMode) -> Unit,
    splashVisible: Boolean = false,
    onExitApp: () -> Unit
) {
    val context = LocalContext.current
    var revisionTick by remember { mutableIntStateOf(0) }
    var dragTick by remember { mutableIntStateOf(0) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showLicenseDialog by remember { mutableStateOf(false) }

    var isEditMode by remember { mutableStateOf(false) }
    var showAddBlockDialog by remember { mutableStateOf(false) }
    var pendingWidgetId by remember { mutableIntStateOf(-1) }

    var isServiceActive by remember { mutableStateOf(SettingsStore.isEnabled) }
    var targetHuIp by remember { mutableStateOf(SettingsStore.lastHuIp) }

    val appWidgetHost = remember {
        runCatching {
            AppWidgetHost(context.applicationContext, DashboardLayoutManager.APP_WIDGET_HOST_ID)
        }.getOrNull()
    }

    DisposableEffect(appWidgetHost) {
        DashboardLayoutManager.ensureLoaded()
        runCatching { appWidgetHost?.startListening() }
        onDispose {
            runCatching { appWidgetHost?.stopListening() }
        }
    }

    fun finalizeAddWidget(widgetId: Int) {
        val info = runCatching {
            AppWidgetManager.getInstance(context).getAppWidgetInfo(widgetId)
        }.getOrNull()
        val label = info?.loadLabel(context.packageManager)?.toString()
            ?: AppStrings.tr("Виджет Android", "Android Widget")
        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        val minW = info?.minWidth?.let { (it / density).toInt().coerceIn(220, 560) } ?: 280
        val minH = info?.minHeight?.let { (it / density).toInt().coerceIn(130, 420) } ?: 180
        DashboardLayoutManager.addExternalWidgetBlock(
            context = context,
            appWidgetId = widgetId,
            label = label,
            minWidthDp = minW,
            minHeightDp = minH
        )
        pendingWidgetId = -1
        revisionTick++
    }

    val widgetConfigureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val widgetId = pendingWidgetId
        if (widgetId > 0) {
            if (result.resultCode == Activity.RESULT_OK) {
                finalizeAddWidget(widgetId)
            } else {
                runCatching { appWidgetHost?.deleteAppWidgetId(widgetId) }
                pendingWidgetId = -1
            }
        }
    }

    fun proceedWithWidgetConfigureOrAdd(widgetId: Int) {
        val info = runCatching {
            AppWidgetManager.getInstance(context).getAppWidgetInfo(widgetId)
        }.getOrNull()
        if (info?.configure != null) {
            pendingWidgetId = widgetId
            val cfgIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
                component = info.configure
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
            val launched = runCatching {
                widgetConfigureLauncher.launch(cfgIntent)
                true
            }.getOrDefault(false)
            if (!launched) {
                finalizeAddWidget(widgetId)
            }
        } else {
            finalizeAddWidget(widgetId)
        }
    }

    val widgetBindLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val widgetId = result.data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
            ?: pendingWidgetId
        if (result.resultCode == Activity.RESULT_OK && widgetId > 0) {
            proceedWithWidgetConfigureOrAdd(widgetId)
        } else {
            if (widgetId > 0) {
                runCatching { appWidgetHost?.deleteAppWidgetId(widgetId) }
            }
            pendingWidgetId = -1
        }
    }

    val widgetPickLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val widgetId = result.data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
            ?: pendingWidgetId
        if (result.resultCode == Activity.RESULT_OK && widgetId > 0) {
            val mgr = AppWidgetManager.getInstance(context)
            val info = runCatching { mgr.getAppWidgetInfo(widgetId) }.getOrNull()
            val provider = info?.provider ?: result.data?.component
            if (info != null) {
                proceedWithWidgetConfigureOrAdd(widgetId)
            } else if (provider != null) {
                val bound = runCatching { mgr.bindAppWidgetIdIfAllowed(widgetId, provider) }.getOrDefault(false)
                if (bound) {
                    proceedWithWidgetConfigureOrAdd(widgetId)
                } else {
                    pendingWidgetId = widgetId
                    val bindIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
                    }
                    val launched = runCatching {
                        widgetBindLauncher.launch(bindIntent)
                        true
                    }.getOrDefault(false)
                    if (!launched) {
                        runCatching { appWidgetHost?.deleteAppWidgetId(widgetId) }
                        pendingWidgetId = -1
                    }
                }
            } else {
                runCatching { appWidgetHost?.deleteAppWidgetId(widgetId) }
                pendingWidgetId = -1
            }
        } else {
            if (widgetId > 0) {
                runCatching { appWidgetHost?.deleteAppWidgetId(widgetId) }
            }
            pendingWidgetId = -1
        }
    }

    fun launchSystemWidgetPicker() {
        val host = appWidgetHost ?: return
        val newId = runCatching { host.allocateAppWidgetId() }.getOrDefault(-1)
        if (newId <= 0) {
            Toast.makeText(
                context,
                AppStrings.tr("Не удалось выделить ID виджета на этом устройстве", "Cannot allocate widget ID"),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        pendingWidgetId = newId
        val pickIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_PICK).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, newId)
        }
        val launched = runCatching {
            widgetPickLauncher.launch(pickIntent)
            true
        }.getOrDefault(false)
        if (!launched) {
            runCatching { host.deleteAppWidgetId(newId) }
            pendingWidgetId = -1
            Toast.makeText(
                context,
                AppStrings.tr("Системный выбор виджетов недоступен на этой прошивке", "System widget picker unavailable"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            SettingsStore.resolveIsNight(context)
            revisionTick++
            delay(650L)
        }
    }

    val isNight = SettingsStore.isNightTheme
    val bgTop = if (isNight) Color(0xFF060B14) else Color(0xFFEFF4FB)
    val bgBottom = if (isNight) Color(0xFF0B1324) else Color(0xFFDCE7F7)
    val cardBg = if (isNight) Color(0xCC111C33) else Color(0xF2FFFFFF)
    val cardBorder = if (isNight) Color(0xFF233554) else Color(0xFFC5D5EC)
    val textPrimary = if (isNight) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textSecondary = if (isNight) Color(0xFF94A3B8) else Color(0xFF475569)
    val accentBlue = Color(0xFF2563EB)
    val accentGreen = Color(0xFF10B981)
    val accentAmber = Color(0xFFF59E0B)
    val accentRed = Color(0xFFEF4444)

    val allGranted = hasOverlayPermission && hasMicPermission

    val layoutMode = SettingsStore.dashboardLayoutMode
    val blocksSnapshot = remember(revisionTick, dragTick, DashboardLayoutManager.layoutRevision) {
        DashboardLayoutManager.blocks.toList()
    }

    @Composable
    fun RenderDashboardBlock(block: DashboardBlockItem, blockIndex: Int, totalBlocks: Int) {
        EditableDashboardBlockContainer(
            block = block,
            isEditMode = isEditMode,
            layoutMode = layoutMode,
            blockIndex = blockIndex,
            totalBlocks = totalBlocks,
            accentBlue = accentBlue,
            accentRed = accentRed,
            onDelete = {
                DashboardLayoutManager.removeBlock(context, block.id, appWidgetHost)
                revisionTick++
            },
            onMoveOrder = { delta ->
                DashboardLayoutManager.moveBlockInOrder(context, block.id, delta)
                revisionTick++
            },
            onFreeformMoved = { dxDp, dyDp ->
                DashboardLayoutManager.updateFreeformGeometry(
                    blockId = block.id,
                    newX = block.freeX + dxDp,
                    newY = block.freeY + dyDp
                )
                dragTick++
            },
            onFreeformResized = { dwDp, dhDp ->
                DashboardLayoutManager.updateFreeformGeometry(
                    blockId = block.id,
                    newWidth = block.freeWidth + dwDp,
                    newHeight = block.freeHeight + dhDp
                )
                dragTick++
            },
            onFreeformGestureEnd = {
                DashboardLayoutManager.commitFreeformGeometry(context)
                revisionTick++
            }
        ) {
            when (block.type) {
                DashboardBlockType.TELEMETRY,
                DashboardBlockType.AUDIO_MEDIA -> {
                    TelemetryAndVolumeCard(
                        context = context,
                        liveTick = revisionTick,
                        isNight = isNight,
                        cardBorder = cardBorder,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accentBlue = accentBlue,
                        accentGreen = accentGreen,
                        accentAmber = accentAmber,
                        onOpenCustomCurve = { showSettingsDialog = true },
                        onOpenSafetyLimiter = { showSettingsDialog = true },
                        onStateChanged = { revisionTick++ }
                    )
                }
                DashboardBlockType.WEATHER -> {
                    Weather3DCard(
                        liveTick = revisionTick,
                        isNight = isNight,
                        cardBg = cardBg,
                        cardBorder = cardBorder,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accentBlue = accentBlue,
                        accentGreen = accentGreen,
                        accentAmber = accentAmber,
                        onRefreshClick = { revisionTick++ }
                    )
                }
                DashboardBlockType.NAVIGATION_HUD -> {
                    NavigationHudCard(
                        context = context,
                        revisionTick = revisionTick,
                        cardBg = cardBg,
                        cardBorder = cardBorder,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accentBlue = accentBlue,
                        accentGreen = accentGreen,
                        accentAmber = accentAmber,
                        onStateChanged = { revisionTick++ }
                    )
                }
                DashboardBlockType.PROJECTION -> {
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
                        onStateChanged = { revisionTick++ }
                    )
                }
                DashboardBlockType.QUICK_TOGGLES -> {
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
                        onRequestPermissions = onRequestPermissions,
                        onStateChanged = { revisionTick++ }
                    )
                }
                DashboardBlockType.CAR_LOCATOR -> {
                    CarLocatorCard(
                        context = context,
                        cardBg = cardBg,
                        cardBorder = cardBorder,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accentBlue = accentBlue,
                        accentGreen = accentGreen,
                        onStateChanged = { revisionTick++ }
                    )
                }
                DashboardBlockType.SCREEN_CAST -> {
                    PhoneScreenCastCard(
                        context = context,
                        targetHuIp = targetHuIp,
                        onTargetHuIpChange = {
                            targetHuIp = it
                            SettingsStore.lastHuIp = it.trim()
                            SettingsStore.save(context)
                        },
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
                        createCaptureIntent = createCaptureIntent,
                        onLaunchCapture = onStartScreenCapture,
                        onStopStreaming = onStopScreenCapture,
                        onRequirePro = { showLicenseDialog = true }
                    )
                }
                DashboardBlockType.ANDROID_WIDGET -> {
                    ExternalAndroidWidgetCard(
                        context = context,
                        block = block,
                        appWidgetHost = appWidgetHost,
                        isNight = isNight,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary
                    )
                }
            }
        }
    }

    MaterialTheme {
        Scaffold(
            containerColor = bgTop,
            bottomBar = {
                if (isEditMode) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(bgBottom.copy(alpha = 0.96f))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        DashboardCustomizerToolbar(
                            currentMode = layoutMode,
                            isNight = isNight,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            accentBlue = accentBlue,
                            accentGreen = accentGreen,
                            onSelectMode = { newMode ->
                                SettingsStore.dashboardLayoutMode = newMode
                                SettingsStore.save(context)
                                revisionTick++
                            },
                            onOpenAddDialog = { showAddBlockDialog = true },
                            onResetDefault = {
                                DashboardLayoutManager.resetToDefault(saveToDisk = true, context = context)
                                revisionTick++
                            },
                            onExitEditMode = {
                                isEditMode = false
                                SettingsStore.save(context)
                                revisionTick++
                            }
                        )
                    }
                }
            }
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(bgTop, bgBottom)))
                    .statusBarsPadding()
                    .padding(innerPadding)
            ) {
                val viewportWidth = maxWidth
                val viewportHeight = maxHeight

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "SmartDrive",
                                    color = textPrimary,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (SettingsStore.isProActive) accentAmber.copy(alpha = 0.2f) else accentBlue.copy(alpha = 0.2f),
                                    modifier = Modifier.clickable { showLicenseDialog = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (SettingsStore.isProActive) {
                                            Icon(
                                                imageVector = Icons.Default.Star,
                                                contentDescription = null,
                                                tint = accentAmber,
                                                modifier = Modifier.size(11.dp)
                                            )
                                        }
                                        Text(
                                            text = if (SettingsStore.isProActive) "PRO" else "FREE",
                                            color = if (SettingsStore.isProActive) accentAmber else accentBlue,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }
                            Text(
                                text = AppStrings.tr(
                                    "Автогромкость • Голос • Навигация • Проекция",
                                    "Auto-Volume • Voice • Navigation • Projection"
                                ),
                                color = textSecondary,
                                fontSize = 11.sp
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isEditMode) accentBlue else cardBg,
                                border = BorderStroke(1.dp, if (isEditMode) accentBlue else cardBorder),
                                modifier = Modifier.clickable {
                                    isEditMode = !isEditMode
                                    if (!isEditMode) {
                                        SettingsStore.save(context)
                                    }
                                    revisionTick++
                                }
                            ) {
                                Box(
                                    modifier = Modifier.padding(9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Edit Dashboard",
                                        tint = if (isEditMode) Color.White else textPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    val next = !isServiceActive
                                    isServiceActive = next
                                    SettingsStore.isEnabled = next
                                    SettingsStore.save(context)
                                    val svcIntent = Intent(context, SmartDriveService::class.java)
                                    if (next) {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                            ContextCompat.startForegroundService(context, svcIntent)
                                        } else {
                                            context.startService(svcIntent)
                                        }
                                    } else {
                                        context.stopService(svcIntent)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isServiceActive) accentGreen else accentBlue
                                ),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isServiceActive) Icons.Default.Stop else Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isServiceActive) AppStrings.tr("Активен", "Active") else AppStrings.tr("Старт", "Start"),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = cardBg,
                                border = BorderStroke(1.dp, cardBorder),
                                modifier = Modifier.clickable { showSettingsDialog = true }
                            ) {
                                Box(
                                    modifier = Modifier.padding(9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Settings,
                                        contentDescription = "Settings",
                                        tint = textPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = cardBg,
                                border = BorderStroke(1.dp, cardBorder),
                                modifier = Modifier.clickable { onExitApp() }
                            ) {
                                Box(
                                    modifier = Modifier.padding(9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ExitToApp,
                                        contentDescription = "Exit",
                                        tint = accentRed,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (!allGranted) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = accentAmber.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, accentAmber.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onRequestPermissions() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = accentAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = AppStrings.tr(
                                        "Не выданы все разрешения (Оверлей / Микрофон / GPS). Нажмите для настройки.",
                                        "Some permissions missing (Overlay / Mic / GPS). Tap to grant."
                                    ),
                                    color = textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    when (layoutMode) {
                        DashboardLayoutMode.ONE_COLUMN -> {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                blocksSnapshot.forEachIndexed { index, block ->
                                    RenderDashboardBlock(block, index, blocksSnapshot.size)
                                }
                                Spacer(Modifier.height(12.dp))
                            }
                        }

                        DashboardLayoutMode.TWO_COLUMNS -> {
                            val indexedBlocks = blocksSnapshot.mapIndexed { idx, item -> idx to item }
                            val leftBlocks = indexedBlocks.filter { (idx, _) -> idx % 2 == 0 }
                            val rightBlocks = indexedBlocks.filter { (idx, _) -> idx % 2 == 1 }

                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    leftBlocks.forEach { (originalIdx, block) ->
                                        RenderDashboardBlock(block, originalIdx, blocksSnapshot.size)
                                    }
                                    Spacer(Modifier.height(12.dp))
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    rightBlocks.forEach { (originalIdx, block) ->
                                        RenderDashboardBlock(block, originalIdx, blocksSnapshot.size)
                                    }
                                    Spacer(Modifier.height(12.dp))
                                }
                            }
                        }

                        DashboardLayoutMode.FREEFORM -> {
                            val canvasW = maxOf(
                                viewportWidth.value,
                                (blocksSnapshot.maxOfOrNull { it.freeX + it.freeWidth + 24f } ?: 0f)
                            )
                            val canvasH = maxOf(
                                viewportHeight.value,
                                (blocksSnapshot.maxOfOrNull { it.freeY + it.freeHeight + 36f } ?: 0f)
                            )

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .verticalScroll(rememberScrollState())
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(canvasW.dp)
                                        .height(canvasH.dp)
                                ) {
                                    blocksSnapshot.forEachIndexed { index, block ->
                                        Box(
                                            modifier = Modifier.offset {
                                                IntOffset(
                                                    x = block.freeX.dp.roundToPx(),
                                                    y = block.freeY.dp.roundToPx()
                                                )
                                            }
                                        ) {
                                            RenderDashboardBlock(block, index, blocksSnapshot.size)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showAddBlockDialog) {
            AddDashboardBlockDialog(
                isPro = SettingsStore.isProActive,
                isNight = isNight,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accentBlue = accentBlue,
                accentAmber = accentAmber,
                onAddStandardBlock = { type ->
                    DashboardLayoutManager.addStandardBlock(context, type)
                    showAddBlockDialog = false
                    revisionTick++
                },
                onPickSystemAndroidWidget = {
                    showAddBlockDialog = false
                    launchSystemWidgetPicker()
                },
                onRequirePro = {
                    showAddBlockDialog = false
                    showLicenseDialog = true
                },
                onDismiss = { showAddBlockDialog = false }
            )
        }

        if (showSettingsDialog) {
            SettingsModalDialog(
                context = context,
                hasOverlayPermission = hasOverlayPermission,
                hasMediaNotificationAccess = hasMediaNotificationAccess,
                hasWriteSettingsPermission = hasWriteSettingsPermission,
                hasBtConnectPermission = hasBtConnectPermission,
                hasMicPermission = hasMicPermission,
                hasAccessibilityService = hasAccessibilityService,
                isNight = isNight,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accentBlue = accentBlue,
                accentGreen = accentGreen,
                accentAmber = accentAmber,
                accentRed = accentRed,
                onRequestAllPermissions = onRequestPermissions,
                onOrientationUpdated = onOrientationUpdated,
                onOpenProUpgrade = { showLicenseDialog = true },
                onDismiss = {
                    showSettingsDialog = false
                    revisionTick++
                }
            )
        }

        if (showLicenseDialog) {
            ProUpgradeDialog(
                context = context,
                isNight = isNight,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accentBlue = accentBlue,
                accentGreen = accentGreen,
                accentAmber = accentAmber,
                onDismiss = {
                    showLicenseDialog = false
                    revisionTick++
                }
            )
        }
    }
}
