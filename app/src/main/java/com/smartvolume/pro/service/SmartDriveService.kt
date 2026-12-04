package com.smartvolume.pro.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.smartvolume.pro.MainActivity
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.OverlayOrientation
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.SnapAnchor
import com.smartvolume.pro.data.SpeedSourceMode
import com.smartvolume.pro.voice.OfflineVoiceEngine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

class SmartDriveService : Service(), LocationListener {

    companion object {
        private const val CHANNEL_ID = "smart_drive_suite_channel"
        private const val NOTIFICATION_ID = 1001
    }

    private lateinit var audioManager: AudioManager
    private lateinit var locationManager: LocationManager
    private lateinit var windowManager: WindowManager
    private val handler = Handler(Looper.getMainLooper())

    private var voiceWakeLock: PowerManager.WakeLock? = null
    private var voiceEngine: OfflineVoiceEngine? = null
    private var isVoiceEngineStarted = false

    private var lastGpsTime = 0L
    private var lastGpsSpeed = 0f
    private var lastCanTime = 0L
    private var lastCanSpeed = 0f

    private var lastAppliedBoost = 0
    private var speedStableSince = 0L
    private var pendingTargetBoost = 0
    private var stoppedSince = 0L
    private var isTrafficMuted = false
    private var speedOver20Since = 0L
    private var lastNotifText = ""

    private var overlayView: View? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var overlayVolText: TextView? = null
    private var overlayPinBtn: TextView? = null
    private var btnPrevTrack: TextView? = null
    private var btnNextTrack: TextView? = null
    private var lastOverlayScale = 1.0f
    private var lastOverlayOrientation = OverlayOrientation.VERTICAL
    private var lastOverlayAnchor: SnapAnchor? = null
    private var lastOverlayPinned = false
    private var lastNightState = true

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            var usedCount = 0
            for (i in 0 until status.satelliteCount) {
                if (status.usedInFix(i)) usedCount++
            }
            SettingsStore.connectedSatellites = usedCount
        }
    }

    private val canSpeedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val extras = intent.extras ?: return
            if (action.contains("VOLUME", ignoreCase = true)) return

            val speedKeys = listOf("speed", "car_speed", "vehicle_speed", "value", "val", "data")
            for (k in speedKeys) {
                if (extras.containsKey(k)) {
                    val v = extras.get(k)
                    val spd = when (v) {
                        is Float -> v
                        is Int -> v.toFloat()
                        is Double -> v.toFloat()
                        is String -> v.toFloatOrNull() ?: -1f
                        else -> -1f
                    }
                    if (spd in 0f..320f) {
                        if (lastCanTime == 0L) AppLog.i("CAN", "Активен CAN-канал: $action")
                        lastCanSpeed = spd
                        lastCanTime = System.currentTimeMillis()
                        return
                    }
                }
            }
        }
    }

    private val driveEventsReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val devName = try { device?.name ?: "" } catch (_: Exception) { "" }
                    onBluetoothDeviceConnected(devName)
                }
                BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_CONNECTION_STATE, BluetoothAdapter.STATE_DISCONNECTED)
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val devName = try { device?.name ?: "" } catch (_: Exception) { "" }
                    if (state == BluetoothAdapter.STATE_CONNECTED) {
                        onBluetoothDeviceConnected(devName)
                    } else if (state == BluetoothAdapter.STATE_DISCONNECTED) {
                        onBluetoothDeviceDisconnected(devName)
                    }
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val devName = try { device?.name ?: "" } catch (_: Exception) { "" }
                    onBluetoothDeviceDisconnected(devName)
                }
                TelephonyManager.ACTION_PHONE_STATE_CHANGED -> {
                    handleCallRouting(intent.getStringExtra(TelephonyManager.EXTRA_STATE))
                }
            }
        }
    }

    private fun onBluetoothDeviceConnected(devName: String) {
        val filter = SettingsStore.carBluetoothName.trim()
        if (filter.isNotEmpty() && !devName.contains(filter, ignoreCase = true)) return

        if (!SettingsStore.isCarConnected) {
            SettingsStore.isCarConnected = true
            AppLog.i("BT", "Соединение с авто установлено: ${devName.ifEmpty { "Bluetooth" }}")
        }
        if (SettingsStore.autoHotspotOnBt && !HardwareInfo.isHeadUnit()) {
            AppLog.i("HOTSPOT", "Автозапуск раздачи Wi-Fi по Bluetooth...")
            HotspotAccessibilityService.triggerHotspotToggle(this, true)
            handler.postDelayed({
                if (!SettingsStore.isHotspotActive) {
                    HotspotAccessibilityService.triggerHotspotToggle(this, true)
                }
            }, 1800L)
        }
    }

    private fun onBluetoothDeviceDisconnected(devName: String) {
        val filter = SettingsStore.carBluetoothName.trim()
        if (filter.isNotEmpty() && !devName.contains(filter, ignoreCase = true)) return

        if (SettingsStore.isCarConnected) {
            SettingsStore.isCarConnected = false
            saveParkingLocation()
            if (SettingsStore.autoHotspotOnBt && !HardwareInfo.isHeadUnit()) {
                HotspotAccessibilityService.triggerHotspotToggle(this, false)
            }
        }
    }

    private val controlLoop = object : Runnable {
        override fun run() {
            updateMainLoop()
            val delay = if (HardwareInfo.isLowEndCpu()) 600L else 350L
            handler.postDelayed(this, delay)
        }
    }

    override fun onCreate() {
        super.onCreate()
        SettingsStore.load(this)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        voiceEngine = OfflineVoiceEngine(this)

        startForegroundNotification()
        registerReceivers()
        startGpsUpdates()

        VolumeController.syncFromSystem(this)
        if (SettingsStore.safeStartEnabled && SettingsStore.baseVolume > SettingsStore.safeStartVolume) {
            SettingsStore.baseVolume = SettingsStore.safeStartVolume
            VolumeController.applyTargetVolume(this, SettingsStore.safeStartVolume, showSystemUi = false)
            AppLog.i("AUDIO", "Безопасный старт: установлено ${SettingsStore.safeStartVolume}")
        }

        if (SettingsStore.overlayEnabled) showFloatingOverlay()
        if (SettingsStore.voiceAssistantEnabled) {
            acquireVoiceWakeLock()
            voiceEngine?.start()
            isVoiceEngineStarted = true
        }

        AppLog.i("SERVICE", "Smart Drive Suite запущен. ${HardwareInfo.getPlatformSummary(this)}")
        handler.post(controlLoop)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerReceivers() {
        try {
            val sysFilter = IntentFilter().apply {
                addAction("com.syu.ms.canbus.speed")
                addAction("com.syu.ms.action.SPEED")
                addAction("com.dudu.canbus.SPEED_CHANGED")
                addAction("com.dudu.action.SPEED")
                addAction("com.ts.can.SPEED_INFO")
                addAction("com.tw.canbus.SPEED")
                addAction("com.tw.carinfoservice.action.SPEED")
                addAction("com.microntek.speed")
                addAction("android.intent.action.CAR_SPEED")
            }
            val driveFilter = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
                addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(canSpeedReceiver, sysFilter, RECEIVER_EXPORTED)
                registerReceiver(driveEventsReceiver, driveFilter, RECEIVER_EXPORTED)
            } else {
                registerReceiver(canSpeedReceiver, sysFilter)
                registerReceiver(driveEventsReceiver, driveFilter)
            }
        } catch (e: Exception) {
            AppLog.e("INIT", "Ошибка регистрации приёмников", e)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startGpsUpdates() {
        try {
            val minTime = if (HardwareInfo.isLowEndCpu()) 1000L else 400L
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, minTime, 0f, this)
            locationManager.registerGnssStatusCallback(gnssCallback, handler)
        } catch (e: Exception) {
            AppLog.e("GPS", "Нет доступа к GPS", e)
        }
    }

    override fun onLocationChanged(location: Location) {
        SettingsStore.lastLatitude = location.latitude
        SettingsStore.lastLongitude = location.longitude
        if (location.hasSpeed() && location.accuracy <= 25f) {
            lastGpsSpeed = location.speed * 3.6f
            lastGpsTime = System.currentTimeMillis()
        }
    }

    private fun updateMainLoop() {
        val now = System.currentTimeMillis()
        val resolvedNight = SettingsStore.resolveIsNight(this)
        SettingsStore.isNightActive = resolvedNight

        val gpsValid = (now - lastGpsTime) < 2500L
        val canValid = (now - lastCanTime) < 2500L

        val rawSpeed = when (SettingsStore.speedSourceMode) {
            SpeedSourceMode.GPS_ONLY -> {
                SettingsStore.activeSpeedSource = if (gpsValid) "GPS" else "ПОИСК"
                if (gpsValid) lastGpsSpeed else 0f
            }
            SpeedSourceMode.CAN_ONLY -> {
                SettingsStore.activeSpeedSource = if (canValid) "CAN" else "НЕТ CAN"
                if (canValid) lastCanSpeed else 0f
            }
            SpeedSourceMode.HYBRID -> when {
                canValid -> {
                    SettingsStore.activeSpeedSource = "CAN"
                    lastCanSpeed
                }
                gpsValid -> {
                    SettingsStore.activeSpeedSource = "GPS"
                    lastGpsSpeed
                }
                else -> {
                    SettingsStore.activeSpeedSource = "ПОИСК"
                    0f
                }
            }
        }

        val calibratedSpeed = (rawSpeed * (1f + SettingsStore.speedCalibrationPercent / 100f)).coerceAtLeast(0f)
        SettingsStore.currentSpeedKmh = calibratedSpeed

        if (!HardwareInfo.isHeadUnit() && SettingsStore.autoHotspotOnSpeed20 && !SettingsStore.isHotspotActive) {
            if (calibratedSpeed > 20f) {
                if (speedOver20Since == 0L) speedOver20Since = now
                if ((now - speedOver20Since) > 4000L) {
                    HotspotAccessibilityService.triggerHotspotToggle(this, true)
                }
            } else {
                speedOver20Since = 0L
            }
        }

        VolumeController.syncFromSystem(this)

        if (SettingsStore.overlayEnabled) {
            val anchorChanged = lastOverlayAnchor != SettingsStore.overlaySnapAnchor
            val needRebuild = overlayView == null ||
                abs(lastOverlayScale - SettingsStore.overlayScale) > 0.02f ||
                lastOverlayOrientation != SettingsStore.overlayOrientation ||
                lastOverlayPinned != SettingsStore.overlayPinned ||
                anchorChanged ||
                lastNightState != resolvedNight

            if (needRebuild) {
                removeFloatingOverlay()
                showFloatingOverlay()
            }

            val dispVol = VolumeController.getDisplayVolume(this)
            overlayVolText?.text = if (SettingsStore.isMuted || dispVol == 0) "MUTE" else "$dispVol"
            overlayPinBtn?.text = if (SettingsStore.overlayPinned) "📌" else "🔓"

            val musicPlaying = audioManager.isMusicActive
            val vis = if (musicPlaying) View.VISIBLE else View.GONE
            if (btnPrevTrack?.visibility != vis) btnPrevTrack?.visibility = vis
            if (btnNextTrack?.visibility != vis) btnNextTrack?.visibility = vis
        } else if (overlayView != null) {
            removeFloatingOverlay()
        }

        if (SettingsStore.voiceAssistantEnabled) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                SettingsStore.voiceEngineStatus = AppStrings.tr("Нет разрешения на микрофон!", "Microphone permission denied!")
            } else {
                acquireVoiceWakeLock()
                if (!isVoiceEngineStarted) {
                    voiceEngine?.start()
                    isVoiceEngineStarted = true
                }
            }
        } else {
            releaseVoiceWakeLock()
            if (isVoiceEngineStarted) {
                voiceEngine?.stop()
                isVoiceEngineStarted = false
            }
            SettingsStore.voiceEngineStatus = AppStrings.tr("Выключен", "Disabled")
        }

        if (!SettingsStore.isEnabled) {
            SettingsStore.currentVolumeBoost = 0
            lastAppliedBoost = 0
        } else {
            if (SettingsStore.trafficLightMuteEnabled && calibratedSpeed < 2f && SettingsStore.activeSpeedSource != "ПОИСК") {
                if (stoppedSince == 0L) stoppedSince = now
                if (!isTrafficMuted && (now - stoppedSince) > 5000L) {
                    isTrafficMuted = true
                    VolumeController.stepVolume(this, -2, showUi = false)
                    AppLog.i("AUDIO", "Умный светофор: приглушение -2")
                }
            } else {
                stoppedSince = 0L
                if (isTrafficMuted) {
                    isTrafficMuted = false
                    VolumeController.stepVolume(this, 2, showUi = false)
                }
            }

            val targetBoost = SettingsStore.calculateTargetBoost(calibratedSpeed)
            if (targetBoost != pendingTargetBoost) {
                pendingTargetBoost = targetBoost
                speedStableSince = now
            }

            val holdMillis = SettingsStore.smoothingSeconds * 1000L
            if (pendingTargetBoost != lastAppliedBoost && (now - speedStableSince) >= holdMillis) {
                lastAppliedBoost += if (pendingTargetBoost > lastAppliedBoost) 1 else -1
                SettingsStore.currentVolumeBoost = lastAppliedBoost
                if (!isTrafficMuted && !SettingsStore.isMuted) {
                    val max = SettingsStore.maxVolumeSteps.coerceAtLeast(15)
                    val targetTotal = (SettingsStore.baseVolume + lastAppliedBoost).coerceIn(0, max)
                    VolumeController.applyTargetVolume(this, targetTotal, showSystemUi = false)
                }
                speedStableSince = now
            }
        }

        val newNotifText = buildNotificationText()
        if (newNotifText != lastNotifText) {
            lastNotifText = newNotifText
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID, buildNotification(newNotifText))
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireVoiceWakeLock() {
        try {
            if (voiceWake
