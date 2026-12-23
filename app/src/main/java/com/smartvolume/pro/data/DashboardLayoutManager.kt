package com.smartvolume.pro.data

import android.app.ActivityOptions
import android.appwidget.AppWidgetHost
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

enum class DashboardLayoutMode {
    ONE_COLUMN,
    TWO_COLUMNS,
    FREEFORM
}

enum class DashboardBlockType {
    TELEMETRY,
    AUDIO_MEDIA,
    WEATHER,
    NAVIGATION_HUD,
    PROJECTION,
    QUICK_TOGGLES,
    CAR_LOCATOR,
    SCREEN_CAST,
    ANDROID_WIDGET,
    APP_WINDOW
}

data class InstalledAppEntry(
    val packageName: String,
    val label: String
)

data class NavHudState(
    val active: Boolean = false,
    val maneuverArrow: String = "⬆️",
    val distanceText: String = "",
    val etaText: String = "",
    val instructionText: String = "",
    val appName: String = ""
)

data class DashboardBlockItem(
    val id: String,
    val type: DashboardBlockType,
    val title: String = "",
    val customTitle: String = "",
    val packageName: String = "",
    val appWidgetId: Int = -1,
    val columnIndex: Int = 0,
    val freeX: Float = 16f,
    val freeY: Float = 16f,
    val freeWidth: Float = 340f,
    val freeHeight: Float = 240f,
    val savedWidthDp: Float = 340f,
    val savedHeightDp: Float = 240f,
    val isMinimized: Boolean = false
) {
    fun resolveTitle(): String {
        return customTitle.ifBlank { title }.ifBlank {
            packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }
    }
}

object DashboardLayoutManager {
    const val APP_WIDGET_HOST_ID = 4096

    val blocks = mutableStateListOf<DashboardBlockItem>()
    var layoutRevision by mutableIntStateOf(0)
    var navHud by mutableStateOf(NavHudState())

    private var loaded = false

    @Volatile
    private var cachedRootAvailable: Boolean? = null

    fun isRootAvailable(): Boolean {
        cachedRootAvailable?.let { return it }
        val available = runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
            val code = proc.waitFor()
            code == 0
        }.getOrDefault(false)
        cachedRootAvailable = available
        return available
    }

    fun execRootCommand(cmd: String): Boolean {
        return runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
            proc.waitFor() == 0
        }.getOrDefault(false)
    }

    fun ensureFreeformWindowSupport(context: Context): Boolean {
        val alreadyEnabled = runCatching {
            Settings.Global.getInt(context.contentResolver, "enable_freeform_support", 0) == 1
        }.getOrDefault(false)
        if (alreadyEnabled) return true

        if (isRootAvailable()) {
            execRootCommand("settings put global enable_freeform_support 1")
            execRootCommand("settings put global force_resizable_activities 1")
            return runCatching {
                Settings.Global.getInt(context.contentResolver, "enable_freeform_support", 0) == 1
            }.getOrDefault(true)
        }
        return false
    }

    fun updateNavHud(state: NavHudState) {
        navHud = state
        layoutRevision++
    }

    fun clearNavHud() {
        if (navHud.active) {
            navHud = NavHudState()
            layoutRevision++
        }
    }

    fun ensureLoaded() {
        if (loaded && blocks.isNotEmpty()) return
        val raw = SettingsStore.dashboardBlocksSerialized
        if (raw.isNotBlank()) {
            val parsed = deserializeBlocks(raw)
            if (parsed.isNotEmpty()) {
                blocks.clear()
                blocks.addAll(parsed)
                loaded = true
                layoutRevision++
                return
            }
        }
        resetToDefault(saveToDisk = false, context = null)
        loaded = true
    }

    fun resetToDefault(saveToDisk: Boolean, context: Context?) {
        blocks.clear()
        blocks.addAll(
            listOf(
                DashboardBlockItem(
                    id = "blk_telemetry",
                    type = DashboardBlockType.TELEMETRY,
                    columnIndex = 0,
                    freeX = 12f,
                    freeY = 12f,
                    freeWidth = 380f,
                    freeHeight = 270f,
                    savedWidthDp = 380f,
                    savedHeightDp = 270f
                ),
                DashboardBlockItem(
                    id = "blk_nav",
                    type = DashboardBlockType.NAVIGATION_HUD,
                    columnIndex = 1,
                    freeX = 406f,
                    freeY = 12f,
                    freeWidth = 360f,
                    freeHeight = 220f,
                    savedWidthDp = 360f,
                    savedHeightDp = 220f
                ),
                DashboardBlockItem(
                    id = "blk_weather",
                    type = DashboardBlockType.WEATHER,
                    columnIndex = 0,
                    freeX = 12f,
                    freeY = 296f,
                    freeWidth = 380f,
                    freeHeight = 190f,
                    savedWidthDp = 380f,
                    savedHeightDp = 190f
                ),
                DashboardBlockItem(
                    id = "blk_quick",
                    type = DashboardBlockType.QUICK_TOGGLES,
                    columnIndex = 1,
                    freeX = 406f,
                    freeY = 246f,
                    freeWidth = 360f,
                    freeHeight = 190f,
                    savedWidthDp = 360f,
                    savedHeightDp = 190f
                ),
                DashboardBlockItem(
                    id = "blk_projection",
                    type = DashboardBlockType.PROJECTION,
                    columnIndex = 0,
                    freeX = 12f,
                    freeY = 500f,
                    freeWidth = 380f,
                    freeHeight = 210f,
                    savedWidthDp = 380f,
                    savedHeightDp = 210f
                ),
                DashboardBlockItem(
                    id = "blk_locator",
                    type = DashboardBlockType.CAR_LOCATOR,
                    columnIndex = 1,
                    freeX = 406f,
                    freeY = 450f,
                    freeWidth = 360f,
                    freeHeight = 180f,
                    savedWidthDp = 360f,
                    savedHeightDp = 180f
                )
            )
        )
        layoutRevision++
        if (saveToDisk && context != null) {
            SettingsStore.dashboardBlocksSerialized = serializeBlocks()
            SettingsStore.save(context)
        }
    }

    fun addStandardBlock(context: Context, type: DashboardBlockType) {
        ensureLoaded()
        val idx = blocks.size
        val leftCount = blocks.count { it.columnIndex == 0 }
        val rightCount = blocks.count { it.columnIndex == 1 }
        val targetCol = if (leftCount <= rightCount) 0 else 1
        val newItem = DashboardBlockItem(
            id = "blk_${type.name.lowercase()}_${System.currentTimeMillis()}",
            type = type,
            columnIndex = targetCol,
            freeX = 20f + (idx % 3) * 24f,
            freeY = 20f + (idx % 4) * 28f,
            freeWidth = 360f,
            freeHeight = 220f,
            savedWidthDp = 360f,
            savedHeightDp = 220f
        )
        blocks.add(newItem)
        commitAndSave(context)
    }

    fun addExternalWidgetBlock(
        context: Context,
        appWidgetId: Int,
        label: String,
        minWidthDp: Int,
        minHeightDp: Int
    ) {
        ensureLoaded()
        val w = minWidthDp.toFloat().coerceIn(220f, 640f)
        val h = minHeightDp.toFloat().coerceIn(140f, 480f)
        val leftCount = blocks.count { it.columnIndex == 0 }
        val rightCount = blocks.count { it.columnIndex == 1 }
        blocks.add(
            DashboardBlockItem(
                id = "widget_${appWidgetId}_${System.currentTimeMillis()}",
                type = DashboardBlockType.ANDROID_WIDGET,
                title = label,
                customTitle = label,
                appWidgetId = appWidgetId,
                columnIndex = if (leftCount <= rightCount) 0 else 1,
                freeX = 24f,
                freeY = 24f,
                freeWidth = w,
                freeHeight = h,
                savedWidthDp = w,
                savedHeightDp = h
            )
        )
        commitAndSave(context)
    }

    fun addAppWindowBlock(context: Context, packageName: String, label: String) {
        ensureLoaded()
        val defaultW = 420f
        val defaultH = 310f
        blocks.add(
            DashboardBlockItem(
                id = "appwin_${packageName}_${System.currentTimeMillis()}",
                type = DashboardBlockType.APP_WINDOW,
                title = label,
                customTitle = label,
                packageName = packageName,
                columnIndex = 1,
                freeX = 24f,
                freeY = 24f,
                freeWidth = defaultW,
                freeHeight = defaultH,
                savedWidthDp = defaultW,
                savedHeightDp = defaultH,
                isMinimized = false
            )
        )
        SettingsStore.dashboardLayoutMode = DashboardLayoutMode.FREEFORM
        SettingsStore.dashboardGridColumns = 0
        commitAndSave(context)
    }

    fun removeBlock(context: Context, blockId: String, appWidgetHost: AppWidgetHost? = null) {
        val idx = blocks.indexOfFirst { it.id == blockId }
        if (idx >= 0) {
            val removed = blocks.removeAt(idx)
            if (removed.type == DashboardBlockType.ANDROID_WIDGET && removed.appWidgetId > 0) {
                runCatching { appWidgetHost?.deleteAppWidgetId(removed.appWidgetId) }
            }
            commitAndSave(context)
        }
    }

    fun moveBlockToColumn(context: Context, blockId: String, targetColumn: Int) {
        val idx = blocks.indexOfFirst { it.id == blockId }
        if (idx < 0) return
        val cur = blocks[idx]
        val clampedCol = targetColumn.coerceIn(0, 1)
        if (cur.columnIndex == clampedCol) return
        blocks[idx] = cur.copy(columnIndex = clampedCol)
        commitAndSave(context)
    }

    fun moveBlockVerticalInColumn(context: Context, blockId: String, direction: Int, isTwoColumns: Boolean) {
        val idx = blocks.indexOfFirst { it.id == blockId }
        if (idx < 0) return
        val cur = blocks[idx]

        val sameColIndices = if (isTwoColumns) {
            blocks.indices.filter { blocks[it].columnIndex == cur.columnIndex }
        } else {
            blocks.indices.toList()
        }

        val posInCol = sameColIndices.indexOf(idx)
        if (posInCol < 0) return
        val targetPosInCol = (posInCol + if (direction > 0) 1 else -1).coerceIn(0, sameColIndices.lastIndex)
        if (targetPosInCol == posInCol) return

        val swapIdx = sameColIndices[targetPosInCol]
        val neighbor = blocks[swapIdx]
        blocks[idx] = neighbor
        blocks[swapIdx] = cur
        commitAndSave(context)
    }

    fun moveBlockInOrder(context: Context, blockId: String, delta: Int) {
        moveBlockVerticalInColumn(context, blockId, delta, isTwoColumns = false)
    }

    fun updateFreeformGeometry(
        blockId: String,
        newX: Float? = null,
        newY: Float? = null,
        newWidth: Float? = null,
        newHeight: Float? = null
    ) {
        val idx = blocks.indexOfFirst { it.id == blockId }
        if (idx < 0) return
        val cur = blocks[idx]
        val clampedW = (newWidth ?: cur.freeWidth).coerceIn(200f, 960f)
        val clampedH = (newHeight ?: cur.freeHeight).coerceIn(120f, 760f)
        blocks[idx] = cur.copy(
            freeX = (newX ?: cur.freeX).coerceAtLeast(0f),
            freeY = (newY ?: cur.freeY).coerceAtLeast(0f),
            freeWidth = clampedW,
            freeHeight = clampedH,
            savedWidthDp = if (!cur.isMinimized) clampedW else cur.savedWidthDp,
            savedHeightDp = if (!cur.isMinimized) clampedH else cur.savedHeightDp
        )
    }

    fun setAppWindowMinimized(context: Context, blockId: String, minimized: Boolean) {
        val idx = blocks.indexOfFirst { it.id == blockId }
        if (idx < 0) return
        val cur = blocks[idx]
        blocks[idx] = if (minimized) {
            val capturedW = cur.freeWidth.takeIf { it >= 220f } ?: cur.savedWidthDp.coerceAtLeast(360f)
            val capturedH = cur.freeHeight.takeIf { it >= 160f } ?: cur.savedHeightDp.coerceAtLeast(260f)
            cur.copy(
                savedWidthDp = capturedW,
                savedHeightDp = capturedH,
                freeHeight = 64f,
                isMinimized = true
            )
        } else {
            val restoredW = cur.savedWidthDp.coerceIn(240f, 960f)
            val restoredH = cur.savedHeightDp.coerceIn(180f, 760f)
            cur.copy(
                freeWidth = restoredW,
                freeHeight = restoredH,
                isMinimized = false
            )
        }
        commitAndSave(context)
    }

    fun restoreAppWindowFromMinimized(context: Context, blockId: String) {
        setAppWindowMinimized(context, blockId, minimized = false)
    }

    fun commitFreeformGeometry(context: Context) {
        commitAndSave(context)
    }

    fun getLaunchableApps(context: Context): List<InstalledAppEntry> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = runCatching {
            pm.queryIntentActivities(mainIntent, 0)
        }.getOrDefault(emptyList())

        val seen = HashSet<String>()
        val result = ArrayList<InstalledAppEntry>()
        for (ri in resolveInfos) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == context.packageName || !seen.add(pkg)) continue
            val label = runCatching { ri.loadLabel(pm).toString().trim() }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?: pkg
            result.add(InstalledAppEntry(pkg, label))
        }
        return result.sortedBy { it.label.lowercase() }
    }

    /**
     * Запускает приложение на указанном VirtualDisplay (через am start --display <id>),
     * чтобы оно рендерилось строго внутри SurfaceView виджета без раздвоения экрана.
     */
    fun launchAppOnVirtualDisplay(context: Context, packageName: String, displayId: Int): Boolean {
        if (packageName.isBlank() || displayId <= 0) return false
        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage(packageName) ?: return false
        val component = launchIntent.component?.flattenToShortString()

        if (isRootAvailable()) {
            val cmd = if (!component.isNullOrBlank()) {
                "am start --display $displayId -n$component --activity-reorder-to-front"
            } else {
                "monkey -p $packageName -c android.intent.category.LAUNCHER 1"
            }
            if (execRootCommand(cmd)) return true
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val started = runCatching {
                val opts = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
                val intent = Intent(launchIntent).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                }
                context.startActivity(intent, opts.toBundle())
                true
            }.getOrDefault(false)
            if (started) return true
        }
        return false
    }

    /**
     * Запускает приложение в плавающем Freeform-окне строго по координатам boundsPx
     * БЕЗ FLAG_ACTIVITY_LAUNCH_ADJACENT и БЕЗ принудительного Split-Screen прошивки.
     */
    fun launchAppInFrameBounds(context: Context, packageName: String, boundsPx: Rect): Boolean {
        if (packageName.isBlank()) return false
        val pm = context.packageManager
        val baseIntent = pm.getLaunchIntentForPackage(packageName) ?: return false

        val freeformEnabled = ensureFreeformWindowSupport(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && boundsPx.width() >= 80 && boundsPx.height() >= 80) {
            val freeformIntent = Intent(baseIntent).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
            }
            val startedFreeform = runCatching {
                val opts = ActivityOptions.makeBasic().setLaunchBounds(boundsPx)
                if (freeformEnabled) {
                    runCatching {
                        val method = ActivityOptions::class.java.getMethod(
                            "setLaunchWindowingMode",
                            Int::class.javaPrimitiveType
                        )
                        // 5 = WindowConfiguration.WINDOWING_MODE_FREEFORM
                        method.invoke(opts, 5)
                    }
                }
                context.startActivity(freeformIntent, opts.toBundle())
                true
            }.getOrDefault(false)
            if (startedFreeform) return true
        }

        // Если на устройстве без root freeform заблокирован системой — открываем чисто поверх без сплита
        val fallbackIntent = Intent(baseIntent).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        return runCatching {
            context.startActivity(fallbackIntent)
            true
        }.getOrDefault(false)
    }

    fun launchNavigatorWindow(
        context: Context,
        openMode: String = SettingsStore.navigatorWindowOpenMode
    ): Boolean {
        val preferred = SettingsStore.preferredNavigatorPackage
        val candidates = listOf(
            preferred,
            "ru.yandex.yandexnavi",
            "ru.yandex.yandexmaps",
            "ru.dublgis.dgismobile",
            "com.google.android.apps.maps"
        ).distinct().filter { it.isNotBlank() }

        val targetPkg = candidates.firstOrNull { pkg ->
            context.packageManager.getLaunchIntentForPackage(pkg) != null
        } ?: return false

        val metrics = context.resources.displayMetrics
        val screenW = metrics.widthPixels
        val screenH = metrics.heightPixels

        return when (openMode) {
            "OVERLAY_POPUP" -> {
                val popupRect = Rect(
                    (screenW * 0.45f).toInt(),
                    (screenH * 0.08f).toInt(),
                    (screenW * 0.98f).toInt(),
                    (screenH * 0.90f).toInt()
                )
                launchAppInFrameBounds(context, targetPkg, popupRect)
            }
            "SPLIT" -> {
                val halfRect = Rect(screenW / 2, 0, screenW, screenH)
                val intent = context.packageManager.getLaunchIntentForPackage(targetPkg) ?: return false
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
                    val opts = ActivityOptions.makeBasic().setLaunchBounds(halfRect)
                    runCatching {
                        context.startActivity(intent, opts.toBundle())
                        return true
                    }
                }
                launchAppInFrameBounds(context, targetPkg, halfRect)
            }
            else -> {
                val launch = context.packageManager.getLaunchIntentForPackage(targetPkg) ?: return false
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                runCatching {
                    context.startActivity(launch)
                    true
                }.getOrDefault(false)
            }
        }
    }

    private fun commitAndSave(context: Context) {
        layoutRevision++
        SettingsStore.dashboardBlocksSerialized = serializeBlocks()
        SettingsStore.save(context)
    }

    fun serializeBlocks(): String {
        val arr = JSONArray()
        blocks.forEach { b ->
            val obj = JSONObject().apply {
                put("id", b.id)
                put("type", b.type.name)
                put("title", b.title)
                put("customTitle", b.customTitle)
                put("packageName", b.packageName)
                put("appWidgetId", b.appWidgetId)
                put("columnIndex", b.columnIndex)
                put("freeX", b.freeX.toDouble())
                put("freeY", b.freeY.toDouble())
                put("freeWidth", b.freeWidth.toDouble())
                put("freeHeight", b.freeHeight.toDouble())
                put("savedWidthDp", b.savedWidthDp.toDouble())
                put("savedHeightDp", b.savedHeightDp.toDouble())
                put("isMinimized", b.isMinimized)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun deserializeBlocks(raw: String): List<DashboardBlockItem> {
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<DashboardBlockItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val type = runCatching {
                    DashboardBlockType.valueOf(obj.getString("type"))
                }.getOrNull() ?: continue
                val fw = obj.optDouble("freeWidth", 360.0).toFloat().coerceIn(200f, 960f)
                val fh = obj.optDouble("freeHeight", 240.0).toFloat().coerceIn(64f, 760f)
                val sw = obj.optDouble("savedWidthDp", fw.toDouble()).toFloat().coerceIn(240f, 960f)
                val sh = obj.optDouble("savedHeightDp", maxOf(fh, 240f).toDouble()).toFloat().coerceIn(180f, 760f)
                val minimized = obj.optBoolean("isMinimized", false)
                val title = obj.optString("title", "")
                val customTitle = obj.optString("customTitle", title)
                val colIdx = if (obj.has("columnIndex")) obj.optInt("columnIndex", i % 2).coerceIn(0, 1) else (i % 2)
                list.add(
                    DashboardBlockItem(
                        id = obj.optString("id", "blk_$i"),
                        type = type,
                        title = title,
                        customTitle = customTitle,
                        packageName = obj.optString("packageName", ""),
                        appWidgetId = obj.optInt("appWidgetId", -1),
                        columnIndex = colIdx,
                        freeX = obj.optDouble("freeX", 16.0).toFloat().coerceAtLeast(0f),
                        freeY = obj.optDouble("freeY", 16.0).toFloat().coerceAtLeast(0f),
                        freeWidth = if (minimized) fw else sw,
                        freeHeight = if (minimized) 64f else sh,
                        savedWidthDp = sw,
                        savedHeightDp = sh,
                        isMinimized = minimized
                    )
                )
            }
            list
        }.getOrElse { emptyList() }
    }
}
