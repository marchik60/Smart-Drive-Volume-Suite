package com.smartvolume.pro.ui

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Bundle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Widgets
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.DashboardBlockItem
import com.smartvolume.pro.data.DashboardBlockType
import com.smartvolume.pro.data.DashboardLayoutManager
import com.smartvolume.pro.data.DashboardLayoutMode
import com.smartvolume.pro.data.SettingsStore

/**
 * Обёртка над любым блоком дашборда.
 * В режиме редактирования:
 * - полностью блокирует нажатия внутри карточки, чтобы не срабатывали кнопки;
 * - отображает красный крестик удаления в правом верхнем углу;
 * - в колоночных режимах даёт стрелки перемещения вверх/вниз;
 * - в произвольном режиме позволяет тянуть карточку за любое место и менять размер за угол.
 */
@Composable
fun EditableDashboardBlockContainer(
    block: DashboardBlockItem,
    isEditMode: Boolean,
    isFreeformMode: Boolean,
    accentBlue: Color,
    accentRed: Color,
    onDelete: () -> Unit,
    onMoveOrder: (Int) -> Unit,
    onFreeformMoved: (dxDp: Float, dyDp: Float) -> Unit,
    onFreeformResized: (dwDp: Float, dhDp: Float) -> Unit,
    onFreeformGestureEnd: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current

    Box(modifier = modifier) {
        content()

        if (isEditMode) {
            // Прозрачный щит-блокировщик нажатий + перетаскивание в произвольном холсте
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.Black.copy(alpha = 0.24f))
                    .border(
                        BorderStroke(2.dp, accentBlue.copy(alpha = 0.85f)),
                        RoundedCornerShape(22.dp)
                    )
                    .then(
                        if (isFreeformMode) {
                            Modifier.pointerInput(block.id) {
                                detectDragGestures(
                                    onDragEnd = { onFreeformGestureEnd() },
                                    onDragCancel = { onFreeformGestureEnd() }
                                ) { change, dragAmount ->
                                    change.consume()
                                    val dxDp = with(density) { dragAmount.x.toDp().value }
                                    val dyDp = with(density) { dragAmount.y.toDp().value }
                                    onFreeformMoved(dxDp, dyDp)
                                }
                            }
                        } else {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { /* Блокировка случайных кликов по кнопкам виджета */ }
                        }
                    )
            )

            // Плашка с названием блока в левом верхнем углу
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF0F172A).copy(alpha = 0.92f),
                border = BorderStroke(1.dp, accentBlue.copy(alpha = 0.65f)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
            ) {
                Text(
                    text = block.resolveTitle(),
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            // Красный крестик удаления в правом верхнем углу
            Surface(
                shape = CircleShape,
                color = accentRed,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(30.dp)
                    .clickable { onDelete() }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Delete block",
                        tint = Color.White,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            if (!isFreeformMode) {
                // Кнопки порядка вверх/вниз для 1 и 2 колонок
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF0F172A).copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, accentBlue),
                        modifier = Modifier
                            .size(30.dp)
                            .clickable { onMoveOrder(-1) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.ArrowUpward,
                                contentDescription = "Move Up",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF0F172A).copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, accentBlue),
                        modifier = Modifier
                            .size(30.dp)
                            .clickable { onMoveOrder(1) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.ArrowDownward,
                                contentDescription = "Move Down",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            } else {
                // Угловая ручка изменения размера (Resize) для произвольного холста
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accentBlue,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(32.dp)
                        .pointerInput(block.id) {
                            detectDragGestures(
                                onDragEnd = { onFreeformGestureEnd() },
                                onDragCancel = { onFreeformGestureEnd() }
                            ) { change, dragAmount ->
                                change.consume()
                                val dwDp = with(density) { dragAmount.x.toDp().value }
                                val dhDp = with(density) { dragAmount.y.toDp().value }
                                onFreeformResized(dwDp, dhDp)
                            }
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.OpenInFull,
                            contentDescription = "Resize Block",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Контейнер для стороннего системного Android-виджета (PRO).
 * Автоматически оборачивает его в фирменную стеклянную подложку Card3D и подгоняет размер.
 */
@Composable
fun ExternalAndroidWidgetCard(
    context: Context,
    block: DashboardBlockItem,
    appWidgetHost: AppWidgetHost?,
    isNight: Boolean,
    textPrimary: Color,
    textSecondary: Color,
    modifier: Modifier = Modifier
) {
    val widgetManager = remember { AppWidgetManager.getInstance(context) }
    val providerInfo: AppWidgetProviderInfo? = remember(block.appWidgetId) {
        if (block.appWidgetId > 0) widgetManager.getAppWidgetInfo(block.appWidgetId) else null
    }

    val targetHeightDp = if (SettingsStore.dashboardLayoutMode == DashboardLayoutMode.FREEFORM) {
        block.freeHeight.dp
    } else {
        (providerInfo?.minHeight?.let { (it / context.resources.displayMetrics.density).toInt() } ?: 170)
            .coerceIn(140, 320).dp
    }

    Card3D(
        isNight = isNight,
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(targetHeightDp)
    ) {
        if (appWidgetHost != null && providerInfo != null && block.appWidgetId > 0) {
            AndroidView(
                factory = { ctx ->
                    appWidgetHost.createView(ctx, block.appWidgetId, providerInfo).apply {
                        setAppWidget(block.appWidgetId, providerInfo)
                        val w = block.freeWidth.toInt().coerceAtLeast(200)
                        val h = targetHeightDp.value.toInt().coerceAtLeast(120)
                        runCatching {
                            updateAppWidgetOptions(
                                Bundle().apply {
                                    putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, w)
                                    putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, w)
                                    putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, h)
                                    putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h)
                                }
                            )
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
            )
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = block.resolveTitle(),
                    color = textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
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

/**
 * Нижняя панель управления режимом редактирования (карандаш).
 */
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
        color = if (isNight) Color(0xFF0D172A) else Color.White,
        border = BorderStroke(1.2.dp, accentBlue.copy(alpha = 0.65f)),
        shadowElevation = 10.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = AppStrings.tr("КОНСТРУКТОР ЭКРАНА", "SCREEN BUILDER"),
                    color = accentBlue,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onResetDefault,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.RestartAlt,
                            contentDescription = null,
                            tint = textPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = AppStrings.tr("Сброс", "Reset"),
                            color = textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Button(
                        onClick = onExitEditMode,
                        colors = ButtonDefaults.buttonColors(containerColor = accentGreen),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = AppStrings.tr("Готово", "Done"),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Переключатель раскладки: 1 колонка / 2 колонки / Произвольно
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    Triple(DashboardLayoutMode.ONE_COLUMN, AppStrings.tr("1 колонка", "1 Column"), Icons.Default.ViewAgenda),
                    Triple(DashboardLayoutMode.TWO_COLUMNS, AppStrings.tr("2 колонки", "2 Columns"), Icons.Default.GridView),
                    Triple(DashboardLayoutMode.FREEFORM, AppStrings.tr("Произвольно (холст)", "Freeform Canvas"), Icons.Default.DashboardCustomize)
                ).forEach { (mode, title, icon) ->
                    val selected = currentMode == mode
                    Surface(
                        shape = RoundedCornerShape(11.dp),
                        color = if (selected) accentBlue else cardBorder.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, if (selected) accentBlue else cardBorder),
                        modifier = Modifier.clickable { onSelectMode(mode) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (selected) Color.White else textPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = title,
                                color = if (selected) Color.White else textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Button(
                onClick = onOpenAddDialog,
                colors = ButtonDefaults.buttonColors(containerColor = accentBlue),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = AppStrings.tr(
                        "Добавить виджет или блок на экран",
                        "Add Widget or Block to Screen"
                    ),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

/**
 * Модальное окно добавления стандартных блоков (Free + PRO)
 * и сторонних системных Android-виджетов (только PRO).
 */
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
    var localTick by remember { mutableIntStateOf(0) }
    val standardTypes = remember {
        DashboardBlockType.entries.filter { it != DashboardBlockType.ANDROID_WIDGET }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(22.dp),
            color = if (isNight) Color(0xFF0A1222) else Color.White,
            border = BorderStroke(1.2.dp, cardBorder)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = AppStrings.tr("Добавить блок на главный экран", "Add Block to Main Screen"),
                        color = textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = cardBorder.copy(alpha = 0.45f),
                        modifier = Modifier.clickable { onDismiss() }
                    ) {
                        Box(modifier = Modifier.padding(6.dp)) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Кнопка выбора стороннего системного виджета Android (только PRO)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = accentAmber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accentAmber.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (isPro) {
                                onPickSystemAndroidWidget()
                            } else {
                                onRequirePro()
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (isPro) Icons.Default.Widgets else Icons.Default.Lock,
                            contentDescription = null,
                            tint = accentAmber,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = AppStrings.tr(
                                        "Сторонний виджет Android (Яндекс, Погода, Часы...)",
                                        "External Android Widget (Music, Weather, Clock...)"
                                    ),
                                    color = textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Surface(
                                    shape = RoundedCornerShape(5.dp),
                                    color = accentAmber.copy(alpha = 0.25f)
                                ) {
                                    Text(
                                        text = "PRO",
                                        color = accentAmber,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Text(
                                text = AppStrings.tr(
                                    "Автоматически помещается на фирменную 3D-подложку",
                                    "Automatically wrapped inside a matching 3D glass card"
                                ),
                                color = textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                Text(
                    text = AppStrings.tr("Стандартные виджеты приложения:", "Built-in App Widgets:"),
                    color = textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )

                LazyColumn(
                    modifier = Modifier.height(310.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(standardTypes) { type ->
                        val locked = type.proOnly && !isPro
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = cardBorder.copy(alpha = 0.22f),
                            border = BorderStroke(1.dp, cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (locked) {
                                        onRequirePro()
                                    } else {
                                        onAddStandardBlock(type)
                                        localTick++
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = AppStrings.tr(type.titleRu, type.titleEn),
                                            color = textPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (type.proOnly) {
                                            Surface(
                                                shape = RoundedCornerShape(5.dp),
                                                color = accentAmber.copy(alpha = 0.25f)
                                            ) {
                                                Text(
                                                    text = "PRO",
                                                    color = accentAmber,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = AppStrings.tr(type.descRu, type.descEn),
                                        color = textSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                                Icon(
                                    imageVector = if (locked) Icons.Default.Lock else Icons.Default.Add,
                                    contentDescription = null,
                                    tint = if (locked) accentAmber else accentBlue,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
