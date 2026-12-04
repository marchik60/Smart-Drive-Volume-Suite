package com.smartvolume.pro.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.smartvolume.pro.MainActivity
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.SpeedSourceMode
import com.smartvolume.pro.overlay.FloatingPillOverlay
import com.smartvolume.pro.voice.OfflineVoiceEngine
import kotlinx.coroutines.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.round

class SmartDriveService : Service() {

    companion object {
        private const val CHANNEL_ID = "smart_drive_suite_channel"
        private const val NOTIFICATION_ID = 1001
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var locationManager: LocationManager? = null
    private var overlay: FloatingPillOverlay? = null
    private var voiceEngine: OfflineVoiceEngine? = null

    private var lastGpsTimestamp = 0L
    private var lastCanTimestamp = 0L
    private var canSpeedKmh = 0f
    private var gpsSpeedKmh = 0f
    private var smoothedBoost = 0f
    private var lastNotifText = ""

    private val canAndBtReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                "com.syu.ms.action.SPEED",
                "com.dudu.action.SPEED",
                "com.tw.carinfoservice.action.SPEED",
                "com.microntek.speed" -> {
                    val spd = when {
                        intent.hasExtra("speed") -> intent.getFloatExtra("speed", intent.getIntExtra("speed", 0).toFloat())
                        intent.hasExtra("val") -> intent.getFloatExtra("val", intent.getIntExtra("val", 0).toFloat())
                        else -> 0f
                    }
                    if (spd >= 0f) {
                        canSpeedKmh = spd
                        lastCanTimestamp = System.currentTimeMillis()
                    }
                }

                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    SettingsStore.isCarConnected = true
                    AppLog.i("BT", "Car Bluetooth connected")
                    if (SettingsStore.autoHotspotOnBt && !SettingsStore.isHotspotActive) {
                        HotspotAccessibilityService.requestEnableHotspot(context)
                    }
                }

                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    SettingsStore.isCarConnected = false
                    val lat = SettingsStore.lastLatitude
                    val lon = SettingsStore.lastLongitude
                    if (lat != null && lon != null) {
                        SettingsStore.parkedLat = lat
                        SettingsStore.parkedLon = lon
                        SettingsStore.parkedTime = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                        SettingsStore.save(context)
                        AppLog.i("Parking", "Saved spot: $lat, $lon")
                    }
                }
            }
        }
    }

    private val gpsListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            SettingsStore.lastLatitude = location.latitude
            SettingsStore.lastLongitude = location.longitude
            val sats = location.extras?.getInt("satellites", 0) ?: 0
            if (sats > 0) SettingsStore.connectedSatellites = sats

            if (location.hasSpeed()) {
                val rawKmh = location.speed * 3.6f
                val factor = 1f + (SettingsStore.speedCalibrationPercent / 100f)
                gpsSpeedKmh = (rawKmh * factor).coerceAtLeast(0f)
                lastGpsTimestamp = System.currentTimeMillis()
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    override fun onCreate() {
        super.onCreate()
        SettingsStore.load(this)
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())

        overlay = FloatingPillOverlay(this)
        voiceEngine = OfflineVoiceEngine(this)

        registerReceivers()
        startGpsTracking()
        applySafeStartIfNeeded()

        serviceScope.launch {
            while (isActive) {
                tickLoop()
                delay(500L)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        try {
            unregisterReceiver(canAndBtReceiver)
        } catch (_: Exception) { }
        try {
            locationManager?.removeUpdates(gpsListener)
        } catch (_: Exception) { }
        overlay?.hide()
        voiceEngine?.stop()
        super.onDestroy()
    }

    private fun registerReceivers() {
        val filter = IntentFilter().apply {
            addAction("com.syu.ms.action.SPEED")
            addAction("com.dudu.action.SPEED")
            addAction("com.tw.carinfoservice.action.SPEED")
            addAction("com.microntek.speed")
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(canAndBtReceiver, filter, RECEIVER_EXPORTED)
        } else {
            registerReceiver(canAndBtReceiver, filter)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startGpsTracking() {
        val hasFine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return

        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        try {
            if (locationManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true) {
                locationManager?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, gpsListener)
            }
        } catch (e: Exception) {
            AppLog.e("GPS", "GPS init error: ${e.message}")
        }
    }

    private fun applySafeStartIfNeeded() {
        if (!SettingsStore.safeStartEnabled) return
        VolumeController.syncFromSystem(this)
        if (SettingsStore.baseVolume > SettingsStore.safeStartVolume) {
            SettingsStore.baseVolume = SettingsStore.safeStartVolume
            VolumeController.applyTargetVolume(this, SettingsStore.safeStartVolume, showSystemUi = false)
            AppLog.i("Audio", "Safe start applied: ${SettingsStore.safeStartVolume}")
        }
    }

    private fun tickLoop() {
        val now = System.currentTimeMillis()
        SettingsStore.isNightActive = SettingsStore.resolveIsNight(this)

        // 1. Определение активного источника скорости
        val gpsFresh = (now - lastGpsTimestamp) < 4000L
        val canFresh = (now - lastCanTimestamp) < 3000L

        when (SettingsStore.speedSourceMode) {
            SpeedSourceMode.CAN_ONLY -> {
                if (canFresh) {
                    SettingsStore.currentSpeedKmh = canSpeedKmh
                    SettingsStore.activeSpeedSource = "CAN"
                } else {
                    SettingsStore.currentSpeedKmh = 0f
                    SettingsStore.activeSpeedSource = "НЕТ CAN"
                }
            }
            SpeedSourceMode.GPS_ONLY -> {
                if (gpsFresh) {
                    SettingsStore.currentSpeedKmh = gpsSpeedKmh
                    SettingsStore.activeSpeedSource = "GPS"
                } else {
                    SettingsStore.currentSpeedKmh = 0f
                    SettingsStore.activeSpeedSource = "ПОИСК"
                }
            }
            SpeedSourceMode.HYBRID -> {
                if (canFresh) {
                    SettingsStore.currentSpeedKmh = canSpeedKmh
                    SettingsStore.activeSpeedSource = "CAN"
                } else if (gpsFresh) {
                    SettingsStore.currentSpeedKmh = gpsSpeedKmh
                    SettingsStore.activeSpeedSource = "GPS"
                } else {
                    SettingsStore.currentSpeedKmh = 0f
                    SettingsStore.activeSpeedSource = "ПОИСК"
                }
            }
        }

        // 2. Авто-точка доступа при скорости > 20 км/ч
        if (SettingsStore.autoHotspotOnSpeed20 && SettingsStore.currentSpeedKmh > 20f && !SettingsStore.isHotspotActive) {
            HotspotAccessibilityService.requestEnableHotspot(this)
        }

        // 3. Расчёт и плавное применение автогромкости
        VolumeController.syncFromSystem(this)
        if (SettingsStore.isEnabled && !SettingsStore.isMuted) {
            var targetBoost = SettingsStore.calculateTargetBoost(SettingsStore.currentSpeedKmh)
            if (SettingsStore.trafficLightMuteEnabled && SettingsStore.currentSpeedKmh < 2f) {
                targetBoost = -2
            }

            val smoothSteps = (SettingsStore.smoothingSeconds.coerceIn(1, 8) * 2).toFloat()
            smoothedBoost += (targetBoost - smoothedBoost) / smoothSteps
            val roundedBoost = round(smoothedBoost).toInt()

            if (roundedBoost != SettingsStore.currentVolumeBoost) {
                SettingsStore.currentVolumeBoost = roundedBoost
                val max = SettingsStore.maxVolumeSteps.coerceAtLeast(15)
                val finalVol = (SettingsStore.baseVolume + roundedBoost).coerceIn(0, max)
                VolumeController.applyTargetVolume(this, finalVol, showSystemUi = false)
            }
        } else {
            SettingsStore.currentVolumeBoost = 0
            smoothedBoost = 0f
        }

        // 4. Управление плавающим «Окном управления»
        if (SettingsStore.overlayEnabled && Settings.canDrawOverlays(this)) {
            overlay?.show()
            overlay?.update()
        } else {
            overlay?.hide()
        }

        // 5. Управление офлайн-голосовым модулем
        if (SettingsStore.voiceAssistantEnabled) {
            voiceEngine?.start()
        } else {
            voiceEngine?.stop()
        }

        // 6. Обновление текста уведомления в шторке (если изменился)
        val newNotifText = buildNotificationText()
        if (newNotifText != lastNotifText) {
            lastNotifText = newNotifText
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID, buildNotification(newNotifText))
        }
    }

    private fun buildNotificationText(): String {
        val speed = round(SettingsStore.currentSpeedKmh).toInt()
        val vol = VolumeController.getDisplayVolume(this)
        val parts = mutableListOf(
            AppStrings.tr("Скорость: $speed км/ч", "Speed: $speed km/h"),
            AppStrings.tr("Громкость: $vol", "Volume: $vol")
        )
        if (SettingsStore.overlayEnabled) {
            parts.add(AppStrings.tr("Окно управления: ВКЛ", "Control Window: ON"))
        }
        if (SettingsStore.voiceAssistantEnabled) {
            val wName = SettingsStore.wakeWord.replaceFirstChar { it.uppercase() }.ifBlank {
                AppStrings.tr("Марчик", "Marchik")
            }
            parts.add("$wName: ${AppStrings.tr("ВКЛ", "ON")}")
        }
        return parts.joinToString("  •  ")
    }

    private fun buildNotification(text: String = buildNotificationText()): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Smart Drive Suite")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Smart Drive Suite Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = AppStrings.tr("Фоновая работа автогромкости и окна управления", "Background auto-volume and control window service")
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }
}
