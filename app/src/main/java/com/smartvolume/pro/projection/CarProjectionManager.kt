package com.smartvolume.pro.projection

import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import java.net.Inet4Address
import java.net.NetworkInterface

enum class CarProjectionMode {
    AUTO,
    ANDROID_AUTO,
    APPLE_CARPLAY
}

data class ProjectionEnvironment(
    val usbDevicesCount: Int,
    val connectedAccessory: UsbAccessory?,
    val isAppleUsbCableConnected: Boolean,
    val appleUsbDeviceName: String?,
    val usbTetheringIp: String?,
    val isWifiOrHotspotReady: Boolean,
    val localIpAddress: String,
    val builtInReceiverReady: Boolean
)

object CarProjectionManager {

    const val EXTRA_INITIAL_TAB = "extra_initial_tab"
    const val TAB_AUTO = 0
    const val TAB_ANDROID_AUTO = 1
    const val TAB_CARPLAY = 2

    fun inspectEnvironment(context: Context): ProjectionEnvironment {
        val usbManager = runCatching {
            context.getSystemService(Context.USB_SERVICE) as? UsbManager
        }.getOrNull()

        val devicesCount = runCatching { usbManager?.deviceList?.size ?: 0 }.getOrDefault(0)
        val accessory = runCatching { usbManager?.accessoryList?.firstOrNull() }.getOrNull()
        val ip = resolveLocalIp(context)
        val wifiReady = isWifiOrHotspotEnabled(context, ip)

        return ProjectionEnvironment(
            usbDevicesCount = devicesCount,
            connectedAccessory = accessory,
            isWifiOrHotspotReady = wifiReady,
            localIpAddress = ip,
            builtInReceiverReady = true
        )
    }

    fun isWifiOrHotspotEnabled(context: Context, cachedIp: String? = null): Boolean {
        val ip = cachedIp ?: resolveLocalIp(context)
        if (ip.isNotBlank() && ip != "0.0.0.0" && ip != "127.0.0.1") {
            return true
        }
        val wm = runCatching {
            context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        }.getOrNull()
        if (wm?.isWifiEnabled == true) return true

        val isApOn = runCatching {
            val method = wm?.javaClass?.getDeclaredMethod("isWifiApEnabled")
            method?.isAccessible = true
            method?.invoke(wm) as? Boolean ?: false
        }.getOrDefault(false)
        if (isApOn) return true

        val cm = runCatching {
            context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        }.getOrNull()
        if (cm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            if (caps != null && (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) {
                return true
            }
        }
        return false
    }

    fun resolveLocalIp(context: Context): String {
        runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            @Suppress("DEPRECATION")
            val ipInt = wm?.connectionInfo?.ipAddress ?: 0
            if (ipInt != 0) {
                return String.format(
                    "%d.%d.%d.%d",
                    ipInt and 0xff,
                    ipInt shr 8 and 0xff,
                    ipInt shr 16 and 0xff,
                    ipInt shr 24 and 0xff
                )
            }
        }
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return "192.168.43.1"
            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback) continue
                for (addr in intf.inetAddresses) {
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        val host = addr.hostAddress.orEmpty()
                        if (host.isNotBlank()) return host
                    }
                }
            }
        }
        return "192.168.43.1"
    }

    /**
     * Универсальный запуск встроенного PRO-ресивера Android Auto / Apple CarPlay.
     * Работает полностью автономно без сторонних программ.
     */
    fun connectAuto(context: Context, isAuto: Boolean = false) {
        val tab = when (SettingsStore.preferredProjectionMode) {
            CarProjectionMode.ANDROID_AUTO -> TAB_ANDROID_AUTO
            CarProjectionMode.APPLE_CARPLAY -> TAB_CARPLAY
            CarProjectionMode.AUTO -> TAB_AUTO
        }
        launchBuiltInReceiver(context, tab, isAuto)
    }

    fun connectAndroidAuto(context: Context, isAuto: Boolean = false) {
        launchBuiltInReceiver(context, TAB_ANDROID_AUTO, isAuto)
    }

    fun connectAppleCarPlay(context: Context, isAuto: Boolean = false) {
        launchBuiltInReceiver(context, TAB_CARPLAY, isAuto)
    }

    fun connectIphoneMirror(context: Context, isAuto: Boolean = false) {
        launchBuiltInReceiver(context, TAB_CARPLAY, isAuto)
    }

    fun onUsbAccessoryAttached(context: Context, accessory: UsbAccessory?) {
        val desc = accessory?.model ?: accessory?.manufacturer ?: "USB Phone"
        SettingsStore.isCarProjectionConnected = true
        SettingsStore.carProjectionStatusText = AppStrings.tr(
            "USB AOA подключён: $desc",
            "USB AOA Connected: $desc"
        )
        AppLog.i("PROJ", "Обнаружено USB AOA устройство: $desc")
        if (SettingsStore.autoConnectCarProjection) {
            launchBuiltInReceiver(context, TAB_ANDROID_AUTO, isAuto = true)
        }
    }

    private fun launchBuiltInReceiver(context: Context, initialTab: Int, isAuto: Boolean) {
        if (!SettingsStore.isProActive) {
            SettingsStore.carProjectionStatusText = AppStrings.tr(
                "Доступно в PRO версии",
                "Available in PRO version"
            )
            return
        }

fun inspectEnvironment(context: Context): ProjectionEnvironment {
    val usbManager = runCatching {
        context.getSystemService(Context.USB_SERVICE) as? UsbManager
    }.getOrNull()

    val deviceList = runCatching { usbManager?.deviceList?.values?.toList().orEmpty() }.getOrDefault(emptyList())
    val devicesCount = deviceList.size
    val appleDevice = deviceList.firstOrNull { it.vendorId == 0x05AC } // Apple Inc. VID = 1452 (0x05AC)
    val usbNetIp = resolveUsbTetheringIp()

    val accessory = runCatching { usbManager?.accessoryList?.firstOrNull() }.getOrNull()
    val ip = usbNetIp ?: resolveLocalIp(context)
    val wifiReady = usbNetIp != null || isWifiOrHotspotEnabled(context, ip)

    return ProjectionEnvironment(
        usbDevicesCount = devicesCount,
        connectedAccessory = accessory,
        isAppleUsbCableConnected = appleDevice != null || usbNetIp != null,
        appleUsbDeviceName = appleDevice?.productName ?: if (usbNetIp != null) "iPhone USB Tether" else null,
        usbTetheringIp = usbNetIp,
        isWifiOrHotspotReady = wifiReady,
        localIpAddress = ip,
        builtInReceiverReady = true
    )
}

        val intent = Intent(context, AndroidAutoFallbackActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_INITIAL_TAB, initialTab)
            putExtra("extra_auto_launched", isAuto)
        }
        runCatching {
            context.startActivity(intent)
            AppLog.i("PROJ", "Открыт встроенный PRO-ресивер проекции (tab=$initialTab, auto=$isAuto)")
        }.onFailure {
            AppLog.e("PROJ", "Не удалось открыть экран проекции: ${it.message}")
        }
    }
}
