package com.smartvolume.pro.data

import android.app.ActivityOptions
import android.appwidget.AppWidgetHost
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

enum class DashboardLayoutMode {
    ONE_COLUMN,
    TWO_COLUMNS,
    FREEFORM
}

enum class DashboardBlockType(
    val titleRu: String,
    val titleEn: String,
    val descRu: String,
    val descEn: String,
    val proOnly: Boolean = false
) {
    TELEMETRY(
        titleRu = "Телеметрия, спидометр и звук",
        titleEn = "Telemetry, Speedometer & Audio",
        descRu = "3D-автомобиль, спидометр, громкость +/−, треки и плееры",
        descEn = "3D vehicle, speedometer, volume +/−, tracks & players"
    ),
    AUDIO_MEDIA(
        titleRu = "Звук и медиаплеер (доп. блок)",
        titleEn = "Audio & Media Player (Extra)",
        descRu = "Дополнительная карточка громкости и карусели плееров",
        descEn = "Extra volume +/−, mute & player carousel card"
    ),
    WEATHER(
        titleRu = "Погода и температура",
        titleEn = "Weather & Outside Temp",
        descRu = "Онлайн-прогноз, CAN-датчик и предупреждение о гололёде",
        descEn = "Live forecast, CAN sensor & ice warning"
    ),
    NAVIGATION_HUD(
        titleRu = "Навигатор (HUD / Окно в окне)",
        titleEn = "Navigation (HUD / PiP)",
        descRu = "Мини-окно навигатора или стрелки манёвров из уведомлений",
        descEn = "Mini navigator window or turn-by-turn HUD"
    ),
    PROJECTION(
        titleRu = "Проекция (AA / CarPlay)",
        titleEn = "Projection (AA / CarPlay)",
        descRu = "Android Auto, Apple CarPlay и экран iPhone по кабелю/Wi-Fi",
        descEn = "Android Auto, Apple CarPlay & iPhone screen mirror"
    ),
    QUICK_TOGGLES(
        titleRu = "Быстрые переключатели",
        titleEn = "Quick Toggles",
        descRu = "Оверлей, голосовой помощник и раздача Wi-Fi",
        descEn = "Floating bar, voice assistant & Wi-Fi hotspot"
    ),
    CAR_LOCATOR(
        titleRu = "Поиск автомобиля",
        titleEn = "Car Locator",
        descRu = "Координаты стоянки по Bluetooth и маршрут к машине",
        descEn = "Auto-saved parking spot & route back to car"
    ),
    SCREEN_CAST(
        titleRu = "Трансляция экрана на ГУ",
        titleEn = "Cast Screen to Head Unit",
        descRu = "Передача экрана смартфона на магнитолу по Wi-Fi (PRO)",
        descEn = "Stream phone screen to head unit over Wi-Fi (PRO)",
        proOnly = true
    ),
    ANDROID_WIDGET(
        titleRu = "Сторонний Android-виджет",
        titleEn = "External Android Widget",
        descRu = "Любой системный виджет (Яндекс Музыка, Погода, Часы) в 3D-рамке",
        descEn = "Any installed Android widget inside a 3D glass card",
        proOnly = true
    ),
    APP_WINDOW(
        titleRu = "Окно приложения",
        titleEn = "Embedded App Window",
        descRu = "Любое приложение (Telegram, Навигатор, YouTube) в настраиваемой рамке",
        descEn = "Any installed app (Telegram, Maps, Media) inside a framed window"
    )
}

data class DashboardBlockItem(
    val id: String,
    val type: DashboardBlockType,
    val appWidgetId: Int = -1,
    val customTitle: String = "",
    val freeX: Float = 16f,
    val freeY: Float = 16f,
    val freeWidth: Float = 360f,
    val freeHeight: Float = 240f,
    val packageName: String = ""
) {
    fun resolveTitle(): String {
        if (customTitle.isNotBlank()) return customTitle
        return AppStrings.tr(type.titleRu, type.titleEn)
    }
}

data class InstalledAppEntry(
    val packageName: String,
    val label: String
)

data class NavHudSnapshot(
    val active: Boolean = false,
    val packageName: String = "",
    val appName: String = "",
    val maneuverArrow: String = "⬆️",
    val distanceText: String = "",
    val instructionText: String = "",
    val etaText: String = "",
    val updatedAtMs: Long = 0L
)

object DashboardLayoutManager {

    const val APP_WIDGET_HOST_ID = 0x53445301

    val blocks: CopyOnWriteArrayList<DashboardBlockItem> = CopyOnWriteArrayList()

    @Volatile
    var navHud: NavHudSnapshot = NavHudSnapshot()

    @Volatile
    var layoutRevision: Int = 0

    fun ensureLoaded() {
        if (blocks.isNotEmpty()) return
        val raw = SettingsStore.dashboardBlocksSerialized
        if (raw.isNotBlank()) {
            val parsed = deserializeBlocks(raw).toMutableList()
            if (parsed.any { it.id == "blk_telemetry" } && parsed.any { it.id == "blk_audio" }) {
                parsed.removeAll { it.id == "blk_audio" }
            }
            if (parsed.isNotEmpty()) {
                blocks.clear()
                blocks.addAll(parsed)
                return
            }
        }
        resetToDefault(saveToDisk = false, context = null)
    }

    fun resetToDefault(saveToDisk: Boolean = true, context: Context? = null) {
        blocks.clear()
        blocks.addAll(
            listOf(
                DashboardBlockItem(
                    id = "blk_telemetry",
                    type = DashboardBlockType.TELEMETRY,
                    freeX = 12f,
                    freeY = 12f,
                    freeWidth = 420f,
                    freeHeight = 320f
                ),
                DashboardBlockItem(
                    id = "blk_weather",
                    type = DashboardBlockType.WEATHER,
                    freeX = 448f,
                    freeY = 12f,
                    freeWidth = 420f,
                    freeHeight = 175f
                ),
                DashboardBlockItem(
                    id = "blk_nav",
                    type = DashboardBlockType.NAVIGATION_HUD,
                    freeX = 448f,
                    freeY = 202f,
                    freeWidth = 420f,
                    freeHeight = 230f
                ),
                DashboardBlockItem(
                    id = "blk_projection",
                    type = DashboardBlockType.PROJECTION,
                    freeX = 12f,
                    freeY = 348f,
                    freeWidth = 420f,
                    freeHeight = 270f
                ),
                DashboardBlockItem(
                    id = "blk_toggles",
                    type = DashboardBlockType.QUICK_TOGGLES,
                    freeX = 448f,
                    freeY = 448f,
                    freeWidth = 420f,
                    freeHeight = 230f
                ),
                DashboardBlockItem(
                    id = "blk_locator",
                    type = DashboardBlockType.CAR_LOCATOR,
                    freeX = 12f,
                    freeY = 634f,
                    freeWidth = 420f,
                    freeHeight = 180f
                )
            )
        )
        layoutRevision++
        if (saveToDisk && context != null) {
            SettingsStore.save(context)
        }
    }

    fun addStandardBlock(context: Context, type: DashboardBlockType): Boolean {
        if (type.proOnly && !SettingsStore.isProActive) return false
        val index = blocks.size
        val col = index % 2
        val row = index / 2
        val item = DashboardBlockItem(
            id = "blk_${type.name.lowercase()}_${UUID.randomUUID().toString().take(6)}",
            type = type,
            freeX = 16f + col * 430f,
            freeY = 16f + row * 240f,
            freeWidth = 410f,
            freeHeight = if (type == DashboardBlockType.TELEMETRY) 320f else 220f
        )
        blocks.add(item)
        layoutRevision++
        SettingsStore.save(context)
        return true
    }

    fun addExternalWidgetBlock(
        context: Context,
        appWidgetId: Int,
        label: String,
        minWidthDp: Int,
        minHeightDp: Int
    ) {
        val index = blocks.size
        val col = index % 2
        val row = index / 2
        val w = minWidthDp.coerceIn(220, 560).toFloat()
        val h = minHeightDp.coerceIn(130, 420).toFloat()
        blocks.add(
            DashboardBlockItem(
                id = "wgt_${appWidgetId}_${UUID.randomUUID().toString().take(4)}",
                type = DashboardBlockType.ANDROID_WIDGET,
                appWidgetId = appWidgetId,
                customTitle = label,
                freeX = 16f + col * 430f,
                freeY = 16f + row * 240f,
                freeWidth = w,
                freeHeight = h
            )
        )
        layoutRevision++
        SettingsStore.save(context)
    }

    fun addAppWindowBlock(
        context: Context,
        packageName: String,
        appLabel: String
    ) {
        val index = blocks.size
        val col = index % 2
        val row = index / 2
        blocks.add(
            DashboardBlockItem(
                id = "app_${UUID.randomUUID().toString().take(6)}",
                type = DashboardBlockType.APP_WINDOW,
                customTitle = appLabel,
                freeX = 24f + col * 430f,
                freeY = 24f + row * 260f,
                freeWidth = 420f,
                freeHeight = 340f,
                packageName = packageName
            )
        )
        if (SettingsStore.dashboardLayoutMode != DashboardLayoutMode.FREEFORM) {
            SettingsStore.dashboardLayoutMode = DashboardLayoutMode.FREEFORM
            SettingsStore.dashboardGridColumns = 0
        }
        layoutRevision++
        SettingsStore.save(context)
    }

    fun getLaunchableApps(context: Context): List<InstalledAppEntry> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, 0)
            }
        }.getOrDefault(emptyList())

        val ownPkg = context.packageName
        return resolveInfos
            .mapNotNull { ri ->
                val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == ownPkg) return@mapNotNull null
                val label = runCatching { ri.loadLabel(pm)?.toString() }.getOrNull()?.trim()
                    ?.takeIf { it.isNotEmpty() } ?: pkg
                InstalledAppEntry(packageName = pkg, label = label)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    fun launchAppInFrameBounds(
        context: Context,
        packageName: String,
        boundsPx: Rect
    ): Boolean {
        if (packageName.isBlank()) return false
        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage(packageName) ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        }

        val safeBounds = Rect(
            boundsPx.left.coerceAtLeast(0),
            boundsPx.top.coerceAtLeast(0),
            boundsPx.right.coerceAtLeast(boundsPx.left + 120),
            boundsPx.bottom.coerceAtLeast(boundsPx.top + 120)
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            // 1. Попытка запуска в Freeform-окне (mode 5) по координатам рамки
            val freeformLaunched = runCatching {
                val opts = ActivityOptions.makeBasic()
                opts.setLaunchBounds(safeBounds)
                runCatching {
                    val m = ActivityOptions::class.java.getMethod(
                        "setLaunchWindowingMode",
                        Int::class.javaPrimitiveType
                    )
                    m.invoke(opts, 5)
                }
                context.startActivity(launchIntent, opts.toBundle())
                true
            }.getOrDefault(false)
            if (freeformLaunched) return true

            // 2. Откат на Split-Screen (mode 3), если прошивка ГУ ограничивает Freeform
            val splitLaunched = runCatching {
                val opts = ActivityOptions.makeBasic()
                runCatching {
                    val m = ActivityOptions::class.java.getMethod(
                        "setLaunchWindowingMode",
                        Int::class.javaPrimitiveType
                    )
                    m.invoke(opts, 3)
                }
                context.startActivity(launchIntent, opts.toBundle())
                true
            }.getOrDefault(false)
            if (splitLaunched) return true
        }

        return runCatching {
            context.startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }

    fun removeBlock(context: Context, blockId: String, widgetHost: AppWidgetHost? = null) {
        val target = blocks.firstOrNull { it.id == blockId } ?: return
        if (target.type == DashboardBlockType.ANDROID_WIDGET && target.appWidgetId > 0) {
            runCatching { widgetHost?.deleteAppWidgetId(target.appWidgetId) }
        }
        blocks.removeAll { it.id == blockId }
        layoutRevision++
        SettingsStore.save(context)
    }

    fun moveBlockInOrder(context: Context, blockId: String, delta: Int) {
        val idx = blocks.indexOfFirst { it.id == blockId }
        if (idx < 0) return
        val targetIdx = (idx + delta).coerceIn(0, blocks.lastIndex)
        if (idx == targetIdx) return
        val item = blocks.removeAt(idx)
        blocks.add(targetIdx, item)
        layoutRevision++
        SettingsStore.save(context)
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
        val old = blocks[idx]
        blocks[idx] = old.copy(
            freeX = (newX ?: old.freeX).coerceIn(0f, 2400f),
            freeY = (newY ?: old.freeY).coerceIn(0f, 3600f),
            freeWidth = (newWidth ?: old.freeWidth).coerceIn(190f, 1100f),
            freeHeight = (newHeight ?: old.freeHeight).coerceIn(120f, 860f)
        )
    }

    fun commitFreeformGeometry(context: Context) {
        layoutRevision++
        SettingsStore.save(context)
    }

    fun isPipSupported(context: Context): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    fun launchNavigatorWindow(
        context: Context,
        openMode: String = SettingsStore.navigatorWindowOpenMode
    ): Boolean {
        val candidates = listOf(
            SettingsStore.preferredNavigatorPackage,
            "ru.yandex.yandexnavi",
            "ru.yandex.yandexmaps",
            "ru.dublgis.dgismobile",
            "com.google.android.apps.maps"
        ).distinct()

        val pm = context.packageManager
        val dm = context.resources.displayMetrics
        val popupBounds = Rect(
            (dm.widthPixels * 0.46f).toInt(),
            (dm.heightPixels * 0.12f).toInt(),
            (dm.widthPixels * 0.97f).toInt(),
            (dm.heightPixels * 0.88f).toInt()
        )
        val splitRightBounds = Rect(
            (dm.widthPixels * 0.50f).toInt(),
            0,
            dm.widthPixels,
            dm.heightPixels
        )

        for (pkg in candidates) {
            if (pkg.isBlank()) continue
            val launchIntent = pm.getLaunchIntentForPackage(pkg) ?: continue
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)

            when (openMode) {
                "FULLSCREEN" -> {
                    val started = runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            val opts = ActivityOptions.makeBasic()
                            runCatching {
                                val m = ActivityOptions::class.java.getMethod(
                                    "setLaunchWindowingMode",
                                    Int::class.javaPrimitiveType
                                )
                                m.invoke(opts, 1)
                            }
                            context.startActivity(launchIntent, opts.toBundle())
                        } else {
                            context.startActivity(launchIntent)
                        }
                        true
                    }.getOrDefault(false)
                    if (started) return true
                }

                "OVERLAY_POPUP" -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
                        val popupStarted = runCatching {
                            val opts = ActivityOptions.makeBasic()
                            opts.setLaunchBounds(popupBounds)
                            runCatching {
                                val m = ActivityOptions::class.java.getMethod(
                                    "setLaunchWindowingMode",
                                    Int::class.javaPrimitiveType
                                )
                                m.invoke(opts, 5)
                            }
                            val bundle: Bundle = opts.toBundle()
                            context.startActivity(launchIntent, bundle)
                            true
                        }.getOrDefault(false)
                        if (popupStarted) return true
                    }
                }

                else -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
                        val splitStarted = runCatching {
                            val opts = ActivityOptions.makeBasic()
                            opts.setLaunchBounds(splitRightBounds)
                            runCatching {
                                val m = ActivityOptions::class.java.getMethod(
                                    "setLaunchWindowingMode",
                                    Int::class.javaPrimitiveType
                                )
                                m.invoke(opts, 3)
                            }
                            context.startActivity(launchIntent, opts.toBundle())
                            true
                        }.getOrDefault(false)
                        if (splitStarted) return true
                    }
                }
            }

            val fallbackStarted = runCatching {
                context.startActivity(launchIntent)
                true
            }.getOrDefault(false)
            if (fallbackStarted) return true
        }

        return runCatching {
            val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(geoIntent)
            true
        }.getOrDefault(false)
    }

    fun updateNavigationHudFromNotification(
        packageName: String,
        appName: String,
        title: String,
        text: String,
        subText: String = ""
    ) {
        val combined = "$title $text $subText".trim()
        if (combined.isBlank()) return

        val arrow = detectManeuverArrow(combined)
        val distanceRegex = Regex("""(\d+(?:[.,]\d+)?\s*(?:м|км|m|km))\b""", RegexOption.IGNORE_CASE)
        val distMatch = distanceRegex.find(title)?.value
            ?: distanceRegex.find(text)?.value
            ?: distanceRegex.find(subText)?.value
            ?: ""

        val etaRegex = Regex("""(\d{1,2}:\d{2}|\d+\s*(?:мин|ч|min|h))\b""", RegexOption.IGNORE_CASE)
        val etaMatch = etaRegex.find(subText)?.value
            ?: etaRegex.find(text)?.value
            ?: etaRegex.find(title)?.value
            ?: ""

        val cleanInstruction = when {
            title.isNotBlank() && text.isNotBlank() && title != text -> "$title • $text"
            title.isNotBlank() -> title
            else -> text
        }

        navHud = NavHudSnapshot(
            active = true,
            packageName = packageName,
            appName = appName,
            maneuverArrow = arrow,
            distanceText = distMatch,
            instructionText = cleanInstruction,
            etaText = etaMatch,
            updatedAtMs = System.currentTimeMillis()
        )
        layoutRevision++
    }

    fun clearNavigationHud() {
        navHud = NavHudSnapshot(active = false)
        layoutRevision++
    }

    private fun detectManeuverArrow(raw: String): String {
        val low = raw.lowercase()
        return when {
            low.contains("разворот") || low.contains("u-turn") -> "🔄"
            low.contains("кругов") || low.contains("кольц") || low.contains("roundabout") -> "🔁"
            low.contains("резко налево") || low.contains("sharp left") -> "↙️"
            low.contains("резко направо") || low.contains("sharp right") -> "↘️"
            low.contains("плавно налево") || low.contains("левее") || low.contains("держитесь левее") || low.contains("keep left") -> "↖️"
            low.contains("плавно направо") || low.contains("правее") || low.contains("держитесь правее") || low.contains("keep right") || low.contains("съезд") || low.contains("exit") -> "↗️"
            low.contains("налево") || low.contains("влево") || low.contains("поворот налево") || low.contains("turn left") -> "⬅️"
            low.contains("направо") || low.contains("вправо") || low.contains("поворот направо") || low.contains("turn right") -> "➡️"
            low.contains("финиш") || low.contains("прибыли") || low.contains("пункт назначения") || low.contains("destination") -> "🏁"
            else -> "⬆️"
        }
    }

    fun serializeBlocks(): String {
        return blocks.joinToString(";") { b ->
            val safeTitle = b.customTitle.replace("|", " ").replace(";", " ")
            val safePkg = b.packageName.replace("|", "").replace(";", "")
            "${b.id}|${b.type.name}|${b.appWidgetId}|$safeTitle|${b.freeX}|${b.freeY}|${b.freeWidth}|${b.freeHeight}|$safePkg"
        }
    }

    private fun deserializeBlocks(raw: String): List<DashboardBlockItem> {
        return raw.split(";").filter { it.isNotBlank() }.mapNotNull { entry ->
            val p = entry.split("|")
            if (p.size < 8) return@mapNotNull null
            val type = runCatching { DashboardBlockType.valueOf(p[1]) }.getOrNull() ?: return@mapNotNull null
            DashboardBlockItem(
                id = p[0],
                type = type,
                appWidgetId = p[2].toIntOrNull() ?: -1,
                customTitle = p[3],
                freeX = p[4].toFloatOrNull() ?: 16f,
                freeY = p[5].toFloatOrNull() ?: 16f,
                freeWidth = p[6].toFloatOrNull() ?: 410f,
                freeHeight = p[7].toFloatOrNull() ?: 220f,
                packageName = p.getOrNull(8) ?: ""
            )
        }
    }
}
