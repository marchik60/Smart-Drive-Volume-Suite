package com.smartvolume.pro.data

import android.Manifest
import android.annotation.SuppressLint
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

    @SuppressLint("MissingPermission")
    fun isCarBluetoothActive(context: Context): Boolean {
        if (SettingsStore.isCarConnected || HotspotController.isCarBluetoothConnected) {
            return true
        }
        if (!HotspotController.hasBluetoothPermission(context)) return false
        return try {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = bm?.adapter ?: return false
            if (!adapter.isEnabled) return false

            val a2dp = adapter.getProfileConnectionState(BluetoothProfile.A2DP) == BluetoothProfile.STATE_CONNECTED
            val headset = adapter.getProfileConnectionState(BluetoothProfile.HEADSET) == BluetoothProfile.STATE_CONNECTED
            val connected = a2dp || headset
            if (connected) {
                SettingsStore.isCarConnected = true
            }
            connected
        } catch (_: Exception) {
            false
        }
    }

    fun saveLastCarLocationOnDisconnect(context: Context) {
        if (HardwareInfo.isHeadUnit()) return
        val appCtx = context.applicationContext
        fetchBestAvailableLocation(appCtx) { loc ->
            val lat = loc?.latitude ?: SettingsStore.lastLatitude
            val lon = loc?.longitude ?: SettingsStore.lastLongitude
            if (lat != null && lon != null) {
                val timeStr = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date())
                SettingsStore.lastLatitude = lat
                SettingsStore.lastLongitude = lon
                SettingsStore.parkedLat = lat
                SettingsStore.parkedLon = lon
                SettingsStore.parkedTime = timeStr
                SettingsStore.save(appCtx)
                val coords = String.format(Locale.US, "%.6f, %.6f", lat, lon)
                SettingsStore.lastParkingStatusText = AppStrings.tr(
                    "Стоянка сохранена ($timeStr): $coords",
                    "Parking saved ($timeStr): $coords"
                )
                AppLog.i("PARK", "Координаты при отключении BT сохранены: $coords ($timeStr)")
            }
        }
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
                val lat = loc?.latitude ?: SettingsStore.lastLatitude
                val lon = loc?.longitude ?: SettingsStore.lastLongitude
                if (lat != null && lon != null) {
                    val timeStr = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date())
                    SettingsStore.lastLatitude = lat
                    SettingsStore.lastLongitude = lon
                    SettingsStore.parkedLat = lat
                    SettingsStore.parkedLon = lon
                    SettingsStore.parkedTime = timeStr
                    SettingsStore.save(appCtx)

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
            if (savedLat != null && savedLon != null) {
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
        val bestCached = chooseBetterLocation(cachedGps, cachedNet)

        if (bestCached != null && (System.currentTimeMillis() - bestCached.time) < 25_000L) {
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

    private fun chooseBetterLocation(a: Location?, b: Location?): Location? {
        if (a == null) return b
        if (b == null) return a
        return if (a.time >= b.time) a else b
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
