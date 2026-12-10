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
import android.provider.Settings
import android.telephony.TelephonyManager
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.smartvolume.pro.MainActivity
import com.smartvolume.pro.R
import com.smartvolume.pro.audio.MediaControlManager
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.CarFinderHelper
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.OverlayOrientation
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.SnapAnchor
import com.smartvolume.pro.data.SpeedFilterEngine
import com.smartvolume.pro.data.SpeedSourceMode
import com.smartvolume.pro.network.HotspotController
import com.smartvolume.pro.ui.OverlayLifecycleGuard
import com.smartvolume.pro.voice.OfflineVoiceEngine
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

class SmartDriveService : Service(), LocationListener {

    companion object {
        private const val CHANNEL_ID = "smart_drive_suite_channel_v2"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_RELOAD_VOICE = "com.smartvolume.pro.ACTION_RELOAD_VOICE"
        const val ACTION_STOP_SERVICE = "com.smartvolume.pro.ACTION_STOP_SERVICE"
        const val EXTRA_FROM_BOOT = "EXTRA_FROM_BOOT"
    }

    private lateinit var audioManager: AudioManager
    private lateinit var locationManager: LocationManager
    private lateinit var overlayGuard: OverlayLifecycleGuard
    private val speedFilter = SpeedFilterEngine()
    private val handler = Handler(Looper.getMainLooper())

    private var voiceWakeLock: PowerManager.WakeLock? = null
    private var voiceEngine: OfflineVoiceEngine? = null
    private var isVoiceEngineStarted = false
    private var hasActiveMicFgsType = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    private var isGpsListening = false
    private var isGnssRegistered = false
    private var isOverlayDragging = false

    private var lastGpsTime = 0L
    private var lastGpsSpeed = 0f
    private var lastCanTime = 0L
    private var lastCanSpeed = 0f
    private var lastActiveMovementTime = System.currentTimeMillis()

    private var speedOver20Since = 0L
    private var lastSpeedHotspotTriggerTime = 0L
    private var lastNotifText = ""
    private var lastNotifSmallIconRes = 0

    private var lastCanVoltageTime = 0L
    private var lastCanVoltage = 0f
    private var lastVoltagePollTime = 0L

    private var overlayVolText: TextView? = null
    private var overlayPinBtn: ImageView? = null
    private var overlayMarqueeText: TextView? = null
    private var btnPrevTrack: ImageView? = null
    private var btnNextTrack: ImageView? = null
    private var lastOverlayScale = 1.0f
    private var lastOverlayAlpha = 0.92f
    private var lastOverlayIconSizeDp = 34
    private var lastOverlayIconSpacingDp = 4
    private var lastOverlayOrientation = OverlayOrientation.VERTICAL
    private var lastOverlayAnchor: SnapAnchor? = null
    private var lastOverlayPinned = false
    private var lastNightState = true
    private var lastScreenWidth = 0
    private var lastScreenHeight = 0

    private fun resolveAndroidStream(): Int {
        return AudioManager.STREAM_MUSIC
    }

    private fun dpToPx(dp: Float): Int {
        return (dp * resources.displayMetrics.density).toInt()
    }

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            var usedCount = 0
            for (i in 0 until status.satelliteCount) {
                if (status.usedInFix(i)) usedCount++
            }
            SettingsStore.connectedSatellites = if (usedCount > 0) usedCount else status.satelliteCount
        }
    }

    private val externalVolumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "android.media.VOLUME_CHANGED_ACTION") {
                val stream = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                val targetStream = resolveAndroidStream()
                if (stream == targetStream || stream == AudioManager.STREAM_MUSIC || stream == -1) {
                    runCatching { VolumeController.onExternalVolumeChanged(this@SmartDriveService) }
                }
            }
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
                    @Suppress("DEPRECATION")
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

    private val canVoltageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (!SettingsStore.voltageMonitorEnabled) return
            val action = intent?.action ?: return
            val extras = intent.extras ?: return

            val voltKeys = listOf(
                "voltage", "car_voltage", "battery_voltage",
                "acc_voltage", "mcu_voltage", "volt", "value", "val", "data"
            )
            for (k in voltKeys) {
                if (extras.containsKey(k)) {
                    @Suppress("DEPRECATION")
                    val v = extras.get(k)
                    val raw = when (v) {
                        is Float -> v
                        is Int -> v.toFloat()
                        is Double -> v.toFloat()
                        is String -> v.trim().replace(",", ".").toFloatOrNull() ?: -1f
                        else -> -1f
                    }
                    val volts = VolumeController.normalizeVoltage(raw)
                    if (volts != null) {
                        if (lastCanVoltageTime == 0L) {
                            AppLog.i("VOLT", "Активен CAN/MCU канал вольтажа: $action ($volts В)")
                        }
                        lastCanVoltage = volts
                        lastCanVoltageTime = System.currentTimeMillis()
                        SettingsStore.currentVoltageVolts = volts
                        SettingsStore.activeVoltageSource = "CAN"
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
                    onBluetoothDeviceConnected(extractBluetoothDevice(intent))
                }
                BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_CONNECTION_STATE, BluetoothAdapter.STATE_DISCONNECTED)
                    val device = extractBluetoothDevice(intent)
                    if (state == BluetoothAdapter.STATE_CONNECTED) {
                        onBluetoothDeviceConnected(device)
                    } else if (state == BluetoothAdapter.STATE_DISCONNECTED) {
                        onBluetoothDeviceDisconnected(device)
                    }
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    onBluetoothDeviceDisconnected(extractBluetoothDevice(intent))
                }
                TelephonyManager.ACTION_PHONE_STATE_CHANGED -> {
                    handleCallRouting(intent.getStringExtra(TelephonyManager.EXTRA_STATE))
                }
            }
        }
    }

    private fun extractBluetoothDevice(intent: Intent): BluetoothDevice? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            }
        } catch (_: Throwable) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun onBluetoothDeviceConnected(device: BluetoothDevice?) {
        val devName = try { device?.name } catch (_: Throwable) { null }
        val devAddr = try { device?.address } catch (_: Throwable) { null }
        if (!CarFinderHelper.matchesConfiguredCarDevice(devName, devAddr)) return

        lastActiveMovementTime = System.currentTimeMillis()
        if (!SettingsStore.isCarConnected) {
            SettingsStore.isCarConnected = true
            AppLog.i("BT", "Соединение с авто установлено: ${devName ?: devAddr ?: "Bluetooth"}")
        }
        if (SettingsStore.isAutoHotspotOnBtActive && !HardwareInfo.isHeadUnit()) {
            AppLog.i("HOTSPOT", "Автозапуск раздачи Wi-Fi по Bluetooth...")
            HotspotController.triggerHotspotToggle(this, true)
        }
    }

    @SuppressLint("MissingPermission")
    private fun onBluetoothDeviceDisconnected(device: BluetoothDevice?) {
        val devName = try { device?.name } catch (_: Throwable) { null }
        val devAddr = try { device?.address } catch (_: Throwable) { null }
        if (!CarFinderHelper.matchesConfiguredCarDevice(devName, devAddr)) return

        if (SettingsStore.isCarConnected) {
            SettingsStore.isCarConnected = false
            if (SettingsStore.autoParkingSaveEnabled) {
                runCatching { CarFinderHelper.saveLastCarLocationOnDisconnect(this) }
            }
            if (SettingsStore.isAutoHotspotOnBtActive && !HardwareInfo.isHeadUnit()) {
                HotspotController.triggerHotspotToggle(this, false)
            }
        }
    }

    private val controlLoop = object : Runnable {
        override fun run() {
            try {
                updateMainLoop()
            } catch (t: Throwable) {
                AppLog.e("LOOP", "Ошибка цикла управления: ${t.message}")
            }
            val delay = if (HardwareInfo.isLowEndCpu()) 650L else 450L
            handler.postDelayed(this, delay)
        }
    }

    override fun onCreate() {
        super.onCreate()
        runCatching { SettingsStore.load(this) }
        if (SettingsStore.voltageMonitorEnabled) {
            runCatching {
                VolumeController.readVehicleVoltage(this)?.let { (v, src) ->
                    SettingsStore.currentVoltageVolts = v
                    SettingsStore.activeVoltageSource = src
                }
            }
        }
        ProDriveFeaturesManager.attachContext(this)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        overlayGuard = OverlayLifecycleGuard(this)

        startForegroundNotification(fromBoot = false)
        registerReceivers()
        startGpsUpdates()

        try {
            voiceEngine = OfflineVoiceEngine(this)
        } catch (t: Throwable) {
            AppLog.e("VOICE", "Голосовой движок недоступен на устройстве: ${t.message}")
            SettingsStore.voiceEngineStatus = AppStrings.tr("Голосовой модуль не поддерживается", "Voice module unsupported")
            voiceEngine = null
        }

        try {
            if (!HardwareInfo.isHeadUnit()) {
                CarFinderHelper.initBluetoothProxies(this)
                CarFinderHelper.isCarBluetoothActive(this)
            }
        } catch (t: Throwable) {
            AppLog.w("BT", "Bluetooth-прокси недоступны: ${t.message}")
        }

        try {
            VolumeController.applySafeStartImmediate(this)
        } catch (t: Throwable) {
            AppLog.w("AUDIO", "Ошибка безопасного старта громкости: ${t.message}")
        }

        if (SettingsStore.overlayEnabled) {
            showFloatingOverlay()
        }
        syncVoiceEngineState(forceRestart = false)

        AppLog.i("SERVICE", "Smart Drive Suite v. 2.0 запущен. ${HardwareInfo.getPlatformSummary(this)}")
        handler.post(controlLoop)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SERVICE) {
            shutdownServiceCompletely()
            return START_NOT_STICKY
        }

        val fromBoot = intent?.getBooleanExtra(EXTRA_FROM_BOOT, false) == true
        val prevMicFgs = hasActiveMicFgsType
        startForegroundNotification(fromBoot = fromBoot)
        val micFgsJustActivated = !prevMicFgs && hasActiveMicFgsType

        if (!isGpsListening) {
            startGpsUpdates()
        }
        if (!HardwareInfo.isHeadUnit()) {
            runCatching { CarFinderHelper.isCarBluetoothActive(this) }
        }
        val forceVoiceReload = intent?.action == ACTION_RELOAD_VOICE || micFgsJustActivated
        syncVoiceEngineState(forceRestart = forceVoiceReload)
        return START_STICKY
    }

    private fun shutdownServiceCompletely() {
        handler.removeCallbacks(controlLoop)
        releaseVoiceWakeLock()
        removeFloatingOverlay()
        ProDriveFeaturesManager.releaseAudioEffects()
        ProDriveFeaturesManager.stopInspectorRecording()
        runCatching { voiceEngine?.stop() }
        isVoiceEngineStarted = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        } else {
            @Suppress("DEPRECATION")
            runCatching { stopForeground(true) }
        }
        stopSelf()
    }

    private fun syncVoiceEngineState(forceRestart: Boolean) {
        val engine = voiceEngine ?: return
        try {
            if (SettingsStore.voiceAssistantEnabled) {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    SettingsStore.voiceEngineStatus = AppStrings.tr("Нет разрешения на микрофон!", "Microphone permission denied!")
                    return
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !hasActiveMicFgsType) {
                    SettingsStore.voiceEngineStatus = AppStrings.tr(
                        "Откройте приложение для запуска микрофона",
                        "Open app once to activate microphone"
                    )
                    return
                }

                val idleMs = System.currentTimeMillis() - lastActiveMovementTime
                val shouldHoldWakeLock = HardwareInfo.isHeadUnit() || SettingsStore.isCarConnected || idleMs < 600_000L
                if (shouldHoldWakeLock) {
                    acquireVoiceWakeLock()
                } else {
                    releaseVoiceWakeLock()
                }

                if (forceRestart && isVoiceEngineStarted) {
                    engine.stop()
                    isVoiceEngineStarted = false
                }
                if (!isVoiceEngineStarted) {
                    engine.start()
                    isVoiceEngineStarted = true
                }
            } else {
                releaseVoiceWakeLock()
                if (isVoiceEngineStarted) {
                    engine.stop()
                    isVoiceEngineStarted = false
                }
                SettingsStore.voiceEngineStatus = AppStrings.tr("Выключен", "Disabled")
            }
        } catch (t: Throwable) {
            isVoiceEngineStarted = false
            AppLog.e("VOICE", "Сбой голосового модуля: ${t.message}")
        }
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
            val voltageFilter = IntentFilter().apply {
                addAction("com.syu.ms.canbus.voltage")
                addAction("com.syu.ms.action.VOLTAGE")
                addAction("com.syu.ms.action.BATTERY")
                addAction("com.dudu.canbus.VOLTAGE_CHANGED")
                addAction("com.dudu.action.VOLTAGE")
                addAction("com.dudu.carinfo.VOLTAGE")
                addAction("com.ts.can.VOLTAGE_INFO")
                addAction("com.ts.can.BATTERY_INFO")
                addAction("com.tw.canbus.VOLTAGE")
                addAction("com.tw.carinfoservice.action.VOLTAGE")
                addAction("com.microntek.voltage")
                addAction("com.microntek.battery")
                addAction("android.intent.action.CAR_VOLTAGE")
            }
            val driveFilter = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
                addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
            }
            val volFilter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(canSpeedReceiver, sysFilter, RECEIVER_EXPORTED)
                registerReceiver(canVoltageReceiver, voltageFilter, RECEIVER_EXPORTED)
                registerReceiver(driveEventsReceiver, driveFilter, RECEIVER_EXPORTED)
                registerReceiver(externalVolumeReceiver, volFilter, RECEIVER_EXPORTED)
            } else {
                registerReceiver(canSpeedReceiver, sysFilter)
                registerReceiver(canVoltageReceiver, voltageFilter)
                registerReceiver(driveEventsReceiver, driveFilter)
                registerReceiver(externalVolumeReceiver, volFilter)
            }
        } catch (e: Throwable) {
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
            val providers = runCatching { locationManager.allProviders }.getOrDefault(emptyList())
            if (providers.contains(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, minTime, 0f, this)
                locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { loc ->
                    SettingsStore.lastLatitude = loc.latitude
                    SettingsStore.lastLongitude = loc.longitude
                }
            }
            if (providers.contains(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 10f, this)
                if (SettingsStore.lastLatitude == null) {
                    locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)?.let { loc ->
                        SettingsStore.lastLatitude = loc.latitude
                        SettingsStore.lastLongitude = loc.longitude
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !isGnssRegistered) {
                runCatching {
                    locationManager.registerGnssStatusCallback(gnssCallback, handler)
                    isGnssRegistered = true
                }
            }
            isGpsListening = true
            AppLog.i("GPS", "Приёмник GPS/GNSS активирован")
        } catch (e: Throwable) {
            isGpsListening = false
            AppLog.e("GPS", "Ошибка запуска GPS", e)
        }
    }

    override fun onLocationChanged(location: Location) {
        SettingsStore.lastLatitude = location.latitude
        SettingsStore.lastLongitude = location.longitude
        ProDriveFeaturesManager.checkWeatherAndIceRisk(location.latitude, location.longitude)

        val filtered = speedFilter.processLocation(location)
        lastGpsSpeed = filtered.cleanSpeedKmh
        lastGpsTime = System.currentTimeMillis()

        if (filtered.shouldTriggerHotspotOver20 &&
            SettingsStore.isAutoHotspotOnSpeed20Active &&
            !HardwareInfo.isHeadUnit() &&
            !SettingsStore.isHotspotActive
        ) {
            lastSpeedHotspotTriggerTime = lastGpsTime
            HotspotController.triggerHotspotToggle(this, true)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) { }

    override fun onProviderEnabled(provider: String) { }

    override fun onProviderDisabled(provider: String) { }

    private fun resolveEffectiveGpsSpeed(now: Long, calibFactor: Float): Float {
        val elapsedMs = now - lastGpsTime
        if (lastGpsTime == 0L || elapsedMs >= 10_000L) return 0f
        val baseGps = (lastGpsSpeed * calibFactor).coerceAtLeast(0f)
        if (elapsedMs <= 3000L) return baseGps
        val decayFraction = (1f - ((elapsedMs - 3000f) / 7000f)).coerceIn(0f, 1f)
        return baseGps * decayFraction
    }

    private fun applyMarqueeText(view: TextView?, text: String) {
        view ?: return
        if (text.isBlank()) {
            if (view.visibility != View.GONE) {
                view.visibility = View.GONE
            }
            if (view.text.isNotEmpty()) {
                view.text = ""
            }
            return
        }
        val wasHidden = view.visibility != View.VISIBLE
        if (wasHidden) {
            view.visibility = View.VISIBLE
        }
        if (view.text?.toString() != text || wasHidden) {
            view.text = text
            // На Android сбрасываем и заново запускаем внутренний таймер Marquee после смены текста
            view.isSelected = false
            view.post {
                if (view.visibility == View.VISIBLE) {
                    view.isSelected = true
                }
            }
        } else if (!view.isSelected) {
            view.isSelected = true
        }
    }

    private fun updateMainLoop() {
        if (!isGpsListening) {
            startGpsUpdates()
        }

        ProDriveFeaturesManager.checkHeadUnitWakeup(this) { startGpsUpdates() }

        val now = System.currentTimeMillis()
        val resolvedNight = SettingsStore.resolveIsNight(this)

        val gpsFresh = (now - lastGpsTime) < 3000L
        val gpsTunnelActive = (now - lastGpsTime) < 10_000L && lastGpsTime > 0L
        val canValid = (now - lastCanTime) < 2500L
        val calibFactor = if (SettingsStore.isProActive) (1f + SettingsStore.speedCalibrationPercent / 100f) else 1f
        val effectiveSourceMode = if (SettingsStore.isProActive) SettingsStore.speedSourceMode else SpeedSourceMode.HYBRID

        val calibratedSpeed = when (effectiveSourceMode) {
            SpeedSourceMode.GPS_ONLY -> {
                SettingsStore.activeSpeedSource = if (gpsFresh || SettingsStore.lastLatitude != null) "GPS" else "ПОИСК"
                resolveEffectiveGpsSpeed(now, calibFactor)
            }
            SpeedSourceMode.CAN_ONLY -> {
                SettingsStore.activeSpeedSource = if (canValid) "CAN" else "НЕТ CAN"
                if (canValid) (lastCanSpeed * calibFactor).coerceAtLeast(0f) else 0f
            }
            SpeedSourceMode.HYBRID -> when {
                canValid -> {
                    SettingsStore.activeSpeedSource = "CAN"
                    (lastCanSpeed * calibFactor).coerceAtLeast(0f)
                }
                gpsTunnelActive || SettingsStore.lastLatitude != null -> {
                    SettingsStore.activeSpeedSource = "GPS"
                    resolveEffectiveGpsSpeed(now, calibFactor)
                }
                else -> {
                    SettingsStore.activeSpeedSource = "ПОИСК"
                    0f
                }
            }
        }

        SettingsStore.currentSpeedKmh = calibratedSpeed
        if (calibratedSpeed >= 5f) {
            lastActiveMovementTime = now
        }

        ProDriveFeaturesManager.updateDynamicBass(calibratedSpeed)
        ProDriveFeaturesManager.checkSpeedLimiter(calibratedSpeed)
        ProDriveFeaturesManager.updateAntiSleepMonitor(calibratedSpeed, resolvedNight)
        ProDriveFeaturesManager.checkValetGeofence(this)
        ProDriveFeaturesManager.recordTelemetrySample(this, calibratedSpeed)

        if (!HardwareInfo.isHeadUnit() && SettingsStore.isAutoHotspotOnSpeed20Active && !SettingsStore.isHotspotActive) {
            if (calibratedSpeed > 20f) {
                if (speedOver20Since == 0L) speedOver20Since = now
                if ((now - speedOver20Since) > 4000L && (now - lastSpeedHotspotTriggerTime) > 15_000L) {
                    lastSpeedHotspotTriggerTime = now
                    HotspotController.triggerHotspotToggle(this, true)
                }
            } else {
                speedOver20Since = 0L
            }
        }

        if (SettingsStore.overlayEnabled) {
            val dm = resources.displayMetrics
            val screenResized = dm.widthPixels != lastScreenWidth || dm.heightPixels != lastScreenHeight
            val effectiveScale = if (SettingsStore.isProActive) SettingsStore.overlayScale else 1.0f
            val effectiveAlpha = if (SettingsStore.isProActive) SettingsStore.overlayAlpha else 0.92f
            val effectiveIconSizeDp = SettingsStore.overlayIconSizeDp.coerceIn(22, 64)
            val effectiveIconSpacingDp = SettingsStore.overlayIconSpacingDp.coerceIn(0, 24)
            val effectiveAnchor = if (SettingsStore.isProActive) SettingsStore.overlaySnapAnchor else null
            val effectivePinned = if (SettingsStore.isProActive) SettingsStore.overlayPinned else false

            val anchorChanged = lastOverlayAnchor != effectiveAnchor
            val needRebuild = !isOverlayDragging && (
                !overlayGuard.isShowing ||
                    screenResized ||
                    abs(lastOverlayScale - effectiveScale) > 0.02f ||
                    abs(lastOverlayAlpha - effectiveAlpha) > 0.02f ||
                    lastOverlayIconSizeDp != effectiveIconSizeDp ||
                    lastOverlayIconSpacingDp != effectiveIconSpacingDp ||
                    lastOverlayOrientation != SettingsStore.overlayOrientation ||
                    lastOverlayPinned != effectivePinned ||
                    anchorChanged ||
                    lastNightState != resolvedNight
                )

            if (needRebuild) {
                lastScreenWidth = dm.widthPixels
                lastScreenHeight = dm.heightPixels
                removeFloatingOverlay()
                showFloatingOverlay()
            }

            overlayPinBtn?.setImageResource(
                if (effectivePinned) R.drawable.ic_ov_pin_locked else R.drawable.ic_ov_pin_unlocked
            )

            val newMarquee = if (SettingsStore.isOverlayTrackMarqueeActive) {
                ProDriveFeaturesManager.queryCurrentTrackMarquee(this).trim()
            } else {
                ""
            }
            SettingsStore.currentTrackMarqueeText = newMarquee
            applyMarqueeText(overlayMarqueeText, newMarquee)

            val musicPlaying = MediaControlManager.isAnyMusicPlaying(this)
            val vis = if (musicPlaying) View.VISIBLE else View.GONE
            if (btnPrevTrack?.visibility != vis) btnPrevTrack?.visibility = vis
            if (btnNextTrack?.visibility != vis) btnNextTrack?.visibility = vis
        } else if (overlayGuard.isShowing) {
            removeFloatingOverlay()
        }

        syncVoiceEngineState(forceRestart = false)

        if (SettingsStore.isValetModeActive) {
            SettingsStore.currentVolumeBoost = 0
            val curVol = VolumeController.getDisplayVolume(this)
            if (curVol > 5) {
                val stepsDown = (curVol - 5).coerceAtMost(4)
                repeat(stepsDown) {
                    VolumeController.stepVolume(this, -1, showUi = false)
                }
            }
        } else if (!SettingsStore.isEnabled) {
            SettingsStore.currentVolumeBoost = 0
            VolumeController.getDisplayVolume(this)
        } else {
            val targetBoost = SettingsStore.calculateTargetBoost(calibratedSpeed)
            VolumeController.applyAutoVolumeTick(this, targetBoost)
        }

        if (SettingsStore.overlayEnabled) {
            val dispVol = VolumeController.getDisplayVolume(this)
            overlayVolText?.text = if (SettingsStore.isMuted || dispVol == 0) "MUTE" else "$dispVol"
        }

        if (SettingsStore.voltageMonitorEnabled) {
            if ((now - lastCanVoltageTime) < 10_000L && lastCanVoltage in 6.0f..32.0f) {
                SettingsStore.currentVoltageVolts = lastCanVoltage
                SettingsStore.activeVoltageSource = "CAN"
            } else if ((now - lastVoltagePollTime) >= 1500L) {
                lastVoltagePollTime = now
                val polled = runCatching { VolumeController.readVehicleVoltage(this) }.getOrNull()
                if (polled != null) {
                    SettingsStore.currentVoltageVolts = polled.first
                    SettingsStore.activeVoltageSource = polled.second
                } else if ((now - lastCanVoltageTime) > 30_000L) {
                    SettingsStore.currentVoltageVolts = 0f
                    SettingsStore.activeVoltageSource = ""
                }
            }
        } else {
            SettingsStore.currentVoltageVolts = 0f
            SettingsStore.activeVoltageSource = ""
        }

        val newNotifText = buildNotificationText()
        val desiredSmallIconRes = resolveStatusBarSmallIconRes()
        if (newNotifText != lastNotifText || desiredSmallIconRes != lastNotifSmallIconRes) {
            lastNotifText = newNotifText
            lastNotifSmallIconRes = desiredSmallIconRes
            runCatching {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIFICATION_ID, buildNotification(newNotifText))
            }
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
        } catch (_: Throwable) { }
    }

    private fun releaseVoiceWakeLock() {
        try {
            if (voiceWakeLock?.isHeld == true) {
                voiceWakeLock?.release()
            }
        } catch (_: Throwable) { }
    }

    private fun handleCallRouting(callState: String?) {
        if (!SettingsStore.isSplitAudioRoutingActive) return
        when (callState) {
            TelephonyManager.EXTRA_STATE_RINGING, TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    runCatching {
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
            }
            TelephonyManager.EXTRA_STATE_IDLE -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    runCatching { audioManager.clearCommunicationDevice() }
                }
                handler.postDelayed({
                    MediaControlManager.play(this)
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
        } catch (e: Throwable) {
            AppLog.e("OVERLAY", "Не удалось открыть настройки", e)
        }
    }

    private fun computeAnchoredCoordinates(): Pair<Int, Int> {
        val dm = resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels

        val anchor = if (SettingsStore.isProActive) SettingsStore.overlaySnapAnchor else null
        if (anchor == null) {
            val defaultX = if (SettingsStore.overlayX == 0 && SettingsStore.overlayY == 0) {
                (w - 140).coerceAtLeast(12)
            } else {
                SettingsStore.overlayX
            }
            val defaultY = if (SettingsStore.overlayX == 0 && SettingsStore.overlayY == 0) {
                (h / 3).coerceAtLeast(60)
            } else {
                SettingsStore.overlayY
            }
            val clampedX = defaultX.coerceIn(0, (w - 110).coerceAtLeast(0))
            val clampedY = defaultY.coerceIn(0, (h - 110).coerceAtLeast(0))
            SettingsStore.overlayX = clampedX
            SettingsStore.overlayY = clampedY
            return clampedX to clampedY
        }

        val (x, y) = when (anchor) {
            SnapAnchor.LEFT -> 12 to SettingsStore.overlayY.coerceIn(60, (h - 280).coerceAtLeast(60))
            SnapAnchor.CENTER_V -> ((w / 2) - 70) to SettingsStore.overlayY.coerceIn(60, (h - 280).coerceAtLeast(60))
            SnapAnchor.RIGHT -> (w - 140).coerceAtLeast(12) to SettingsStore.overlayY.coerceIn(60, (h - 280).coerceAtLeast(60))
            SnapAnchor.TOP -> SettingsStore.overlayX.coerceIn(24, (w - 380).coerceAtLeast(24)) to 60
            SnapAnchor.CENTER_H -> SettingsStore.overlayX.coerceIn(24, (w - 380).coerceAtLeast(24)) to ((h / 2) - 70)
            SnapAnchor.BOTTOM -> SettingsStore.overlayX.coerceIn(24, (w - 380).coerceAtLeast(24)) to (h - 160).coerceAtLeast(60)
        }
        SettingsStore.overlayX = x
        SettingsStore.overlayY = y
        return x to y
    }

    private fun applyItemSpacing(lp: LinearLayout.LayoutParams, isHoriz: Boolean, spacingPx: Int) {
        val half = spacingPx / 2
        if (isHoriz) {
            lp.setMargins(half, 0, half, 0)
        } else {
            lp.setMargins(0, half, 0, half)
        }
    }

    private fun makeIconBtn(
        drawableRes: Int,
        tintColor: Int,
        iconBoxPx: Int,
        spacingPx: Int,
        isHoriz: Boolean,
        onClick: () -> Unit
    ): ImageView = ImageView(this).apply {
        setImageResource(drawableRes)
        setColorFilter(tintColor)
        scaleType = ImageView.ScaleType.FIT_CENTER
        val pad = (iconBoxPx * 0.2f).toInt().coerceAtLeast(3)
        layoutParams = LinearLayout.LayoutParams(iconBoxPx, iconBoxPx).also { lp ->
            applyItemSpacing(lp, isHoriz, spacingPx)
        }
        setPadding(pad, pad, pad, pad)
        setOnClickListener { onClick() }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showFloatingOverlay() {
        if (!Settings.canDrawOverlays(this)) return
        try {
            val dm = resources.displayMetrics
            lastScreenWidth = dm.widthPixels
            lastScreenHeight = dm.heightPixels

            val sc = if (SettingsStore.isProActive) SettingsStore.overlayScale else 1.0f
            val alphaVal = if (SettingsStore.isProActive) SettingsStore.overlayAlpha else 0.92f
            val iconSizeDp = SettingsStore.overlayIconSizeDp.coerceIn(22, 64)
            val iconSpacingDp = SettingsStore.overlayIconSpacingDp.coerceIn(0, 24)
            val effectiveAnchor = if (SettingsStore.isProActive) SettingsStore.overlaySnapAnchor else null
            val effectivePinned = if (SettingsStore.isProActive) SettingsStore.overlayPinned else false
            val isHoriz = SettingsStore.overlayOrientation == OverlayOrientation.HORIZONTAL
            val isNight = SettingsStore.resolveIsNight(this)

            lastOverlayScale = sc
            lastOverlayAlpha = alphaVal
            lastOverlayIconSizeDp = iconSizeDp
            lastOverlayIconSpacingDp = iconSpacingDp
            lastOverlayOrientation = SettingsStore.overlayOrientation
            lastOverlayAnchor = effectiveAnchor
            lastOverlayPinned = effectivePinned
            lastNightState = isNight

            val iconBoxPx = dpToPx(iconSizeDp * sc).coerceAtLeast(24)
            val spacingPx = dpToPx(iconSpacingDp * sc).coerceAtLeast(0)
            val textScaleFactor = (iconSizeDp / 34f) * sc

            val (startX, startY) = computeAnchoredCoordinates()

            overlayGuard.showOrUpdate(
                viewFactory = {
                    val bgColorInt = if (isNight) Color.parseColor("#F00B1120") else Color.parseColor("#F7FFFFFF")
                    val borderColorInt = if (isNight) Color.parseColor("#38BDF8") else Color.parseColor("#2563EB")
                    val textColorInt = if (isNight) Color.WHITE else Color.parseColor("#0F172A")
                    val accentColorInt = if (isNight) Color.parseColor("#38BDF8") else Color.parseColor("#2563EB")

                    val container = object : LinearLayout(this@SmartDriveService) {
                        private var swipeStartX = 0f
                        private var swipeStartY = 0f

                        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
                            if (!SettingsStore.isOverlaySwipesActive) return false
                            when (ev.actionMasked) {
                                MotionEvent.ACTION_DOWN -> {
                                    swipeStartX = ev.rawX
                                    swipeStartY = ev.rawY
                                }
                                MotionEvent.ACTION_UP -> {
                                    val dx = ev.rawX - swipeStartX
                                    val dy = ev.rawY - swipeStartY
                                    if (abs(dx) > 45f && abs(dx) > abs(dy) * 1.4f) {
                                        if (dx > 0) MediaControlManager.nextTrack(this@SmartDriveService)
                                        else MediaControlManager.previousTrack(this@SmartDriveService)
                                        return true
                                    }
                                }
                            }
                            return super.onInterceptTouchEvent(ev)
                        }
                    }.apply {
                        orientation = if (isHoriz) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        val containerPad = dpToPx(8f * sc).coerceAtLeast(6)
                        setPadding(containerPad, containerPad, containerPad, containerPad)
                        alpha = alphaVal
                        background = GradientDrawable().apply {
                            setColor(bgColorInt)
                            cornerRadius = dpToPx(24f * sc).toFloat()
                            setStroke(dpToPx(1.5f * sc).coerceAtLeast(1), borderColorInt)
                        }
                    }

                    fun makeTextBtn(label: String, colorOverride: Int? = null, onClick: () -> Unit): TextView = TextView(this).apply {
                        text = label
                        textSize = (18f * textScaleFactor).coerceIn(12f, 34f)
                        setTextColor(colorOverride ?: textColorInt)
                        gravity = Gravity.CENTER
                        includeFontPadding = false
                        minWidth = iconBoxPx
                        minHeight = iconBoxPx
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).also { lp ->
                            applyItemSpacing(lp, isHoriz, spacingPx)
                        }
                        val pad = (iconBoxPx * 0.14f).toInt().coerceAtLeast(2)
                        setPadding(pad, pad, pad, pad)
                        setOnClickListener { onClick() }
                    }

                    val dragHandle = TextView(this).apply {
                        text = if (isHoriz) "⋮⋮" else "⋯⋯"
                        textSize = (14f * textScaleFactor).coerceIn(10f, 26f)
                        setTextColor(accentColorInt)
                        gravity = Gravity.CENTER
                        includeFontPadding = false
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).also { lp ->
                            applyItemSpacing(lp, isHoriz, spacingPx)
                        }
                        val pad = dpToPx(4f * sc).coerceAtLeast(2)
                        setPadding(pad, pad, pad, pad)
                    }

                    val settingsBtn = makeIconBtn(
                        R.drawable.ic_ov_settings,
                        accentColorInt,
                        iconBoxPx,
                        spacingPx,
                        isHoriz
                    ) {
                        openAppSettings()
                    }

                    val initialMusicVis = if (MediaControlManager.isAnyMusicPlaying(this)) View.VISIBLE else View.GONE
                    val prevBtn = makeIconBtn(
                        R.drawable.ic_ov_prev,
                        textColorInt,
                        iconBoxPx,
                        spacingPx,
                        isHoriz
                    ) {
                        MediaControlManager.previousTrack(this)
                    }.apply {
                        visibility = initialMusicVis
                    }
                    val nextBtn = makeIconBtn(
                        R.drawable.ic_ov_next,
                        textColorInt,
                        iconBoxPx,
                        spacingPx,
                        isHoriz
                    ) {
                        MediaControlManager.nextTrack(this)
                    }.apply {
                        visibility = initialMusicVis
                    }
                    btnPrevTrack = prevBtn
                    btnNextTrack = nextBtn

                    // Фиксированная ширина заставляет Android Marquee стабильно скроллить длинное название трека
                    val marqueeWidthPx = if (isHoriz) {
                        dpToPx(96f * sc).coerceAtLeast(iconBoxPx * 2)
                    } else {
                        (iconBoxPx + dpToPx(12f * sc)).coerceAtLeast(dpToPx(46f))
                    }
                    val initialMarquee = if (SettingsStore.isOverlayTrackMarqueeActive) {
                        SettingsStore.currentTrackMarqueeText.trim()
                    } else {
                        ""
                    }
                    val marqueeView = TextView(this).apply {
                        text = initialMarquee
                        textSize = (if (isHoriz) 11.5f else 10f) * sc
                        setTextColor(accentColorInt)
                        gravity = Gravity.CENTER_VERTICAL or Gravity.START
                        includeFontPadding = false
                        maxLines = 1
                        isSingleLine = true
                        setHorizontallyScrolling(true)
                        ellipsize = TextUtils.TruncateAt.MARQUEE
                        marqueeRepeatLimit = -1
                        isFocusable = true
                        isFocusableInTouchMode = true
                        layoutParams = LinearLayout.LayoutParams(
                            marqueeWidthPx,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).also { lp ->
                            applyItemSpacing(lp, isHoriz, spacingPx)
                        }
                        val padH = dpToPx(4f * sc).coerceAtLeast(2)
                        val padV = dpToPx(2f * sc).coerceAtLeast(1)
                        setPadding(padH, padV, padH, padV)
                        visibility = if (initialMarquee.isNotBlank()) View.VISIBLE else View.GONE
                        if (initialMarquee.isNotBlank()) {
                            post { isSelected = true }
                        }
                    }
                    overlayMarqueeText = marqueeView

                    val btnMinus = makeTextBtn("−") {
                        VolumeController.stepVolume(this, -1, showUi = true)
                        val v = VolumeController.getDisplayVolume(this)
                        overlayVolText?.text = if (SettingsStore.isMuted || v == 0) "MUTE" else "$v"
                    }
                    val btnPlus = makeTextBtn("+") {
                        VolumeController.stepVolume(this, 1, showUi = true)
                        val v = VolumeController.getDisplayVolume(this)
                        overlayVolText?.text = if (SettingsStore.isMuted || v == 0) "MUTE" else "$v"
                    }

                    val curVol = VolumeController.getDisplayVolume(this)
                    val volLabel = TextView(this).apply {
                        text = if (SettingsStore.isMuted || curVol == 0) "MUTE" else "$curVol"
                        textSize = (15f * textScaleFactor).coerceIn(11f, 30f)
                        setTextColor(accentColorInt)
                        gravity = Gravity.CENTER
                        includeFontPadding = false
                        minWidth = iconBoxPx
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).also { lp ->
                            applyItemSpacing(lp, isHoriz, spacingPx)
                        }
                        val pad = dpToPx(4f * sc).coerceAtLeast(2)
                        setPadding(pad, pad, pad, pad)
                        setOnClickListener { openSystemVolumeSliderBar() }
                    }
                    overlayVolText = volLabel

                    val btnMute = makeIconBtn(
                        R.drawable.ic_ov_mute,
                        textColorInt,
                        iconBoxPx,
                        spacingPx,
                        isHoriz
                    ) {
                        VolumeController.toggleMute(this)
                        val v = VolumeController.getDisplayVolume(this)
                        overlayVolText?.text = if (SettingsStore.isMuted || v == 0) "MUTE" else "$v"
                    }

                    val pinRes = if (effectivePinned) R.drawable.ic_ov_pin_locked else R.drawable.ic_ov_pin_unlocked
                    val pinBtn = makeIconBtn(
                        pinRes,
                        accentColorInt,
                        iconBoxPx,
                        spacingPx,
                        isHoriz
                    ) {
                        if (SettingsStore.isProActive) {
                            SettingsStore.overlayPinned = !SettingsStore.overlayPinned
                            SettingsStore.save(this)
                            val nextPinRes = if (SettingsStore.overlayPinned) {
                                R.drawable.ic_ov_pin_locked
                            } else {
                                R.drawable.ic_ov_pin_unlocked
                            }
                            overlayPinBtn?.setImageResource(nextPinRes)
                        }
                    }
                    overlayPinBtn = pinBtn

                    container.addView(dragHandle)
                    container.addView(settingsBtn)
                    container.addView(marqueeView)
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

                    var initX = startX
                    var initY = startY
                    var downX = 0f
                    var downY = 0f

                    dragHandle.setOnTouchListener { _, event ->
                        if (SettingsStore.isProActive && SettingsStore.overlayPinned) return@setOnTouchListener false
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                initX = SettingsStore.overlayX
                                initY = SettingsStore.overlayY
                                downX = event.rawX
                                downY = event.rawY
                                isOverlayDragging = false
                                true
                            }
                            MotionEvent.ACTION_MOVE -> {
                                val dx = event.rawX - downX
                                val dy = event.rawY - downY
                                if (abs(dx) > 6f || abs(dy) > 6f) {
                                    isOverlayDragging = true
                                    val (nx, ny) = overlayGuard.updatePosition(initX + dx.toInt(), initY + dy.toInt())
                                    SettingsStore.overlayX = nx
                                    SettingsStore.overlayY = ny
                                }
                                true
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                if (isOverlayDragging) {
                                    SettingsStore.overlaySnapAnchor = null
                                    SettingsStore.save(this)
                                    isOverlayDragging = false
                                }
                                true
                            }
                            else -> false
                        }
                    }

                    container
                },
                x = startX,
                y = startY
            )
        } catch (e: Throwable) {
            isOverlayDragging = false
            AppLog.e("OVERLAY", "Ошибка создания окна управления", e)
        }
    }

    private fun removeFloatingOverlay() {
        isOverlayDragging = false
        runCatching { overlayGuard.removeSafely() }
        overlayVolText = null
        overlayPinBtn = null
        overlayMarqueeText = null
        btnPrevTrack = null
        btnNextTrack = null
    }

    private fun openSystemVolumeSliderBar() {
        try {
            audioManager.adjustSuggestedStreamVolume(
                AudioManager.ADJUST_SAME,
                resolveAndroidStream(),
                AudioManager.FLAG_SHOW_UI
            )
            sendBroadcast(Intent("com.syu.ms.action.SHOW_VOLUME"))
            sendBroadcast(Intent("com.dudu.action.SHOW_VOLUME_BAR"))
        } catch (e: Throwable) {
            AppLog.e("AUDIO", "Не удалось открыть системный слайдер", e)
        }
    }

    private fun formatVoltageValue(): String {
        val v = SettingsStore.currentVoltageVolts
        return if (v in 6.0f..32.0f) String.format(Locale.US, "%.1f", v) else "--.-"
    }

    private fun resolveStatusBarSmallIconRes(): Int {
        return if (SettingsStore.voltageMonitorEnabled) {
            R.drawable.ic_notif_voltage
        } else {
            R.drawable.ic_notif_drive
        }
    }

    private fun buildNotificationText(): String {
        val speed = round(SettingsStore.currentSpeedKmh).toInt()
        val vol = VolumeController.getDisplayVolume(this)
        val parts = mutableListOf(
            AppStrings.tr("Скорость: $speed км/ч", "Speed: $speed km/h"),
            AppStrings.tr("Громкость: $vol", "Volume: $vol")
        )
        if (SettingsStore.voltageMonitorEnabled) {
            val vStr = formatVoltageValue()
            parts.add(AppStrings.tr("АКБ: $vStr В", "Batt: $vStr V"))
        }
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

        val smallIconRes = resolveStatusBarSmallIconRes()
        lastNotifSmallIconRes = smallIconRes

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(smallIconRes)
            .setContentTitle("Smart Drive Suite v. 2.0")
            .setContentText(text)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
    }

    private fun startForegroundNotification(fromBoot: Boolean) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "Smart Drive Suite v. 2.0",
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        setShowBadge(true)
                        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    }
                )
            }
        }
        val initialText = buildNotificationText()
        lastNotifText = initialText
        val notification = buildNotification(initialText)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val allowBgSensitiveTypes = !fromBoot || Settings.canDrawOverlays(this)
            val hasLoc = allowBgSensitiveTypes && (
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                )
            val hasMic = allowBgSensitiveTypes &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

            var serviceTypes = 0
            if (hasLoc) serviceTypes = serviceTypes or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            if (hasMic) serviceTypes = serviceTypes or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE

            try {
                if (serviceTypes != 0) {
                    startForeground(NOTIFICATION_ID, notification, serviceTypes)
                    hasActiveMicFgsType = hasMic
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                    hasActiveMicFgsType = false
                }
            } catch (_: Throwable) {
                hasActiveMicFgsType = false
                try {
                    if (hasLoc) {
                        startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                } catch (_: Throwable) {
                    runCatching { startForeground(NOTIFICATION_ID, notification) }
                }
            }
        } else {
            hasActiveMicFgsType = true
            runCatching { startForeground(NOTIFICATION_ID, notification) }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(controlLoop)
        releaseVoiceWakeLock()
        removeFloatingOverlay()
        ProDriveFeaturesManager.releaseAudioEffects()
        ProDriveFeaturesManager.stopInspectorRecording()
        runCatching { voiceEngine?.stop() }
        isVoiceEngineStarted = false
        runCatching { CarFinderHelper.releaseBluetoothProxies(this) }
        runCatching { unregisterReceiver(canSpeedReceiver) }
        runCatching { unregisterReceiver(canVoltageReceiver) }
        runCatching { unregisterReceiver(driveEventsReceiver) }
        runCatching { unregisterReceiver(externalVolumeReceiver) }
        runCatching { locationManager.removeUpdates(this) }
        isGpsListening = false
        if (isGnssRegistered) {
            runCatching { locationManager.unregisterGnssStatusCallback(gnssCallback) }
            isGnssRegistered = false
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
