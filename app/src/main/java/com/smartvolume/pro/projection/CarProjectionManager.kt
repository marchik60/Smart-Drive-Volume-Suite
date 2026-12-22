package com.smartvolume.pro.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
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
import android.widget.Toast
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CarFinderHelper {

    /**
     * Проверяет, активно ли сейчас Bluetooth-подключение к головному устройству автомобиля.
     */
    @SuppressLint("MissingPermission")
    fun isTargetCarBluetoothConnected(context: Context): Boolean {
        if (SettingsStore.isCarConnected) return true

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter = btManager?.adapter ?: return false
        if (!adapter.isEnabled) return false

        val targetAddr = SettingsStore.targetCarBtAddress.trim()
        val targetName = SettingsStore.carBluetoothName.trim()

        val profiles = listOf(BluetoothProfile.HEADSET, BluetoothProfile.A2DP)
        val anyProfileConnected = profiles.any { profile ->
            runCatching { adapter.getProfileConnectionState(profile) }.getOrDefault(BluetoothProfile.STATE_DISCONNECTED) ==
                BluetoothProfile.STATE_CONNECTED
        }
        if (!anyProfileConnected) return false

        val bonded = runCatching { adapter.bondedDevices }.getOrNull().orEmpty()
        if (targetAddr.isNotBlank()) {
            return bonded.any { it.address.equals(targetAddr, ignoreCase = true) }
        }
        if (targetName.isNotBlank()) {
            return bonded.any { (it.name ?: "").equals(targetName, ignoreCase = true) }
        }
        return true
    }

    /**
     * Вызывается из BroadcastReceiver при отключении Bluetooth-устройства.
     * Если отключилось ГУ автомобиля и включено автосохранение парковки — фиксирует GPS-точку.
     */
    @SuppressLint("MissingPermission")
    fun onBluetoothDeviceDisconnected(context: Context, device: BluetoothDevice?) {
        val targetAddr = SettingsStore.targetCarBtAddress.trim()
        val targetName = SettingsStore.carBluetoothName.trim()

        val devAddr = device?.address.orEmpty()
        val devName = runCatching { device?.name }.getOrNull().orEmpty()

        val matchesConfiguredCar = when {
            targetAddr.isNotBlank() -> devAddr.equals(targetAddr, ignoreCase = true)
            targetName.isNotBlank() -> devName.equals(targetName, ignoreCase = true)
            else -> SettingsStore.isCarConnected || isLikelyCarHeadUnitName(devName)
        }

        if (!matchesConfiguredCar) return

        SettingsStore.isCarConnected = false
        if (SettingsStore.autoParkingSaveEnabled) {
            val saved = saveCurrentParkingLocation(context, isAuto = true)
            AppLog.i("PARKING", "BT отключён ($devName / $devAddr) → автосохранение парковки: $saved")
        }
        SettingsStore.save(context)
    }

    private fun isLikelyCarHeadUnitName(name: String): Boolean {
        if (name.isBlank()) return false
        val low = name.lowercase(Locale.ROOT)
        val keywords = listOf(
            "car", "teyes", "dudu", "fyt", "bt-", "uconnect", "sync", "mylink",
            "chevrolet", "cruze", "kia", "hyundai", "toyota", "lada", "vw",
            "skoda", "renault", "nissan", "mazda", "ford", "honda", "bmw", "audi", "mercedes"
        )
        return keywords.any { low.contains(it) }
    }

    /**
     * Ручное сохранение текущей геопозиции автомобиля по нажатию кнопки в карточке.
     */
    fun saveCurrentSpotManually(context: Context, onComplete: ((Boolean) -> Unit)? = null) {
        val ok = saveCurrentParkingLocation(context, isAuto = false)
        if (!ok) {
            Toast.makeText(
                context,
                AppStrings.tr(
                    "Нет свежих GPS-координат. Включите геолокацию и повторите.",
                    "No recent GPS coordinates. Enable location and try again."
                ),
                Toast.LENGTH_SHORT
            ).show()
        } else {
            Toast.makeText(
                context,
                AppStrings.tr("Место парковки сохранено!", "Parking spot saved!"),
                Toast.LENGTH_SHORT
            ).show()
        }
        onComplete?.invoke(ok)
    }

    /**
     * Сохраняет текущие координаты (из телеметрии SettingsStore или системного LocationManager).
     */
    @SuppressLint("MissingPermission")
    fun saveCurrentParkingLocation(context: Context, isAuto: Boolean = false): Boolean {
        var lat = SettingsStore.lastLatitude ?: 0.0
        var lon = SettingsStore.lastLongitude ?: 0.0

        if (lat == 0.0 || lon == 0.0) {
            val loc = resolveBestLastKnownLocation(context)
            if (loc != null) {
                lat = loc.latitude
                lon = loc.longitude
                SettingsStore.lastLatitude = lat
                SettingsStore.lastLongitude = lon
            }
        }

        if (lat == 0.0 || lon == 0.0) {
            SettingsStore.lastParkingStatusText = AppStrings.tr(
                "Координаты GPS не определены",
                "GPS coordinates unavailable"
            )
            return false
        }

        val nowMs = System.currentTimeMillis()
        val timeFormatted = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(nowMs))

        SettingsStore.parkedLatitude = lat
        SettingsStore.parkedLongitude = lon
        SettingsStore.parkedTimestampMs = nowMs
        SettingsStore.parkedTime = timeFormatted
        SettingsStore.lastParkingStatusText = if (isAuto) {
            AppStrings.tr("Автосохранено в $timeFormatted", "Auto-saved at $timeFormatted")
        } else {
            AppStrings.tr("Сохранено вручную в $timeFormatted", "Manually saved at $timeFormatted")
        }
        SettingsStore.save(context)
        return true
    }

    fun hasSavedSpot(): Boolean {
        return SettingsStore.parkedLatitude != 0.0 && SettingsStore.parkedLongitude != 0.0
    }

    fun clearSavedSpot(context: Context) {
        SettingsStore.parkedLatitude = 0.0
        SettingsStore.parkedLongitude = 0.0
        SettingsStore.parkedTimestampMs = 0L
        SettingsStore.parkedTime = ""
        SettingsStore.lastParkingStatusText = ""
        SettingsStore.save(context)
    }

    fun getDistanceToCarMeters(context: Context): Float? {
        if (!hasSavedSpot()) return null
        var curLat = SettingsStore.lastLatitude ?: 0.0
        var curLon = SettingsStore.lastLongitude ?: 0.0
        if (curLat == 0.0 || curLon == 0.0) {
            val loc = resolveBestLastKnownLocation(context) ?: return null
            curLat = loc.latitude
            curLon = loc.longitude
        }
        return SettingsStore.calculateDistanceMeters(
            curLat,
            curLon,
            SettingsStore.parkedLatitude,
            SettingsStore.parkedLongitude
        )
    }

    fun formatDistanceText(meters: Float?): String {
        if (meters == null || meters <= 0f) return "—"
        return if (meters < 1000f) {
            "${meters.toInt()} ${AppStrings.tr("м", "m")}"
        } else {
            String.format(Locale.US, "%.1f %s", meters / 1000f, AppStrings.tr("км", "km"))
        }
    }

    /**
     * Строит пешеходный или автомобильный маршрут до сохранённой точки парковки.
     */
    fun navigateToParkedCar(context: Context): Boolean {
        if (!hasSavedSpot()) return false
        val lat = SettingsStore.parkedLatitude
        val lon = SettingsStore.parkedLongitude
        val label = Uri.encode(AppStrings.tr("Моя машина", "My Car"))

        val preferredNav = SettingsStore.preferredNavigatorPackage.trim()
        if (preferredNav.isNotBlank()) {
            val navUri = when {
                preferredNav.contains("yandex") -> Uri.parse("yandexnavi://build_route_on_map?lat_to=$lat&lon_to=$lon")
                preferredNav.contains("2gis") || preferredNav.contains("dgis") ->
                    Uri.parse("dgis://2gis.ru/routeSearch/rsType/pedestrian/to/$lon,$lat")
                else -> Uri.parse("google.navigation:q=$lat,$lon&mode=w")
            }
            val specificIntent = Intent(Intent.ACTION_VIEW, navUri).apply {
                setPackage(preferredNav)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val launchedSpecific = runCatching {
                context.startActivity(specificIntent)
                true
            }.getOrDefault(false)
            if (launchedSpecific) return true
        }

        val geoUri = Uri.parse("geo:$lat,$lon?q=$lat,$lon($label)")
        val fallbackIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(fallbackIntent)
            true
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    private fun resolveBestLastKnownLocation(context: Context): Location? {
        val fineGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!fineGranted && !coarseGranted) return null

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        var best: Location? = null
        for (provider in providers) {
            val loc = runCatching { lm.getLastKnownLocation(provider) }.getOrNull() ?: continue
            if (best == null || loc.time > best.time) {
                best = loc
            }
        }
        return best
    }
}
