package com.smartvolume.pro.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.SettingsStore

/**
 * Служба авто-переключения точки доступа Wi-Fi без Root-прав.
 * При получении запроса открывает системные настройки модема и нажимает переключатель.
 */
class HotspotAccessibilityService : AccessibilityService() {

    companion object {
        var pendingDesiredState: Boolean? = null

        fun triggerHotspotToggle(context: Context, enable: Boolean) {
            if (SettingsStore.isHotspotActive == enable) return
            pendingDesiredState = enable
            try {
                val intent = Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                AppLog.i("HOTSPOT", "Запрос авто-модема: ${if (enable) "ВКЛЮЧИТЬ" else "ВЫКЛЮЧИТЬ"}")
            } catch (e: Exception) {
                AppLog.e("HOTSPOT", "Не удалось открыть настройки сети для авто-модема", e)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val desired = pendingDesiredState ?: return
        val root = rootInActiveWindow ?: return

        val keywords = listOf("Точка доступа", "Модем", "Hotspot", "Tethering", "Portable")
        for (kw in keywords) {
            val nodes = root.findAccessibilityNodeInfosByText(kw)
            if (!nodes.isNullOrEmpty()) {
                for (node in nodes) {
                    if (clickSwitchNearNode(node, desired)) {
                        pendingDesiredState = null
                        SettingsStore.isHotspotActive = desired
                        AppLog.i("HOTSPOT", "Авто-модем успешно переключен: $desired")
                        performGlobalAction(GLOBAL_ACTION_HOME)
                        return
                    }
                }
            }
        }
    }

    private fun clickSwitchNearNode(node: AccessibilityNodeInfo, desired: Boolean): Boolean {
        var parent = node.parent ?: return false
        for (i in 0 until parent.childCount) {
            val child = parent.getChild(i) ?: continue
            if (child.isCheckable) {
                if (child.isChecked != desired) {
                    child.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
                return true
            }
        }
        if (node.isClickable) {
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            return true
        }
        return false
    }

    override fun onInterrupt() {}
}
