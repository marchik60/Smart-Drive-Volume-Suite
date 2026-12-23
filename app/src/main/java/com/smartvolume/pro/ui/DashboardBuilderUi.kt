package com.smartvolume.pro.ui

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Splitscreen
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.DashboardBlockItem
import com.smartvolume.pro.data.DashboardBlockType
import com.smartvolume.pro.data.DashboardLayoutManager
import com.smartvolume.pro.data.DashboardLayoutMode
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
fun EditableDashboardBlockContainer(
    block: DashboardBlockItem,
    isEditMode: Boolean,
    layoutMode: DashboardLayoutMode,
    blockIndex: Int,
    totalBlocks: Int,
    accentBlue: Color,
    accentRed: Color,
    onDelete: () -> Unit,
    onMoveOrder: (Int) -> Unit,
    onMoveColumn: ((Int) -> Unit)? = null,
    onFreeformMoved: (dxDp: Float, dyDp: Float) -> Unit,
    onFreeformResized: (dwDp: Float, dhDp: Float) -> Unit,
    onFreeformGestureEnd: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current
    val currentOnMoved by rememberUpdatedState(onFreeformMoved)
    val currentOnResized by rememberUpdatedState(onFreeformResized)
    val currentOnGestureEnd by rememberUpdatedState(onFreeformGestureEnd)

    val isFreeform = layoutMode == DashboardLayoutMode.FREEFORM
    val isTwoCols = layoutMode == DashboardLayoutMode.TWO_COLUMNS
    val isLeftColumn = block.columnIndex == 0

    val canMoveUp = blockIndex > 0
    val canMoveDown = blockIndex < totalBlocks - 1
    val canMoveLeft = isTwoCols && !isLeftColumn
    val canMoveRight = isTwoCols && isLeftColumn

    Box(
        modifier = if (isFreeform) {
            Modifier
                .width(block.freeWidth.dp)
                .height(block.freeHeight.dp)
        } else {
            Modifier.fillMaxWidth()
        }
    ) {
        Box(
            modifier = if (isFreeform) Modifier.fillMaxSize() else Modifier.fillMaxWidth(),
            content = content
        )

        if (isEditMode) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(20.dp))
                    .background(accentBlue.copy(alpha = 0.08f))
                    .pointerInput(block.id) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
            )

            Surface(
                modifier = Modifier.matchParentSize(),
                shape = RoundedCornerShape(20.dp),
                color = Color.Transparent,
                border = BorderStroke(2.dp, accentBlue.copy(alpha = 0.85f))
            ) {}

            if (isFreeform) {
                Surface(
                    shape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp),
                    color = accentBlue,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .pointerInput(block.id) {
                            detectDragGestures(
                                onDragEnd = { currentOnGestureEnd() },
                                onDragCancel = { currentOnGestureEnd() }
                            ) { change, dragAmount ->
                                change.consume()
                                with(density) {
                                    currentOnMoved(dragAmount.x.toDp().value, dragAmount.y.toDp().value)
                                }
                            }
                        }
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.DragHandle,
                            contentDescription = "Drag widget",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = accentRed,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(28.dp)
                        .clickable { onDelete() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(topStart = 10.dp, bottomEnd = 18.dp),
                    color = accentBlue,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(28.dp)
                        .pointerInput(block.id) {
                            detectDragGestures(
                                onDragEnd = { currentOnGestureEnd() },
                                onDragCancel = { currentOnGestureEnd() }
                            ) { change, dragAmount ->
                                change.consume()
                                with(density) {
                                    currentOnResized(dragAmount.x.toDp().value, dragAmount.y.toDp().value)
                                }
                            }
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.OpenWith,
                            contentDescription = "Resize",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (canMoveLeft) {
                        EditBadgeButton(
                            icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            bgColor = accentBlue,
                            onClick = { onMoveColumn?.invoke(0) ?: onMoveOrder(-1) }
                        )
                    }
                    if (canMoveRight) {
                        EditBadgeButton(
                            icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            bgColor = accentBlue,
                            onClick = { onMoveColumn?.invoke(1) ?: onMoveOrder(1) }
                        )
                    }
                    if (canMoveUp) {
                        EditBadgeButton(
                            icon = Icons.Default.KeyboardArrowUp,
                            bgColor = accentBlue,
                            onClick = { onMoveOrder(-1) }
                        )
                    }
                    if (canMoveDown) {
                        EditBadgeButton(
                            icon = Icons.Default.KeyboardArrowDown,
                            bgColor = accentBlue,
                            onClick = { onMoveOrder(1) }
                        )
                    }
                    EditBadgeButton(
                        icon = Icons.Default.Delete,
                        bgColor = accentRed,
                        onClick = onDelete
                    )
                }
            }
        }
    }
}

@Composable
private fun EditBadgeButton(
    icon: ImageVector,
    bgColor: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = bgColor,
        shadowElevation = 4.dp,
        modifier = Modifier
            .size(30.dp)
            .clickable { onClick() }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun launchAppSplitScreen(context: Context, packageName: String): Boolean {
    if (packageName.isBlank()) return false
    val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
    intent.addFlags(
        Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
            Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        val startedSplit = runCatching {
            val opts = ActivityOptions.makeBasic()
            context.startActivity(intent, opts.toBundle())
            true
        }.getOrDefault(false)
        if (startedSplit) return true
    }
    return runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

@SuppressLint("ClickableViewAccessibility")
@Composable
fun EmbeddedAppWindowCard(
    context: Context,
    block: DashboardBlockItem,
    isEditMode: Boolean,
    splashVisible: Boolean,
    isNight: Boolean,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color
) {
    val targetH = block.freeHeight.toInt().coerceIn(140, 860)
    val cardBg = if (isNight) Color(0xCC111C33) else Color(0xF2FFFFFF)
    val cardBorder = if (isNight) Color(0xFF2B4268) else Color(0xFFB6CAE8)

    val appIconBitmap = remember(block.packageName) {
        loadAppIconBitmap(context, block.packageName)
    }

    val hasRoot = remember { DashboardLayoutManager.isRootAvailable() }
    var isEmbeddedActive by remember(block.id) { mutableStateOf(hasRoot) }
    var activeDisplayId by remember(block.id) { mutableIntStateOf(-1) }
    var virtualDisplayRef by remember(block.id) { mutableStateOf<VirtualDisplay?>(null) }
    var viewportBoundsPx by remember(block.id) { mutableStateOf<Rect?>(null) }

    DisposableEffect(block.id) {
        onDispose {
            runCatching { virtualDisplayRef?.release() }
            virtualDisplayRef = null
            activeDisplayId = -1
        }
    }

    fun launchInFreeformWindow() {
        if (isEditMode || splashVisible) return
        val rect = viewportBoundsPx
        val launched = if (rect != null && rect.width() >= 80 && rect.height() >= 80) {
            DashboardLayoutManager.launchAppInFrameBounds(context, block.packageName, rect)
        } else {
            DashboardLayoutManager.launchAppInFrameBounds(context, block.packageName, Rect(120, 80, 760, 520))
        }
        if (!launched) {
            Toast.makeText(
                context,
                AppStrings.tr("Приложение не установлено или недоступно", "App not installed or unavailable"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(targetH.dp),
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        border = BorderStroke(1.5.dp, accentBlue.copy(alpha = 0.65f))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (isNight) Color(0xFF0C1527) else Color(0xFFE6EEF9))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (appIconBitmap != null) {
                    Image(
                        bitmap = appIconBitmap,
                        contentDescription = null,
                        modifier = Modifier
                            .size(20.dp)
                            .clip(RoundedCornerShape(5.dp))
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Apps,
                        contentDescription = null,
                        tint = accentBlue,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = block.resolveTitle(),
                        color = textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isEmbeddedActive && activeDisplayId > 0) {
                            "Display #$activeDisplayId • ${block.freeWidth.roundToInt()}×${block.freeHeight.roundToInt()} dp"
                        } else {
                            "${block.freeWidth.roundToInt()}×${block.freeHeight.roundToInt()} dp"
                        },
                        color = textSecondary,
                        fontSize = 9.sp
                    )
                }

                if (hasRoot) {
                    if (isEmbeddedActive && activeDisplayId > 0) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = cardBorder.copy(alpha = 0.45f),
                            modifier = Modifier.clickable {
                                val dId = activeDisplayId
                                Thread {
                                    DashboardLayoutManager.execRootCommand("input -d $dId keyevent 4")
                                }.start()
                            }
                        ) {
                            Box(modifier = Modifier.padding(5.dp)) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back inside window",
                                    tint = textPrimary,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isEmbeddedActive) Color(0xFFEF4444).copy(alpha = 0.2f) else accentGreen.copy(alpha = 0.2f),
                        border = BorderStroke(
                            1.dp,
                            if (isEmbeddedActive) Color(0xFFEF4444).copy(alpha = 0.6f) else accentGreen.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier.clickable {
                            if (isEmbeddedActive) {
                                runCatching { virtualDisplayRef?.release() }
                                virtualDisplayRef = null
                                activeDisplayId = -1
                                isEmbeddedActive = false
                            } else {
                                isEmbeddedActive = true
                            }
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = if (isEmbeddedActive) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = if (isEmbeddedActive) Color(0xFFEF4444) else accentGreen,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = if (isEmbeddedActive) AppStrings.tr("Стоп", "Stop") else AppStrings.tr("Встроить", "Embed"),
                                color = textPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = accentGreen.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, accentGreen.copy(alpha = 0.55f)),
                        modifier = Modifier.clickable { launchInFreeformWindow() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.OpenInNew,
                                contentDescription = null,
                                tint = accentGreen,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = AppStrings.tr("В окно", "Window"),
                                color = textPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accentBlue.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, accentBlue.copy(alpha = 0.55f)),
                    modifier = Modifier.clickable {
                        launchAppSplitScreen(context, block.packageName)
                    }
                ) {
                    Box(modifier = Modifier.padding(5.dp)) {
                        Icon(
                            imageVector = Icons.Default.Splitscreen,
                            contentDescription = "Split Screen",
                            tint = accentBlue,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = cardBorder.copy(alpha = 0.45f),
                    modifier = Modifier.clickable {
                        val launch = context.packageManager.getLaunchIntentForPackage(block.packageName)
                        if (launch != null) {
                            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            runCatching { context.startActivity(launch) }
                        }
                    }
                ) {
                    Box(modifier = Modifier.padding(5.dp)) {
                        Icon(
                            imageVector = Icons.Default.Fullscreen,
                            contentDescription = "Full Screen",
                            tint = textPrimary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isNight) Color(0xFF070D19) else Color(0xFFF4F8FE))
                    .onGloballyPositioned { coords ->
                        val b = coords.boundsInWindow()
                        val newRect = Rect(
                            b.left.roundToInt(),
                            b.top.roundToInt(),
                            b.right.roundToInt(),
                            b.bottom.roundToInt()
                        )
                        if (viewportBoundsPx != newRect) {
                            viewportBoundsPx = newRect
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (hasRoot && isEmbeddedActive && !isEditMode) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            var downX = 0f
                            var downY = 0f
                            var downTime = 0L

                            SurfaceView(ctx).apply {
                                setZOrderMediaOverlay(true)
                                holder.addCallback(object : SurfaceHolder.Callback {
                                    override fun surfaceCreated(holder: SurfaceHolder) {
                                        val w = width.coerceAtLeast(320)
                                        val h = height.coerceAtLeast(240)
                                        val dpi = ctx.resources.displayMetrics.densityDpi
                                        val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
                                        runCatching { virtualDisplayRef?.release() }
                                        val vd = runCatching {
                                            dm.createVirtualDisplay(
                                                "SmartDrive_${block.id}",
                                                w,
                                                h,
                                                dpi,
                                                holder.surface,
                                                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or
                                                    DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
                                            )
                                        }.getOrNull()

                                        if (vd != null) {
                                            virtualDisplayRef = vd
                                            val dId = vd.display.displayId
                                            activeDisplayId = dId
                                            Thread {
                                                Thread.sleep(150L)
                                                DashboardLayoutManager.launchAppOnVirtualDisplay(
                                                    ctx,
                                                    block.packageName,
                                                    dId
                                                )
                                            }.start()
                                        }
                                    }

                                    override fun surfaceChanged(
                                        holder: SurfaceHolder,
                                        format: Int,
                                        width: Int,
                                        height: Int
                                    ) {
                                        if (width >= 160 && height >= 120) {
                                            val dpi = ctx.resources.displayMetrics.densityDpi
                                            runCatching {
                                                virtualDisplayRef?.resize(width, height, dpi)
                                            }
                                        }
                                    }

                                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                                        runCatching { virtualDisplayRef?.release() }
                                        virtualDisplayRef = null
                                        activeDisplayId = -1
                                    }
                                })

                                setOnTouchListener { _, event ->
                                    val dId = activeDisplayId
                                    if (dId <= 0) return@setOnTouchListener false
                                    when (event.actionMasked) {
                                        MotionEvent.ACTION_DOWN -> {
                                            downX = event.x
                                            downY = event.y
                                            downTime = System.currentTimeMillis()
                                            true
                                        }
                                        MotionEvent.ACTION_UP -> {
                                            val upX = event.x
                                            val upY = event.y
                                            val dist = hypot((upX - downX).toDouble(), (upY - downY).toDouble())
                                            val duration = (System.currentTimeMillis() - downTime).coerceIn(60L, 800L)
                                            Thread {
                                                if (dist < 18.0) {
                                                    DashboardLayoutManager.execRootCommand(
                                                        "input -d $dId tap ${upX.roundToInt()} ${upY.roundToInt()}"
                                                    )
                                                } else {
                                                    DashboardLayoutManager.execRootCommand(
                                                        "input -d $dId swipe ${downX.roundToInt()} ${downY.roundToInt()} ${upX.roundToInt()} ${upY.roundToInt()} $duration"
                                                    )
                                                }
                                            }.start()
                                            true
                                        }
                                        else -> true
                                    }
                                }
                            }
                        }
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable {
                                if (hasRoot) {
                                    isEmbeddedActive = true
                                } else {
                                    launchInFreeformWindow()
                                }
                            }
                            .padding(12.dp),
                    ) {
                        Spacer(Modifier.weight(1f))
                        if (appIconBitmap != null) {
                            Image(
                                bitmap = appIconBitmap,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                        }
                        Text(
                            text = block.resolveTitle(),
                            color = textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (hasRoot) {
                                AppStrings.tr(
                                    "Нажмите, чтобы встроить окно приложения прямо внутрь рамки",
                                    "Tap to embed the app window directly inside this frame"
                                )
                            } else {
                                AppStrings.tr(
                                    "Нажмите, чтобы открыть плавающее окно по координатам рамки (без сплита)",
                                    "Tap to open floating window in frame bounds (no split-screen)"
                                )
                            },
                            color = textSecondary,
                            fontSize = 11.sp
                        )
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private fun loadAppIconBitmap(context: Context, packageName: String) =
    runCatching {
        if (packageName.isBlank()) return@runCatching null
        val drawable = context.packageManager.getApplicationIcon(packageName)
        val w = drawable.intrinsicWidth.coerceIn(32, 96)
        val h = drawable.intrinsicHeight.coerceIn(32, 96)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        bmp.asImageBitmap()
    }.getOrNull()

@Composable
fun ExternalAndroidWidgetCard(
    context: Context,
    block: DashboardBlockItem,
    appWidgetHost: AppWidgetHost?,
    isNight: Boolean,
    textPrimary: Color,
    textSecondary: Color
) {
    val widgetId = block.appWidgetId
    var reloadNonce by remember(widgetId) { mutableIntStateOf(0) }

    DisposableEffect(appWidgetHost) {
        runCatching { appWidgetHost?.startListening() }
        onDispose { }
    }

    val providerInfo: AppWidgetProviderInfo? = remember(widgetId, reloadNonce) {
        if (widgetId > 0) {
            runCatching {
                AppWidgetManager.getInstance(context).getAppWidgetInfo(widgetId)
            }.getOrNull()
        } else {
            null
        }
    }

    val targetW = block.freeWidth.toInt().coerceIn(180, 900)
    val targetH = block.freeHeight.toInt().coerceIn(120, 720)
    var lastAppliedSizeKey by remember(widgetId, reloadNonce) { mutableIntStateOf(0) }

    val cardBg = if (isNight) Color(0xCC111C33) else Color(0xF2FFFFFF)
    val cardBorder = if (isNight) Color(0xFF233554) else Color(0xFFC5D5EC)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(targetH.dp),
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder)
    ) {
        if (appWidgetHost != null && widgetId > 0 && providerInfo != null) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp),
                factory = { ctx ->
                    runCatching {
                        val hostView = appWidgetHost.createView(ctx.applicationContext, widgetId, providerInfo)
                        hostView.setAppWidget(widgetId, providerInfo)
                        val opts = Bundle().apply {
                            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, targetW)
                            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, targetW)
                            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, targetH)
                            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, targetH)
                        }
                        hostView.updateAppWidgetOptions(opts)
                        lastAppliedSizeKey = targetW * 10000 + targetH
                        hostView
                    }.getOrElse {
                        android.widget.TextView(ctx).apply {
                            text = AppStrings.tr("Ошибка загрузки виджета", "Widget load error")
                        }
                    }
                },
                update = { view ->
                    val sizeKey = targetW * 10000 + targetH
                    if (view is AppWidgetHostView && lastAppliedSizeKey != sizeKey) {
                        lastAppliedSizeKey = sizeKey
                        runCatching {
                            val opts = Bundle().apply {
                                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, targetW)
                                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, targetW)
                                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, targetH)
                                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, targetH)
                            }
                            view.updateAppWidgetOptions(opts)
                            view.updateAppWidgetSize(null, targetW, targetH, targetW, targetH)
                        }
                    }
                }
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.Widgets,
                    contentDescription = null,
                    tint = textSecondary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = block.customTitle.ifBlank { AppStrings.tr("Сторонний виджет", "External Widget") },
                    color = textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Text(
                    text = AppStrings.tr(
                        "Виджет временно недоступен. Удалите карточку и добавьте виджет заново.",
                        "Widget unavailable. Remove card and re-add widget."
                    ),
                    color = textSecondary,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        runCatching { appWidgetHost?.startListening() }
                        reloadNonce++
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        tint = textPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = AppStrings.tr("Обновить", "Reload"),
                        color = textPrimary,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
fun DashboardCustomizerToolbar(
    currentMode: DashboardLayoutMode,
    isNight: Boolean,
    cardBorder: Color,
    textPrimary: Color,
    accentBlue: Color,
    accentGreen: Color,
    onSelectMode: (DashboardLayoutMode) -> Unit,
    onOpenAddDialog: () -> Unit,
    onResetDefault: () -> Unit,
    onExitEditMode: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isNight) Color(0xFF0F172A) else Color.White,
        border = BorderStroke(1.dp, accentBlue.copy(alpha = 0.55f)),
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(
                    DashboardLayoutMode.ONE_COLUMN to AppStrings.tr("1 колонка", "1 Column"),
                    DashboardLayoutMode.TWO_COLUMNS to AppStrings.tr("2 колонки", "2 Columns"),
                    DashboardLayoutMode.FREEFORM to AppStrings.tr("Хаотично", "Freeform")
                ).forEach { (mode, label) ->
                    val selected = currentMode == mode
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) accentBlue else cardBorder.copy(alpha = 0.35f),
                        modifier = Modifier.clickable { onSelectMode(mode) }
                    ) {
                        Text(
                            text = label,
                            color = if (selected) Color.White else textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onOpenAddDialog,
                    colors = ButtonDefaults.buttonColors(containerColor = accentBlue),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = AppStrings.tr("Добавить", "Add"),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = onResetDefault,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, tint = textPrimary, modifier = Modifier.size(16.dp))
                }

                Button(
                    onClick = onExitEditMode,
                    colors = ButtonDefaults.buttonColors(containerColor = accentGreen),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = AppStrings.tr("Готово", "Done"),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun AddDashboardBlockDialog(
    context: Context,
    isPro: Boolean,
    isNight: Boolean,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color,
    accentAmber: Color,
    onAddStandardBlock: (DashboardBlockType) -> Unit,
    onAddAppWindow: (packageName: String, appLabel: String) -> Unit,
    onPickSystemAndroidWidget: () -> Unit,
    onRequirePro: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectingApp by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val installedApps = remember(selectingApp) {
        if (selectingApp) DashboardLayoutManager.getLaunchableApps(context) else emptyList()
    }
    val quickRecommendedApps = remember(installedApps) {
        val preferredPkgs = listOf(
            "ru.yandex.yandexnavi" to "Яндекс Навигатор",
            "ru.yandex.music" to "Яндекс Музыка",
            "ru.dublgis.dgismobile" to "2ГИС",
            "org.telegram.messenger" to "Telegram",
            "com.google.android.youtube" to "YouTube"
        )
        preferredPkgs.mapNotNull { (pkg, fallbackLabel) ->
            installedApps.firstOrNull { it.packageName == pkg }
                ?: runCatching {
                    context.packageManager.getLaunchIntentForPackage(pkg)?.let {
                        com.smartvolume.pro.data.InstalledAppEntry(pkg, fallbackLabel)
                    }
                }.getOrNull()
        }
    }
    val filteredApps = remember(installedApps, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) installedApps
        else installedApps.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (isNight) Color(0xFF0F172A) else Color.White,
        title = {
            Text(
                text = if (selectingApp) {
                    AppStrings.tr("Выберите приложение для окна", "Select App for Window")
                } else {
                    AppStrings.tr("Добавить блок на экран", "Add Dashboard Block")
                },
                color = textPrimary,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 16.sp
            )
        },
        text = {
            if (selectingApp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = AppStrings.tr(
                            "После выбора экран переключится в режим «Хаотично», чтобы вы задали размер и положение рамки.",
                            "Layout switches to Freeform so you can size and position the app frame."
                        ),
                        color = textSecondary,
                        fontSize = 11.sp
                    )
                    if (quickRecommendedApps.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            quickRecommendedApps.forEach { app ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = accentBlue.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, accentBlue.copy(alpha = 0.55f)),
                                    modifier = Modifier.clickable {
                                        onAddAppWindow(app.packageName, app.label)
                                    }
                                ) {
                                    Text(
                                        text = app.label,
                                        color = accentBlue,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Default.Search, contentDescription = null, tint = textSecondary)
                        },
                        placeholder = {
                            Text(
                                text = AppStrings.tr("Поиск (Telegram, Навигатор...)", "Search (Telegram, Maps...)"),
                                color = textSecondary,
                                fontSize = 12.sp
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        filteredApps.forEach { app ->
                            val iconBmp = remember(app.packageName) {
                                loadAppIconBitmap(context, app.packageName)
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = cardBorder.copy(alpha = 0.24f),
                                border = BorderStroke(1.dp, cardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onAddAppWindow(app.packageName, app.label) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (iconBmp != null) {
                                        Image(
                                            bitmap = iconBmp,
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Apps,
                                            contentDescription = null,
                                            tint = accentBlue,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.label,
                                            color = textPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = app.packageName,
                                            color = textSecondary,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accentGreen.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, accentGreen.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectingApp = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Apps, contentDescription = null, tint = accentGreen)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = AppStrings.tr(
                                        "Окно приложения (Telegram, Навигатор...)",
                                        "App Window (Telegram, Maps, Media...)"
                                    ),
                                    color = textPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = AppStrings.tr(
                                        "Откроет хаотичный режим для настройки размера рамки",
                                        "Switches to Freeform to size & place the app frame"
                                    ),
                                    color = textSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accentBlue.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, accentBlue.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (isPro) onPickSystemAndroidWidget() else onRequirePro()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Widgets, contentDescription = null, tint = accentBlue)
                                Column {
                                    Text(
                                        text = AppStrings.tr("Виджет Android (сторонний)", "Android System Widget"),
                                        color = textPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        text = AppStrings.tr("Яндекс Музыка, Погода, Часы и др.", "Music, Weather, Clock widgets"),
                                        color = textSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            if (!isPro) {
                                Icon(Icons.Default.Lock, contentDescription = "PRO", tint = accentAmber, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    val standardItems = listOf(
                        DashboardBlockType.TELEMETRY to AppStrings.tr("Спидометр и Автозвук", "Speedometer & Auto-Volume"),
                        DashboardBlockType.WEATHER to AppStrings.tr("Погода и температура за бортом", "Weather & Outside Temp"),
                        DashboardBlockType.NAVIGATION_HUD to AppStrings.tr("Навигатор HUD и Якоря", "Navigation HUD & Anchors"),
                        DashboardBlockType.PROJECTION to AppStrings.tr("Проекция на ГУ (Android Auto / AirPlay)", "Head Unit Projection"),
                        DashboardBlockType.QUICK_TOGGLES to AppStrings.tr("Быстрые переключатели", "Quick Toggles"),
                        DashboardBlockType.CAR_LOCATOR to AppStrings.tr("Где машина (Парковка GPS)", "Car Locator (GPS Parking)"),
                        DashboardBlockType.SCREEN_CAST to AppStrings.tr("Трансляция экрана телефона", "Phone Screen Cast")
                    )

                    standardItems.forEach { (type, title) ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = cardBorder.copy(alpha = 0.25f),
                            border = BorderStroke(1.dp, cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onAddStandardBlock(type) }
                        ) {
                            Text(
                                text = title,
                                color = textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (selectingApp) {
                    OutlinedButton(onClick = { selectingApp = false }) {
                        Text(AppStrings.tr("Назад", "Back"), color = textPrimary)
                    }
                }
                OutlinedButton(onClick = onDismiss) {
                    Text(AppStrings.tr("Закрыть", "Close"), color = textPrimary)
                }
            }
        }
    )
}
