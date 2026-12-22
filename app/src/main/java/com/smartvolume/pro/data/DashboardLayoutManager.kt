package com.smartvolume.pro.data

import android.app.ActivityOptions
import android.appwidget.AppWidgetHost
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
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
        val newItem = DashboardBlockItem(
            id = "blk_${type.name.lowercase()}_${System.currentTimeMillis()}",
            type = type,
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
        blocks.add(
            DashboardBlockItem(
                id = "widget_${appWidgetId}_${System.currentTimeMillis()}",
                type = DashboardBlockType.ANDROID_WIDGET,
                title = label,
                customTitle = label,
                appWidgetId = appWidgetId,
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

    fun moveBlockInOrder(context: Context, blockId: String, delta: Int) {
        val idx = blocks.indexOfFirst { it.id == blockId }
        if (idx < 0) return
        val target = (idx + delta).coerceIn(0, blocks.lastIndex)
        if (target == idx) return
        val item = blocks.removeAt(idx)
        blocks.add(target, item)
        commitAndSave(context)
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

    /**
     * Возвращает список всех запускаемых приложений для выбора окна.
     */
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
     * Запускает приложение в точных экранных координатах рамки (Freeform bounds) без Root.
     * На прошивках FYT / Teyes CC3 с ограничением на Freeform автоматически делает откат в Split-Screen.
     */
    fun launchAppInFrameBounds(context: Context, packageName: String, boundsPx: Rect): Boolean {
        if (packageName.isBlank()) return false
        val pm = context.packageManager
        val baseIntent = pm.getLaunchIntentForPackage(packageName) ?: return false

        // Попытка 1: Freeform-окно по координатам рамки (Android 7.0+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && boundsPx.width() >= 80 && boundsPx.height() >= 80) {
            val freeformIntent = Intent(baseIntent).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
            }
            val startedFreeform = runCatching {
                val opts = ActivityOptions.makeBasic()
                opts.setLaunchBounds(boundsPx)
                runCatching {
                    // WINDOWING_MODE_FREEFORM = 5 в AOSP WindowConfiguration
                    val method = ActivityOptions::class.java.getMethod(
                        "setLaunchWindowingMode",
                        Int::class.javaPrimitiveType
                    )
                    method.invoke(opts, 5)
                }
                context.startActivity(freeformIntent, opts.toBundle())
                true
            }.getOrDefault(false)
            if (startedFreeform) return true
        }

        // Попытка 2: Split-Screen рядом (работает на большинстве ГУ без Root)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val splitIntent = Intent(baseIntent).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
            }
            val startedSplit = runCatching {
                val opts = ActivityOptions.makeBasic()
                runCatching {
                    // WINDOWING_MODE_SPLIT_SCREEN_PRIMARY / SECONDARY = 3
                    val method = ActivityOptions::class.java.getMethod(
                        "setLaunchWindowingMode",
                        Int::class.javaPrimitiveType
                    )
                    method.invoke(opts, 3)
                }
                context.startActivity(splitIntent, opts.toBundle())
                true
            }.getOrDefault(false)
            if (startedSplit) return true
        }

        // Попытка 3: Обычный запуск поверх
        val fallbackIntent = Intent(baseIntent).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(fallbackIntent)
            true
        }.getOrDefault(false)
    }

    /**
     * Запускает выбранный навигатор в режиме FULLSCREEN, SPLIT или OVERLAY_POPUP.
     */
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
                    (screenW * 0.42f).toInt(),
                    (screenH * 0.08f).toInt(),
                    (screenW * 0.97f).toInt(),
                    (screenH * 0.88f).toInt()
                )
                launchAppInFrameBounds(context, targetPkg, popupRect)
            }
            "SPLIT" -> {
                val halfRect = Rect(screenW / 2, 0, screenW, screenH)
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
                list.add(
                    DashboardBlockItem(
                        id = obj.optString("id", "blk_$i"),
                        type = type,
                        title = title,
                        customTitle = customTitle,
                        packageName = obj.optString("packageName", ""),
                        appWidgetId = obj.optInt("appWidgetId", -1),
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
