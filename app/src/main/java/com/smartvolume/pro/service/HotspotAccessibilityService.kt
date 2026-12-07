package com.smartvolume.pro.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import java.util.Locale

class HotspotAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: HotspotAccessibilityService? = null

        @Volatile
        private var pendingAction: Boolean? = null

        fun armAutoToggle(enableTarget: Boolean) {
            pendingAction = enableTarget
            instance?.let { service ->
                val km = service.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                if (km?.isKeyguardLocked == true) {
                    SettingsStore.hotspotStatusText = AppStrings.tr(
                        "Ожидание разблокировки экрана для раздачи Wi-Fi",
                        "Waiting for screen unlock to toggle hotspot"
                    )
                } else {
                    service.executePendingToggle()
                }
            }
        }

        fun requestHotspotState(context: Context, enable: Boolean? = true) {
            if (enable != null) {
                armAutoToggle(enable)
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var swipedSecondPage = false
    private var isProcessing = false
    private var settingsWindowOpened = false

    private val debouncedScanRunnable = Runnable {
        scanAndToggleHotspot()
    }

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_USER_PRESENT && pendingAction != null) {
                handler.postDelayed({ executePendingToggle() }, 450L)
            }
        }
    }

    private val timeoutRunnable = Runnable {
        if (isProcessing) {
            AppLog.w("HOTSPOT", "Таймаут поиска переключателя точки доступа")
            isProcessing = false
            pendingAction = null
            swipedSecondPage = false
            closeShadeOrSettings()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        val filter = IntentFilter(Intent.ACTION_USER_PRESENT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(unlockReceiver, filter, RECEIVER_EXPORTED)
        } else {
            registerReceiver(unlockReceiver, filter)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString().orEmpty()
            if (pkg.contains("settings", ignoreCase = true) && !pkg.contains("systemui", ignoreCase = true)) {
                settingsWindowOpened = true
            }
        }
        if (pendingAction != null) {
            handler.removeCallbacks(debouncedScanRunnable)
            handler.postDelayed(debouncedScanRunnable, 160L)
        }
    }

    override fun onInterrupt() {
        isProcessing = false
        pendingAction = null
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacksAndMessages(null)
        try {
            unregisterReceiver(unlockReceiver)
        } catch (_: Exception) { }
        super.onDestroy()
    }

    fun executePendingToggle() {
        if (pendingAction == null || isProcessing) return
        isProcessing = true
        swipedSecondPage = false
        settingsWindowOpened = false

        handler.removeCallbacks(timeoutRunnable)
        handler.postDelayed(timeoutRunnable, 4500L)

        // Сначала проверяем, не открыта ли шторка уже
        handler.postDelayed(debouncedScanRunnable, 200L)

        // Открываем шторку быстрых настроек
        handler.postDelayed({
            if (isProcessing && pendingAction != null && !settingsWindowOpened) {
                performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
                handler.postDelayed(debouncedScanRunnable, 550L)
            }
        }, 450L)
    }

    private fun collectAllRootNodes(): List<AccessibilityNodeInfo> {
        val roots = mutableListOf<AccessibilityNodeInfo>()
        try {
            windows?.forEach { win ->
                win.root?.let { roots.add(it) }
            }
        } catch (_: Exception) { }
        rootInActiveWindow?.let { active ->
            if (roots.none { it == active }) {
                roots.add(active)
            }
        }
        return roots
    }

    private fun scanAndToggleHotspot() {
        val targetEnable = pendingAction ?: return
        val roots = collectAllRootNodes()
        if (roots.isEmpty()) return

        var matchedNode: AccessibilityNodeInfo? = null
        for (root in roots) {
            matchedNode = findHotspotNode(root)
            if (matchedNode != null) break
        }

        if (matchedNode != null) {
            val tileControl = resolveClickableTile(matchedNode)
            val alreadyOn = isNodeChecked(tileControl) || isNodeChecked(matchedNode)
            val shouldClick = (targetEnable && !alreadyOn) || (!targetEnable && alreadyOn)

            if (shouldClick) {
                val clicked = tileControl.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (!clicked) {
                    clickNodeOrParent(matchedNode)
                }
                SettingsStore.isHotspotActive = targetEnable
                SettingsStore.hotspotStatusText = if (targetEnable) {
                    AppStrings.tr("Точка доступа Wi-Fi включена", "Wi-Fi Hotspot enabled")
                } else {
                    AppStrings.tr("Точка доступа Wi-Fi выключена", "Wi-Fi Hotspot disabled")
                }
            } else {
                SettingsStore.isHotspotActive = alreadyOn
                SettingsStore.hotspotStatusText = AppStrings.tr(
                    "Точка доступа Wi-Fi уже в нужном состоянии",
                    "Wi-Fi Hotspot already in target state"
                )
            }

            finishAutomation()
            return
        }

        if (isProcessing && !swipedSecondPage && !settingsWindowOpened) {
            swipedSecondPage = true
            swipeQuickSettingsNextPage()
            handler.postDelayed(debouncedScanRunnable, 500L)
        }
    }

    private fun resolveClickableTile(labelNode: AccessibilityNodeInfo): AccessibilityNodeInfo {
        if (labelNode.isCheckable || labelNode.isClickable) return labelNode
        var current: AccessibilityNodeInfo? = labelNode.parent
        repeat(3) {
            val parent = current ?: return labelNode
            // Не поднимаемся выше самой плитки (у плитки обычно 1-4 дочерних элемента: иконка, подпись, статус)
            if ((parent.isClickable || parent.isCheckable) && parent.childCount <= 5) {
                return parent
            }
            if (settingsWindowOpened) {
                findCheckableChild(parent)?.let { return it }
            }
            current = parent.parent
        }
        return labelNode
    }

    private fun finishAutomation() {
        handler.removeCallbacks(timeoutRunnable)
        handler.removeCallbacks(debouncedScanRunnable)
        isProcessing = false
        pendingAction = null
        swipedSecondPage = false
        handler.postDelayed({ closeShadeOrSettings() }, 350L)
    }

    private fun closeShadeOrSettings() {
        if (settingsWindowOpened) {
            performGlobalAction(GLOBAL_ACTION_BACK)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        } else {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
    }

    private fun findHotspotNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        val keywords = listOf("точк", "модем", "hotspot", "tether")

        val text = node.text?.toString()?.lowercase(Locale.getDefault()).orEmpty()
        val desc = node.contentDescription?.toString()?.lowercase(Locale.getDefault()).orEmpty()

        // Исключаем длинные строки нашего же интерфейса ("Раздача Wi-Fi в авто")
        val isOwnUiLabel = text.contains("раздача wi-fi в авто")
        if (!isOwnUiLabel && keywords.any { text.contains(it) || desc.contains(it) }) {
            return node
        }

        for (i in 0 until node.childCount) {
            val found = findHotspotNode(node.getChild(i))
            if (found != null) return found
        }
        return null
    }

    private fun findCheckableChild(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isCheckable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val res = findCheckableChild(child)
            if (res != null) return res
        }
        return null
    }

    private fun isNodeChecked(node: AccessibilityNodeInfo): Boolean {
        if (node.isChecked || node.isSelected) return true
        val stateText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            node.stateDescription?.toString()?.lowercase(Locale.getDefault()).orEmpty()
        } else {
            ""
        }
        val desc = node.contentDescription?.toString()?.lowercase(Locale.getDefault()).orEmpty()
        if (stateText.contains("выкл") || stateText.contains("off") ||
            desc.contains("выкл") || desc.contains(", off")
        ) {
            return false
        }
        return stateText.contains("вкл") || stateText.contains("on") ||
            desc.contains(", вкл") || desc.contains(", on")
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo) {
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isClickable) {
                current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                return
            }
            current = current.parent
        }
    }

    private fun swipeQuickSettingsNextPage() {
        val metrics = resources.displayMetrics
        val path = Path().apply {
            moveTo(metrics.widthPixels * 0.82f, metrics.heightPixels * 0.25f)
            lineTo(metrics.widthPixels * 0.18f, metrics.heightPixels * 0.25f)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 220L))
            .build()
        dispatchGesture(gesture, null, null)
    }
}
