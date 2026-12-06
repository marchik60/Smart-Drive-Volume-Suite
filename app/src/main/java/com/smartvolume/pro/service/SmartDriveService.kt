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
import com.smartvolume.pro.data.CarFinderHelper
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.OverlayOrientation
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.SnapAnchor
import com.smartvolume.pro.data.SpeedSourceMode
import com.smartvolume.pro.network.HotspotController
import com.smartvolume.pro.voice.OfflineVoiceEngine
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
    private var isGpsListening = false
    private var isGnssRegistered = false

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
            SettingsStore.connectedSatellites = if (usedCount > 0) usedCount else status.satelliteCount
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
            HotspotController.triggerHotspotToggle(this, true)
            handler.postDelayed({
                if (!SettingsStore.isHotspotActive) {
                    HotspotController.triggerHotspotToggle(this, true)
                }
            }, 1800L)
        }
    }

    private fun onBluetoothDeviceDisconnected(devName: String) {
        val filter = SettingsStore.carBluetoothName.trim()
        if (filter.isNotEmpty() && !devName.contains(filter, ignoreCase = true)) return

        if (SettingsStore.isCarConnected) {
            SettingsStore.isCarConnected = false
            CarFinderHelper.saveLastCarLocationOnDisconnect(this)
            if (SettingsStore.autoHotspotOnBt && !HardwareInfo.isHeadUnit()) {
                HotspotController.triggerHotspotToggle(this, false)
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

        // Проверяем, не подключён ли телефон к авто уже в момент запуска
        CarFinderHelper.isCarBluetoothActive(this)

        VolumeController.autoDetectAndInit(this)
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

        AppLog.i("SERVICE", "Smart Drive Suite v. 2.0 запущен. ${HardwareInfo.getPlatformSummary(this)}")
        handler.post(controlLoop)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!isGpsListening) {
            startGpsUpdates()
        }
        CarFinderHelper.isCarBluetoothActive(this)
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
        val hasFine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) {
            isGpsListening = false
            return
        }

        try {
            val minTime = if (HardwareInfo.isLowEndCpu()) 1000L else 400L
            if (locationManager.allProviders.contains(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, minTime, 0f, this)
                locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { loc ->
                    SettingsStore.lastLatitude = loc.latitude
                    SettingsStore.lastLongitude = loc.longitude
                }
            }
            if (locationManager.allProviders.contains(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 10f, this)
                if (SettingsStore.lastLatitude == null) {
                    locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)?.let { loc ->
                        SettingsStore.lastLatitude = loc.latitude
                        SettingsStore.lastLongitude = loc.longitude
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !isGnssRegistered) {
                locationManager.registerGnssStatusCallback(gnssCallback, handler)
                isGnssRegistered = true
            }
            isGpsListening = true
            AppLog.i("GPS", "Приёмник GPS/GNSS активирован")
        } catch (e: Exception) {
            isGpsListening = false
            AppLog.e("GPS", "Ошибка запуска GPS", e)
        }
    }

    override fun onLocationChanged(location: Location) {
        SettingsStore.lastLatitude = location.latitude
        SettingsStore.lastLongitude = location.longitude
        if (location.hasSpeed() && location.accuracy <= 35f) {
            lastGpsSpeed = location.speed * 3.6f
            lastGpsTime = System.currentTimeMillis()
        }
    }

    private fun updateMainLoop() {
        if (!isGpsListening) {
            startGpsUpdates()
        }

        val now = System.currentTimeMillis()
        val resolvedNight = SettingsStore.resolveIsNight(this)

        val gpsValid = (now - lastGpsTime) < 3000L
        val canValid = (now - lastCanTime) < 2500L

        val rawSpeed = when (SettingsStore.speedSourceMode) {
            SpeedSourceMode.GPS_ONLY -> {
                SettingsStore.activeSpeedSource = if (gpsValid || SettingsStore.lastLatitude != null) "GPS" else "ПОИСК"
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
                gpsValid || SettingsStore.lastLatitude != null -> {
                    SettingsStore.activeSpeedSource = "GPS"
                    if (gpsValid) lastGpsSpeed else 0f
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
                    HotspotController.triggerHotspotToggle(this, true)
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
            isTrafficMuted = false
        } else {
            // Умный светофор: временное приглушение -2 без порчи baseVolume
            var trafficChanged = false
            if (SettingsStore.trafficLightMuteEnabled && calibratedSpeed < 2f && SettingsStore.activeSpeedSource != "ПОИСК") {
                if (stoppedSince == 0L) stoppedSince = now
                if (!isTrafficMuted && (now - stoppedSince) > 5000L) {
                    isTrafficMuted = true
                    trafficChanged = true
                    AppLog.i("AUDIO", "Умный светофор: приглушение -2")
                }
            } else {
                stoppedSince = 0L
                if (isTrafficMuted) {
                    isTrafficMuted = false
                    trafficChanged = true
                }
            }

            val targetBoost = if (isTrafficMuted) -2 else SettingsStore.calculateTargetBoost(calibratedSpeed)
            if (targetBoost != pendingTargetBoost) {
                pendingTargetBoost = targetBoost
                speedStableSince = now
            }

            val holdMillis = if (trafficChanged) 0L else SettingsStore.smoothingSeconds * 1000L
            if (pendingTargetBoost != lastAppliedBoost && (now - speedStableSince) >= holdMillis) {
                lastAppliedBoost += if (pendingTargetBoost > lastAppliedBoost) 1 else -1
                SettingsStore.currentVolumeBoost = lastAppliedBoost
                if (!SettingsStore.isMuted) {
                    val max = SettingsStore.maxVolumeSteps.coerceAtLeast(15)
                    val targetTotal = (SettingsStore.baseVolume + lastAppliedBoost).coerceIn(1, max)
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
            if (voiceWakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                voiceWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SmartDriveSuite::VoiceWakeLock")
            }
            if (voiceWakeLock?.isHeld == false) {
                voiceWakeLock?.acquire()
            }
        } catch (_: Exception) { }
    }

    private fun releaseVoiceWakeLock() {
        try {
            if (voiceWakeLock?.isHeld == true) {
                voiceWakeLock?.release()
            }
        } catch (_: Exception) { }
    }

    private fun handleCallRouting(callState: String?) {
        if (!SettingsStore.splitAudioRoutingEnabled) return
        when (callState) {
            TelephonyManager.EXTRA_STATE_RINGING, TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val devices = audioManager.availableCommunicationDevices
                    val headset = devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                    }
                    if (headset != null) {
                        audioManager.setCommunicationDevice(headset)
                        AppLog.i("ROUTE", "Звонок в гарнитуру: ${headset.productName}")
                    }
                }
            }
            TelephonyManager.EXTRA_STATE_IDLE -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    audioManager.clearCommunicationDevice()
                }
                handler.postDelayed({
                    sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
                }, 800L)
            }
        }
    }

    private fun openAppSettings() {
        try {
            val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra("OPEN_SETTINGS", true)
            }
            if (launchIntent != null) {
                startActivity(launchIntent)
            }
        } catch (e: Exception) {
            AppLog.e("OVERLAY", "Не удалось открыть настройки", e)
        }
    }

    private fun applyPinnedAnchorParams(params: WindowManager.LayoutParams) {
        val dm = resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels

        val anchor = SettingsStore.overlaySnapAnchor
        if (anchor == null) {
            params.x = SettingsStore.overlayX.coerceIn(0, (w - 120).coerceAtLeast(0))
            params.y = SettingsStore.overlayY.coerceIn(0, (h - 120).coerceAtLeast(0))
            return
        }

        when (anchor) {
            SnapAnchor.LEFT -> {
                params.x = 12
                params.y = params.y.coerceIn(80, (h - 320).coerceAtLeast(80))
            }
            SnapAnchor.CENTER_V -> {
                params.x = (w / 2) - 70
                params.y = params.y.coerceIn(80, (h - 320).coerceAtLeast(80))
            }
            SnapAnchor.RIGHT -> {
                params.x = (w - 150).coerceAtLeast(12)
                params.y = params.y.coerceIn(80, (h - 320).coerceAtLeast(80))
            }
            SnapAnchor.TOP -> {
                params.y = 70
                params.x = params.x.coerceIn(24, (w - 420).coerceAtLeast(24))
            }
            SnapAnchor.CENTER_H -> {
                params.y = (h / 2) - 70
                params.x = params.x.coerceIn(24, (w - 420).coerceAtLeast(24))
            }
            SnapAnchor.BOTTOM -> {
                params.y = (h - 180).coerceAtLeast(70)
                params.x = params.x.coerceIn(24, (w - 420).coerceAtLeast(24))
            }
        }
        SettingsStore.overlayX = params.x
        SettingsStore.overlayY = params.y
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showFloatingOverlay() {
        if (!Settings.canDrawOverlays(this) || overlayView != null) return
        try {
            val sc = SettingsStore.overlayScale
            val isHoriz = SettingsStore.overlayOrientation == OverlayOrientation.HORIZONTAL
            val isNight = SettingsStore.resolveIsNight(this)

            lastOverlayScale = sc
            lastOverlayOrientation = SettingsStore.overlayOrientation
            lastOverlayAnchor = SettingsStore.overlaySnapAnchor
            lastOverlayPinned = SettingsStore.overlayPinned
            lastNightState = isNight

            val bgColorInt = if (isNight) Color.parseColor("#F00B1120") else Color.parseColor("#F7FFFFFF")
            val borderColorInt = if (isNight) Color.parseColor("#38BDF8") else Color.parseColor("#2563EB")
            val textColorInt = if (isNight) Color.WHITE else Color.parseColor("#0F172A")
            val accentColorInt = if (isNight) Color.parseColor("#38BDF8") else Color.parseColor("#2563EB")

            val container = LinearLayout(this).apply {
                orientation = if (isHoriz) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(
                    (12 * sc).toInt(),
                    (10 * sc).toInt(),
                    (12 * sc).toInt(),
                    (10 * sc).toInt()
                )
                alpha = SettingsStore.overlayAlpha
                background = GradientDrawable().apply {
                    setColor(bgColorInt)
                    cornerRadius = 42f * sc
                    setStroke((2 * sc).toInt().coerceAtLeast(1), borderColorInt)
                }
            }

            fun makeBtn(label: String, colorOverride: Int? = null, onClick: () -> Unit): TextView = TextView(this).apply {
                text = label
                textSize = 18f * sc
                setTextColor(colorOverride ?: textColorInt)
                gravity = Gravity.CENTER
                setPadding((10 * sc).toInt(), (8 * sc).toInt(), (10 * sc).toInt(), (8 * sc).toInt())
                setOnClickListener { onClick() }
            }

            val dragHandle = TextView(this).apply {
                text = if (isHoriz) "⋮⋮" else "⋯⋯"
                textSize = 15f * sc
                setTextColor(accentColorInt)
                gravity = Gravity.CENTER
                setPadding((10 * sc).toInt(), (8 * sc).toInt(), (10 * sc).toInt(), (8 * sc).toInt())
            }

            val settingsBtn = makeBtn("⚙️", accentColorInt) {
                openAppSettings()
            }

            val initialMusicVis = if (audioManager.isMusicActive) View.VISIBLE else View.GONE
            val prevBtn = makeBtn("⏮") { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }.apply {
                visibility = initialMusicVis
            }
            val nextBtn = makeBtn("⏭") { sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) }.apply {
                visibility = initialMusicVis
            }
            btnPrevTrack = prevBtn
            btnNextTrack = nextBtn

            val btnMinus = makeBtn("−") {
                VolumeController.stepVolume(this, -1, showUi = true)
                val v = VolumeController.getDisplayVolume(this)
                overlayVolText?.text = if (SettingsStore.isMuted || v == 0) "MUTE" else "$v"
            }
            val btnPlus = makeBtn("+") {
                VolumeController.stepVolume(this, 1, showUi = true)
                val v = VolumeController.getDisplayVolume(this)
                overlayVolText?.text = if (SettingsStore.isMuted || v == 0) "MUTE" else "$v"
            }

            val curVol = VolumeController.getDisplayVolume(this)
            val volLabel = TextView(this).apply {
                text = if (SettingsStore.isMuted || curVol == 0) "MUTE" else "$curVol"
                textSize = 16f * sc
                setTextColor(accentColorInt)
                gravity = Gravity.CENTER
                setPadding((10 * sc).toInt(), (8 * sc).toInt(), (10 * sc).toInt(), (8 * sc).toInt())
                setOnClickListener {
                    openSystemVolumeSliderBar()
                }
            }
            overlayVolText = volLabel

            val btnMute = makeBtn("🔇") {
                VolumeController.toggleMute(this)
                val v = VolumeController.getDisplayVolume(this)
                overlayVolText?.text = if (SettingsStore.isMuted || v == 0) "MUTE" else "$v"
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
            }
            applyPinnedAnchorParams(params)
            overlayParams = params

            val pinBtn = makeBtn(if (SettingsStore.overlayPinned) "📌" else "🔓", accentColorInt) {
                SettingsStore.overlayX = params.x
                SettingsStore.overlayY = params.y
                SettingsStore.overlayPinned = !SettingsStore.overlayPinned
                SettingsStore.save(this)
            }
            overlayPinBtn = pinBtn

            container.addView(dragHandle)
            container.addView(settingsBtn)
            if (isHoriz) {
                container.addView(prevBtn)
                container.addView(btnMinus)
                container.addView(volLabel)
                container.addView(btnPlus)
                container.addView(nextBtn)
            } else {
                container.addView(nextBtn)
                container.addView(btnPlus)
                container.addView(volLabel)
                container.addView(btnMinus)
                container.addView(prevBtn)
            }
            container.addView(btnMute)
            container.addView(pinBtn)

            var initX = 0
            var initY = 0
            var downX = 0f
            var downY = 0f
            var isDragging = false

            val freeDragListener = View.OnTouchListener { _, event ->
                if (SettingsStore.overlayPinned) return@OnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        initX = params.x
                        initY = params.y
                        downX = event.rawX
                        downY = event.rawY
                        isDragging = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        if (abs(dx) > 6f || abs(dy) > 6f) {
                            isDragging = true
                            params.x = (initX + dx.toInt()).coerceAtLeast(0)
                            params.y = (initY + dy.toInt()).coerceAtLeast(0)
                            try {
                                windowManager.updateViewLayout(container, params)
                            } catch (_: Exception) { }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (isDragging) {
                            SettingsStore.overlayX = params.x
                            SettingsStore.overlayY = params.y
                            SettingsStore.overlaySnapAnchor = null
                            SettingsStore.save(this)
                            isDragging = false
                        }
                        true
                    }
                    else -> false
                }
            }

            dragHandle.setOnTouchListener(freeDragListener)

            container.setOnTouchListener { _, event ->
                if (!SettingsStore.overlaySwipesEnabled) return@setOnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        false
                    }
                    MotionEvent.ACTION_UP -> {
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        if (abs(dx) > 70f && abs(dx) > abs(dy) * 1.4f) {
                            if (dx > 0) sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                            else sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }

            windowManager.addView(container, params)
            overlayView = container
        } catch (e: Exception) {
            AppLog.e("OVERLAY", "Ошибка создания окна управления", e)
        }
    }

    private fun removeFloatingOverlay() {
        overlayView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) { }
            overlayView = null
            overlayParams = null
            overlayVolText = null
            overlayPinBtn = null
            btnPrevTrack = null
            btnNextTrack = null
        }
    }

    private fun openSystemVolumeSliderBar() {
        try {
            audioManager.adjustSuggestedStreamVolume(
                AudioManager.ADJUST_SAME,
                AudioManager.STREAM_MUSIC,
                AudioManager.FLAG_SHOW_UI
            )
            audioManager.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_SAME,
                AudioManager.FLAG_SHOW_UI
            )
            sendBroadcast(Intent("com.syu.ms.action.SHOW_VOLUME"))
            sendBroadcast(Intent("com.dudu.action.SHOW_VOLUME_BAR"))
        } catch (e: Exception) {
            AppLog.e("AUDIO", "Не удалось открыть системный слайдер", e)
        }
    }

    private fun sendMediaKey(keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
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
            .setContentTitle("Smart Drive Suite v. 2.0")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun startForegroundNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Smart Drive Suite v. 2.0", NotificationManager.IMPORTANCE_LOW).apply {
                    setShowBadge(false)
                }
            )
        }
        val notification = buildNotification()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            var serviceTypes = 0
            val hasLoc = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

            if (hasLoc) serviceTypes = serviceTypes or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            if (hasMic) serviceTypes = serviceTypes or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE

            try {
                if (serviceTypes != 0) {
                    startForeground(NOTIFICATION_ID, notification, serviceTypes)
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            } catch (_: Exception) {
                startForeground(NOTIFICATION_ID, notification)
            }
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(controlLoop)
        releaseVoiceWakeLock()
        removeFloatingOverlay()
        voiceEngine?.stop()
        try {
            unregisterReceiver(canSpeedReceiver)
            unregisterReceiver(driveEventsReceiver)
            locationManager.removeUpdates(this)
            if (isGnssRegistered) {
                locationManager.unregisterGnssStatusCallback(gnssCallback)
                isGnssRegistered = false
            }
        } catch (_: Exception) { }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
