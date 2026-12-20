package com.smartvolume.pro.projection

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.network.HotspotController
import java.net.Inet4Address
import java.net.NetworkInterface

enum class CarProjectionMode {
    AUTO,
    ANDROID_AUTO,
    CARPLAY,
    IPHONE_MIRROR
}

enum class ProjectionTransport {
    NONE,
    USB_CABLE,
    WIRELESS_BT_WIFI
}

data class ProjectionEnvironmentStatus(
    val nativeBridgePackage: String?,
    val nativeBridgeLabel: String?,
    val airPlayReceiverPackage: String?,
    val airPlayReceiverLabel: String?,
    val hasHeadUnitReloaded: Boolean,
    val usbPhoneConnected: Boolean,
    val usbDevicesCount: Int,
    val usbAccessory: UsbAccessory?,
    val usbDevice: UsbDevice?,
    val isAppleUsbCableConnected: Boolean,
    val appleUsbDeviceName: String?,
    val usbTetheringIp: String?,
    val btPhoneConnected: Boolean,
    val connectedBtName: String,
    val isWifiOrHotspotReady: Boolean,
    val localIpAddress: String,
    val supportsCarPlay: Boolean,
    val supportsAndroidAuto: Boolean,
    val supportsIphoneMirror: Boolean
)

object CarProjectionManager {

    const val ACTION_USB_PERMISSION = "com.smartvolume.pro.ACTION_USB_PROJECTION_PERMISSION"
    const val EXTRA_INITIAL_TAB = "extra_initial_tab"
    const val TAB_AUTO = 0
    const val TAB_ANDROID_AUTO = 1
    const val TAB_CARPLAY = 2

    private const val PREFS_NAME = "car_projection_prefs"
    private const val KEY_AUTO_CONNECT = "auto_connect_car_projection"
    private const val KEY_PREFERRED_MODE = "preferred_projection_mode"

    @Volatile
    var isCarProjectionConnected: Boolean = false

    @Volatile
    var carProjectionStatusText: String = ""

    @Volatile
    var autoConnectCarProjection: Boolean = false
        private set

    @Volatile
    var preferredProjectionMode: CarProjectionMode = CarProjectionMode.AUTO
        private set

    @Volatile
    private var prefsLoaded: Boolean = false

    private data class KnownBridgeApp(
        val packageName: String,
        val displayName: String,
        val supportsCarPlay: Boolean,
        val supportsAndroidAuto: Boolean
    )

    private data class KnownAirPlayApp(
        val packageName: String,
        val displayName: String
    )

    private val KNOWN_BRIDGES = listOf(
        KnownBridgeApp("com.zjinnova.zlink", "ZLink", true, true),
        KnownBridgeApp("com.zjinnova.zlink5", "ZLink 5", true, true),
        KnownBridgeApp("com.syu.carlink", "TLink / CarLink (FYT)", true, true),
        KnownBridgeApp("com.carlink.app", "CarLink", true, true),
        KnownBridgeApp("com.ts.carplay", "Topway CarPlay", true, true),
        KnownBridgeApp("com.autokit.app", "AutoKit (Carlinkit)", true, true),
        KnownBridgeApp("cn.manstep.phonemirrorBox", "AutoKit Box", true, true),
        KnownBridgeApp("com.suding.speedplay", "SpeedPlay", true, true),
        KnownBridgeApp("com.carletter.car", "CarLetter", true, true),
        KnownBridgeApp("net.easyconn", "EasyConnection", true, true),
        KnownBridgeApp("com.bitspice.headunit", "HeadUnit Reloaded", false, true),
        KnownBridgeApp("gb.xxy.hr", "HeadUnit Reloaded (HUR)", false, true),
        KnownBridgeApp("com.google.android.projection.gearhead", "Android Auto", false, true)
    )

    private val KNOWN_AIRPLAY_RECEIVERS = listOf(
        KnownAirPlayApp("com.ionitech.airscreen", "AirScreen (AirPlay)"),
        KnownAirPlayApp("com.waxrain.airplaydmr", "AirPin PRO"),
        KnownAirPlayApp("com.waxrain.airplaydmr2", "AirPin PRO"),
        KnownAirPlayApp("com.waxrain.airplaydmr3", "AirPin LITE"),
        KnownAirPlayApp("com.apowersoft.letsview", "LetsView"),
        KnownAirPlayApp("com.apowersoft.mirror", "ApowerMirror"),
        KnownAirPlayApp("com.screenmirroring.airplay", "AirPlay Mirroring"),
        KnownAirPlayApp("net.easyconn", "EasyConnection Mirror")
    )

    @Volatile
    private var lastAutoConnectAttemptMs: Long = 0L

    @Volatile
    private var lastAutoConnectedKey: String = ""

    fun ensurePrefsLoaded(context: Context) {
        if (prefsLoaded) return
        synchronized(this) {
            if (prefsLoaded) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            autoConnectCarProjection = prefs.getBoolean(KEY_AUTO_CONNECT, SettingsStore.autoConnectCarProjection)
            val modeName = prefs.getString(KEY_PREFERRED_MODE, SettingsStore.preferredProjectionMode.name)
            preferredProjectionMode = runCatching {
                CarProjectionMode.valueOf(modeName ?: CarProjectionMode.AUTO.name)
            }.getOrDefault(CarProjectionMode.AUTO)
            SettingsStore.autoConnectCarProjection = autoConnectCarProjection
            SettingsStore.preferredProjectionMode = preferredProjectionMode
            prefsLoaded = true
        }
    }

    fun setAutoConnect(context: Context, enabled: Boolean) {
        ensurePrefsLoaded(context)
        autoConnectCarProjection = enabled
        SettingsStore.autoConnectCarProjection = enabled
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_CONNECT, enabled)
            .apply()
    }

    fun setPreferredMode(context: Context, mode: CarProjectionMode) {
        ensurePrefsLoaded(context)
        preferredProjectionMode = mode
        SettingsStore.preferredProjectionMode = mode
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PREFERRED_MODE, mode.name)
            .apply()
    }

    fun inspectEnvironment(context: Context): ProjectionEnvironmentStatus {
        ensurePrefsLoaded(context)
        val pm = context.packageManager

        var foundBridge: KnownBridgeApp? = null
        var hasHur = false

        for (bridge in KNOWN_BRIDGES) {
            if (isPackageInstalled(pm, bridge.packageName)) {
                if (bridge.packageName == "com.bitspice.headunit" || bridge.packageName == "gb.xxy.hr") {
                    hasHur = true
                }
                if (foundBridge == null) {
                    foundBridge = bridge
                }
            }
        }

        if (foundBridge == null) {
            val dynamicPkg = runCatching {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0).firstOrNull { info ->
                    val p = info.packageName.lowercase()
                    p.contains("zlink") || p.contains("tlink") || p.contains("carlink") ||
                        p.contains("carplay") || p.contains("speedplay") || p.contains("carletter") ||
                        p.contains("autokit")
                }?.packageName
            }.getOrNull()

            if (dynamicPkg != null) {
                foundBridge = KnownBridgeApp(dynamicPkg, "CarPlay / AA Service", true, true)
            }
        }

        var foundAirPlay: KnownAirPlayApp? = null
        for (receiver in KNOWN_AIRPLAY_RECEIVERS) {
            if (isPackageInstalled(pm, receiver.packageName)) {
                foundAirPlay = receiver
                break
            }
        }

        if (foundAirPlay == null) {
            val dynamicAirPlay = runCatching {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0).firstOrNull { info ->
                    val p = info.packageName.lowercase()
                    p.contains("airscreen") || p.contains("airplay") || p.contains("airpin") ||
                        p.contains("letsview") || p.contains("apowermirror")
                }?.packageName
            }.getOrNull()

            if (dynamicAirPlay != null) {
                foundAirPlay = KnownAirPlayApp(dynamicAirPlay, "AirPlay Receiver")
            }
        }

        val usbManager = runCatching { context.getSystemService(Context.USB_SERVICE) as? UsbManager }.getOrNull()
        val accessories = runCatching { usbManager?.accessoryList }.getOrNull()
        val activeAccessory = accessories?.firstOrNull()

        val devices = runCatching { usbManager?.deviceList?.values?.toList() }.getOrNull().orEmpty()
        val externalUsbDevice = devices.firstOrNull { dev ->
            dev.deviceClass != 9 && dev.vendorId != 0x1d6b
        }
        val appleDevice = devices.firstOrNull { it.vendorId == 0x05AC }
        val usbNetIp = resolveUsbTetheringIp()

        val usbPhoneConnected = activeAccessory != null || externalUsbDevice != null || usbNetIp != null
        val (btConnected, btName) = getConnectedBluetoothPhone(context)
        val localIp = usbNetIp ?: resolveLocalIp(context)
        val wifiReady = usbNetIp != null || isWifiOrHotspotReady(context, localIp)

        val supportsCarPlay = SettingsStore.isProActive || foundBridge?.supportsCarPlay == true
        val supportsAndroidAuto = SettingsStore.isProActive || foundBridge != null || hasHur
        val supportsIphoneMirror = SettingsStore.isProActive || foundAirPlay != null || foundBridge?.supportsCarPlay == true

        return ProjectionEnvironmentStatus(
            nativeBridgePackage = foundBridge?.packageName,
            nativeBridgeLabel = foundBridge?.displayName,
            airPlayReceiverPackage = foundAirPlay?.packageName,
            airPlayReceiverLabel = foundAirPlay?.displayName,
            hasHeadUnitReloaded = hasHur,
            usbPhoneConnected = usbPhoneConnected,
            usbDevicesCount = devices.size,
            usbAccessory = activeAccessory,
            usbDevice = externalUsbDevice,
            isAppleUsbCableConnected = appleDevice != null || usbNetIp != null,
            appleUsbDeviceName = appleDevice?.productName ?: if (usbNetIp != null) "iPhone USB Tether" else null,
            usbTetheringIp = usbNetIp,
            btPhoneConnected = btConnected,
            connectedBtName = btName,
            isWifiOrHotspotReady = wifiReady,
            localIpAddress = localIp,
            supportsCarPlay = supportsCarPlay,
            supportsAndroidAuto = supportsAndroidAuto,
            supportsIphoneMirror = supportsIphoneMirror
        )
    }

    fun refreshStatusSummary(context: Context): ProjectionEnvironmentStatus {
        val env = inspectEnvironment(context)
        val transport = detectActiveTransport(env)

        val status = when {
            SettingsStore.isProActive && env.usbTetheringIp != null -> {
                AppStrings.tr(
                    "PRO: iPhone подключён по USB-кабелю (${env.usbTetheringIp})",
                    "PRO: iPhone connected via USB cable (${env.usbTetheringIp})"
                )
            }
            SettingsStore.isProActive && env.isAppleUsbCableConnected -> {
                AppStrings.tr(
                    "PRO: Кабель iPhone обнаружен • Включите «Режим модема»",
                    "PRO: iPhone cable detected • Enable Personal Hotspot"
                )
            }
            SettingsStore.isProActive -> {
                AppStrings.tr(
                    "PRO-ресивер готов • IP: ${env.localIpAddress} (QR / Wi-Fi / USB / CarPlay)",
                    "PRO Receiver Ready • IP: ${env.localIpAddress} (QR / Wi-Fi / USB / CarPlay)"
                )
            }
            env.nativeBridgeLabel != null -> {
                AppStrings.tr(
                    "FREE: найдено штатное ПО (${env.nativeBridgeLabel}) • Встроенный ресивер в PRO",
                    "FREE: native app found (${env.nativeBridgeLabel}) • Built-in receiver in PRO"
                )
            }
            else -> {
                AppStrings.tr(
                    "FREE: штатные ZLink/CarLink не найдены • Встроенный ресивер доступен в PRO",
                    "FREE: no native ZLink/CarLink found • Built-in receiver available in PRO"
                )
            }
        }

        carProjectionStatusText = status
        SettingsStore.carProjectionStatusText = status
        if (transport == ProjectionTransport.NONE && !isCarProjectionConnected) {
            SettingsStore.isCarProjectionConnected = false
        }
        return env
    }

    fun evaluateAutoConnect(context: Context, triggerSource: String = "AUTO") {
        ensurePrefsLoaded(context)
        if (!autoConnectCarProjection) return

        val now = System.currentTimeMillis()
        if (now - lastAutoConnectAttemptMs < 8_000L) return

        val env = inspectEnvironment(context)
        val transport = detectActiveTransport(env)
        if (transport == ProjectionTransport.NONE) {
            lastAutoConnectedKey = ""
            return
        }

        if (transport == ProjectionTransport.WIRELESS_BT_WIFI && !env.isWifiOrHotspotReady) {
            return
        }

        val targetMode = when (preferredProjectionMode) {
            CarProjectionMode.CARPLAY -> CarProjectionMode.CARPLAY
            CarProjectionMode.ANDROID_AUTO -> CarProjectionMode.ANDROID_AUTO
            CarProjectionMode.IPHONE_MIRROR -> CarProjectionMode.IPHONE_MIRROR
            CarProjectionMode.AUTO -> {
                val lowerBt = env.connectedBtName.lowercase()
                val looksLikeIphone = env.isAppleUsbCableConnected ||
                    lowerBt.contains("iphone") || lowerBt.contains("apple") || lowerBt.contains("ios")
                when {
                    looksLikeIphone && env.supportsCarPlay -> CarProjectionMode.CARPLAY
                    looksLikeIphone -> CarProjectionMode.IPHONE_MIRROR
                    else -> CarProjectionMode.ANDROID_AUTO
                }
            }
        }

        val sessionKey = "${targetMode.name}_${transport.name}_${env.connectedBtName}_${env.usbDevice?.deviceId ?: 0}"
        if (sessionKey == lastAutoConnectedKey) return

        lastAutoConnectAttemptMs = now
        lastAutoConnectedKey = sessionKey
        AppLog.i("PROJECTION", "Автоподключение ($triggerSource): режим=${targetMode.name}, канал=${transport.name}")

        when (targetMode) {
            CarProjectionMode.CARPLAY -> connectCarPlay(context, isAuto = true)
            CarProjectionMode.IPHONE_MIRROR -> connectIphoneMirror(context, isAuto = true)
            else -> connectAndroidAuto(context, isAuto = true)
        }
    }

    /**
     * Прямой запуск штатного Android Auto (ZLink / CarLink / TLink / HUR) — работает и в FREE, и в PRO.
     */
    fun launchNativeAndroidAuto(context: Context): Boolean {
        val env = inspectEnvironment(context)
        ensureWirelessTransportReady(context, env)
        val bridgePkg = env.nativeBridgePackage ?: return false
        val launched = launchBridgePackage(context, bridgePkg, preferCarPlay = false)
        if (launched) {
            val via = if (env.usbPhoneConnected) "USB" else "Wireless"
            isCarProjectionConnected = true
            SettingsStore.isCarProjectionConnected = true
            carProjectionStatusText = AppStrings.tr(
                "Android Auto запущен ($via • ${env.nativeBridgeLabel})",
                "Android Auto started ($via • ${env.nativeBridgeLabel})"
            )
            SettingsStore.carProjectionStatusText = carProjectionStatusText
        }
        return launched
    }

    /**
     * Прямой запуск штатного Apple CarPlay (ZLink / CarLink / TLink) — работает и в FREE, и в PRO.
     */
    fun launchNativeCarPlay(context: Context): Boolean {
        val env = inspectEnvironment(context)
        ensureWirelessTransportReady(context, env)
        val bridgePkg = env.nativeBridgePackage
        if (bridgePkg != null && env.supportsCarPlay) {
            val launched = launchBridgePackage(context, bridgePkg, preferCarPlay = true)
            if (launched) {
                val via = if (env.usbPhoneConnected) "USB" else "Wireless"
                isCarProjectionConnected = true
                SettingsStore.isCarProjectionConnected = true
                carProjectionStatusText = AppStrings.tr(
                    "Apple CarPlay запущен ($via • ${env.nativeBridgeLabel})",
                    "Apple CarPlay started ($via • ${env.nativeBridgeLabel})"
                )
                SettingsStore.carProjectionStatusText = carProjectionStatusText
                return true
            }
        }
        return false
    }

    /**
     * PRO: запускает собственный встроенный ресивер (работает даже на Huawei без Google и без ZLink).
     * FREE: запускает только штатное ПО магнитолы (ZLink / CarLink / TLink / HUR), если оно установлено.
     */
    fun connectAndroidAuto(context: Context, isAuto: Boolean = false): Boolean {
        val env = inspectEnvironment(context)
        ensureWirelessTransportReady(context, env)

        if (SettingsStore.isProActive) {
            if (env.usbAccessory != null) {
                requestUsbAccessoryPermissionIfNeeded(context, env.usbAccessory)
            }
            return launchBuiltInProReceiver(context, env, TAB_ANDROID_AUTO, isAuto)
        }

        if (launchNativeAndroidAuto(context)) {
            return true
        }

        isCarProjectionConnected = false
        SettingsStore.isCarProjectionConnected = false
        carProjectionStatusText = AppStrings.tr(
            "В FREE-версии доступно только штатное ПО ГУ (не найдено). Встроенный универсальный ресивер (Huawei / Android / QR) доступен в PRO.",
            "FREE version only launches native HU apps (none found). Built-in universal receiver (Huawei / Android / QR) requires PRO."
        )
        SettingsStore.carProjectionStatusText = carProjectionStatusText
        return false
    }

    /**
     * PRO: запускает собственный встроенный приёмник Apple CarPlay / AirPlay.
     * FREE: запускает только штатный ZLink / CarLink на магнитоле.
     */
    fun connectCarPlay(context: Context, isAuto: Boolean = false): Boolean {
        val env = inspectEnvironment(context)
        ensureWirelessTransportReady(context, env)

        if (SettingsStore.isProActive) {
            return launchBuiltInProReceiver(context, env, TAB_CARPLAY, isAuto)
        }

        if (launchNativeCarPlay(context)) {
            return true
        }

        isCarProjectionConnected = false
        SettingsStore.isCarProjectionConnected = false
        carProjectionStatusText = AppStrings.tr(
            "В FREE-версии требуется штатный CarPlay (ZLink/CarLink) на ГУ. В PRO работает встроенный CarPlay без доп. программ.",
            "FREE version requires native CarPlay (ZLink/CarLink) on HU. PRO includes built-in CarPlay receiver."
        )
        SettingsStore.carProjectionStatusText = carProjectionStatusText
        return false
    }

    /**
     * PRO: запускает собственный встроенный AirPlay / Web-ресивер без сторонних приложений.
     * FREE: запускает только установленный на магнитоле AirScreen / AirPin / EasyConnection.
     */
    fun connectIphoneMirror(context: Context, isAuto: Boolean = false): Boolean {
        val env = inspectEnvironment(context)
        ensureWirelessTransportReady(context, env, forceHotspotIfNeeded = true)

        if (SettingsStore.isProActive) {
            return launchBuiltInProReceiver(context, env, TAB_CARPLAY, isAuto)
        }

        val airPlayPkg = env.airPlayReceiverPackage
        if (airPlayPkg != null) {
            val launched = launchAirPlayReceiverPackage(context, airPlayPkg)
            if (launched) {
                isCarProjectionConnected = true
                SettingsStore.isCarProjectionConnected = true
                carProjectionStatusText = AppStrings.tr(
                    "Зеркало iPhone запущено (${env.airPlayReceiverLabel})",
                    "iPhone Mirror started (${env.airPlayReceiverLabel})"
                )
                SettingsStore.carProjectionStatusText = carProjectionStatusText
                return true
            }
        }

        isCarProjectionConnected = false
        SettingsStore.isCarProjectionConnected = false
        carProjectionStatusText = AppStrings.tr(
            "В FREE-версии требуется сторонний AirScreen/AirPin на ГУ. Встроенный ресивер работает без доп. программ в PRO.",
            "FREE version requires external AirScreen/AirPin on HU. Built-in receiver works out of the box in PRO."
        )
        SettingsStore.carProjectionStatusText = carProjectionStatusText
        return false
    }

    fun onUsbAccessoryAttached(context: Context, accessory: UsbAccessory?) {
        val desc = accessory?.model ?: accessory?.manufacturer ?: "Android USB"
        isCarProjectionConnected = true
        SettingsStore.isCarProjectionConnected = true
        carProjectionStatusText = AppStrings.tr("USB AOA подключён: $desc", "USB AOA Connected: $desc")
        SettingsStore.carProjectionStatusText = carProjectionStatusText
        AppLog.i("PROJECTION", "Обнаружено USB AOA устройство: $desc")
        if (autoConnectCarProjection) {
            connectAndroidAuto(context, isAuto = true)
        }
    }

    fun onUsbAppleCableAttached(context: Context, deviceName: String?) {
        val label = deviceName?.takeIf { it.isNotBlank() } ?: "iPhone (USB Cable)"
        isCarProjectionConnected = true
        SettingsStore.isCarProjectionConnected = true
        carProjectionStatusText = AppStrings.tr(
            "iPhone по USB-кабелю: $label",
            "iPhone via USB Cable: $label"
        )
        SettingsStore.carProjectionStatusText = carProjectionStatusText
        AppLog.i("PROJECTION", "Обнаружен iPhone по заводскому USB-кабелю: $label")
        if (autoConnectCarProjection) {
            connectCarPlay(context, isAuto = true)
        }
    }

    fun requestUsbAccessoryPermissionIfNeeded(context: Context, accessory: UsbAccessory): Boolean {
        val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return false
        if (usbManager.hasPermission(accessory)) return true

        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val permIntent = Intent(ACTION_USB_PERMISSION).apply {
            setPackage(context.packageName)
        }
        val pi = PendingIntent.getBroadcast(context, 4021, permIntent, flags)
        runCatching { usbManager.requestPermission(accessory, pi) }
        return false
    }

    private fun launchBuiltInProReceiver(
        context: Context,
        env: ProjectionEnvironmentStatus,
        initialTab: Int,
        isAuto: Boolean
    ): Boolean {
        if (!SettingsStore.isProActive) return false
        return try {
            val intent = Intent(context, AndroidAutoFallbackActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(EXTRA_INITIAL_TAB, initialTab)
                putExtra("USB_CONNECTED", env.usbPhoneConnected)
                putExtra("BT_CONNECTED", env.btPhoneConnected)
                putExtra("BT_NAME", env.connectedBtName)
                putExtra("WIFI_READY", env.isWifiOrHotspotReady)
                putExtra("IS_AUTO", isAuto)
                env.usbAccessory?.let { putExtra(UsbManager.EXTRA_ACCESSORY, it) }
            }
            context.startActivity(intent)
            isCarProjectionConnected = true
            SettingsStore.isCarProjectionConnected = true
            carProjectionStatusText = when {
                env.isAppleUsbCableConnected -> AppStrings.tr(
                    "PRO-ресивер активен • iPhone USB-кабель (${env.usbTetheringIp ?: "ожидание Режима модема"})",
                    "PRO Receiver Active • iPhone USB Cable (${env.usbTetheringIp ?: "waiting Hotspot"})"
                )
                env.usbAccessory != null -> AppStrings.tr(
                    "PRO-ресивер активен • USB (${env.usbAccessory.model ?: "AOA"})",
                    "PRO Receiver Active • USB (${env.usbAccessory.model ?: "AOA"})"
                )
                else -> AppStrings.tr(
                    "PRO-ресивер проекции запущен • IP: ${env.localIpAddress}",
                    "PRO Projection Receiver started • IP: ${env.localIpAddress}"
                )
            }
            SettingsStore.carProjectionStatusText = carProjectionStatusText
            AppLog.i("PROJECTION", "Открыт встроенный PRO-ресивер проекции (tab=$initialTab)")
            true
        } catch (e: Exception) {
            AppLog.e("PROJECTION", "Не удалось открыть экран проекции: ${e.message}")
            false
        }
    }

    private fun launchAirPlayReceiverPackage(context: Context, packageName: String): Boolean {
        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        if (launchIntent != null) {
            return runCatching {
                context.startActivity(launchIntent)
                true
            }.getOrDefault(false)
        }
        return false
    }

    private fun launchBridgePackage(
        context: Context,
        packageName: String,
        preferCarPlay: Boolean
    ): Boolean {
        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            putExtra("mode", if (preferCarPlay) "carplay" else "android_auto")
            putExtra("projection_type", if (preferCarPlay) 1 else 2)
            putExtra("auto_connect", true)
        }

        if (launchIntent != null) {
            val ok = runCatching {
                context.startActivity(launchIntent)
                true
            }.getOrDefault(false)
            if (ok) return true
        }

        val explicitCandidates = listOf(
            ComponentName(packageName, "$packageName.MainActivity"),
            ComponentName(packageName, "$packageName.ui.MainActivity"),
            ComponentName("com.syu.carlink", "com.syu.carlink.MainActivity"),
            ComponentName("com.zjinnova.zlink", "com.zjinnova.zlink.main.MainActivity")
        )
        for (cn in explicitCandidates) {
            if (cn.packageName != packageName) continue
            val ok = runCatching {
                val intent = Intent().apply {
                    component = cn
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra("mode", if (preferCarPlay) "carplay" else "android_auto")
                }
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    private fun ensureWirelessTransportReady(
        context: Context,
        env: ProjectionEnvironmentStatus,
        forceHotspotIfNeeded: Boolean = false
    ) {
        if (env.usbPhoneConnected && !forceHotspotIfNeeded) return
        runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wm != null && !wm.isWifiEnabled && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                @Suppress("DEPRECATION")
                wm.isWifiEnabled = true
            }
        }
        if (!env.isWifiOrHotspotReady && (SettingsStore.autoHotspotOnBt && env.btPhoneConnected)) {
            HotspotController.triggerHotspotToggle(context, enable = true)
        }
    }

    private fun detectActiveTransport(env: ProjectionEnvironmentStatus): ProjectionTransport {
        return when {
            env.usbPhoneConnected -> ProjectionTransport.USB_CABLE
            env.btPhoneConnected -> ProjectionTransport.WIRELESS_BT_WIFI
            else -> ProjectionTransport.NONE
        }
    }

    private fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    private fun getConnectedBluetoothPhone(context: Context): Pair<Boolean, String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            return SettingsStore.isCarConnected to SettingsStore.carBluetoothName
        }

        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter = btManager?.adapter ?: return false to ""
        if (!adapter.isEnabled) return false to ""

        val profiles = listOf(BluetoothProfile.HEADSET, BluetoothProfile.A2DP)
        for (profile in profiles) {
            val state = runCatching { adapter.getProfileConnectionState(profile) }.getOrDefault(BluetoothProfile.STATE_DISCONNECTED)
            if (state == BluetoothProfile.STATE_CONNECTED) {
                val targetAddr = SettingsStore.targetCarBtAddress
                val bonded = runCatching { adapter.bondedDevices }.getOrNull().orEmpty()
                val matched = bonded.firstOrNull { dev ->
                    targetAddr.isNotBlank() && dev.address.equals(targetAddr, ignoreCase = true)
                } ?: bonded.firstOrNull()
                val name = runCatching { matched?.name }.getOrNull().orEmpty()
                return true to name
            }
        }

        return SettingsStore.isCarConnected to SettingsStore.carBluetoothName
    }

    fun resolveUsbTetheringIp(): String? {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback) continue
                val name = intf.name.lowercase()
                if (name.startsWith("usb") || name.startsWith("rndis") || name.startsWith("ncm") || name == "eth1") {
                    for (addr in intf.inetAddresses) {
                        if (!addr.isLoopbackAddress && addr is Inet4Address) {
                            val host = addr.hostAddress.orEmpty()
                            if (host.isNotBlank()) return@runCatching host
                        }
                    }
                }
            }
            null
        }.getOrNull()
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
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            val preferredPrefixes = listOf("wlan", "ap", "swlan", "softap", "rndis", "usb", "ncm", "eth")
            val cellularPrefixes = listOf("rmnet", "ccmni", "pdp", "ppp", "clat", "tun", "dummy")

            val sorted = interfaces
                .filter { it.isUp && !it.isLoopback }
                .filterNot { intf -> cellularPrefixes.any { intf.name.lowercase().startsWith(it) } }
                .sortedBy { intf ->
                    val idx = preferredPrefixes.indexOfFirst { intf.name.lowercase().startsWith(it) }
                    if (idx >= 0) idx else 99
                }

            for (intf in sorted) {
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

    private fun isWifiOrHotspotReady(context: Context, cachedIp: String? = null): Boolean {
        if (SettingsStore.isHotspotActive) return true
        val ip = cachedIp ?: resolveLocalIp(context)
        if (ip.isNotBlank() && ip != "0.0.0.0" && ip != "127.0.0.1" && ip != "192.168.43.1") {
            return true
        }
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return false
        if (wm.isWifiEnabled) return true

        val apEnabled = runCatching {
            val method = wm.javaClass.getDeclaredMethod("getWifiApState")
            method.isAccessible = true
            val state = method.invoke(wm) as? Int ?: 0
            state == 13
        }.getOrDefault(false)
        if (apEnabled) return true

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
}
