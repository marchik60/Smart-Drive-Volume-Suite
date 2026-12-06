package com.smartvolume.pro.network

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.service.HotspotAccessibilityService

object HotspotController {

    fun hasBluetoothPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun getPairedBluetoothDevices(context: Context): List<Pair<String, String>> {
        if (!hasBluetoothPermission(context)) return emptyList()
        return try {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val bonded = bm?.adapter?.bondedDevices.orEmpty()
            bonded.map { device ->
                val title = device.name?.takeIf { it.isNotBlank() } ?: device.address
                title to device.address
            }.sortedBy { it.first.lowercase() }
        } catch (e: Exception) {
            AppLog.w("BT", "Не удалось прочитать список BT-устройств: ${e.message}")
            emptyList()
        }
    }

    fun isHotspotCurrentlyEnabled(context: Context): Boolean {
        return try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                ?: return SettingsStore.isHotspotActive
            val method = wm.javaClass.getDeclaredMethod("isWifiApEnabled")
            method.isAccessible = true
            (method.invoke(wm) as? Boolean) ?: SettingsStore.isHotspotActive
        } catch (_: Exception) {
            SettingsStore.isHotspotActive
        }
    }

    fun triggerHotspotToggle(context: Context, enable: Boolean? = null) {
        val appCtx = context.applicationContext
        val current = isHotspotCurrentlyEnabled(appCtx)
        val targetState = enable ?: !current

        if (HotspotAccessibilityService.instance != null) {
            SettingsStore.hotspotStatusText = if (targetState) {
                AppStrings.tr("Включаю точку доступа Wi-Fi...", "Enabling Wi-Fi Hotspot...")
            } else {
                AppStrings.tr("Выключаю точку доступа Wi-Fi...", "Disabling Wi-Fi Hotspot...")
            }
            HotspotAccessibilityService.requestHotspotState(appCtx, targetState)
            return
        }

        SettingsStore.hotspotStatusText = AppStrings.tr(
            "Включите Спец. возможности или переключите вручную",
            "Enable Accessibility service or toggle manually"
        )
        openTetherSettings(appCtx)
    }

    private fun openTetherSettings(context: Context) {
        val tetherIntent = Intent(Intent.ACTION_MAIN).apply {
            component = ComponentName("com.android.settings", "com.android.settings.TetherSettings")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            if (tetherIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(tetherIntent)
                return
            }
        } catch (_: Exception) { }

        try {
            context.startActivity(
                Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (e: Exception) {
            AppLog.e("HOTSPOT", "Не удалось открыть настройки точки доступа", e)
        }
    }
}
