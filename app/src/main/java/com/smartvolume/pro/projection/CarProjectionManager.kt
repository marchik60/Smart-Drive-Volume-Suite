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
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.network.HotspotController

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
    val usbAccessory: UsbAccessory?,
    val usbDevice: UsbDevice?,
    val btPhoneConnected: Boolean,
    val connectedBtName: String,
    val isWifiOrHotspotReady: Boolean,
    val supportsCarPlay: Boolean,
    val supportsAndroidAuto: Boolean,
    val supportsIphoneMirror: Boolean
)

object CarProjectionManager {

    const val ACTION_USB_PERMISSION = "com.smartvolume.pro.ACTION_USB_PROJECTION_PERMISSION"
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

    // Системные и пользовательские сервисы CarPlay / Android Auto на магнитолах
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

    // AirPlay / Screen Mirroring ресиверы для iPhone (работают без MFi-чипа по Wi-Fi)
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
            autoConnectCarProjection = prefs.getBoolean(KEY_AUTO_CONNECT, false)
            val modeName = prefs.getString(KEY_PREFERRED_MODE, CarProjectionMode.AUTO.name)
            preferredProjectionMode = runCatching {
                CarProjectionMode.valueOf(modeName ?: CarProjectionMode.AUTO.name)
            }.getOrDefault(CarProjectionMode.AUTO)
            prefsLoaded = true
        }
    }

    fun setAutoConnect(context: Context, enabled: Boolean) {
        ensurePrefsLoaded(context)
        autoConnectCarProjection = enabled
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_CONNECT, enabled)
            .apply()
    }

    fun setPreferredMode(context: Context, mode: CarProjectionMode) {
        ensurePrefsLoaded(context)
        preferredProjectionMode = mode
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

        val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
        val accessories = runCatching { usbManager?.accessoryList }.getOrNull()
        val activeAccessory = accessories?.firstOrNull()

        val devices = runCatching { usbManager?.deviceList?.values?.toList() }.getOrNull().orEmpty()
        val externalUsbDevice = devices.firstOrNull { dev ->
            dev.deviceClass != 9 && dev.vendorId != 0x1d6b
        }

        val usbPhoneConnected = activeAccessory != null || externalUsbDevice != null
        val (btConnected, btName) = getConnectedBluetoothPhone(context)
        val wifiReady = isWifiOrHotspotReady(context)

        val supportsCarPlay = foundBridge?.supportsCarPlay == true
        val supportsAndroidAuto = true
        val supportsIphoneMirror = true

        return ProjectionEnvironmentStatus(
            nativeBridgePackage = foundBridge?.packageName,
            nativeBridgeLabel = foundBridge?.displayName,
            airPlayReceiverPackage = foundAirPlay?.packageName,
            airPlayReceiverLabel = foundAirPlay?.displayName,
            hasHeadUnitReloaded = hasHur,
            usbPhoneConnected = usbPhoneConnected,
            usbAccessory = activeAccessory,
            usbDevice = externalUsbDevice,
            btPhoneConnected = btConnected,
            connectedBtName = btName,
            isWifiOrHotspotReady = wifiReady,
            supportsCarPlay = supportsCarPlay,
            supportsAndroidAuto = supportsAndroidAuto,
            supportsIphoneMirror = supportsIphoneMirror
        )
    }

    fun refreshStatusSummary(context: Context): ProjectionEnvironmentStatus {
        val env = inspectEnvironment(context)
        val transport = detectActiveTransport(env)

        val mirrorInfo = if (env.airPlayReceiverLabel != null) {
            env.airPlayReceiverLabel
        } else {
            AppStrings.tr("встроенный AirPlay-помощник", "built-in AirPlay helper")
        }

        val status = when {
            transport == ProjectionTransport.USB_CABLE -> {
                AppStrings.tr(
                    "USB кабель подключён • Готово к запуску проекции",
                    "USB cable connected • Ready to launch projection"
                )
            }
            env.btPhoneConnected && env.isWifiOrHotspotReady -> {
                val dev = env.connectedBtName.ifBlank { "Bluetooth" }
                AppStrings.tr(
                    "Беспроводной канал готов ($dev + Wi-Fi) • Зеркало iPhone: $mirrorInfo",
                    "Wireless ready ($dev + Wi-Fi) • iPhone Mirror: $mirrorInfo"
                )
            }
            env.btPhoneConnected -> {
                val dev = env.connectedBtName.ifBlank { "Bluetooth" }
                AppStrings.tr(
                    "Подключено по BT ($dev) • Включите Wi-Fi/точку доступа для AirPlay зеркала",
                    "Connected via BT ($dev) • Enable Wi-Fi/Hotspot for AirPlay mirror"
                )
            }
            !env.supportsCarPlay -> {
                AppStrings.tr(
                    "Без MFi-чипа: используйте Android Auto или Зеркало iPhone ($mirrorInfo)",
                    "No MFi chip: use Android Auto or iPhone Mirror ($mirrorInfo)"
                )
            }
            else -> {
                AppStrings.tr(
                    "Ожидание телефона по USB кабелю или Bluetooth + Wi-Fi",
                    "Waiting for phone via USB cable or Bluetooth + Wi-Fi"
                )
            }
        }

        carProjectionStatusText = status
        if (transport == ProjectionTransport.NONE) {
            isCarProjectionConnected = false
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
                val looksLikeIphone = lowerBt.contains("iphone") || lowerBt.contains("apple") || lowerBt.contains("ios")
                when {
                    looksLikeIphone && env.supportsCarPlay -> CarProjectionMode.CARPLAY
                    looksLikeIphone -> CarProjectionMode.IPHONE_MIRROR
                    else -> CarProjectionMode.ANDROID_AUTO
                }
            }
        }

        if (targetMode == CarProjectionMode.CARPLAY && !env.supportsCarPlay) {
            carProjectionStatusText = AppStrings.tr(
                "Нет штатного CarPlay — переключаюсь на Зеркало iPhone (AirPlay)",
                "No native CarPlay — switching to iPhone Mirror (AirPlay)"
            )
            val sessionKey = "MIRROR_${transport.name}_${env.connectedBtName}"
            if (sessionKey != lastAutoConnectedKey) {
                lastAutoConnectAttemptMs = now
                lastAutoConnectedKey = sessionKey
                connectIphoneMirror(context, isAuto = true)
            }
            return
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

    fun connectAndroidAuto(context: Context, isAuto: Boolean = false): Boolean {
        val env = inspectEnvironment(context)
        ensureWirelessTransportReady(context, env)

        if (env.usbAccessory != null) {
            requestUsbAccessoryPermissionIfNeeded(context, env.usbAccessory)
        }

        val bridgePkg = env.nativeBridgePackage
        if (bridgePkg != null) {
            val launched = launchBridgePackage(context, bridgePkg, preferCarPlay = false)
            if (launched) {
                val via = if (env.usbPhoneConnected) "USB" else "Wireless"
                isCarProjectionConnected = true
                carProjectionStatusText = AppStrings.tr(
                    "Android Auto запущен ($via • ${env.nativeBridgeLabel})",
                    "Android Auto started ($via • ${env.nativeBridgeLabel})"
                )
                AppLog.i("PROJECTION", "Android Auto открыт через $bridgePkg ($via)")
                return true
            }
        }

        return launchBuiltInAndroidAutoReceiver(context, env, isAuto)
    }

    fun connectCarPlay(context: Context, isAuto: Boolean = false): Boolean {
        val env = inspectEnvironment(context)
        ensureWirelessTransportReady(context, env)

        val bridgePkg = env.nativeBridgePackage
        if (bridgePkg != null && env.supportsCarPlay) {
            val launched = launchBridgePackage(context, bridgePkg, preferCarPlay = true)
            if (launched) {
                val via = if (env.usbPhoneConnected) "USB" else "Wireless"
                isCarProjectionConnected = true
                carProjectionStatusText = AppStrings.tr(
                    "Apple CarPlay запущен ($via • ${env.nativeBridgeLabel})",
                    "Apple CarPlay started ($via • ${env.nativeBridgeLabel})"
                )
                AppLog.i("PROJECTION", "Apple CarPlay открыт через $bridgePkg ($via)")
                return true
            }
        }

        isCarProjectionConnected = false
        carProjectionStatusText = AppStrings.tr(
            "На магнитоле нет штатного CarPlay (MFi). Нажмите «Зеркало iPhone» для трансляции навигатора по AirPlay.",
            "No native CarPlay (MFi) on HU. Tap 'iPhone Mirror' to stream navigation via AirPlay."
        )
        if (!isAuto) {
            AppLog.w("PROJECTION", "Запрос CarPlay: на ГУ не найден штатный сервис CarPlay")
        }
        return false
    }

    fun connectIphoneMirror(context: Context, isAuto: Boolean = false): Boolean {
        val env = inspectEnvironment(context)
        ensureWirelessTransportReady(context, env, forceHotspotIfNeeded = true)

        val airPlayPkg = env.airPlayReceiverPackage
        if (airPlayPkg != null) {
            val launched = launchAirPlayReceiverPackage(context, airPlayPkg)
            if (launched) {
                isCarProjectionConnected = true
                carProjectionStatusText = AppStrings.tr(
                    "Зеркало iPhone запущено (${env.airPlayReceiverLabel}) • Откройте «Повтор экрана» на iPhone",
                    "iPhone Mirror started (${env.airPlayReceiverLabel}) • Open Screen Mirroring on iPhone"
                )
                AppLog.i("PROJECTION", "Зеркало iPhone (AirPlay) открыто через $airPlayPkg")
                return true
            }
        }

        return launchBuiltInIphoneMirrorHelper(context, env, isAuto)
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

    private fun launchBuiltInAndroidAutoReceiver(
        context: Context,
        env: ProjectionEnvironmentStatus,
        isAuto: Boolean
    ): Boolean {
        return try {
            val intent = Intent(context, AndroidAutoFallbackActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("USB_CONNECTED", env.usbPhoneConnected)
                putExtra("BT_CONNECTED", env.btPhoneConnected)
                putExtra("BT_NAME", env.connectedBtName)
                putExtra("WIFI_READY", env.isWifiOrHotspotReady)
                putExtra("IS_AUTO", isAuto)
                env.usbAccessory?.let { putExtra(UsbManager.EXTRA_ACCESSORY, it) }
            }
            context.startActivity(intent)
            carProjectionStatusText = AppStrings.tr(
                "Запущен программный режим Android Auto (USB / Wi-Fi Direct)",
                "Built-in Android Auto receiver launched (USB / Wi-Fi Direct)"
            )
            AppLog.i("PROJECTION", "Запущен встроенный программный ресивер Android Auto")
            true
        } catch (e: Exception) {
            AppLog.e("PROJECTION", "Не удалось открыть встроенный Android Auto ресивер: ${e.message}")
            false
        }
    }

    private fun launchBuiltInIphoneMirrorHelper(
        context: Context,
        env: ProjectionEnvironmentStatus,
        isAuto: Boolean
    ): Boolean {
        return try {
            val intent = Intent(context, IphoneMirrorFallbackActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("BT_CONNECTED", env.btPhoneConnected)
                putExtra("BT_NAME", env.connectedBtName)
                putExtra("WIFI_READY", env.isWifiOrHotspotReady)
                putExtra("IS_AUTO", isAuto)
            }
            context.startActivity(intent)
            carProjectionStatusText = AppStrings.tr(
                "Открыт режим Зеркало iPhone (AirPlay) • Подключите iPhone по Wi-Fi",
                "iPhone Mirror (AirPlay) screen opened • Connect iPhone via Wi-Fi"
            )
            AppLog.i("PROJECTION", "Открыт экран подготовки AirPlay зеркала iPhone")
            true
        } catch (e: Exception) {
            AppLog.e("PROJECTION", "Не удалось открыть экран зеркала iPhone: ${e.message}")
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

    private fun isWifiOrHotspotReady(context: Context): Boolean {
        if (SettingsStore.isHotspotActive) return true
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return false
        if (wm.isWifiEnabled) return true

        val apEnabled = runCatching {
            val method = wm.javaClass.getDeclaredMethod("getWifiApState")
            method.isAccessible = true
            val state = method.invoke(wm) as? Int ?: 0
            state == 13
        }.getOrDefault(false)

        return apEnabled
    }
}
