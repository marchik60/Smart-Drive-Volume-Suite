package com.smartvolume.pro.network

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.service.HotspotAccessibilityService
import java.lang.reflect.Proxy

object HotspotController {

    private var isMonitoring = false
    private var btReceiverRegistered = false
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var isCarBluetoothConnected = false
        private set

    @Volatile
    var isHotspotActive = false
        private set

    private val btReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action ?: return
            when (action) {
                BluetoothDevice.ACTION_ACL_CONNECTED,
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
                BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, BluetoothProfile.STATE_CONNECTED)
                    if (state == BluetoothProfile.STATE_CONNECTED || action == BluetoothDevice.ACTION_ACL_CONNECTED) {
                        val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                        }
                        onBluetoothDeviceConnected(context, device)
                    } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                        isCarBluetoothConnected = false
                        SettingsStore.isCarConnected = false
                        SettingsStore.hotspotStatusText = AppStrings.tr("Bluetooth авто отключён", "Car Bluetooth disconnected")
                    }
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    isCarBluetoothConnected = false
                    SettingsStore.isCarConnected = false
                    SettingsStore.hotspotStatusText = AppStrings.tr("Bluetooth отключён", "Bluetooth disconnected")
                }
            }
        }
    }

    fun startMonitoring(context: Context) {
        val appCtx = context.applicationContext
        if (isMonitoring) {
            checkAlreadyConnectedBluetooth(appCtx)
            return
        }
        isMonitoring = true

        if (!btReceiverRegistered) {
            try {
                val filter = IntentFilter().apply {
                    addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                    addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                    addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
                    addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    appCtx.registerReceiver(btReceiver, filter, Context.RECEIVER_EXPORTED)
                } else {
                    appCtx.registerReceiver(btReceiver, filter)
                }
                btReceiverRegistered = true
            } catch (e: Exception) {
                AppLog.e("HOTSPOT", "Ошибка регистрации BT-монитора: ${e.message}")
            }
        }

        checkAlreadyConnectedBluetooth(appCtx)
    }

    fun stopMonitoring(context: Context) {
        isMonitoring = false
        if (btReceiverRegistered) {
            try {
                context.applicationContext.unregisterReceiver(btReceiver)
            } catch (_: Exception) { }
            btReceiverRegistered = false
        }
    }

    @SuppressLint("MissingPermission")
    fun checkAlreadyConnectedBluetooth(context: Context) {
        if (!hasBluetoothPermission(context)) {
            SettingsStore.hotspotStatusText = AppStrings.tr(
                "Нет разрешения BLUETOOTH_CONNECT",
                "Missing BLUETOOTH_CONNECT permission"
            )
            return
        }
        try {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = bm?.adapter ?: return
            if (!adapter.isEnabled) return

            val a2dpState = adapter.getProfileConnectionState(BluetoothProfile.A2DP)
            val hfpState = adapter.getProfileConnectionState(BluetoothProfile.HEADSET)
            if (a2dpState == BluetoothProfile.STATE_CONNECTED || hfpState == BluetoothProfile.STATE_CONNECTED) {
                isCarBluetoothConnected = true
                SettingsStore.isCarConnected = true
                if (SettingsStore.autoHotspotOnBt && !isWifiApEnabled(context)) {
                    AppLog.i("HOTSPOT", "Обнаружено активное BT-подключение авто — запускаем раздачу")
                    startHotspot(context, isAutoTrigger = true)
                }
            }
        } catch (_: Exception) { }
    }

    @SuppressLint("MissingPermission")
    private fun onBluetoothDeviceConnected(context: Context, device: BluetoothDevice?) {
        val devName = if (hasBluetoothPermission(context)) {
            device?.name ?: "Car Audio"
        } else {
            "Car Audio"
        }
        val devAddr = device?.address ?: ""

        val targetAddr = SettingsStore.targetCarBtAddress
        if (targetAddr.isNotBlank() && devAddr.isNotBlank() && !targetAddr.equals(devAddr, ignoreCase = true)) {
            AppLog.i("HOTSPOT", "Подключено другое BT-устройство ($devName), ждём магнитолу")
            return
        }

        val targetName = SettingsStore.carBluetoothName.trim()
        if (targetName.isNotBlank() && !devName.contains(targetName, ignoreCase = true)) {
            AppLog.i("HOTSPOT", "Подключено BT-устройство ($devName), не совпадает с $targetName")
            return
        }

        isCarBluetoothConnected = true
        SettingsStore.isCarConnected = true
        AppLog.i("HOTSPOT", "Подключено к магнитоле: $devName")
        SettingsStore.hotspotStatusText = AppStrings.tr("Подключено: $devName", "Connected: $devName")

        if (SettingsStore.autoHotspotOnBt) {
            mainHandler.postDelayed({
                startHotspot(context, isAutoTrigger = true)
            }, 600L)
        }
    }

    fun triggerHotspotToggle(context: Context) {
        val enable = !isWifiApEnabled(context.applicationContext)
        triggerHotspotToggle(context, enable)
    }

    fun triggerHotspotToggle(context: Context, enable: Boolean) {
        val appCtx = context.applicationContext
        if (!enable) {
            if (isWifiApEnabled(appCtx)) {
                AppLog.i("HOTSPOT", "Отключаем точку доступа")
                SettingsStore.hotspotStatusText = AppStrings.tr("Отключение точки доступа...", "Stopping Wi-Fi hotspot...")
                HotspotAccessibilityService.armAutoToggle(enableTarget = false)
                openSystemHotspotSettings(appCtx)
            }
        } else {
            startHotspot(appCtx, isAutoTrigger = true)
        }
    }

    fun startHotspot(context: Context, isAutoTrigger: Boolean = false) {
        val appCtx = context.applicationContext
        if (isWifiApEnabled(appCtx)) {
            isHotspotActive = true
            SettingsStore.isHotspotActive = true
            SettingsStore.hotspotStatusText = AppStrings.tr("Точка доступа уже активна", "Hotspot already active")
            return
        }

        SettingsStore.hotspotStatusText = AppStrings.tr("Запуск точки доступа...", "Starting Wi-Fi hotspot...")
        AppLog.i("HOTSPOT", "Попытка запуска точки доступа (auto=$isAutoTrigger)")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && tryStartViaTetheringManager(appCtx)) {
            return
        }

        if (tryStartViaConnectivityManager(appCtx)) {
            return
        }

        AppLog.i("HOTSPOT", "Системный API ограничен прошивкой — открываем системный переключатель точки доступа")
        SettingsStore.hotspotStatusText = AppStrings.tr(
            "Требуется подтверждение в шторке/настройках",
            "Opening hotspot switch"
        )
        HotspotAccessibilityService.armAutoToggle(enableTarget = true)
        openSystemHotspotSettings(appCtx)
    }

    private fun tryStartViaTetheringManager(context: Context): Boolean {
        return try {
            val tm = context.getSystemService("tethering") ?: return false
            val tmClass = tm.javaClass
            val reqBuilderClass = Class.forName("android.net.TetheringManager\$TetheringRequest\$Builder")
            val builder = reqBuilderClass.getConstructor(Int::class.javaPrimitiveType).newInstance(0)
            val setShowUi = reqBuilderClass.getMethod("setShouldShowEntitlementUi", Boolean::class.javaPrimitiveType)
            setShowUi.invoke(builder, false)
            val request = reqBuilderClass.getMethod("build").invoke(builder)

            val callbackClass = Class.forName("android.net.TetheringManager\$StartTetheringCallback")
            val callbackProxy = Proxy.newProxyInstance(
                callbackClass.classLoader,
                arrayOf(callbackClass)
            ) { _, method, args ->
                if (method.name == "onTetheringStarted") {
                    isHotspotActive = true
                    SettingsStore.isHotspotActive = true
                    SettingsStore.hotspotStatusText = AppStrings.tr("Раздача Wi-Fi ВКЛЮЧЕНА", "Wi-Fi Hotspot ACTIVE")
                    AppLog.i("HOTSPOT", "Точка доступа успешно запущена через TetheringManager")
                } else if (method.name == "onTetheringFailed") {
                    val err = args?.firstOrNull()
                    AppLog.e("HOTSPOT", "TetheringManager вернул отказ ($err) — переход к открытию настроек")
                    HotspotAccessibilityService.armAutoToggle(enableTarget = true)
                    openSystemHotspotSettings(context)
                }
                null
            }

            val startMethod = tmClass.getMethod(
                "startTethering",
                request.javaClass,
                java.util.concurrent.Executor::class.java,
                callbackClass
            )
            startMethod.invoke(tm, request, context.mainExecutor, callbackProxy)
            true
        } catch (e: Exception) {
            AppLog.i("HOTSPOT", "TetheringManager недоступен: ${e.cause?.message ?: e.message}")
            false
        }
    }

    private fun tryStartViaConnectivityManager(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val callbackClass = Class.forName("android.net.ConnectivityManager\$OnStartTetheringCallback")
            val callbackProxy = Proxy.newProxyInstance(
                callbackClass.classLoader,
                arrayOf(callbackClass)
            ) { _, method, _ ->
                if (method.name == "onTetheringStarted") {
                    isHotspotActive = true
                    SettingsStore.isHotspotActive = true
                    SettingsStore.hotspotStatusText = AppStrings.tr("Раздача Wi-Fi ВКЛЮЧЕНА", "Wi-Fi Hotspot ACTIVE")
                    AppLog.i("HOTSPOT", "Точка доступа запущена через ConnectivityManager")
                } else if (method.name == "onTetheringFailed") {
                    HotspotAccessibilityService.armAutoToggle(enableTarget = true)
                    openSystemHotspotSettings(context)
                }
                null
            }

            val startMethod = cm.javaClass.getDeclaredMethod(
                "startTethering",
                Int::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
                callbackClass,
                Handler::class.java
            )
            startMethod.isAccessible = true
            startMethod.invoke(cm, 0, false, callbackProxy, mainHandler)
            true
        } catch (e: Exception) {
            AppLog.i("HOTSPOT", "ConnectivityManager.startTethering заблокирован: ${e.cause?.message ?: e.message}")
            false
        }
    }

    fun openSystemHotspotSettings(context: Context) {
        val candidates = listOf(
            Intent().apply {
                component = ComponentName("com.android.settings", "com.android.settings.TetherSettings")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            Intent().apply {
                component = ComponentName("com.android.settings", "com.android.settings.Settings\$TetherSettingsActivity")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
        for (intent in candidates) {
            try {
                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                    return
                }
            } catch (_: Exception) { }
        }
    }

    fun isWifiApEnabled(context: Context): Boolean {
        return try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val method = wm.javaClass.getDeclaredMethod("isWifiApEnabled")
            method.isAccessible = true
            val enabled = method.invoke(wm) as? Boolean ?: false
            isHotspotActive = enabled
            SettingsStore.isHotspotActive = enabled
            enabled
        } catch (_: Exception) {
            false
        }
    }

    fun hasBluetoothPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    fun getPairedBluetoothDevices(context: Context): List<Pair<String, String>> {
        if (!hasBluetoothPermission(context)) return emptyList()
        return try {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            bm?.adapter?.bondedDevices
                ?.map { (it.name ?: it.address) to it.address }
                ?.sortedBy { it.first }
                ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }
}

fun triggerHotspotToggle(context: Context) {
    HotspotController.triggerHotspotToggle(context)
}

fun triggerHotspotToggle(context: Context, enable: Boolean) {
    HotspotController.triggerHotspotToggle(context, enable)
}
