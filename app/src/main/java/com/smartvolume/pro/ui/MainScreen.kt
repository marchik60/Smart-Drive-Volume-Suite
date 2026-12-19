package com.smartvolume.pro.ui

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.Intent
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.DashboardBlockItem
import com.smartvolume.pro.data.DashboardBlockType
import com.smartvolume.pro.data.DashboardLayoutManager
import com.smartvolume.pro.data.DashboardLayoutMode
import com.smartvolume.pro.data.ScreenOrientationMode
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.pro.ProDriveFeaturesManager
import com.smartvolume.pro.projection.CarProjectionManager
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
    onExitApp: () -> Unit = { (contextOrNull(null)) }
) {
    val context = LocalContext.current
    var revisionTick by remember { mutableIntStateOf(0) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var targetHuIp by remember { mutableStateOf(SettingsStore.lastHuIp) }

    // Режим конструктора главного экрана (карандаш)
    var isEditMode by remember { mutableStateOf(false) }
    var showAddWidgetDialog by remember { mutableStateOf(false) }
    var layoutMode by remember { mutableStateOf(SettingsStore.dashboardLayoutMode) }
    var freeformDragTick by remember { mutableIntStateOf(0) }

    // Системный хост для сторонних Android-виджетов (PRO)
    val appWidgetHost = remember {
        runCatching {
            AppWidgetHost(context.applicationContext, DashboardLayoutManager.APP_WIDGET_HOST_ID)
        }.getOrNull()
    }
    DisposableEffect(appWidgetHost) {
        runCatching { appWidgetHost?.startListening() }
        onDispose {
            runCatching { appWidgetHost?.stopListening() }
        }
    }

    var pendingAppWidgetId by remember { mutableIntStateOf(-1) }
    val configureWidgetLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val id = pendingAppWidgetId
        pendingAppWidgetId = -1
        if (result.resultCode == Activity.RESULT_OK && id > 0) {
            val info = AppWidgetManager.getInstance(context).getAppWidgetInfo(id)
            val label = info?.loadLabel(context.packageManager) ?: "Android Widget"
            DashboardLayoutManager.addExternalWidgetBlock(
                context = context,
                appWidgetId = id,
                label = label,
                minWidthDp = info?.minWidth ?: 320,
                minHeightDp = info?.minHeight ?: 180
            )
            revisionTick++
        } else if (id > 0) {
            runCatching { appWidgetHost?.deleteAppWidgetId(id) }
        }
    }

    val pickWidgetLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        val appWidgetId = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1) ?: -1
        if (result.resultCode == Activity.RESULT_OK && appWidgetId > 0) {
            val mgr = AppWidgetManager.getInstance(context)
            val info = mgr.getAppWidgetInfo(appWidgetId)
            if (info?.configure != null) {
                pendingAppWidgetId = appWidgetId
                val cfgIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
                    component = info.configure
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                }
                runCatching { configureWidgetLauncher.launch(cfgIntent) }
            } else {
                val label = info?.loadLabel(context.packageManager) ?: "Android Widget"
                DashboardLayoutManager.addExternalWidgetBlock(
                    context = context,
                    appWidgetId = appWidgetId,
                    label = label,
                    minWidthDp = info?.minWidth ?: 320,
                    minHeightDp = info?.minHeight ?: 180
                )
                revisionTick++
            }
        } else if (appWidgetId > 0) {
            runCatching { appWidgetHost?.deleteAppWidgetId(appWidgetId) }
        }
    }

    LaunchedEffect(Unit) {
        DashboardLayoutManager.ensureLoaded()
        while (true) {
            delay(500L)
            SettingsStore.resolveIsNight(context)
            CarProjectionManager.refreshStatusSummary(context)
            revisionTick++
        }
    }

    val isNight = SettingsStore.isNightTheme && revisionTick >= 0
    val isPro = SettingsStore.isProActive && revisionTick >= 0

    val bgBrush = if (isNight) {
        Brush.verticalGradient(
            colors = listOf(Color(0xFF060A14), Color(0xFF0B1324), Color(0xFF050811))
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(Color(0xFFEFF4FA), Color(0xFFE2E8F0), Color(0xFFCBD5E1))
        )
    }

    val cardBg = if (isNight) Color(0xFF0D1526) else Color.White
    val cardBorder = if (isNight) Color(0xFF1D2C46) else Color(0xFFD8E1EB)
    val textPrimary = if (isNight) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textSecondary = if (isNight) Color(0xFF94A3B8) else Color(0xFF475569)
    val accentBlue = if (isNight) Color(0xFF38BDF8) else Color(0xFF2563EB)
    val accentGreen = if (isNight) Color(0xFF34D399) else Color(0xFF059669)
    val accentAmber = if (isNight) Color(0xFFFBBF24) else Color(0xFFD97706)
    val accentRed = Color(0xFFEF4444)

    @Composable
    fun RenderBlockContent(block: DashboardBlockItem, modifier: Modifier = Modifier) {
        Box(modifier = modifier) {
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
                        onOpenCustomCurve = {
                            selectedTab = 0
                            showSettingsDialog = true
                        },
                        onOpenSafetyLimiter = {
                            selectedTab = 4
                            showSettingsDialog = true
                        },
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
                        onRefreshClick = {
                            ProDriveFeaturesManager.checkWeatherAndIceRisk(
                                context,
                                SettingsStore.lastLatitude,
                                SettingsStore.lastLongitude
                            )
                            revisionTick++
                        }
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
                            SettingsStore.lastHuIp = it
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
                        onRequirePro = {
                            selectedTab = 6
                            showSettingsDialog = true
                        }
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Твоя фирменная верхняя шапка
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
                onStateChanged = { revisionTick++ },
                onExitApp = {
                    onExitApp()
                    (context as? Activity)?.finish()
                }
            )

            Spacer(Modifier.height(8.dp))

            // Компактная строка статуса и кнопка Карандаша (Кастомизация экрана)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = AppStrings.tr(
                        "Ассистент «${SettingsStore.resolveAssistantDisplayName()}» • ${SettingsStore.voiceEngineStatus}",
                        "Assistant \"${SettingsStore.resolveAssistantDisplayName()}\" • ${SettingsStore.voiceEngineStatus}"
                    ),
                    color = textSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f)
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isEditMode) accentAmber else cardBg,
                    border = BorderStroke(
                        1.dp,
                        if (isEditMode) accentAmber else cardBorder
                    ),
                    modifier = Modifier.clickable {
                        isEditMode = !isEditMode
                        if (!isEditMode) {
                            SettingsStore.save(context)
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Customize Screen",
                            tint = if (isEditMode) Color.Black else accentBlue,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isEditMode) {
                                AppStrings.tr("Готово", "Done")
                            } else {
                                AppStrings.tr("Настроить экран", "Edit Screen")
                            },
                            color = if (isEditMode) Color.Black else textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (isEditMode) {
                Spacer(Modifier.height(8.dp))
                DashboardCustomizerToolbar(
                    currentMode = layoutMode,
                    isNight = isNight,
                    cardBorder = cardBorder,
                    textPrimary = textPrimary,
                    accentBlue = accentBlue,
                    accentGreen = accentGreen,
                    onSelectMode = { nextMode ->
                        layoutMode = nextMode
                        SettingsStore.dashboardLayoutMode = nextMode
                        SettingsStore.save(context)
                        revisionTick++
                    },
                    onOpenAddDialog = { showAddWidgetDialog = true },
                    onResetDefault = {
                        DashboardLayoutManager.resetToDefault(saveToDisk = true, context = context)
                        revisionTick++
                    },
                    onExitEditMode = {
                        isEditMode = false
                        SettingsStore.save(context)
                    }
                )
            }

            Spacer(Modifier.height(10.dp))

            val activeBlocks = remember(revisionTick, DashboardLayoutManager.layoutRevision, freeformDragTick) {
                DashboardLayoutManager.blocks.toList()
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val effectiveMode = when {
                    layoutMode == DashboardLayoutMode.FREEFORM -> DashboardLayoutMode.FREEFORM
                    layoutMode == DashboardLayoutMode.TWO_COLUMNS && maxWidth >= 560.dp -> DashboardLayoutMode.TWO_COLUMNS
                    layoutMode == DashboardLayoutMode.TWO_COLUMNS && maxWidth < 560.dp -> DashboardLayoutMode.ONE_COLUMN
                    else -> DashboardLayoutMode.ONE_COLUMN
                }

                when (effectiveMode) {
                    DashboardLayoutMode.ONE_COLUMN -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            activeBlocks.forEach { block ->
                                EditableDashboardBlockContainer(
                                    block = block,
                                    isEditMode = isEditMode,
                                    isFreeformMode = false,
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
                                    onFreeformMoved = { _, _ -> },
                                    onFreeformResized = { _, _ -> },
                                    onFreeformGestureEnd = {},
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    RenderBlockContent(block, Modifier.fillMaxWidth())
                                }
                            }
                            Spacer(Modifier.height(24.dp))
                        }
                    }

                    DashboardLayoutMode.TWO_COLUMNS -> {
                        val leftCol = activeBlocks.filterIndexed { idx, _ -> idx % 2 == 0 }
                        val rightCol = activeBlocks.filterIndexed { idx, _ -> idx % 2 == 1 }

                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                leftCol.forEach { block ->
                                    EditableDashboardBlockContainer(
                                        block = block,
                                        isEditMode = isEditMode,
                                        isFreeformMode = false,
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
                                        onFreeformMoved = { _, _ -> },
                                        onFreeformResized = { _, _ -> },
                                        onFreeformGestureEnd = {},
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        RenderBlockContent(block, Modifier.fillMaxWidth())
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                rightCol.forEach { block ->
                                    EditableDashboardBlockContainer(
                                        block = block,
                                        isEditMode = isEditMode,
                                        isFreeformMode = false,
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
                                        onFreeformMoved = { _, _ -> },
                                        onFreeformResized = { _, _ -> },
                                        onFreeformGestureEnd = {},
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        RenderBlockContent(block, Modifier.fillMaxWidth())
                                    }
                                }
                            }
                        }
                    }

                    DashboardLayoutMode.FREEFORM -> {
                        val canvasWidthDp = maxOf(
                            maxWidth,
                            ((activeBlocks.maxOfOrNull { it.freeX + it.freeWidth } ?: 900f) + 60f).dp
                        )
                        val canvasHeightDp = maxOf(
                            maxHeight,
                            ((activeBlocks.maxOfOrNull { it.freeY + it.freeHeight } ?: 1100f) + 120f).dp
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .horizontalScroll(rememberScrollState())
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(canvasWidthDp)
                                    .height(canvasHeightDp)
                            ) {
                                activeBlocks.forEach { block ->
                                    EditableDashboardBlockContainer(
                                        block = block,
                                        isEditMode = isEditMode,
                                        isFreeformMode = true,
                                        accentBlue = accentBlue,
                                        accentRed = accentRed,
                                        onDelete = {
                                            DashboardLayoutManager.removeBlock(context, block.id, appWidgetHost)
                                            revisionTick++
                                        },
                                        onMoveOrder = {},
                                        onFreeformMoved = { dx, dy ->
                                            DashboardLayoutManager.updateFreeformGeometry(
                                                blockId = block.id,
                                                newX = block.freeX + dx,
                                                newY = block.freeY + dy
                                            )
                                            freeformDragTick++
                                        },
                                        onFreeformResized = { dw, dh ->
                                            DashboardLayoutManager.updateFreeformGeometry(
                                                blockId = block.id,
                                                newWidth = block.freeWidth + dw,
                                                newHeight = block.freeHeight + dh
                                            )
                                            freeformDragTick++
                                        },
                                        onFreeformGestureEnd = {
                                            DashboardLayoutManager.commitFreeformGeometry(context)
                                            revisionTick++
                                        },
                                        modifier = Modifier
                                            .offset(x = block.freeX.dp, y = block.freeY.dp)
                                            .width(block.freeWidth.dp)
                                            .height(block.freeHeight.dp)
                                    ) {
                                        RenderBlockContent(
                                            block = block,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showAddWidgetDialog) {
            AddDashboardBlockDialog(
                isPro = isPro,
                isNight = isNight,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accentBlue = accentBlue,
                accentAmber = accentAmber,
                onAddStandardBlock = { type ->
                    DashboardLayoutManager.addStandardBlock(context, type)
                    showAddWidgetDialog = false
                    revisionTick++
                },
                onPickSystemAndroidWidget = {
                    showAddWidgetDialog = false
                    val host = appWidgetHost
                    if (host == null) {
                        Toast.makeText(
                            context,
                            AppStrings.tr("Хост виджетов недоступен на этой прошивке", "AppWidgetHost unavailable"),
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        val allocatedId = host.allocateAppWidgetId()
                        val pickIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_PICK).apply {
                            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, allocatedId)
                        }
                        runCatching {
                            pickWidgetLauncher.launch(pickIntent)
                        }.onFailure {
                            host.deleteAppWidgetId(allocatedId)
                        }
                    }
                },
                onRequirePro = {
                    showAddWidgetDialog = false
                    selectedTab = 6
                    showSettingsDialog = true
                },
                onDismiss = { showAddWidgetDialog = false }
            )
        }

        VehicleFirstRunSetupDialog(
            context = context,
            splashVisible = splashVisible,
            isNight = isNight,
            onCompleted = { revisionTick++ }
        )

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
                onRequestAllPermissions = onRequestPermissions,
                onOrientationUpdated = onOrientationUpdated,
                onThemeUpdated = { revisionTick++ },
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

private fun contextOrNull(any: Any?) {
    // Заглушка для дефолтного колбэка выхода
}
