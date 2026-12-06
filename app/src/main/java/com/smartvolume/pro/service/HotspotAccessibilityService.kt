package com.smartvolume.pro.service

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.network.HotspotController

class HotspotAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        private var pendingExpiresAtMs = 0L

        @Volatile
        private var desiredState = true

        fun armAutoToggle(enableTarget: Boolean) {
            desiredState = enableTarget
            pendingExpiresAtMs = SystemClock.elapsedRealtime() + 6500L
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (SystemClock.elapsedRealtime() > pendingExpiresAtMs) return
        val pkg = event?.packageName?.toString() ?: return
        if (pkg != "com.android.settings") return

        val root = rootInActiveWindow ?: return
        if (findAndToggleHotspotSwitch(root)) {
            pendingExpiresAtMs = 0L
            SettingsStore.hotspotStatusText = AppStrings.tr("Раздача Wi-Fi ВКЛЮЧЕНА", "Wi-Fi Hotspot ACTIVE")
            AppLog.i("HOTSPOT", "Точка доступа автоматически включена")
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
    }

    private fun findAndToggleHotspotSwitch(node: AccessibilityNodeInfo): Boolean {
        val keywords = listOf(
            "точка доступа",
            "персональная точка",
            "режим модема",
            "wi-fi hotspot",
            "portable hotspot",
            "personal hotspot"
        )

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(node)
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            val text = cur.text?.toString()?.lowercase() ?: ""
            val desc = cur.contentDescription?.toString()?.lowercase() ?: ""

            if (keywords.any { text.contains(it) || desc.contains(it) }) {
                // Ищем переключатель в этом же контейнере или родительской строке
                val row = cur.parent ?: cur
                val sw = findSwitchInSubtree(row)
                if (sw != null) {
                    if (sw.isChecked != desiredState) {
                        sw.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    }
                    return true
                }
                if (row.isClickable) {
                    row.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    return true
                }
            }

            for (i in 0 until cur.childCount) {
                cur.getChild(i)?.let { queue.add(it) }
            }
        }
        return false
    }

    private fun findSwitchInSubtree(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isCheckable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findSwitchInSubtree(child)
            if (found != null) return found
        }
        return null
    }

    override fun onInterrupt() = Unit
}
