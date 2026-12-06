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
            AppLog.w("HOTSPOT", "Таймаут поиска переключателя точки доступа (4.5 сек)")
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
            if (pkg.contains("settings", ignoreCase = true)) {
                settingsWindowOpened = true
            }
        }
        if (pendingAction != null) {
            handler.removeCallbacks(debouncedScanRunnable)
            handler.postDelayed(debouncedScanRunnable, 180L)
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

        handler.postDelayed(debouncedScanRunnable, 350L)

        handler.postDelayed({
            if (isProcessing && pendingAction != null && !settingsWindowOpened) {
                performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
                handler.postDelayed(debouncedScanRunnable, 550L)
            }
        }, 950L)
    }

    private fun scanAndToggleHotspot() {
        val targetEnable = pendingAction ?: return
        val root = rootInActiveWindow ?: return

        val node = findHotspotNode(root)
        if (node != null) {
            // Сначала проверяем сам узел (плитка Quick Settings сама является checkable/clickable),
            // и только для текстового label внутри строки настроек ищем Switch у родителя
            val switchControl = resolveTargetSwitchControl(node)
            val alreadyOn = isNodeChecked(switchControl)
            val shouldClick = (targetEnable && !alreadyOn) || (!targetEnable && alreadyOn)

            if (shouldClick) {
                clickNodeOrParent(switchControl)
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

    private fun resolveTargetSwitchControl(node: AccessibilityNodeInfo): AccessibilityNodeInfo {
        if (node.isCheckable) return node
        // Если это плитка Quick Settings (кликабельна сама по себе), не поднимаемся к сетке плиток
        if (node.isClickable && !settingsWindowOpened) return node

        var container: AccessibilityNodeInfo? = node.parent
        repeat(2) {
            val current = container ?: return node
            // Не поднимаемся выше кликабельной строки списка, чтобы не захватить соседние элементы
            val found = findCheckableChild(current)
            if (found != null) return found
            if (current.isClickable) return current
            container = current.parent
        }
        return node
    }

    private fun finishAutomation() {
        handler.removeCallbacks(timeoutRunnable)
        handler.removeCallbacks(debouncedScanRunnable)
        isProcessing = false
        pendingAction = null
        swipedSecondPage = false
        handler.postDelayed({ closeShadeOrSettings() }, 300L)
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

        if (keywords.any { text.contains(it) || desc.contains(it) }) {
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
        if (node.isChecked) return true
        val stateText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            node.stateDescription?.toString()?.lowercase(Locale.getDefault()).orEmpty()
        } else {
            ""
        }
        val desc = node.contentDescription?.toString()?.lowercase(Locale.getDefault()).orEmpty()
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
