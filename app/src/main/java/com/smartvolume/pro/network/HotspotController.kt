package com.smartvolume.pro.network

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
        private var pendingAction: Boolean? = null // true = включить, false = выключить, null = нет задачи

        fun requestHotspotState(context: Context, enable: Boolean? = true) {
            pendingAction = enable
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            if (km?.isKeyguardLocked == true) {
                SettingsStore.hotspotStatusText = AppStrings.tr(
                    "Ожидание разблокировки экрана для раздачи Wi-Fi",
                    "Waiting for screen unlock to toggle hotspot"
                )
                return
            }
            instance?.executePendingToggle()
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var swipedSecondPage = false
    private var isProcessing = false

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_USER_PRESENT && pendingAction != null) {
                handler.postDelayed({ executePendingToggle() }, 450L)
            }
        }
    }

    private val timeoutRunnable = Runnable {
        if (isProcessing) {
            AppLog.w("HOTSPOT", "Таймаут поиска плитки точки доступа (4 сек)")
            isProcessing = false
            pendingAction = null
            swipedSecondPage = false
            performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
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
        if (isProcessing && pendingAction != null) {
            handler.postDelayed({ scanAndClickHotspotTile() }, 180L)
        }
    }

    override fun onInterrupt() {
        isProcessing = false
        pendingAction = null
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacks(timeoutRunnable)
        try {
            unregisterReceiver(unlockReceiver)
        } catch (_: Exception) { }
        super.onDestroy()
    }

    fun executePendingToggle() {
        if (pendingAction == null || isProcessing) return
        isProcessing = true
        swipedSecondPage = false

        handler.removeCallbacks(timeoutRunnable)
        handler.postDelayed(timeoutRunnable, 4000L)

        // Открываем шторку быстрых настроек
        performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        handler.postDelayed({ scanAndClickHotspotTile() }, 550L)
    }

    private fun scanAndClickHotspotTile() {
        val targetEnable = pendingAction ?: return
        val root = rootInActiveWindow ?: return

        val tileNode = findHotspotNode(root)
        if (tileNode != null) {
            val alreadyOn = isNodeChecked(tileNode)
            val shouldClick = (targetEnable && !alreadyOn) || (!targetEnable && alreadyOn)

            if (shouldClick) {
                clickNodeOrParent(tileNode)
                SettingsStore.hotspotStatusText = if (targetEnable) {
                    AppStrings.tr("Точка доступа Wi-Fi включена", "Wi-Fi Hotspot enabled")
                } else {
                    AppStrings.tr("Точка доступа Wi-Fi выключена", "Wi-Fi Hotspot disabled")
                }
            } else {
                SettingsStore.hotspotStatusText = AppStrings.tr(
                    "Точка доступа Wi-Fi уже активна",
                    "Wi-Fi Hotspot already active"
                )
            }

            finishAutomation()
            return
        }

        // Если плитка на второй странице шторки — делаем ровно 1 свайп влево
        if (!swipedSecondPage) {
            swipedSecondPage = true
            swipeQuickSettingsNextPage()
            handler.postDelayed({ scanAndClickHotspotTile() }, 500L)
        }
    }

    private fun finishAutomation() {
        handler.removeCallbacks(timeoutRunnable)
        isProcessing = false
        pendingAction = null
        swipedSecondPage = false
        handler.postDelayed({
            performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        }, 300L)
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
