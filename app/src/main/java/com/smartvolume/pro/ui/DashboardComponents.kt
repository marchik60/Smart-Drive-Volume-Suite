package com.smartvolume.pro.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.AudioControlMethod
import com.smartvolume.pro.data.PresetMode
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.SpeedCurvePoint
import com.smartvolume.pro.service.SmartDriveForegroundService
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
fun MainTopHeader(
    context: Context,
    revisionTick: Int,
    cardBg: Color,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentAmber: Color,
    accentRed: Color,
    onOpenProTab: () -> Unit,
    onOpenSettings: () -> Unit,
    onStateChanged: () -> Unit,
    onExitApp: () -> Unit
) {
    val isPro = SettingsStore.isProActive || revisionTick < 0
    val currentMethod = SettingsStore.audioControlMethod

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                            text = AppStrings.tr("Smart Drive Suite", "Smart Drive Suite"),
                            color = textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isPro) accentAmber.copy(alpha = 0.22f) else accentBlue.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, if (isPro) accentAmber else accentBlue),
                            modifier = Modifier.clickable { onOpenProTab() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = null,
                                    tint = if (isPro) accentAmber else accentBlue,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = if (isPro) "PRO" else "FREE",
                                    color = if (isPro) accentAmber else accentBlue,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                    Text(
                        text = AppStrings.tr(
                            "Автозвук по скорости • Точка доступа • Голос • Безопасность",
                            "Speed Audio • Auto Hotspot • Voice • Safety"
                        ),
                        color = textSecondary,
                        fontSize = 11.sp
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accentBlue.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, accentBlue.copy(alpha = 0.55f)),
                        modifier = Modifier.clickable { onOpenSettings() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = null,
                                tint = accentBlue,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = AppStrings.tr("Настройки", "Settings"),
                                color = textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accentRed.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, accentRed.copy(alpha = 0.65f)),
                        modifier = Modifier.clickable { onExitApp() }
                    ) {
                        Box(
                            modifier = Modifier.padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = AppStrings.tr("Закрыть", "Exit"),
                                tint = accentRed,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = AppStrings.tr("Канал:", "Channel:"),
                    color = textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                listOf(
                    AudioControlMethod.STANDARD_MEDIA to AppStrings.tr("Медиа (Android)", "Media (Android)"),
                    AudioControlMethod.TYES_MCU_DIRECT to AppStrings.tr("Teyes / MCU", "Teyes / MCU"),
                    AudioControlMethod.ROOT_CMD_MEDIA to AppStrings.tr("Root / ГУ", "Root / HU")
                ).forEach { (method, label) ->
                    FilterChip(
                        selected = currentMethod == method,
                        onClick = {
                            SettingsStore.audioControlMethod = method
                            SettingsStore.save(context)
                            onStateChanged()
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accentBlue,
                            selectedLabelColor = Color.White,
                            labelColor = textPrimary
                        ),
                        label = { Text(label, fontSize = 11.sp) }
                    )
                }
            }
        }
    }
}

@Composable
fun InteractiveSpeedCurveEditor(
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
    var localTick by remember { mutableIntStateOf(0) }
    var selectedIdx by remember { mutableIntStateOf(0) }

    val points = remember(localTick, SettingsStore.customSpeedCurve) {
        SettingsStore.customSpeedCurve.sortedBy { it.speedKmh }.ifEmpty {
            listOf(
                SpeedCurvePoint(40, 2),
                SpeedCurvePoint(80, 5),
                SpeedCurvePoint(110, 8)
            )
        }
    }
    val safeSelectedIdx = selectedIdx.coerceIn(0, points.lastIndex)
    val selectedPoint = points[safeSelectedIdx]

    val minSpeed = 10f
    val maxSpeed = 200f
    val minBoost = -10f
    val maxBoost = 15f

    fun formatSignedBoost(v: Int): String = when {
        v > 0 -> "+$v"
        else -> "$v"
    }

    fun commitPoints(updated: List<SpeedCurvePoint>, focusSpeedKmh: Int? = null) {
        if (!isPro) {
            onProBlocked()
            return
        }
        val sorted = updated
            .map { SpeedCurvePoint(it.speedKmh.coerceIn(10, 200), it.boostSteps.coerceIn(-10, 15)) }
            .sortedBy { it.speedKmh }
        SettingsStore.activePreset = PresetMode.CUSTOM
        SettingsStore.setSpeedCurvePoints(sorted)
        SettingsStore.save(context)
        if (focusSpeedKmh != null) {
            val newIndex = SettingsStore.customSpeedCurve.indexOfFirst { it.speedKmh == focusSpeedKmh }
            if (newIndex >= 0) selectedIdx = newIndex
        } else {
            selectedIdx = selectedIdx.coerceIn(0, SettingsStore.customSpeedCurve.lastIndex)
        }
        localTick++
        onCurveModified()
    }

    fun addNewCurvePoint() {
        if (!isPro) {
            onProBlocked()
            return
        }
        if (points.size >= 12) return
        val existingSpeeds = points.map { it.speedKmh }.toSet()
        // Подбираем удобный узел с шагом 10 км/ч: сначала после выбранной точки, затем любой свободный кратный 10
        val candidateAfter = ((selectedPoint.speedKmh / 10) * 10 + 10).coerceAtMost(200)
        val newSpeed = if (candidateAfter !in existingSpeeds) {
            candidateAfter
        } else {
            (20..200 step 10).firstOrNull { it !in existingSpeeds }
                ?: (15..195 step 5).firstOrNull { it !in existingSpeeds }
                ?: return
        }
        val interpolatedBoost = SettingsStore.calculateTargetBoost(newSpeed).coerceIn(-10, 15)
        commitPoints(points + SpeedCurvePoint(newSpeed, interpolatedBoost), focusSpeedKmh = newSpeed)
    }

    fun removeSelectedPoint() {
        if (!isPro) {
            onProBlocked()
            return
        }
        if (points.size <= 1) return
        val mutable = points.toMutableList()
        mutable.removeAt(safeSelectedIdx)
        selectedIdx = (safeSelectedIdx - 1).coerceAtLeast(0)
        commitPoints(mutable)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cardBorder.copy(alpha = 0.22f),
        border = BorderStroke(1.dp, cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = AppStrings.tr(
                        "Свой график: Скорость → Громкость",
                        "Custom Curve: Speed → Volume"
                    ),
                    color = textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (!isPro) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.clickable { onProBlocked() }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = Color(0xFFF59E0B),
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "PRO",
                            color = Color(0xFFF59E0B),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            // Панель управления точками: добавить узел (+10 км/ч) и удалить выбранный
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { addNewCurvePoint() },
                    enabled = points.size < 12,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = accentGreen,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = AppStrings.tr("+ Точка (${points.size}/12)", "+ Point (${points.size}/12)"),
                        color = textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedButton(
                    onClick = { removeSelectedPoint() },
                    enabled = points.size > 1,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        tint = if (points.size > 1) Color(0xFFEF4444) else textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = AppStrings.tr("Удалить", "Remove"),
                        color = if (points.size > 1) textPrimary else textSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(175.dp)
                    .background(Color(0xFF091224), RoundedCornerShape(10.dp))
                    .pointerInput(points.size, isPro) {
                        detectTapGestures { offset ->
                            val padL = 32.dp.toPx()
                            val padR = 16.dp.toPx()
                            val padT = 16.dp.toPx()
                            val padB = 24.dp.toPx()
                            val w = (size.width - padL - padR).coerceAtLeast(1f)
                            val h = (size.height - padT - padB).coerceAtLeast(1f)

                            var nearest = 0
                            var bestDist = Float.MAX_VALUE
                            points.forEachIndexed { idx, pt ->
                                val px = padL + ((pt.speedKmh - minSpeed) / (maxSpeed - minSpeed)) * w
                                val py = padT + (1f - ((pt.boostSteps - minBoost) / (maxBoost - minBoost))) * h
                                val d = hypot(offset.x - px, offset.y - py)
                                if (d < bestDist) {
                                    bestDist = d
                                    nearest = idx
                                }
                            }
                            selectedIdx = nearest
                            if (!isPro) onProBlocked()
                        }
                    }
                    .pointerInput(points.size, isPro) {
                        detectDragGestures(
                            onDragStart = { startOffset ->
                                if (!isPro) {
                                    onProBlocked()
                                    return@detectDragGestures
                                }
                                val padL = 32.dp.toPx()
                                val padR = 16.dp.toPx()
                                val padT = 16.dp.toPx()
                                val padB = 24.dp.toPx()
                                val w = (size.width - padL - padR).coerceAtLeast(1f)
                                val h = (size.height - padT - padB).coerceAtLeast(1f)

                                var nearest = 0
                                var bestDist = Float.MAX_VALUE
                                points.forEachIndexed { idx, pt ->
                                    val px = padL + ((pt.speedKmh - minSpeed) / (maxSpeed - minSpeed)) * w
                                    val py = padT + (1f - ((pt.boostSteps - minBoost) / (maxBoost - minBoost))) * h
                                    val d = hypot(startOffset.x - px, startOffset.y - py)
                                    if (d < bestDist) {
                                        bestDist = d
                                        nearest = idx
                                    }
                                }
                                selectedIdx = nearest
                            },
                            onDrag = { change, _ ->
                                if (!isPro) return@detectDragGestures
                                change.consume()
                                val padL = 32.dp.toPx()
                                val padR = 16.dp.toPx()
                                val padT = 16.dp.toPx()
                                val padB = 24.dp.toPx()
                                val w = (size.width - padL - padR).coerceAtLeast(1f)
                                val h = (size.height - padT - padB).coerceAtLeast(1f)

                                val normX = ((change.position.x - padL) / w).coerceIn(0f, 1f)
                                val normY = (1f - ((change.position.y - padT) / h)).coerceIn(0f, 1f)

                                val currentList = SettingsStore.customSpeedCurve.sortedBy { it.speedKmh }
                                val idx = selectedIdx.coerceIn(0, currentList.lastIndex)

                                // Привязка скорости к шагу 10 км/ч с соблюдением порядка соседних точек
                                val rawSpeed = minSpeed + normX * (maxSpeed - minSpeed)
                                val snappedSpeed = ((rawSpeed / 10f).roundToInt() * 10).coerceIn(10, 200)
                                val minAllowed = if (idx > 0) currentList[idx - 1].speedKmh + 5 else 10
                                val maxAllowed = if (idx < currentList.lastIndex) currentList[idx + 1].speedKmh - 5 else 200
                                val newSpeed = snappedSpeed.coerceIn(
                                    minAllowed.coerceAtMost(maxAllowed),
                                    maxAllowed.coerceAtLeast(minAllowed)
                                )

                                val newBoost = (minBoost + normY * (maxBoost - minBoost)).roundToInt().coerceIn(-10, 15)

                                val mutable = currentList.toMutableList()
                                mutable[idx] = SpeedCurvePoint(newSpeed, newBoost)
                                SettingsStore.activePreset = PresetMode.CUSTOM
                                SettingsStore.setSpeedCurvePoints(mutable)
                                localTick++
                                onCurveModified()
                            },
                            onDragEnd = {
                                if (isPro) {
                                    SettingsStore.save(context)
                                }
                            }
                        )
                    }
            ) {
                val padL = 32.dp.toPx()
                val padR = 16.dp.toPx()
                val padT = 16.dp.toPx()
                val padB = 24.dp.toPx()
                val w = (size.width - padL - padR).coerceAtLeast(1f)
                val h = (size.height - padT - padB).coerceAtLeast(1f)

                fun yForBoost(boost: Float): Float =
                    padT + (1f - ((boost - minBoost) / (maxBoost - minBoost))) * h

                val zeroY = yForBoost(0f)

                // Горизонтальная сетка (-10, -5, 0, +5, +10, +15)
                listOf(-10f, -5f, 0f, 5f, 10f, 15f).forEach { level ->
                    val y = yForBoost(level)
                    val isZero = level == 0f
                    drawLine(
                        color = if (isZero) Color(0xFF64748B).copy(alpha = 0.75f) else Color(0xFF1E293B),
                        start = Offset(padL, y),
                        end = Offset(padL + w, y),
                        strokeWidth = if (isZero) 1.5.dp.toPx() else 1.dp.toPx(),
                        pathEffect = if (isZero) {
                            PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                        } else {
                            null
                        }
                    )
                }

                // Вертикальная сетка через каждые 20 км/ч (20..200)
                for (spd in 20..200 step 20) {
                    val x = padL + ((spd - minSpeed) / (maxSpeed - minSpeed)) * w
                    drawLine(
                        color = Color(0xFF1E293B),
                        start = Offset(x, padT),
                        end = Offset(x, padT + h),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                val coords = points.map { pt ->
                    val px = padL + ((pt.speedKmh - minSpeed) / (maxSpeed - minSpeed)) * w
                    val py = yForBoost(pt.boostSteps.toFloat())
                    Offset(px, py)
                }

                if (coords.isNotEmpty()) {
                    val fillPath = Path().apply {
                        moveTo(padL, zeroY)
                        lineTo(coords.first().x, zeroY)
                        coords.forEach { lineTo(it.x, it.y) }
                        lineTo(coords.last().x, zeroY)
                        close()
                    }
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                accentBlue.copy(alpha = 0.34f),
                                accentGreen.copy(alpha = 0.08f)
                            )
                        )
                    )

                    val linePath = Path().apply {
                        moveTo(padL, zeroY)
                        coords.forEach { lineTo(it.x, it.y) }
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
                }

                coords.forEachIndexed { idx, pt ->
                    val isSelected = idx == safeSelectedIdx
                    val isNegative = points[idx].boostSteps < 0
                    val dotColor = when {
                        isSelected -> Color(0xFFF59E0B)
                        isNegative -> Color(0xFFEF4444)
                        else -> accentGreen
                    }
                    drawCircle(
                        color = dotColor.copy(alpha = 0.32f),
                        radius = if (isSelected) 12.dp.toPx() else 8.dp.toPx(),
                        center = pt
                    )
                    drawCircle(
                        color = dotColor,
                        radius = if (isSelected) 6.5.dp.toPx() else 4.5.dp.toPx(),
                        center = pt
                    )
                }
            }

            // Лента чипов всех точек на кривой
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                points.forEachIndexed { idx, pt ->
                    val isSelected = idx == safeSelectedIdx
                    val badgeColor = when {
                        isSelected -> accentBlue
                        pt.boostSteps < 0 -> Color(0xFFEF4444)
                        else -> accentGreen
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) accentBlue.copy(alpha = 0.24f) else cardBorder.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, if (isSelected) accentBlue else cardBorder),
                        modifier = Modifier.clickable { selectedIdx = idx }
                    ) {
                        Text(
                            text = "${pt.speedKmh} км/ч → ${formatSignedBoost(pt.boostSteps)}",
                            color = if (isSelected) badgeColor else textSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Точная подстройка выбранной точки (+/- 10 км/ч и +/- 1 шаг громкости)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Регулировка скорости точки с шагом 10 км/ч
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = cardBorder.copy(alpha = 0.45f),
                        modifier = Modifier.clickable {
                            val minAllowed = if (safeSelectedIdx > 0) points[safeSelectedIdx - 1].speedKmh + 5 else 10
                            val targetSpeed = (selectedPoint.speedKmh - 10).coerceAtLeast(minAllowed)
                            val updated = points.toMutableList()
                            updated[safeSelectedIdx] = selectedPoint.copy(speedKmh = targetSpeed)
                            commitPoints(updated, focusSpeedKmh = targetSpeed)
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Remove,
                            contentDescription = null,
                            tint = textPrimary,
                            modifier = Modifier
                                .padding(6.dp)
                                .size(14.dp)
                        )
                    }
                    Text(
                        text = "${selectedPoint.speedKmh} км/ч",
                        color = textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = cardBorder.copy(alpha = 0.45f),
                        modifier = Modifier.clickable {
                            val maxAllowed = if (safeSelectedIdx < points.lastIndex) points[safeSelectedIdx + 1].speedKmh - 5 else 200
                            val targetSpeed = (selectedPoint.speedKmh + 10).coerceAtMost(maxAllowed)
                            val updated = points.toMutableList()
                            updated[safeSelectedIdx] = selectedPoint.copy(speedKmh = targetSpeed)
                            commitPoints(updated, focusSpeedKmh = targetSpeed)
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = textPrimary,
                            modifier = Modifier
                                .padding(6.dp)
                                .size(14.dp)
                        )
                    }
                }

                // Регулировка громкости точки (+ / -)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = cardBorder.copy(alpha = 0.45f),
                        modifier = Modifier.clickable {
                            val targetBoost = (selectedPoint.boostSteps - 1).coerceIn(-10, 15)
                            val updated = points.toMutableList()
                            updated[safeSelectedIdx] = selectedPoint.copy(boostSteps = targetBoost)
                            commitPoints(updated, focusSpeedKmh = selectedPoint.speedKmh)
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Remove,
                            contentDescription = null,
                            tint = textPrimary,
                            modifier = Modifier
                                .padding(6.dp)
                                .size(14.dp)
                        )
                    }
                    Text(
                        text = AppStrings.tr(
                            "Громк: ${formatSignedBoost(selectedPoint.boostSteps)}",
                            "Vol: ${formatSignedBoost(selectedPoint.boostSteps)}"
                        ),
                        color = if (selectedPoint.boostSteps < 0) Color(0xFFEF4444) else accentGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = cardBorder.copy(alpha = 0.45f),
                        modifier = Modifier.clickable {
                            val targetBoost = (selectedPoint.boostSteps + 1).coerceIn(-10, 15)
                            val updated = points.toMutableList()
                            updated[safeSelectedIdx] = selectedPoint.copy(boostSteps = targetBoost)
                            commitPoints(updated, focusSpeedKmh = selectedPoint.speedKmh)
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = textPrimary,
                            modifier = Modifier
                                .padding(6.dp)
                                .size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    textPrimary: Color,
    textSecondary: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                color = textSecondary,
                fontSize = 11.sp,
                lineHeight = 14.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
fun ProSectionDivider(accentAmber: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = accentAmber.copy(alpha = 0.45f)
        )
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = accentAmber.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, accentAmber.copy(alpha = 0.65f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = accentAmber,
                    modifier = Modifier.size(11.dp)
                )
                Text(
                    text = "PRO",
                    color = accentAmber,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = accentAmber.copy(alpha = 0.45f)
        )
    }
}

@Composable
fun ProSwitchRow(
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
            .clickable { onToggleAttempt(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    color = textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!isPro) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = accentAmber,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            Text(
                text = subtitle,
                color = textSecondary,
                fontSize = 11.sp,
                lineHeight = 14.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = { onToggleAttempt(it) }
        )
    }
}

@Composable
fun DividerLine(color: Color) {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 4.dp),
        color = color.copy(alpha = 0.6f)
    )
}

fun restartDriveService(context: Context, reloadVoice: Boolean = false) {
    val intent = Intent(context, SmartDriveForegroundService::class.java).apply {
        if (reloadVoice) {
            action = SmartDriveForegroundService.ACTION_RELOAD_VOICE
        }
    }
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.startForegroundService(context, intent)
        } else {
            context.startService(intent)
        }
    }
}

fun openOverlayPermission(context: Context) {
    runCatching {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
