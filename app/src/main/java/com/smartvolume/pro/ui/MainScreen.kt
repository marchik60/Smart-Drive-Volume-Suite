package com.smartvolume.pro.ui

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.media.projection.MediaProjectionManager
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.DashboardBlockItem
import com.smartvolume.pro.data.DashboardBlockType
import com.smartvolume.pro.data.DashboardLayoutManager
import com.smartvolume.pro.data.DashboardLayoutMode
import com.smartvolume.pro.data.ScreenOrientationMode
import com.smartvolume.pro.data.SettingsStore
import kotlinx.coroutines.delay

@Composable
fun MainScreen(
    context: Context,
    permissionRevision: Int,
    splashVisible: Boolean,
    hasOverlayPermission: Boolean,
    hasMediaNotificationAccess: Boolean,
    hasWriteSettingsPermission: Boolean,
    hasBtConnectPermission: Boolean,
    hasMicPermission: Boolean,
    hasAccessibilityService: Boolean,
    isScreenStreaming: Boolean = false,
    screenStreamStatus: String = "",
    createCaptureIntent: (() -> Intent)? = null,
    onStartScreenCapture: ((Intent) -> Unit)? = null,
    onStopScreenCapture: (() -> Unit)? = null,
    onRequestAllPermissions: () -> Unit,
    onOrientationUpdated: (ScreenOrientationMode) -> Unit,
    onThemeUpdated: () -> Unit,
    onExitApp: () -> Unit
) {
    var revisionTick by remember { mutableIntStateOf(0) }
    var dragTick by remember { mutableIntStateOf(0) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var selectedSettingsTab by remember { mutableIntStateOf(0) }

    var isEditMode by remember { mutableStateOf(false) }
    var showAddBlockDialog by remember { mutableStateOf(false) }
    var pendingWidgetId by remember { mutableIntStateOf(-1) }
    var targetHuIp by remember { mutableStateOf(SettingsStore.lastHuIp) }

    fun openSettingsAtTab(tabIndex: Int) {
        selectedSettingsTab = tabIndex
        showSettingsDialog = true
    }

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

    val isNight = SettingsStore.isNightThemeActive || permissionRevision < 0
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

    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp > configuration.screenHeightDp

    val effectiveLayoutMode = remember(
        revisionTick,
        SettingsStore.dashboardLayoutMode,
        SettingsStore.dashboardGridColumns,
        isLandscape
    ) {
        when {
            SettingsStore.dashboardLayoutMode == DashboardLayoutMode.FREEFORM -> DashboardLayoutMode.FREEFORM
            SettingsStore.dashboardGridColumns == 1 -> DashboardLayoutMode.ONE_COLUMN
            SettingsStore.dashboardGridColumns == 2 -> DashboardLayoutMode.TWO_COLUMNS
            else -> if (isLandscape) DashboardLayoutMode.TWO_COLUMNS else DashboardLayoutMode.ONE_COLUMN
        }
    }

    val blocksSnapshot = remember(revisionTick, dragTick, DashboardLayoutManager.layoutRevision) {
        DashboardLayoutManager.blocks.toList()
    }

    @Composable
    fun RenderDashboardBlock(block: DashboardBlockItem, blockIndex: Int, totalBlocks: Int) {
        EditableDashboardBlockContainer(
            block = block,
            isEditMode = isEditMode,
            layoutMode = effectiveLayoutMode,
            blockIndex = blockIndex,
            totalBlocks = totalBlocks,
            accentBlue = accentBlue,
            accentRed = accentRed,
            onDelete = {
                DashboardLayoutManager.removeBlock(context, block.id, appWidgetHost)
                revisionTick++
            },
            onMoveOrder = { delta ->
                DashboardLayoutManager.moveBlockVerticalInColumn(
                    context = context,
                    blockId = block.id,
                    direction = delta,
                    isTwoColumns = effectiveLayoutMode == DashboardLayoutMode.TWO_COLUMNS
                )
                revisionTick++
            },
            onMoveColumn = { targetCol ->
                DashboardLayoutManager.moveBlockToColumn(context, block.id, targetCol)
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
                        onOpenCustomCurve = { openSettingsAtTab(0) },
                        onOpenSafetyLimiter = { openSettingsAtTab(4) },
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
                        onRequestPermissions = onRequestAllPermissions,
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
                    val mediaProjMgr = remember {
                        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                    }
                    var localStreaming by remember { mutableStateOf(isScreenStreaming) }
                    var localStatus by remember {
                        mutableStateOf(
                            screenStreamStatus.ifBlank {
                                AppStrings.tr("Готово к трансляции по Wi-Fi", "Ready to cast over Wi-Fi")
                            }
                        )
                    }
                    val fallbackCaptureLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.StartActivityForResult()
                    ) { res ->
                        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
                            localStreaming = true
                            localStatus = AppStrings.tr(
                                "Трансляция активна → $targetHuIp",
                                "Casting active → $targetHuIp"
                            )
                            val castIntent = Intent("com.smartvolume.pro.ACTION_START_SCREEN_CAST").apply {
                                setPackage(context.packageName)
                                putExtra("resultCode", res.resultCode)
                                putExtra("data", res.data)
                                putExtra("targetIp", targetHuIp.trim())
                            }
                            context.sendBroadcast(castIntent)
                        }
                    }

                    PhoneScreenCastCard(
                        context = context,
                        targetHuIp = targetHuIp,
                        onTargetHuIpChange = {
                            targetHuIp = it
                            SettingsStore.lastHuIp = it.trim()
                            SettingsStore.save(context)
                        },
                        isScreenStreaming = if (onStartScreenCapture != null) isScreenStreaming else localStreaming,
                        screenStreamStatus = if (onStartScreenCapture != null) screenStreamStatus else localStatus,
                        cardBg = cardBg,
                        cardBorder = cardBorder,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accentBlue = accentBlue,
                        accentGreen = accentGreen,
                        accentAmber = accentAmber,
                        accentRed = accentRed,
                        createCaptureIntent = {
                            createCaptureIntent?.invoke()
                                ?: mediaProjMgr?.createScreenCaptureIntent()
                                ?: Intent()
                        },
                        onLaunchCapture = { intent ->
                            if (onStartScreenCapture != null) {
                                onStartScreenCapture(intent)
                            } else {
                                runCatching { fallbackCaptureLauncher.launch(intent) }
                            }
                        },
                        onStopStreaming = {
                            if (onStopScreenCapture != null) {
                                onStopScreenCapture()
                            } else {
                                localStreaming = false
                                localStatus = AppStrings.tr("Трансляция остановлена", "Casting stopped")
                                context.sendBroadcast(
                                    Intent("com.smartvolume.pro.ACTION_STOP_SCREEN_CAST").apply {
                                        setPackage(context.packageName)
                                    }
                                )
                            }
                        },
                        onRequirePro = { openSettingsAtTab(6) }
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
                DashboardBlockType.APP_WINDOW -> {
                    EmbeddedAppWindowCard(
                        context = context,
                        block = block,
                        isEditMode = isEditMode,
                        splashVisible = splashVisible,
                        isNight = isNight,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accentBlue = accentBlue,
                        accentGreen = accentGreen
                    )
                }
            }
        }
    }

    MaterialTheme {
        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                if (isEditMode) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(bgBottom.copy(alpha = 0.96f))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        DashboardCustomizerToolbar(
                            currentMode = effectiveLayoutMode,
                            isNight = isNight,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            accentBlue = accentBlue,
                            accentGreen = accentGreen,
                            onSelectMode = { newMode ->
                                SettingsStore.dashboardLayoutMode = newMode
                                SettingsStore.dashboardGridColumns = when (newMode) {
                                    DashboardLayoutMode.ONE_COLUMN -> 1
                                    DashboardLayoutMode.TWO_COLUMNS -> 2
                                    DashboardLayoutMode.FREEFORM -> 0
                                }
                                SettingsStore.save(context)
                                revisionTick++
                            },
                            onOpenAddDialog = { showAddBlockDialog = true },
                            onResetDefault = {
                                SettingsStore.dashboardGridColumns = 0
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
                    .statusBarsPadding()
                    .padding(innerPadding)
            ) {
                DashboardWallpaperBackground(
                    isNight = isNight,
                    revisionTick = revisionTick,
                    bgTop = bgTop,
                    bgBottom = bgBottom
                )

                val viewportWidth = maxWidth
                val viewportHeight = maxHeight

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        onOpenProTab = { openSettingsAtTab(6) },
                        onOpenSettings = { openSettingsAtTab(0) },
                        onStateChanged = { revisionTick++ },
                        onExitApp = onExitApp
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isEditMode) accentBlue else cardBg,
                        border = BorderStroke(1.dp, if (isEditMode) accentBlue else cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                isEditMode = !isEditMode
                                if (!isEditMode) {
                                    SettingsStore.save(context)
                                }
                                revisionTick++
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = if (isEditMode) Icons.Default.Check else Icons.Default.Edit,
                                contentDescription = "Edit Dashboard",
                                tint = if (isEditMode) Color.White else accentBlue,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isEditMode) {
                                    AppStrings.tr(
                                        "Готово — сохранить расположение главного экрана",
                                        "Done — Save Home Screen Layout"
                                    )
                                } else {
                                    AppStrings.tr(
                                        "Настроить расположение блоков главного экрана",
                                        "Customize Home Screen Blocks & Layout"
                                    )
                                },
                                color = if (isEditMode) Color.White else textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (!allGranted && !splashVisible) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = accentAmber.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, accentAmber.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onRequestAllPermissions() }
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

                    when (effectiveLayoutMode) {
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
                            val leftBlocks = blocksSnapshot.filter { it.columnIndex == 0 }
                            val rightBlocks = blocksSnapshot.filter { it.columnIndex == 1 }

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
                                    leftBlocks.forEachIndexed { colIdx, block ->
                                        RenderDashboardBlock(block, colIdx, leftBlocks.size)
                                    }
                                    Spacer(Modifier.height(12.dp))
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    rightBlocks.forEachIndexed { colIdx, block ->
                                        RenderDashboardBlock(block, colIdx, rightBlocks.size)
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
                context = context,
                isPro = SettingsStore.isProActive,
                isNight = isNight,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accentBlue = accentBlue,
                accentGreen = accentGreen,
                accentAmber = accentAmber,
                onAddStandardBlock = { type ->
                    DashboardLayoutManager.addStandardBlock(context, type)
                    showAddBlockDialog = false
                    revisionTick++
                },
                onAddAppWindow = { pkg, label ->
                    DashboardLayoutManager.addAppWindowBlock(context, pkg, label)
                    showAddBlockDialog = false
                    revisionTick++
                },
                onPickSystemAndroidWidget = {
                    showAddBlockDialog = false
                    launchSystemWidgetPicker()
                },
                onRequirePro = {
                    showAddBlockDialog = false
                    openSettingsAtTab(6)
                },
                onDismiss = { showAddBlockDialog = false }
            )
        }

        if (showSettingsDialog) {
            SettingsModalDialog(
                context = context,
                selectedTab = selectedSettingsTab,
                onSelectTab = { selectedSettingsTab = it },
                hasOverlayPermission = hasOverlayPermission,
                hasMediaNotificationAccess = hasMediaNotificationAccess,
                hasWriteSettingsPermission = hasWriteSettingsPermission,
                hasBtConnectPermission = hasBtConnectPermission,
                hasMicPermission = hasMicPermission,
                hasAccessibilityService = hasAccessibilityService,
                onRequestAllPermissions = onRequestAllPermissions,
                onOrientationUpdated = onOrientationUpdated,
                onThemeUpdated = {
                    onThemeUpdated()
                    revisionTick++
                },
                onDismiss = {
                    showSettingsDialog = false
                    revisionTick++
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
}
