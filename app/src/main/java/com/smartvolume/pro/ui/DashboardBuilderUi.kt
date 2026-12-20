package com.smartvolume.pro.ui

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Bundle
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.DashboardBlockItem
import com.smartvolume.pro.data.DashboardBlockType
import com.smartvolume.pro.data.DashboardLayoutMode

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
    val isLeftColumn = blockIndex % 2 == 0

    // Логика стрелок строго по режиму:
    // - 1 колонка: только Вверх / Вниз
    // - 2 колонки: Вправо (если слева), Влево (если справа) + Вверх / Вниз в своей колонке
    // - Хаотично: стрелок нет вообще
    val canMoveUp = if (isTwoCols) blockIndex >= 2 else blockIndex > 0
    val canMoveDown = if (isTwoCols) blockIndex + 2 < totalBlocks else blockIndex < totalBlocks - 1
    val canMoveLeft = isTwoCols && !isLeftColumn
    val canMoveRight = isTwoCols && isLeftColumn && (blockIndex + 1 < totalBlocks)

    Box(
        modifier = if (isFreeform) {
            Modifier
                .width(block.freeWidth.dp)
                .height(block.freeHeight.dp)
        } else {
            Modifier.fillMaxWidth()
        }
    ) {
        // Само содержимое блока (когда isEditMode == false, касания идут напрямую в кнопки и сторонний виджет)
        Box(
            modifier = if (isFreeform) Modifier.fillMaxSize() else Modifier.fillMaxWidth(),
            content = content
        )

        if (isEditMode) {
            // Перехват нажатий поверх карточки/виджета только во время редактирования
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
                // ХАОТИЧНЫЙ РЕЖИМ: стрелок НЕТ — только плашка перетаскивания сверху по центру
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

                // Удаление блока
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

                // Изменение размера (правый нижний угол)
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
                // РЕЖИМ 1 ИЛИ 2 КОЛОНКИ: стрелки перемещения + удаление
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
                            onClick = { onMoveOrder(-1) }
                        )
                    }
                    if (canMoveRight) {
                        EditBadgeButton(
                            icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            bgColor = accentBlue,
                            onClick = { onMoveOrder(1) }
                        )
                    }
                    if (canMoveUp) {
                        EditBadgeButton(
                            icon = Icons.Default.KeyboardArrowUp,
                            bgColor = accentBlue,
                            onClick = { onMoveOrder(if (isTwoCols) -2 else -1) }
                        )
                    }
                    if (canMoveDown) {
                        EditBadgeButton(
                            icon = Icons.Default.KeyboardArrowDown,
                            bgColor = accentBlue,
                            onClick = { onMoveOrder(if (isTwoCols) 2 else 1) }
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
    val providerInfo: AppWidgetProviderInfo? = remember(widgetId) {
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
    var lastAppliedSizeKey by remember(widgetId) { mutableIntStateOf(0) }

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
                        "Виджет недоступен или был удалён из системы",
                        "Widget unavailable or removed from system"
                    ),
                    color = textSecondary,
                    fontSize = 11.sp
                )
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
    isPro: Boolean,
    isNight: Boolean,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentAmber: Color,
    onAddStandardBlock: (DashboardBlockType) -> Unit,
    onPickSystemAndroidWidget: () -> Unit,
    onRequirePro: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (isNight) Color(0xFF0F172A) else Color.White,
        title = {
            Text(
                text = AppStrings.tr("Добавить блок на экран", "Add Dashboard Block"),
                color = textPrimary,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 16.sp
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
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
        },
        confirmButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(AppStrings.tr("Закрыть", "Close"), color = textPrimary)
            }
        }
    )
}
