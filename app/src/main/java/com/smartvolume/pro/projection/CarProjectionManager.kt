package com.smartvolume.pro.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.smartvolume.pro.network.HotspotController
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CarFinderHelper {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var a2dpProxy: BluetoothProfile? = null

    @Volatile
    private var headsetProxy: BluetoothProfile? = null

    @Volatile
    private var proxiesInitialized = false

    private val nonCarDeviceKeywords = listOf(
        "airpods", "buds", "watch", "band", "mi smart", "amazfit",
        "garmin", "obd", "elm327", "jbl go", "jbl flip", "headset"
    )

    fun initBluetoothProxies(context: Context) {
        if (proxiesInitialized) return
        val appCtx = context.applicationContext
        val bm = appCtx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return
        val adapter = bm.adapter ?: return
        proxiesInitialized = true

        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                if (profile == BluetoothProfile.A2DP) a2dpProxy = proxy
                if (profile == BluetoothProfile.HEADSET) headsetProxy = proxy
                isCarBluetoothActive(appCtx)
            }

            override fun onServiceDisconnected(profile: Int) {
                if (profile == BluetoothProfile.A2DP) a2dpProxy = null
                if (profile == BluetoothProfile.HEADSET) headsetProxy = null
            }
        }

        runCatching { adapter.getProfileProxy(appCtx, listener, BluetoothProfile.A2DP) }
        runCatching { adapter.getProfileProxy(appCtx, listener, BluetoothProfile.HEADSET) }
    }

    fun matchesConfiguredCarDevice(deviceName: String?, deviceAddress: String?): Boolean {
        val targetAddr = SettingsStore.targetCarBtAddress.trim()
        val targetName = SettingsStore.carBluetoothName.trim()

        if (targetAddr.isNotEmpty() && !deviceAddress.isNullOrBlank()) {
            return deviceAddress.equals(targetAddr, ignoreCase = true)
        }
        if (targetName.isNotEmpty()) {
            return !deviceName.isNullOrBlank() && deviceName.contains(targetName, ignoreCase = true)
        }

        val lowerName = deviceName?.lowercase(Locale.getDefault()).orEmpty()
        if (lowerName.isNotEmpty() && nonCarDeviceKeywords.any { lowerName.contains(it) }) {
            return false
        }
        return true
    }

    @SuppressLint("MissingPermission")
    fun isCarBluetoothActive(context: Context): Boolean {
        initBluetoothProxies(context)
        if (!HotspotController.hasBluetoothPermission(context)) {
            return SettingsStore.isCarConnected
        }
        return try {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = bm?.adapter ?: return SettingsStore.isCarConnected
            if (!adapter.isEnabled) {
                SettingsStore.isCarConnected = false
                return false
            }

            val activeDevices = buildList<BluetoothDevice> {
                a2dpProxy?.connectedDevices?.let { addAll(it) }
                headsetProxy?.connectedDevices?.let { addAll(it) }
            }.distinctBy { it.address }

            if (activeDevices.isNotEmpty()) {
                val matchedCar = activeDevices.any { matchesConfiguredCarDevice(it.name, it.address) }
                SettingsStore.isCarConnected = matchedCar
                return matchedCar
            }

            // Если прокси ещё инициализируется, проверяем состояние профилей и сопряжённые устройства
            val a2dpState = adapter.getProfileConnectionState(BluetoothProfile.A2DP) == BluetoothProfile.STATE_CONNECTED
            val headsetState = adapter.getProfileConnectionState(BluetoothProfile.HEADSET) == BluetoothProfile.STATE_CONNECTED
            val anyConnected = a2dpState || headsetState

            if (!anyConnected) {
                SettingsStore.isCarConnected = false
                return false
            }

            val hasFilter = SettingsStore.targetCarBtAddress.isNotBlank() || SettingsStore.carBluetoothName.isNotBlank()
            if (!hasFilter) {
                SettingsStore.isCarConnected = true
                return true
            }

            val bondedMatch = runCatching {
                adapter.bondedDevices?.any { dev ->
                    matchesConfiguredCarDevice(dev.name, dev.address) && isDeviceConnectedReflection(dev)
                }
            }.getOrNull()

            val active = bondedMatch ?: true
            SettingsStore.isCarConnected = active
            active
        } catch (_: Exception) {
            SettingsStore.isCarConnected
        }
    }

    private fun isDeviceConnectedReflection(device: BluetoothDevice): Boolean {
        return runCatching {
            val m = device.javaClass.getMethod("isConnected")
            (m.invoke(device) as? Boolean) == true
        }.getOrDefault(false)
    }

    fun releaseBluetoothProxies(context: Context) {
        val bm = context.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = bm?.adapter ?: return
        a2dpProxy?.let { runCatching { adapter.closeProfileProxy(BluetoothProfile.A2DP, it) } }
        headsetProxy?.let { runCatching { adapter.closeProfileProxy(BluetoothProfile.HEADSET, it) } }
        a2dpProxy = null
        headsetProxy = null
        proxiesInitialized = false
    }

    fun saveLastCarLocationOnDisconnect(context: Context) {
        if (HardwareInfo.isHeadUnit()) return
        val appCtx = context.applicationContext
        fetchBestAvailableLocation(appCtx) { loc ->
            val lat = loc?.latitude ?: SettingsStore.lastLatitude ?: SettingsStore.parkedLat
            val lon = loc?.longitude ?: SettingsStore.lastLongitude ?: SettingsStore.parkedLon
            if (lat != null && lon != null && (lat != 0.0 || lon != 0.0)) {
                persistParkedSpot(appCtx, lat, lon, notifyUser = false)
            } else {
                AppLog.w("PARK", "Разрыв BT авто, но координаты GPS не получены")
            }
        }
    }

    fun saveCurrentSpotManually(context: Context, onResult: ((String) -> Unit)? = null) {
        val appCtx = context.applicationContext
        fetchBestAvailableLocation(appCtx) { loc ->
            val lat = loc?.latitude ?: SettingsStore.lastLatitude
            val lon = loc?.longitude ?: SettingsStore.lastLongitude
            if (lat != null && lon != null && (lat != 0.0 || lon != 0.0)) {
                val msg = persistParkedSpot(appCtx, lat, lon, notifyUser = true)
                onResult?.invoke(msg)
            } else {
                val err = AppStrings.tr(
                    "Не удалось определить координаты. Включите GPS.",
                    "Unable to get location. Enable GPS."
                )
                SettingsStore.lastParkingStatusText = err
                showToast(appCtx, err)
                onResult?.invoke(err)
            }
        }
    }

    private fun persistParkedSpot(
        context: Context,
        lat: Double,
        lon: Double,
        notifyUser: Boolean
    ): String {
        val nowMs = System.currentTimeMillis()
        val timeStr = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(nowMs))
        SettingsStore.lastLatitude = lat
        SettingsStore.lastLongitude = lon
        SettingsStore.parkedLat = lat
        SettingsStore.parkedLon = lon
        SettingsStore.parkedTimestampMs = nowMs
        SettingsStore.parkedTime = timeStr
        SettingsStore.save(context)

        val coords = String.format(Locale.US, "%.6f, %.6f", lat, lon)
        val msg = AppStrings.tr(
            "Стоянка сохранена ($timeStr): $coords",
            "Parking saved ($timeStr): $coords"
        )
        SettingsStore.lastParkingStatusText = msg
        AppLog.i("PARK", msg)
        if (notifyUser) {
            showToast(context, msg)
        }
        return msg
    }

    fun findMyCar(context: Context, onResult: ((String) -> Unit)? = null) {
        val appCtx = context.applicationContext

        if (HardwareInfo.isHeadUnit()) {
            val msg = AppStrings.tr(
                "Вы уже в своем автомобиле",
                "You are already in your car"
            )
            SettingsStore.lastParkingStatusText = msg
            showToast(appCtx, msg)
            onResult?.invoke(msg)
            return
        }

        val isBtConnected = isCarBluetoothActive(appCtx)

        if (isBtConnected) {
            val searchingMsg = AppStrings.tr(
                "Связь с авто активна — определяем координаты...",
                "Car Bluetooth active — getting live coordinates..."
            )
            SettingsStore.lastParkingStatusText = searchingMsg
            onResult?.invoke(searchingMsg)

            fetchBestAvailableLocation(appCtx) { loc ->
                val lat = loc?.latitude ?: SettingsStore.lastLatitude ?: SettingsStore.parkedLat
                val lon = loc?.longitude ?: SettingsStore.lastLongitude ?: SettingsStore.parkedLon
                if (lat != null && lon != null && (lat != 0.0 || lon != 0.0)) {
                    persistParkedSpot(appCtx, lat, lon, notifyUser = false)
                    val coords = String.format(Locale.US, "%.6f, %.6f", lat, lon)
                    val msg = AppStrings.tr(
                        "Авто на связи ($coords) — открываем карты",
                        "Car connected ($coords) — opening maps"
                    )
                    SettingsStore.lastParkingStatusText = msg
                    showToast(appCtx, msg)
                    onResult?.invoke(msg)
                    openCoordinatesInMaps(appCtx, lat, lon, AppStrings.tr("Мой автомобиль", "My Car"))
                } else {
                    val noGpsMsg = AppStrings.tr(
                        "Нет доступа к геолокации. Включите GPS и выдайте разрешение.",
                        "Location unavailable. Enable GPS and grant location permission."
                    )
                    SettingsStore.lastParkingStatusText = noGpsMsg
                    showToast(appCtx, noGpsMsg)
                    onResult?.invoke(noGpsMsg)
                }
            }
        } else {
            val savedLat = SettingsStore.parkedLat ?: SettingsStore.lastLatitude
            val savedLon = SettingsStore.parkedLon ?: SettingsStore.lastLongitude
            if (savedLat != null && savedLon != null && (savedLat != 0.0 || savedLon != 0.0)) {
                val coords = String.format(Locale.US, "%.6f, %.6f", savedLat, savedLon)
                val timePart = if (SettingsStore.parkedTime.isNotBlank()) " (${SettingsStore.parkedTime})" else ""
                val msg = AppStrings.tr(
                    "Последние координаты авто$timePart: $coords",
                    "Last saved car coordinates$timePart: $coords"
                )
                SettingsStore.lastParkingStatusText = msg
                showToast(appCtx, msg)
                onResult?.invoke(msg)
                openCoordinatesInMaps(appCtx, savedLat, savedLon, AppStrings.tr("Припаркованный автомобиль", "Parked Car"))
            } else {
                val emptyMsg = AppStrings.tr(
                    "Нет сохранённых координат. Подключитесь к авто по Bluetooth при активном GPS.",
                    "No saved coordinates yet. Connect to car Bluetooth with GPS enabled."
                )
                SettingsStore.lastParkingStatusText = emptyMsg
                showToast(appCtx, emptyMsg)
                onResult?.invoke(emptyMsg)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun fetchBestAvailableLocation(context: Context, callback: (Location?) -> Unit) {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) {
            callback(null)
            return
        }

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (lm == null) {
            callback(null)
            return
        }

        val cachedGps = runCatching { lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull()
        val cachedNet = runCatching { lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }.getOrNull()
        val cachedPassive = runCatching { lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER) }.getOrNull()
        val bestCached = listOfNotNull(cachedGps, cachedNet, cachedPassive).maxByOrNull { it.time }

        if (bestCached != null && (System.currentTimeMillis() - bestCached.time) < 30_000L) {
            callback(bestCached)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val provider = when {
                hasFine && lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                else -> null
            }
            if (provider != null) {
                var finished = false
                val cancelSignal = CancellationSignal()
                mainHandler.postDelayed({
                    if (!finished) {
                        finished = true
                        cancelSignal.cancel()
                        callback(bestCached)
                    }
                }, 3500L)

                try {
                    lm.getCurrentLocation(provider, cancelSignal, context.mainExecutor) { freshLoc ->
                        if (!finished) {
                            finished = true
                            callback(freshLoc ?: bestCached)
                        }
                    }
                    return
                } catch (_: Exception) { }
            }
        }

        callback(bestCached)
    }

    fun openCoordinatesInMaps(context: Context, lat: Double, lon: Double, label: String) {
        val encodedLabel = Uri.encode(label)
        val geoUri = Uri.parse("geo:$lat,$lon?q=$lat,$lon($encodedLabel)")
        val mapIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            if (mapIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(mapIntent)
                return
            }
        } catch (_: Exception) { }

        val webUri = Uri.parse("https://maps.google.com/?q=$lat,$lon")
        val webIntent = Intent(Intent.ACTION_VIEW, webUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(webIntent)
        } catch (e: Exception) {
            AppLog.e("MAPS", "Не удалось открыть карты", e)
        }
    }

    private fun showToast(context: Context, text: String) {
        mainHandler.post {
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }
}
