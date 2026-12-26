package com.smartvolume.pro.service

import android.Manifest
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
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.OnNmeaMessageListener
import android.media.AudioManager
import android.media.MediaRecorder
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageButton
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
import com.smartvolume.pro.data.ThemeScheduleMode
import com.smartvolume.pro.network.HotspotController
import com.smartvolume.pro.network.LogTransferManager
import com.smartvolume.pro.pro.ProDriveFeaturesManager
import com.smartvolume.pro.projection.AndroidAutoFallbackActivity
import com.smartvolume.pro.projection.CarProjectionManager
import com.smartvolume.pro.ui.OverlayLifecycleGuard
import com.smartvolume.pro.voice.OfflineVoiceEngine
import com.smartvolume.pro.voice.VoiceSessionBridge
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

class SmartDriveService : Service() {

    companion object {
        const val CHANNEL_ID = "smartvolume_pro_channel_v2"
        const val NOTIF_ID = 1001

        const val ACTION_REFRESH_UI = "com.smartvolume.pro.ACTION_REFRESH_UI"
        const val ACTION_RELOAD_VOICE = "com.smartvolume.pro.ACTION_RELOAD_VOICE"
        const val ACTION_VOL_UP = "com.smartvolume.pro.ACTION_VOL_UP"
        const val ACTION_VOL_DOWN = "com.smartvolume.pro.ACTION_VOL_DOWN"
        const val ACTION_TOGGLE_MUTE = "com.smartvolume.pro.ACTION_TOGGLE_MUTE"
        const val ACTION_START_INSPECTOR_RECORD = "com.smartvolume.pro.ACTION_START_INSPECTOR_RECORD"
        const val ACTION_STOP_INSPECTOR_RECORD = "com.smartvolume.pro.ACTION_STOP_INSPECTOR_RECORD"
        const val ACTION_CONNECT_ANDROID_AUTO = "com.smartvolume.pro.ACTION_CONNECT_ANDROID_AUTO"
        const val ACTION_CONNECT_CARPLAY = "com.smartvolume.pro.ACTION_CONNECT_CARPLAY"
        const val ACTION_CONNECT_IPHONE_MIRROR = "com.smartvolume.pro.ACTION_CONNECT_IPHONE_MIRROR"

        @Volatile
        private var activeInstance: SmartDriveService? = null

        fun requestLiveOverlayUpdate() {
            val service = activeInstance ?: return
            service.mainHandler.post {
                service.reregisterDynamicVolumeHooks()
                service.syncOverlayState(forceStyleUpdate = true)
                service.updateOverlayVolumeText()
            }
        }
    }

    private lateinit var overlayGuard: OverlayLifecycleGuard
    private val mainHandler = Handler(Looper.getMainLooper())

    private var voiceEngine: OfflineVoiceEngine? = null
    private var isVoiceEngineStarted: Boolean = false
    private var weatherTickCounter: Int = 0
    private var lastNotificationSignature: String = ""

    private var sensorManager: SensorManager? = null
    private var lightSensor: Sensor? = null
    private val lightSensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            val lux = event?.values?.firstOrNull() ?: return
            if (SettingsStore.updateAmbientLightLux(lux) &&
                SettingsStore.themeScheduleMode == ThemeScheduleMode.AUTO
            ) {
                SettingsStore.resolveIsNight(this@SmartDriveService)
                syncOverlayState(forceStyleUpdate = true)
                updateOverlayVolumeText()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private var topTickerView: LinearLayout? = null
    private var topTickerTextView: TextView? = null
    private var lastTopTickerStyleKey: String = ""

    private var locationManager: LocationManager? = null
    private var gnssStatusCallback: GnssStatus.Callback? = null
    private var nmeaListener: OnNmeaMessageListener? = null
    private var isGpsTrackingActive: Boolean = false
    private var lastGnssUpdateMs: Long = 0L

    private var overlayRootView: DraggableOverlayContainer? = null
    private var controlsRowView: LinearLayout? = null
    private var dragHandleTextView: TextView? = null
    private var homeButtonView: TextView? = null
    private var volumeTextView: TextView? = null
    private var muteButtonView: ImageButton? = null
    private var lockButtonView: ImageButton? = null
    private var stopButtonView: TextView? = null
    private var drawerCollapseButtonView: TextView? = null
    private var drawerTabArrowTextView: TextView? = null
    private var drawerTabVolumeTextView: TextView? = null
    private var trackTickerTextView: TextView? = null
    private var trackTickerDividerView: View? = null
    private val overlayIconButtons = mutableListOf<ImageButton>()
    private val overlayTextButtons = mutableListOf<TextView>()
    private val spacedControlViews = mutableListOf<View>()
    private var lastOverlayStructureKey: String = ""
    private var lastOverlayStyleKey: String = ""
    private var lastShownTrackTitle: String = ""

    // Состояние выезжающей шторки у края экрана
    private var isEdgeDrawerExpanded: Boolean = true
    private val drawerAutoCollapseRunnable = Runnable {
        if (SettingsStore.overlayEdgeDrawerEnabled && isEdgeDrawerExpanded) {
            setEdgeDrawerExpanded(false, animate = true)
        }
    }

    private var volumeObserver: ContentObserver? = null
    private var dynamicVolumeReceiver: BroadcastReceiver? = null
    private var lastHookSignature: String = ""

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var mediaRecorder: MediaRecorder? = null
    private var activeRecordSurface: Surface? = null
    private var isInspectorVideoActive: Boolean = false
    private val inspectorAutoStopRunnable = Runnable {
        stopInspectorVideoRecording()
    }

    private val systemVolumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == "android.media.VOLUME_CHANGED_ACTION") {
                val streamType = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                if (streamType != -1 && streamType != SettingsStore.learnedAndroidStream) {
                    return
                }
            }
            VolumeController.onExternalVolumeChanged(this@SmartDriveService, intent)
            updateOverlayVolumeText()
        }
    }

    private val screenUnlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_USER_PRESENT || intent?.action == Intent.ACTION_SCREEN_ON) {
                SettingsStore.resolveIsNight(this@SmartDriveService)
                syncOverlayState(forceStyleUpdate = true)
                updateOverlayVolumeText()
                HotspotController.syncHotspotState(this@SmartDriveService)
                HotspotController.evaluateAutoHotspotTriggers(this@SmartDriveService, "SCREEN_ON")
                CarProjectionManager.refreshStatusSummary(this@SmartDriveService)
                CarProjectionManager.evaluateAutoConnect(this@SmartDriveService, triggerSource = "SCREEN_ON")
            }
        }
    }

    private val projectionHardwareReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val devName = runCatching { device?.name }.getOrNull()
                    val devAddr = device?.address
                    if (!HardwareInfo.isHeadUnit() && CarFinderHelper.matchesConfiguredCarDevice(device)) {
                        SettingsStore.isCarConnected = true
                        AppLog.i("BT", "Подключено авто: ${devName ?: devAddr ?: "BT"}")
                        HotspotController.evaluateAutoHotspotTriggers(this@SmartDriveService, "BT_CONNECTED")
                    }
                    CarProjectionManager.refreshStatusSummary(this@SmartDriveService)
                    CarProjectionManager.evaluateAutoConnect(this@SmartDriveService, triggerSource = action)
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val devName = runCatching { device?.name }.getOrNull()
                    val devAddr = device?.address
                    if (!HardwareInfo.isHeadUnit() && CarFinderHelper.matchesConfiguredCarDevice(device)) {
                        val stillConnected = CarFinderHelper.isCarBluetoothActive(this@SmartDriveService)
                        if (!stillConnected) {
                            SettingsStore.isCarConnected = false
                            AppLog.i("BT", "Автомобиль отключён: ${devName ?: devAddr ?: "BT"}")
                            if (SettingsStore.autoParkingSaveEnabled) {
                                CarFinderHelper.saveLastCarLocationOnDisconnect(
                                    this@SmartDriveService,
                                    devName ?: devAddr
                                )
                            }
                            HotspotController.onCarBluetoothDisconnected(this@SmartDriveService)
                        }
                    }
                }
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    if (state == BluetoothAdapter.STATE_OFF && !HardwareInfo.isHeadUnit()) {
                        SettingsStore.isCarConnected = false
                        HotspotController.onCarBluetoothDisconnected(this@SmartDriveService)
                    }
                }
                "android.net.wifi.WIFI_AP_STATE_CHANGED" -> {
                    HotspotController.syncHotspotState(this@SmartDriveService)
                    CarProjectionManager.refreshStatusSummary(this@SmartDriveService)
                    CarProjectionManager.evaluateAutoConnect(this@SmartDriveService, triggerSource = action)
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED,
                UsbManager.ACTION_USB_ACCESSORY_ATTACHED,
                WifiManager.WIFI_STATE_CHANGED_ACTION -> {
                    CarProjectionManager.refreshStatusSummary(this@SmartDriveService)
                    CarProjectionManager.evaluateAutoConnect(this@SmartDriveService, triggerSource = action)
                }
                CarProjectionManager.ACTION_USB_PERMISSION -> {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    val accessory: UsbAccessory? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(UsbManager.EXTRA_ACCESSORY, UsbAccessory::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(UsbManager.EXTRA_ACCESSORY)
                    }
                    if (granted && accessory != null) {
                        val openIntent = Intent(this@SmartDriveService, AndroidAutoFallbackActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            putExtra(UsbManager.EXTRA_ACCESSORY, accessory)
                        }
                        runCatching { startActivity(openIntent) }
                    }
                }
            }
        }
    }

    private val gpsListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            if (!isSystemLocationEnabled()) {
                resetGpsTelemetry()
                return
            }
            val rawSpeedKmh = if (location.hasSpeed()) {
                location.speed * 3.6f
            } else {
                0f
            }
            val calibrationFactor = 1.0f + (SettingsStore.speedCalibrationPercent.coerceIn(-20, 20) / 100f)
            val speedKmh = (rawSpeedKmh * calibrationFactor).roundToInt().coerceAtLeast(0)

            SettingsStore.hasGpsFix = true
            SettingsStore.currentSpeedKmh = speedKmh
            SettingsStore.lastLatitude = location.latitude
            SettingsStore.lastLongitude = location.longitude
            lastGnssUpdateMs = System.currentTimeMillis()

            VolumeController.enforceSpeedLimiter(this@SmartDriveService, speedKmh.toFloat())
            val boost = SettingsStore.calculateTargetBoost(speedKmh.toFloat())
            VolumeController.applyAutoVolumeTick(this@SmartDriveService, boost)
            ProDriveFeaturesManager.onSpeedUpdated(this@SmartDriveService, speedKmh)
            HotspotController.evaluateAutoHotspotTriggers(this@SmartDriveService, "SPEED_GPS")
            ProDriveFeaturesManager.checkWeatherAndIceRisk(
                this@SmartDriveService,
                location.latitude,
                location.longitude
            )
            updateOverlayVolumeText()
        }

        override fun onProviderEnabled(provider: String) {
            AppLog.i("GPS", "Провайдер GPS включён")
        }

        override fun onProviderDisabled(provider: String) {
            if (!isSystemLocationEnabled()) {
                resetGpsTelemetry()
            }
            AppLog.w("GPS", "Провайдер GPS отключён")
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) { }
    }

    private fun isSystemLocationEnabled(): Boolean {
        val lm = (locationManager ?: getSystemService(Context.LOCATION_SERVICE) as? LocationManager)
            ?.also { locationManager = it } ?: return false
        val isLocationModeOn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lm.isLocationEnabled
        } else {
            runCatching {
                Settings.Secure.getInt(contentResolver, Settings.Secure.LOCATION_MODE) != Settings.Secure.LOCATION_MODE_OFF
            }.getOrDefault(true)
        }
        val providerOn = lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        return isLocationModeOn && providerOn
    }

    private fun resetGpsTelemetry() {
        SettingsStore.hasGpsFix = false
        SettingsStore.currentSpeedKmh = 0
        SettingsStore.connectedSatellites = 0
        lastGnssUpdateMs = 0L
    }

    private val uiRefreshRunnable = object : Runnable {
        override fun run() {
            if (!isSystemLocationEnabled()) {
                if (isGpsTrackingActive || SettingsStore.connectedSatellites > 0 || SettingsStore.hasGpsFix) {
                    stopGpsTracking()
                    resetGpsTelemetry()
                }
            } else {
                if (!isGpsTrackingActive) {
                    startGpsTracking()
                }
                if (lastGnssUpdateMs > 0L && System.currentTimeMillis() - lastGnssUpdateMs > 5000L) {
                    SettingsStore.connectedSatellites = 0
                    SettingsStore.hasGpsFix = false
                }
            }

            if (SettingsStore.isProActive && SettingsStore.speedLimiterEnabled) {
                VolumeController.enforceSpeedLimiter(this@SmartDriveService, SettingsStore.currentSpeedKmh.toFloat())
                if (SettingsStore.currentSpeedKmh > 0) {
                    ProDriveFeaturesManager.onSpeedUpdated(this@SmartDriveService, SettingsStore.currentSpeedKmh)
                }
            }

            VolumeController.pollExternalVolume(this@SmartDriveService)
            syncOverlayState(forceStyleUpdate = false)
            updateOverlayVolumeText()
            syncVoiceAssistantState()
            CarProjectionManager.refreshStatusSummary(this@SmartDriveService)
            CarProjectionManager.evaluateAutoConnect(this@SmartDriveService, triggerSource = "SERVICE_TICK")
            if (weatherTickCounter++ % 5 == 0) {
                HotspotController.syncHotspotState(this@SmartDriveService)
                HotspotController.evaluateAutoHotspotTriggers(this@SmartDriveService, "SERVICE_PERIODIC")
                ProDriveFeaturesManager.checkWeatherAndIceRisk(
                    this@SmartDriveService,
                    SettingsStore.lastLatitude,
                    SettingsStore.lastLongitude
                )
            }
            updateNotificationIfNeeded()
            mainHandler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        SettingsStore.load(this)
        LogTransferManager.ensureReceiverStarted(this)
        overlayGuard = OverlayLifecycleGuard(this)
        voiceEngine = OfflineVoiceEngine(applicationContext)

        createNotificationChannel()
        startForegroundCompat()

        VolumeController.applySafeStartImmediate(this)
        registerSystemReceivers()
        reregisterDynamicVolumeHooks()
        startLightSensorMonitoring()
        startGpsTracking()

        if (!HardwareInfo.isHeadUnit()) {
            CarFinderHelper.initBluetoothProxies(this)
            CarFinderHelper.isCarBluetoothActive(this)
            HotspotController.syncHotspotState(this)
            mainHandler.postDelayed({
                HotspotController.evaluateAutoHotspotTriggers(this, "SERVICE_INIT")
            }, 1500L)
        }

        ProDriveFeaturesManager.initTts(this)
        ProDriveFeaturesManager.checkWeatherAndIceRisk(
            this,
            SettingsStore.lastLatitude,
            SettingsStore.lastLongitude
        )
        syncVoiceAssistantState()

        CarProjectionManager.refreshStatusSummary(this)
        mainHandler.postDelayed({
            CarProjectionManager.evaluateAutoConnect(this, triggerSource = "SERVICE_INIT")
        }, 1200L)

        mainHandler.post(uiRefreshRunnable)
        AppLog.i("SERVICE", "SmartDriveService запущен")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_VOL_UP -> {
                VolumeController.stepVolume(this, +1, showUi = true)
                updateOverlayVolumeText()
                updateNotificationIfNeeded()
            }
            ACTION_VOL_DOWN -> {
                VolumeController.stepVolume(this, -1, showUi = true)
                updateOverlayVolumeText()
                updateNotificationIfNeeded()
            }
            ACTION_TOGGLE_MUTE -> {
                VolumeController.toggleMute(this)
                updateOverlayVolumeText()
                updateNotificationIfNeeded()
            }
            ACTION_REFRESH_UI -> {
                startForegroundCompat()
                SettingsStore.resolveIsNight(this)
                reregisterDynamicVolumeHooks()
                ProDriveFeaturesManager.resetSpeedLimiterAlertState()
                if (!isSystemLocationEnabled()) {
                    stopGpsTracking()
                    resetGpsTelemetry()
                } else if (!isGpsTrackingActive) {
                    startGpsTracking()
                }
                if (!HardwareInfo.isHeadUnit()) {
                    CarFinderHelper.isCarBluetoothActive(this)
                    HotspotController.syncHotspotState(this)
                    HotspotController.evaluateAutoHotspotTriggers(this, "ACTION_REFRESH_UI")
                }
                if (SettingsStore.overlayEdgeDrawerEnabled) {
                    isEdgeDrawerExpanded = true
                    scheduleDrawerAutoCollapse()
                }
                syncOverlayState(forceStyleUpdate = true)
                updateOverlayVolumeText()
                syncVoiceAssistantState()
                CarProjectionManager.refreshStatusSummary(this)
                CarProjectionManager.evaluateAutoConnect(this, triggerSource = "ACTION_REFRESH_UI")
            }
            ACTION_RELOAD_VOICE -> {
                if (SettingsStore.voiceAssistantEnabled && isVoiceEngineStarted) {
                    voiceEngine?.forceResetAfterStuck()
                    SettingsStore.voiceEngineStatus = AppStrings.tr(
                        "Микрофон активен — жду «${SettingsStore.voiceWakeWord}»",
                        "Mic active — waiting for \"${SettingsStore.voiceWakeWord}\""
                    )
                } else {
                    stopVoiceEngineInternal()
                    syncVoiceAssistantState()
                }
            }
            ACTION_START_INSPECTOR_RECORD -> {
                val reason = intent.getStringExtra("reason") ?: "Голосовой триггер"
                startInspectorVideoRecording(reason)
            }
            ACTION_STOP_INSPECTOR_RECORD -> {
                stopInspectorVideoRecording()
            }
            ACTION_CONNECT_ANDROID_AUTO -> {
                CarProjectionManager.connectAndroidAuto(this, isAuto = false)
            }
            ACTION_CONNECT_CARPLAY -> {
                CarProjectionManager.connectCarPlay(this, isAuto = false)
            }
            ACTION_CONNECT_IPHONE_MIRROR -> {
                CarProjectionManager.connectIphoneMirror(this, isAuto = false)
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        if (activeInstance === this) {
            activeInstance = null
        }
        LogTransferManager.stopReceiver()
        mainHandler.removeCallbacks(uiRefreshRunnable)
        mainHandler.removeCallbacks(inspectorAutoStopRunnable)
        mainHandler.removeCallbacks(drawerAutoCollapseRunnable)
        stopInspectorVideoRecording()
        stopVoiceEngineInternal()
        stopLightSensorMonitoring()
        ProDriveFeaturesManager.shutdown()
        clearOverlayReferences()
        overlayGuard.removeSafely()
        removeTopTickerOverlaySafely()
        stopGpsTracking()
        resetGpsTelemetry()
        runCatching { unregisterReceiver(systemVolumeReceiver) }
        runCatching { unregisterReceiver(screenUnlockReceiver) }
        runCatching { unregisterReceiver(projectionHardwareReceiver) }
        dynamicVolumeReceiver?.let { runCatching { unregisterReceiver(it) } }
        volumeObserver?.let { runCatching { contentResolver.unregisterContentObserver(it) } }
        AppLog.i("SERVICE", "SmartDriveService остановлен")
    }

    /**
     * Подписывается на динамически найденные в ходе авто-скана системные ключи и Broadcast-события ГУ.
     */
    fun reregisterDynamicVolumeHooks() {
        val sig = "${SettingsStore.learnedFeedbackType}_${SettingsStore.learnedFeedbackKey}_${VolumeController.discoveredBroadcastAction}"
        if (sig == lastHookSignature) return
        lastHookSignature = sig

        volumeObserver?.let { runCatching { contentResolver.unregisterContentObserver(it) } }
        val observer = object : ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean) {
                VolumeController.onExternalVolumeChanged(this@SmartDriveService)
                updateOverlayVolumeText()
            }
        }
        volumeObserver = observer

        val sysKeys = mutableSetOf(
            "volume_music",
            "volume_music_speaker",
            "persist.fyt.volume",
            "sys.fyt.volume",
            "fyt_volume_music",
            "syu_volume_music",
            "dudu_volume_music"
        )
        if (SettingsStore.learnedFeedbackType == VolumeController.FEEDBACK_SETTINGS_SYS && SettingsStore.learnedFeedbackKey.isNotEmpty()) {
            sysKeys.add(SettingsStore.learnedFeedbackKey)
        }
        sysKeys.forEach { key ->
            runCatching {
                contentResolver.registerContentObserver(Settings.System.getUriFor(key), false, observer)
            }
        }
        if (SettingsStore.learnedFeedbackType == VolumeController.FEEDBACK_SETTINGS_GLOBAL && SettingsStore.learnedFeedbackKey.isNotEmpty()) {
            runCatching {
                contentResolver.registerContentObserver(Settings.Global.getUriFor(SettingsStore.learnedFeedbackKey), false, observer)
            }
        }
        if (SettingsStore.learnedFeedbackType == VolumeController.FEEDBACK_SETTINGS_SECURE && SettingsStore.learnedFeedbackKey.isNotEmpty()) {
            runCatching {
                contentResolver.registerContentObserver(Settings.Secure.getUriFor(SettingsStore.learnedFeedbackKey), false, observer)
            }
        }

        dynamicVolumeReceiver?.let { runCatching { unregisterReceiver(it) } }
        val actions = mutableSetOf(
            "com.fyt.systemui.action.VOLUME_CHANGED",
            "com.syu.ms.action.VOLUME_CHANGED",
            "com.syu.ms.VOLUME_CHANGED",
            "com.dudu.action.VOLUME_CHANGED",
            "com.android.systemui.volume.VOLUME_CHANGED"
        )
        if (SettingsStore.learnedFeedbackType == VolumeController.FEEDBACK_BROADCAST && SettingsStore.learnedFeedbackKey.isNotEmpty()) {
            actions.add(SettingsStore.learnedFeedbackKey)
        }
        if (VolumeController.discoveredBroadcastAction.isNotEmpty()) {
            actions.add(VolumeController.discoveredBroadcastAction)
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                VolumeController.onExternalVolumeChanged(this@SmartDriveService, intent)
                updateOverlayVolumeText()
            }
        }
        dynamicVolumeReceiver = receiver
        val filter = IntentFilter().apply {
            actions.forEach { addAction(it) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
    }

    private fun startLightSensorMonitoring() {
        val sm = getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        sensorManager = sm
        val sensor = sm.getDefaultSensor(Sensor.TYPE_LIGHT) ?: return
        lightSensor = sensor
        runCatching {
            sm.registerListener(lightSensorListener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    private fun stopLightSensorMonitoring() {
        runCatching { sensorManager?.unregisterListener(lightSensorListener) }
        lightSensor = null
        sensorManager = null
    }

    private fun clearOverlayReferences() {
        overlayRootView = null
        controlsRowView = null
        dragHandleTextView = null
        homeButtonView = null
        volumeTextView = null
        muteButtonView = null
        lockButtonView = null
        stopButtonView = null
        drawerCollapseButtonView = null
        drawerTabArrowTextView = null
        drawerTabVolumeTextView = null
        trackTickerTextView = null
        trackTickerDividerView = null
        overlayIconButtons.clear()
        overlayTextButtons.clear()
        spacedControlViews.clear()
        lastShownTrackTitle = ""
    }

    private fun effectiveDrawerAnchor(): SnapAnchor {
        return SettingsStore.overlaySnapAnchor ?: SnapAnchor.RIGHT
    }

    private fun setEdgeDrawerExpanded(expanded: Boolean, animate: Boolean = true) {
        if (isEdgeDrawerExpanded == expanded) {
            if (expanded) scheduleDrawerAutoCollapse()
            return
        }
        isEdgeDrawerExpanded = expanded
        if (expanded) {
            scheduleDrawerAutoCollapse()
        } else {
            mainHandler.removeCallbacks(drawerAutoCollapseRunnable)
        }
        syncOverlayState(forceStyleUpdate = true)
        if (animate) {
            overlayRootView?.let { v ->
                val anchor = effectiveDrawerAnchor()
                val shiftPx = dp(24).toFloat()
                v.alpha = 0.72f
                when (anchor) {
                    SnapAnchor.LEFT -> v.translationX = -shiftPx
                    SnapAnchor.RIGHT -> v.translationX = shiftPx
                    SnapAnchor.TOP -> v.translationY = -shiftPx
                    SnapAnchor.BOTTOM -> v.translationY = shiftPx
                }
                v.animate()
                    .translationX(0f)
                    .translationY(0f)
                    .alpha(1f)
                    .setDuration(190L)
                    .start()
            }
        }
    }

    private fun scheduleDrawerAutoCollapse() {
        mainHandler.removeCallbacks(drawerAutoCollapseRunnable)
        if (!SettingsStore.overlayEdgeDrawerEnabled || !isEdgeDrawerExpanded) return
        val delayMs = SettingsStore.overlayAutoHideSeconds.coerceIn(2, 30) * 1000L
        mainHandler.postDelayed(drawerAutoCollapseRunnable, delayMs)
    }

    private fun startVoiceEngineInternal() {
        val engine = voiceEngine ?: OfflineVoiceEngine(applicationContext).also { voiceEngine = it }
        engine.start()
        isVoiceEngineStarted = true
    }

    private fun stopVoiceEngineInternal() {
        voiceEngine?.stop()
        isVoiceEngineStarted = false
    }

    private fun isExternalVoiceBusy(): Boolean {
        if (VoiceSessionBridge.isBusy) return true
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        val mode = am.mode
        return mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION ||
            mode == AudioManager.MODE_RINGTONE
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var fgsType = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK

            val hasLocation = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (hasLocation) {
                fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            }

            if (SettingsStore.voiceAssistantEnabled &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            ) {
                fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }

            if ((isInspectorVideoActive || SettingsStore.isInspectorRecordingNow) &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            ) {
                fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            }

            try {
                startForeground(NOTIF_ID, notification, fgsType)
            } catch (e: Exception) {
                AppLog.w("SERVICE", "Откат FGS-типа на mediaPlayback: ${e.message}")
                runCatching {
                    startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                }
            }
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun registerSystemReceivers() {
        val volFilter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(systemVolumeReceiver, volFilter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(systemVolumeReceiver, volFilter)
        }

        val screenFilter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenUnlockReceiver, screenFilter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(screenUnlockReceiver, screenFilter)
        }

        val projectionFilter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_ACCESSORY_ATTACHED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction("android.net.wifi.WIFI_AP_STATE_CHANGED")
            addAction(CarProjectionManager.ACTION_USB_PERMISSION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(projectionHardwareReceiver, projectionFilter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(projectionHardwareReceiver, projectionFilter)
        }
    }

    private fun startGpsTracking() {
        val fineGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fineGranted && !coarseGranted) {
            resetGpsTelemetry()
            return
        }
        if (!isSystemLocationEnabled()) {
            resetGpsTelemetry()
            return
        }
        if (isGpsTrackingActive) return

        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            locationManager = lm

            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, gpsListener)
            }
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2500L, 5.0f, gpsListener)
            }
            if (lm.isProviderEnabled(LocationManager.PASSIVE_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.PASSIVE_PROVIDER, 1000L, 0f, gpsListener)
            }

            if (fineGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val callback = object : GnssStatus.Callback() {
                    override fun onSatelliteStatusChanged(status: GnssStatus) {
                        if (!isSystemLocationEnabled()) {
                            resetGpsTelemetry()
                            return
                        }
                        lastGnssUpdateMs = System.currentTimeMillis()
                        val totalVisible = status.satelliteCount
                        var usedInFix = 0
                        for (i in 0 until totalVisible) {
                            if (status.usedInFix(i)) usedInFix++
                        }
                        val displayCount = if (usedInFix > 0) usedInFix else totalVisible
                        SettingsStore.connectedSatellites = displayCount
                        SettingsStore.hasGpsFix = usedInFix > 0
                    }

                    override fun onStopped() {
                        resetGpsTelemetry()
                    }
                }
                gnssStatusCallback = callback
                lm.registerGnssStatusCallback(callback, mainHandler)

                val nmea = OnNmeaMessageListener { message, _ ->
                    if (!isSystemLocationEnabled()) {
                        resetGpsTelemetry()
                        return@OnNmeaMessageListener
                    }
                    if (message.startsWith("\$GPGSV") || message.startsWith("\$GNGSV")) {
                        lastGnssUpdateMs = System.currentTimeMillis()
                        if (SettingsStore.connectedSatellites == 0) {
                            val parts = message.split(",")
                            val inView = parts.getOrNull(3)?.toIntOrNull()
                            if (inView != null && inView > 0) {
                                SettingsStore.connectedSatellites = inView
                            }
                        }
                    }
                }
                nmeaListener = nmea
                lm.addNmeaListener(nmea, mainHandler)
            }

            if (SettingsStore.lastLatitude == null || SettingsStore.lastLongitude == null) {
                val lastLoc = listOf(
                    LocationManager.GPS_PROVIDER,
                    LocationManager.NETWORK_PROVIDER,
                    LocationManager.PASSIVE_PROVIDER
                ).firstNotNullOfOrNull { provider ->
                    runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
                }
                if (lastLoc != null) {
                    SettingsStore.lastLatitude = lastLoc.latitude
                    SettingsStore.lastLongitude = lastLoc.longitude
                }
            }
            isGpsTrackingActive = true
            lastGnssUpdateMs = System.currentTimeMillis()
            AppLog.i("GPS", "Мониторинг GPS и GNSS-спутников запущен")
        } catch (e: Exception) {
            AppLog.e("GPS", "Ошибка запуска GPS: ${e.message}")
        }
    }

    private fun stopGpsTracking() {
        runCatching { locationManager?.removeUpdates(gpsListener) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            gnssStatusCallback?.let { runCatching { locationManager?.unregisterGnssStatusCallback(it) } }
            nmeaListener?.let { runCatching { locationManager?.removeNmeaListener(it) } }
        }
        gnssStatusCallback = null
        nmeaListener = null
        isGpsTrackingActive = false
    }

    private fun syncVoiceAssistantState() {
        val shouldListen = SettingsStore.voiceAssistantEnabled &&
            !isInspectorVideoActive &&
            !SettingsStore.isInspectorRecordingNow &&
            !isExternalVoiceBusy() &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        if (shouldListen) {
            if (!isVoiceEngineStarted) {
                startForegroundCompat()
                startVoiceEngineInternal()
            }
        } else {
            if (isVoiceEngineStarted) {
                stopVoiceEngineInternal()
            }
        }
    }

    private fun buildOverlayStyleKey(isNight: Boolean): String {
        return "${isNight}_${SettingsStore.overlayScale}_${SettingsStore.overlayIconSizeDp}_" +
            "${SettingsStore.overlayButtonSpacingDp}_${SettingsStore.overlayAlpha}_" +
            "${SettingsStore.overlayLocked}_${SettingsStore.overlaySnapAnchor?.name}_" +
            "${SettingsStore.overlayEdgeDrawerEnabled}_${isEdgeDrawerExpanded}_" +
            "${SettingsStore.overlayX}_${SettingsStore.overlayY}"
    }

    private fun syncOverlayState(forceStyleUpdate: Boolean = false) {
        val isNight = SettingsStore.resolveIsNight(this)
        val isPlaying = MediaControlManager.isAnyMusicPlaying(this) || SettingsStore.isTrackPlaying
        if (!SettingsStore.isOverlayVisible || !Settings.canDrawOverlays(this)) {
            clearOverlayReferences()
            overlayGuard.removeSafely()
            removeTopTickerOverlaySafely()
            lastOverlayStructureKey = ""
            lastOverlayStyleKey = ""
            mainHandler.removeCallbacks(drawerAutoCollapseRunnable)
            return
        }

        val drawerEnabled = SettingsStore.overlayEdgeDrawerEnabled
        if (!drawerEnabled) {
            isEdgeDrawerExpanded = true
            mainHandler.removeCallbacks(drawerAutoCollapseRunnable)
        }
        val activeSnap = if (drawerEnabled) effectiveDrawerAnchor() else SettingsStore.overlaySnapAnchor
        val isCollapsedTab = drawerEnabled && !isEdgeDrawerExpanded

        val hasTicker = !isCollapsedTab &&
            SettingsStore.overlayOrientation == OverlayOrientation.HORIZONTAL &&
            SettingsStore.showTrackTicker &&
            isPlaying &&
            SettingsStore.currentTrackTitle.isNotBlank()

        val structureKey = "${SettingsStore.overlayOrientation.name}_${isPlaying}_${hasTicker}_" +
            "${SettingsStore.appLanguage}_${drawerEnabled}_${isCollapsedTab}_${activeSnap?.name}"
        val styleKey = buildOverlayStyleKey(isNight)

        if (structureKey != lastOverlayStructureKey || !overlayGuard.isShowing) {
            lastOverlayStructureKey = structureKey
            lastOverlayStyleKey = styleKey
            overlayGuard.showOrUpdate(
                viewFactory = {
                    if (isCollapsedTab) {
                        buildCollapsedDrawerTabView(isNight, activeSnap ?: SnapAnchor.RIGHT)
                    } else {
                        buildFloatingOverlayView(isNight, isPlaying)
                    }
                },
                x = SettingsStore.overlayX,
                y = SettingsStore.overlayY,
                snapAnchor = activeSnap,
                forceRecreate = true
            )
            updateOverlayVolumeText()
            if (drawerEnabled && isEdgeDrawerExpanded) {
                scheduleDrawerAutoCollapse()
            }
        } else if (forceStyleUpdate || styleKey != lastOverlayStyleKey) {
            lastOverlayStyleKey = styleKey
            if (!isCollapsedTab) {
                applyLiveOverlayStyling(isNight)
            }
            val updated = overlayGuard.requestRelayout(
                x = SettingsStore.overlayX,
                y = SettingsStore.overlayY,
                snapAnchor = activeSnap
            )
            SettingsStore.overlayX = updated.first
            SettingsStore.overlayY = updated.second
        }

        syncTopTickerOverlayState(isNight, isPlaying, forceStyleUpdate)
    }

    private fun computeHorizontalTickerWidthPx(scale: Float): Int {
        val btnSize = dp(SettingsStore.overlayIconSizeDp * scale)
        val spacing = dp(SettingsStore.overlayButtonSpacingDp * scale)
        val approxRowWidth = (btnSize * 8) + (spacing * 7)
        val screenMax = (resources.displayMetrics.widthPixels * 0.72f).roundToInt()
        return approxRowWidth.coerceIn(dp(200 * scale), screenMax.coerceAtLeast(dp(220)))
    }

    /**
     * Компактный язычок выезжающей шторки у выбранного края экрана.
     * Открывается по нажатию или свайпу от края; за язычок можно также двигать вдоль края экрана.
     */
    private fun buildCollapsedDrawerTabView(isNight: Boolean, anchor: SnapAnchor): View {
        clearOverlayReferences()
        val scale = SettingsStore.overlayScale.coerceIn(0.6f, 2.5f)
        val alphaInt = (SettingsStore.overlayAlpha * 255).roundToInt().coerceIn(95, 255)
        val isSideEdge = anchor == SnapAnchor.LEFT || anchor == SnapAnchor.RIGHT

        val fgColor = if (SettingsStore.isMuted) Color.parseColor("#EF4444")
        else if (isNight) Color.WHITE else Color.parseColor("#0F172A")
        val accentColor = Color.parseColor(if (isNight) "#38BDF8" else "#2563EB")

        val tabContainer = DraggableOverlayContainer(this).apply {
            orientation = if (isSideEdge) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            val padH = dp((if (isSideEdge) 9f else 14f) * scale)
            val padV = dp((if (isSideEdge) 14f else 8f) * scale)
            setPadding(padH, padV, padH, padV)

            val r = dp(18 * scale).toFloat()
            val radii = when (anchor) {
                SnapAnchor.LEFT -> floatArrayOf(dp(6 * scale).toFloat(), dp(6 * scale).toFloat(), r, r, r, r, dp(6 * scale).toFloat(), dp(6 * scale).toFloat())
                SnapAnchor.RIGHT -> floatArrayOf(r, r, dp(6 * scale).toFloat(), dp(6 * scale).toFloat(), dp(6 * scale).toFloat(), dp(6 * scale).toFloat(), r, r)
                SnapAnchor.TOP -> floatArrayOf(dp(6 * scale).toFloat(), dp(6 * scale).toFloat(), dp(6 * scale).toFloat(), dp(6 * scale).toFloat(), r, r, r, r)
                SnapAnchor.BOTTOM -> floatArrayOf(r, r, r, r, dp(6 * scale).toFloat(), dp(6 * scale).toFloat(), dp(6 * scale).toFloat(), dp(6 * scale).toFloat())
            }
            background = GradientDrawable().apply {
                if (isNight) {
                    setColor(Color.argb(alphaInt, 15, 23, 42))
                    setStroke(dp(1.4f), Color.argb(200, 56, 189, 248))
                } else {
                    setColor(Color.argb(alphaInt, 248, 250, 252))
                    setStroke(dp(1.4f), Color.argb(210, 37, 99, 235))
                }
                cornerRadii = radii
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                elevation = dp(10).toFloat()
            }
            setOnClickListener {
                setEdgeDrawerExpanded(true, animate = true)
            }
        }
        overlayRootView = tabContainer

        val arrowSymbol = when (anchor) {
            SnapAnchor.LEFT -> "›"
            SnapAnchor.RIGHT -> "‹"
            SnapAnchor.TOP -> "⌄"
            SnapAnchor.BOTTOM -> "⌃"
        }

        val arrowTv = TextView(this).apply {
            text = arrowSymbol
            setTextColor(accentColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f * scale)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
        drawerTabArrowTextView = arrowTv

        val vol = VolumeController.getDisplayVolume(this)
        val volTv = TextView(this).apply {
            text = if (SettingsStore.isMuted) "🔇" else "$vol"
            setTextColor(fgColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f * scale)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                if (isSideEdge) topMargin = dp(4 * scale) else marginStart = dp(6 * scale)
            }
        }
        drawerTabVolumeTextView = volTv

        if (anchor == SnapAnchor.LEFT || anchor == SnapAnchor.TOP) {
            tabContainer.addView(volTv)
            tabContainer.addView(arrowTv)
        } else {
            tabContainer.addView(arrowTv)
            tabContainer.addView(volTv)
        }

        return tabContainer
    }

    private fun applyLiveOverlayStyling(isNight: Boolean) {
        val root = overlayRootView ?: return
        val isHoriz = SettingsStore.overlayOrientation == OverlayOrientation.HORIZONTAL
        val scale = SettingsStore.overlayScale.coerceIn(0.6f, 2.5f)
        val spacing = dp(SettingsStore.overlayButtonSpacingDp * scale)
        val alphaInt = (SettingsStore.overlayAlpha * 255).roundToInt().coerceIn(64, 255)
        val btnSize = dp(SettingsStore.overlayIconSizeDp * scale)

        val fgNormal = if (isNight) Color.WHITE else Color.parseColor("#0F172A")
        val fgMuted = if (isNight) Color.parseColor("#94A3B8") else Color.parseColor("#475569")
        val accentColor = Color.parseColor(if (isNight) "#38BDF8" else "#2563EB")
        val btnBgColor = if (isNight) Color.argb(45, 255, 255, 255) else Color.argb(30, 15, 23, 42)

        val padH = dp(12 * scale)
        val padV = dp(10 * scale)
        root.setPadding(padH, padV, padH, padV)
        root.background = GradientDrawable().apply {
            if (isNight) {
                setColor(Color.argb(alphaInt, 15, 23, 42))
                setStroke(
                    dp(1.2f),
                    if (SettingsStore.overlayLocked) Color.argb(180, 245, 158, 11)
                    else Color.argb(150, 56, 189, 248)
                )
            } else {
                setColor(Color.argb(alphaInt, 248, 250, 252))
                setStroke(
                    dp(1.2f),
                    if (SettingsStore.overlayLocked) Color.argb(190, 217, 119, 6)
                    else Color.argb(170, 37, 99, 235)
                )
            }
            cornerRadius = dp(20 * scale).toFloat()
        }

        dragHandleTextView?.apply {
            setTextColor(if (SettingsStore.overlayLocked) Color.parseColor("#D97706") else fgMuted)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * scale)
            background = GradientDrawable().apply {
                setColor(if (isNight) Color.argb(28, 255, 255, 255) else Color.argb(18, 15, 23, 42))
                cornerRadius = dp(10 * scale).toFloat()
            }
            val w = if (isHoriz) dp(24 * scale) else btnSize
            val h = if (isHoriz) btnSize else dp(22 * scale)
            (layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                lp.width = w
                lp.height = h
                layoutParams = lp
            }
        }

        overlayIconButtons.forEachIndexed { index, btn ->
            val pad = (btnSize * 0.24f).roundToInt()
            btn.setPadding(pad, pad, pad, pad)
            btn.background = GradientDrawable().apply {
                setColor(btnBgColor)
                cornerRadius = (btnSize / 2f)
            }
            when (btn) {
                muteButtonView -> btn.setColorFilter(
                    if (SettingsStore.isMuted) Color.parseColor("#EF4444") else fgNormal
                )
                lockButtonView -> {
                    btn.setImageResource(
                        if (SettingsStore.overlayLocked) R.drawable.ic_ov_pin_locked else R.drawable.ic_ov_pin_unlocked
                    )
                    btn.setColorFilter(
                        if (SettingsStore.overlayLocked) Color.parseColor("#D97706") else fgMuted
                    )
                }
                else -> btn.setColorFilter(if (index == 0) accentColor else fgNormal)
            }
            (btn.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                lp.width = btnSize
                lp.height = btnSize
                btn.layoutParams = lp
            }
        }

        overlayTextButtons.forEach { btn ->
            val isSpecialAccent = btn === homeButtonView || btn === drawerCollapseButtonView
            btn.setTextColor(if (isSpecialAccent) accentColor else fgNormal)
            btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, (SettingsStore.overlayIconSizeDp * 0.56f) * scale)
            btn.background = GradientDrawable().apply {
                setColor(btnBgColor)
                cornerRadius = (btnSize / 2f)
            }
            (btn.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                lp.width = btnSize
                lp.height = btnSize
                btn.layoutParams = lp
            }
        }

        stopButtonView?.apply {
            setTextColor(fgNormal)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, (SettingsStore.overlayIconSizeDp * 0.42f) * scale)
            background = GradientDrawable().apply {
                setColor(btnBgColor)
                cornerRadius = (btnSize / 2f)
            }
            (layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                lp.width = btnSize
                lp.height = btnSize
                if (isHoriz) lp.marginEnd = spacing else lp.bottomMargin = spacing
                layoutParams = lp
            }
        }

        spacedControlViews.forEach { v ->
            (v.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                if (isHoriz) {
                    lp.marginEnd = spacing
                    lp.bottomMargin = 0
                } else {
                    lp.bottomMargin = spacing
                    lp.marginEnd = 0
                }
                v.layoutParams = lp
            }
        }

        volumeTextView?.apply {
            setTextColor(if (SettingsStore.isMuted) Color.parseColor("#EF4444") else fgNormal)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f * scale)
            minWidth = dp(34 * scale)
            (layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                if (isHoriz) {
                    lp.marginStart = spacing / 2
                    lp.marginEnd = spacing / 2
                    lp.topMargin = 0
                    lp.bottomMargin = 0
                } else {
                    lp.topMargin = spacing / 2
                    lp.bottomMargin = spacing / 2
                    lp.marginStart = 0
                    lp.marginEnd = 0
                }
                layoutParams = lp
            }
        }

        val tickerW = computeHorizontalTickerWidthPx(scale)

        trackTickerDividerView?.apply {
            setBackgroundColor(if (isNight) Color.argb(65, 56, 189, 248) else Color.argb(60, 37, 99, 235))
            (layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                lp.width = tickerW
                lp.topMargin = dp(6 * scale)
                lp.bottomMargin = dp(5 * scale)
                layoutParams = lp
            }
        }

        trackTickerTextView?.apply {
            setTextColor(if (isNight) Color.parseColor("#BAE6FD") else Color.parseColor("#1E3A8A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f * scale)
            (layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                lp.width = tickerW
                layoutParams = lp
            }
            isSelected = true
        }
    }

    private fun syncTopTickerOverlayState(
        isNight: Boolean = SettingsStore.resolveIsNight(this),
        isPlaying: Boolean = MediaControlManager.isAnyMusicPlaying(this) || SettingsStore.isTrackPlaying,
        forceStyleUpdate: Boolean = false
    ) {
        val trackTitle = SettingsStore.currentTrackTitle.trim()
        val showSeparateTopTicker = SettingsStore.isOverlayVisible &&
            Settings.canDrawOverlays(this) &&
            SettingsStore.overlayOrientation == OverlayOrientation.VERTICAL &&
            SettingsStore.showTrackTicker &&
            isPlaying &&
            trackTitle.isNotBlank()

        if (!showSeparateTopTicker) {
            removeTopTickerOverlaySafely()
            return
        }

        val topStyleKey = "${isNight}_${SettingsStore.overlayScale}_${SettingsStore.overlayAlpha}"
        val existingContainer = topTickerView

        if (existingContainer == null || existingContainer.windowToken == null) {
            lastTopTickerStyleKey = topStyleKey
            removeTopTickerOverlaySafely()
            attachTopTickerOverlay(isNight)
        } else if (forceStyleUpdate || topStyleKey != lastTopTickerStyleKey) {
            lastTopTickerStyleKey = topStyleKey
            applyLiveTopTickerStyling(isNight)
        }

        val formatted = "♪  $trackTitle"
        val tv = topTickerTextView ?: return
        if (tv.text?.toString() != formatted) {
            tv.text = formatted
            tv.isSelected = false
            tv.post { tv.isSelected = true }
        } else if (!tv.isSelected) {
            tv.isSelected = true
        }
    }

    private fun applyLiveTopTickerStyling(isNight: Boolean) {
        val container = topTickerView ?: return
        val tickerTv = topTickerTextView ?: return
        val scale = SettingsStore.overlayScale.coerceIn(0.6f, 2.5f)
        val alphaInt = (SettingsStore.overlayAlpha * 255).roundToInt().coerceIn(64, 255)
        val fixedW = (resources.displayMetrics.widthPixels * 0.56f).roundToInt().coerceAtLeast(dp(200))

        val padH = dp(14 * scale)
        val padV = dp(7 * scale)
        container.setPadding(padH, padV, padH, padV)
        container.background = GradientDrawable().apply {
            if (isNight) {
                setColor(Color.argb(alphaInt, 15, 23, 42))
                setStroke(dp(1.2f), Color.argb(175, 56, 189, 248))
            } else {
                setColor(Color.argb(alphaInt, 248, 250, 252))
                setStroke(dp(1.2f), Color.argb(190, 37, 99, 235))
            }
            cornerRadius = dp(14 * scale).toFloat()
        }

        tickerTv.setTextColor(if (isNight) Color.parseColor("#E0F2FE") else Color.parseColor("#0F172A"))
        tickerTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f * scale)
        (tickerTv.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            lp.width = fixedW
            tickerTv.layoutParams = lp
        }
        tickerTv.isSelected = true

        if (container.windowToken != null) {
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            runCatching { wm.updateViewLayout(container, container.layoutParams) }
        }
    }

    private fun attachTopTickerOverlay(isNight: Boolean) {
        removeTopTickerOverlaySafely()

        val scale = SettingsStore.overlayScale.coerceIn(0.6f, 2.5f)
        val alphaInt = (SettingsStore.overlayAlpha * 255).roundToInt().coerceIn(64, 255)
        val fixedW = (resources.displayMetrics.widthPixels * 0.56f).roundToInt().coerceAtLeast(dp(200))
        val windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val padH = dp(14 * scale)
            val padV = dp(7 * scale)
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                if (isNight) {
                    setColor(Color.argb(alphaInt, 15, 23, 42))
                    setStroke(dp(1.2f), Color.argb(175, 56, 189, 248))
                } else {
                    setColor(Color.argb(alphaInt, 248, 250, 252))
                    setStroke(dp(1.2f), Color.argb(190, 37, 99, 235))
                }
                cornerRadius = dp(14 * scale).toFloat()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                elevation = dp(8).toFloat()
            }
        }

        val tickerTv = TextView(this).apply {
            setTextColor(if (isNight) Color.parseColor("#E0F2FE") else Color.parseColor("#0F172A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f * scale)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.MARQUEE
            marqueeRepeatLimit = -1
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(14))
            isSelected = true
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                fixedW,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        container.addView(tickerTv)

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = dp(10)
        }

        try {
            windowManager.addView(container, params)
            topTickerView = container
            topTickerTextView = tickerTv
        } catch (e: Exception) {
            AppLog.w("OVERLAY", "Не удалось создать верхнюю бегущую строку: ${e.message}")
            topTickerView = null
            topTickerTextView = null
        }
    }

    private fun removeTopTickerOverlaySafely() {
        val view = topTickerView
        topTickerView = null
        topTickerTextView = null
        lastTopTickerStyleKey = ""
        if (view != null) {
            try {
                val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
                wm.removeViewImmediate(view)
            } catch (_: Exception) {
                runCatching {
                    val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
                    wm.removeView(view)
                }
            }
        }
    }

    private inner class DraggableOverlayContainer(context: Context) : LinearLayout(context) {
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        private var initialX = 0
        private var initialY = 0
        private var initialTouchX = 0f
        private var initialTouchY = 0f
        private var isDragging = false

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            if (SettingsStore.overlayEdgeDrawerEnabled && isEdgeDrawerExpanded) {
                scheduleDrawerAutoCollapse()
            }
            return super.dispatchTouchEvent(ev)
        }

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = SettingsStore.overlayX
                    initialY = SettingsStore.overlayY
                    initialTouchX = ev.rawX
                    initialTouchY = ev.rawY
                    isDragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - initialTouchX).roundToInt()
                    val dy = (ev.rawY - initialTouchY).roundToInt()
                    if (!isDragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        // Жест свайпа для открытия/закрытия выезжающей шторки от края экрана
                        if (SettingsStore.overlayEdgeDrawerEnabled) {
                            val anchor = effectiveDrawerAnchor()
                            val swipeThreshold = touchSlop * 2
                            val shouldOpen = when (anchor) {
                                SnapAnchor.LEFT -> dx > swipeThreshold
                                SnapAnchor.RIGHT -> dx < -swipeThreshold
                                SnapAnchor.TOP -> dy > swipeThreshold
                                SnapAnchor.BOTTOM -> dy < -swipeThreshold
                            }
                            val shouldClose = when (anchor) {
                                SnapAnchor.LEFT -> dx < -swipeThreshold
                                SnapAnchor.RIGHT -> dx > swipeThreshold
                                SnapAnchor.TOP -> dy < -swipeThreshold
                                SnapAnchor.BOTTOM -> dy > swipeThreshold
                            }
                            if (!isEdgeDrawerExpanded && shouldOpen) {
                                setEdgeDrawerExpanded(true, animate = true)
                                return true
                            }
                            if (isEdgeDrawerExpanded && shouldClose) {
                                setEdgeDrawerExpanded(false, animate = true)
                                return true
                            }
                        }

                        if (!SettingsStore.overlayLocked) {
                            isDragging = true
                            return true
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isDragging = false
                }
            }
            return false
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = SettingsStore.overlayX
                    initialY = SettingsStore.overlayY
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (SettingsStore.overlayLocked) return false
                    val dx = (event.rawX - initialTouchX).roundToInt()
                    val dy = (event.rawY - initialTouchY).roundToInt()
                    if (!isDragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        isDragging = true
                    }
                    if (isDragging) {
                        val activeSnap = if (SettingsStore.overlayEdgeDrawerEnabled) {
                            effectiveDrawerAnchor()
                        } else {
                            SettingsStore.overlaySnapAnchor
                        }
                        val updated = overlayGuard.updatePosition(
                            initialX + dx,
                            initialY + dy,
                            activeSnap
                        )
                        SettingsStore.overlayX = updated.first
                        SettingsStore.overlayY = updated.second
                        return true
                    }
                    return false
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (isDragging) {
                        SettingsStore.save(this@SmartDriveService)
                        isDragging = false
                        return true
                    }
                    if (SettingsStore.overlayEdgeDrawerEnabled && !isEdgeDrawerExpanded) {
                        setEdgeDrawerExpanded(true, animate = true)
                        return true
                    }
                    isDragging = false
                    return false
                }
            }
            return super.onTouchEvent(event)
        }
    }

    private fun buildFloatingOverlayView(isNight: Boolean, isPlaying: Boolean): View {
        clearOverlayReferences()

        val isHoriz = SettingsStore.overlayOrientation == OverlayOrientation.HORIZONTAL
        val scale = SettingsStore.overlayScale.coerceIn(0.6f, 2.5f)
        val spacing = dp(SettingsStore.overlayButtonSpacingDp * scale)
        val alphaInt = (SettingsStore.overlayAlpha * 255).roundToInt().coerceIn(64, 255)

        val fgNormal = if (isNight) Color.WHITE else Color.parseColor("#0F172A")
        val fgMuted = if (isNight) Color.parseColor("#94A3B8") else Color.parseColor("#475569")
        val accentHex = if (isNight) "#38BDF8" else "#2563EB"
        val accentColor = Color.parseColor(accentHex)

        val rootContainer = DraggableOverlayContainer(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val padH = dp(12 * scale)
            val padV = dp(10 * scale)
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                if (isNight) {
                    setColor(Color.argb(alphaInt, 15, 23, 42))
                    setStroke(
                        dp(1.2f),
                        if (SettingsStore.overlayLocked) Color.argb(180, 245, 158, 11)
                        else Color.argb(150, 56, 189, 248)
                    )
                } else {
                    setColor(Color.argb(alphaInt, 248, 250, 252))
                    setStroke(
                        dp(1.2f),
                        if (SettingsStore.overlayLocked) Color.argb(190, 217, 119, 6)
                        else Color.argb(170, 37, 99, 235)
                    )
                }
                cornerRadius = dp(20 * scale).toFloat()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                elevation = dp(10).toFloat()
            }
        }
        overlayRootView = rootContainer

        val controlsRow = LinearLayout(this).apply {
            orientation = if (isHoriz) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        controlsRowView = controlsRow

        val btnSize = dp(SettingsStore.overlayIconSizeDp * scale)

        val dragHandleView = TextView(this).apply {
            text = if (isHoriz) "⋮⋮" else "•••"
            setTextColor(if (SettingsStore.overlayLocked) Color.parseColor("#D97706") else fgMuted)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * scale)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            includeFontPadding = false
            background = GradientDrawable().apply {
                setColor(if (isNight) Color.argb(28, 255, 255, 255) else Color.argb(18, 15, 23, 42))
                cornerRadius = dp(10 * scale).toFloat()
            }
            val w = if (isHoriz) dp(24 * scale) else btnSize
            val h = if (isHoriz) btnSize else dp(22 * scale)
            layoutParams = LinearLayout.LayoutParams(w, h)
        }
        dragHandleTextView = dragHandleView

        val homeBtn = createOverlayTextButton("⌂", btnSize, accentColor, isNight, scale) {
            returnToDashboardHome()
        }.apply {
            setOnLongClickListener {
                openSystemHomeLauncher()
                true
            }
        }
        homeButtonView = homeBtn
        overlayTextButtons.add(homeBtn)

        val settingsBtn = createOverlayIconButton(R.drawable.ic_ov_settings, btnSize, accentColor, isNight) {
            openAppSettings()
        }
        overlayIconButtons.add(settingsBtn)

        val prevTrackBtn = if (isPlaying) {
            createOverlayIconButton(R.drawable.ic_ov_prev, btnSize, fgNormal, isNight) {
                MediaControlManager.previousTrack(this)
            }.also { overlayIconButtons.add(it) }
        } else null

        val muteBtn = createOverlayIconButton(
            R.drawable.ic_ov_mute,
            btnSize,
            if (SettingsStore.isMuted) Color.parseColor("#EF4444") else fgNormal,
            isNight
        ) {
            VolumeController.toggleMute(this)
            updateOverlayVolumeText()
        }
        muteButtonView = muteBtn
        overlayIconButtons.add(muteBtn)

        val minusBtn = createOverlayTextButton("−", btnSize, fgNormal, isNight, scale) {
            VolumeController.stepVolume(this, -1, showUi = true)
            updateOverlayVolumeText()
        }
        overlayTextButtons.add(minusBtn)

        val volText = TextView(this).apply {
            text = if (SettingsStore.isMuted) "MUTE" else "${VolumeController.getDisplayVolume(this@SmartDriveService)}"
            setTextColor(if (SettingsStore.isMuted) Color.parseColor("#EF4444") else fgNormal)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f * scale)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minWidth = dp(34 * scale)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                if (isHoriz) {
                    marginStart = spacing / 2
                    marginEnd = spacing / 2
                } else {
                    topMargin = spacing / 2
                    bottomMargin = spacing / 2
                }
            }
            setOnClickListener {
                VolumeController.showStandardVolumeSlider(this@SmartDriveService)
            }
        }
        volumeTextView = volText

        val plusBtn = createOverlayTextButton("+", btnSize, fgNormal, isNight, scale) {
            VolumeController.stepVolume(this, +1, showUi = true)
            updateOverlayVolumeText()
        }
        overlayTextButtons.add(plusBtn)

        val nextTrackBtn = if (isPlaying) {
            createOverlayIconButton(R.drawable.ic_ov_next, btnSize, fgNormal, isNight) {
                MediaControlManager.nextTrack(this)
            }.also { overlayIconButtons.add(it) }
        } else null

        val stopTextBtn = if (isPlaying) {
            TextView(this).apply {
                text = "■"
                setTextColor(fgNormal)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, (SettingsStore.overlayIconSizeDp * 0.42f) * scale)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                includeFontPadding = false
                background = GradientDrawable().apply {
                    setColor(if (isNight) Color.argb(45, 255, 255, 255) else Color.argb(30, 15, 23, 42))
                    cornerRadius = (btnSize / 2f)
                }
                layoutParams = LinearLayout.LayoutParams(btnSize, btnSize).apply {
                    if (isHoriz) marginEnd = spacing else bottomMargin = spacing
                }
                setOnClickListener {
                    MediaControlManager.stop(this@SmartDriveService)
                    SettingsStore.isTrackPlaying = false
                    syncOverlayState(forceStyleUpdate = true)
                }
            }.also { stopButtonView = it }
        } else null

        val lockBtn = createOverlayIconButton(
            if (SettingsStore.overlayLocked) R.drawable.ic_ov_pin_locked else R.drawable.ic_ov_pin_unlocked,
            btnSize,
            if (SettingsStore.overlayLocked) Color.parseColor("#D97706") else fgMuted,
            isNight
        ) {
            SettingsStore.overlayLocked = !SettingsStore.overlayLocked
            SettingsStore.save(this)
            syncOverlayState(forceStyleUpdate = true)
        }
        lockButtonView = lockBtn
        overlayIconButtons.add(lockBtn)

        val collapseBtn = if (SettingsStore.overlayEdgeDrawerEnabled) {
            val collapseArrow = when (effectiveDrawerAnchor()) {
                SnapAnchor.LEFT -> "‹"
                SnapAnchor.RIGHT -> "›"
                SnapAnchor.TOP -> "⌃"
                SnapAnchor.BOTTOM -> "⌄"
            }
            createOverlayTextButton(collapseArrow, btnSize, accentColor, isNight, scale) {
                setEdgeDrawerExpanded(false, animate = true)
            }.also {
                drawerCollapseButtonView = it
                overlayTextButtons.add(it)
            }
        } else null

        if (isHoriz) {
            addControlWithSpacing(controlsRow, dragHandleView, true, spacing)
            addControlWithSpacing(controlsRow, homeBtn, true, spacing)
            addControlWithSpacing(controlsRow, settingsBtn, true, spacing)
            prevTrackBtn?.let { addControlWithSpacing(controlsRow, it, true, spacing) }
            addControlWithSpacing(controlsRow, muteBtn, true, spacing)
            addControlWithSpacing(controlsRow, minusBtn, true, spacing)
            controlsRow.addView(volText)
            addControlWithSpacing(controlsRow, plusBtn, true, spacing)
            nextTrackBtn?.let { addControlWithSpacing(controlsRow, it, true, spacing) }
            stopTextBtn?.let { controlsRow.addView(it) }
            if (collapseBtn != null) {
                addControlWithSpacing(controlsRow, lockBtn, true, spacing)
                controlsRow.addView(collapseBtn)
            } else {
                controlsRow.addView(lockBtn)
            }
        } else {
            addControlWithSpacing(controlsRow, dragHandleView, false, spacing)
            addControlWithSpacing(controlsRow, homeBtn, false, spacing)
            addControlWithSpacing(controlsRow, settingsBtn, false, spacing)
            nextTrackBtn?.let { addControlWithSpacing(controlsRow, it, false, spacing) }
            stopTextBtn?.let { controlsRow.addView(it) }
            addControlWithSpacing(controlsRow, plusBtn, false, spacing)
            controlsRow.addView(volText)
            addControlWithSpacing(controlsRow, minusBtn, false, spacing)
            addControlWithSpacing(controlsRow, muteBtn, false, spacing)
            prevTrackBtn?.let { addControlWithSpacing(controlsRow, it, false, spacing) }
            if (collapseBtn != null) {
                addControlWithSpacing(controlsRow, lockBtn, false, spacing)
                controlsRow.addView(collapseBtn)
            } else {
                controlsRow.addView(lockBtn)
            }
        }

        rootContainer.addView(controlsRow)

        if (isHoriz && SettingsStore.showTrackTicker && isPlaying && SettingsStore.currentTrackTitle.isNotBlank()) {
            val tickerW = computeHorizontalTickerWidthPx(scale)
            val initialTitle = SettingsStore.currentTrackTitle.trim()
            lastShownTrackTitle = initialTitle

            val divider = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    tickerW,
                    dp(1f)
                ).apply {
                    topMargin = dp(6 * scale)
                    bottomMargin = dp(5 * scale)
                }
                setBackgroundColor(if (isNight) Color.argb(65, 56, 189, 248) else Color.argb(60, 37, 99, 235))
            }
            trackTickerDividerView = divider

            val tickerTv = TextView(this).apply {
                text = "♪  $initialTitle"
                setTextColor(if (isNight) Color.parseColor("#BAE6FD") else Color.parseColor("#1E3A8A"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f * scale)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                maxLines = 1
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.MARQUEE
                marqueeRepeatLimit = -1
                isHorizontalFadingEdgeEnabled = true
                setFadingEdgeLength(dp(12))
                isSelected = true
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    tickerW,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            trackTickerTextView = tickerTv
            rootContainer.addView(divider)
            rootContainer.addView(tickerTv)
        } else {
            trackTickerDividerView = null
            trackTickerTextView = null
        }

        return rootContainer
    }

    private fun createOverlayIconButton(
        iconResId: Int,
        sizePx: Int,
        tintColor: Int,
        isNight: Boolean,
        onClick: () -> Unit
    ): ImageButton {
        return ImageButton(this).apply {
            setImageResource(iconResId)
            setColorFilter(tintColor)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val pad = (sizePx * 0.24f).roundToInt()
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                setColor(if (isNight) Color.argb(45, 255, 255, 255) else Color.argb(30, 15, 23, 42))
                cornerRadius = (sizePx / 2f)
            }
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            setOnClickListener {
                scheduleDrawerAutoCollapse()
                onClick()
            }
        }
    }

    private fun createOverlayTextButton(
        symbol: String,
        sizePx: Int,
        textColor: Int,
        isNight: Boolean,
        scale: Float,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = symbol
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, (SettingsStore.overlayIconSizeDp * 0.56f) * scale)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            includeFontPadding = false
            background = GradientDrawable().apply {
                setColor(if (isNight) Color.argb(45, 255, 255, 255) else Color.argb(30, 15, 23, 42))
                cornerRadius = (sizePx / 2f)
            }
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            setOnClickListener {
                scheduleDrawerAutoCollapse()
                onClick()
            }
        }
    }

    private fun addControlWithSpacing(container: LinearLayout, view: View, isHoriz: Boolean, spacing: Int) {
        val lp = (view.layoutParams as? LinearLayout.LayoutParams)
            ?: LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        if (isHoriz) {
            lp.marginEnd = spacing
        } else {
            lp.bottomMargin = spacing
        }
        view.layoutParams = lp
        spacedControlViews.add(view)
        container.addView(view)
    }

    private fun updateOverlayVolumeText() {
        val isNight = SettingsStore.resolveIsNight(this)
        val vol = VolumeController.getDisplayVolume(this)
        val volLabel = if (SettingsStore.isMuted) "MUTE" else "$vol"
        if (volumeTextView?.text?.toString() != volLabel) {
            volumeTextView?.text = volLabel
        }
        volumeTextView?.setTextColor(
            if (SettingsStore.isMuted) Color.parseColor("#EF4444")
            else if (isNight) Color.WHITE
            else Color.parseColor("#0F172A")
        )
        muteButtonView?.setColorFilter(
            if (SettingsStore.isMuted) Color.parseColor("#EF4444")
            else if (isNight) Color.parseColor("#E2E8F0")
            else Color.parseColor("#0F172A")
        )

        // Обновляем также текст громкости на свёрнутом язычке шторки
        val tabLabel = if (SettingsStore.isMuted) "🔇" else "$vol"
        if (drawerTabVolumeTextView?.text?.toString() != tabLabel) {
            drawerTabVolumeTextView?.text = tabLabel
        }
        drawerTabVolumeTextView?.setTextColor(
            if (SettingsStore.isMuted) Color.parseColor("#EF4444")
            else if (isNight) Color.WHITE
            else Color.parseColor("#0F172A")
        )

        val isPlaying = MediaControlManager.isAnyMusicPlaying(this) || SettingsStore.isTrackPlaying
        val track = SettingsStore.currentTrackTitle.trim()
        if (isPlaying && track.isNotBlank()) {
            val tv = trackTickerTextView
            if (tv != null) {
                if (track != lastShownTrackTitle) {
                    lastShownTrackTitle = track
                    tv.text = "♪  $track"
                    tv.isSelected = false
                    tv.post { tv.isSelected = true }
                } else if (!tv.isSelected) {
                    tv.isSelected = true
                }
            }
        }

        syncTopTickerOverlayState(isNight, isPlaying, forceStyleUpdate = false)
    }

    private fun returnToDashboardHome() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        runCatching { startActivity(intent) }
    }

    private fun openSystemHomeLauncher() {
        val sysHome = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(sysHome) }
    }

    private fun openAppSettings() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("OPEN_SETTINGS", true)
        }
        startActivity(intent)
    }

    private fun startInspectorVideoRecording(reason: String) {
        if (!SettingsStore.isProActive) {
            AppLog.w("PRO-CAM", "Доступ к Инспектору запрещён: PRO-режим не активирован")
            return
        }
        if (isInspectorVideoActive || SettingsStore.isInspectorRecordingNow) {
            AppLog.i("PRO-CAM", "Запись инспектора уже запущена")
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            AppLog.e("PRO-CAM", "Нет разрешения CAMERA для записи инспектора")
            return
        }

        try {
            val baseMovies = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: File(filesDir, "movies")
            val dir = File(baseMovies, "SmartVolume_Inspector").apply { mkdirs() }

            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val videoFile = File(dir, "INSPECTOR_$stamp.mp4")

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            val hasAudioPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (hasAudioPerm) {
                recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            }
            recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setOutputFile(videoFile.absolutePath)
            recorder.setVideoEncodingBitRate(6_000_000)
            recorder.setVideoFrameRate(30)
            recorder.setVideoSize(1280, 720)
            recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            if (hasAudioPerm) {
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            }
            recorder.prepare()

            val recordSurface = recorder.surface
            activeRecordSurface = recordSurface
            mediaRecorder = recorder

            val camManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = camManager.cameraIdList.firstOrNull { id ->
                val facing = camManager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING)
                facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: camManager.cameraIdList.firstOrNull() ?: return

            stopVoiceEngineInternal()
            isInspectorVideoActive = true
            SettingsStore.isInspectorRecordingNow = true
            SettingsStore.lastInspectorVideoName = videoFile.name
            startForegroundCompat()

            camManager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    val requestBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                        addTarget(recordSurface)
                        set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                    }
                    @Suppress("DEPRECATION")
                    camera.createCaptureSession(
                        listOf(recordSurface),
                        object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(session: CameraCaptureSession) {
                                captureSession = session
                                session.setRepeatingRequest(requestBuilder.build(), null, mainHandler)
                                recorder.start()
                                AppLog.i("PRO-CAM", "Запись инспектора началась ($reason): ${videoFile.name}")
                                mainHandler.removeCallbacks(inspectorAutoStopRunnable)
                                mainHandler.postDelayed(inspectorAutoStopRunnable, 180_000L)
                            }

                            override fun onConfigureFailed(session: CameraCaptureSession) {
                                AppLog.e("PRO-CAM", "Ошибка конфигурации сессии камеры")
                                stopInspectorVideoRecording()
                            }
                        },
                        mainHandler
                    )
                }

                override fun onDisconnected(camera: CameraDevice) {
                    stopInspectorVideoRecording()
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    AppLog.e("PRO-CAM", "Ошибка камеры: $error")
                    stopInspectorVideoRecording()
                }
            }, mainHandler)
        } catch (e: Exception) {
            AppLog.e("PRO-CAM", "Сбой запуска видеозаписи: ${e.message}")
            stopInspectorVideoRecording()
        }
    }

    private fun stopInspectorVideoRecording() {
        mainHandler.removeCallbacks(inspectorAutoStopRunnable)
        val wasVideoActive = isInspectorVideoActive
        if (!wasVideoActive && mediaRecorder == null && cameraDevice == null) return

        isInspectorVideoActive = false
        SettingsStore.isInspectorRecordingNow = false
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching {
            mediaRecorder?.stop()
            mediaRecorder?.reset()
            mediaRecorder?.release()
        }
        mediaRecorder = null
        runCatching { activeRecordSurface?.release() }
        activeRecordSurface = null
        if (wasVideoActive) {
            AppLog.i("PRO-CAM", "Видеозапись инспектора завершена и сохранена")
            startForegroundCompat()
            syncVoiceAssistantState()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "SmartVolume Pro Service",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Автоматическая регулировка громкости по скорости GPS"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val volDownIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, SmartDriveService::class.java).apply { action = ACTION_VOL_DOWN },
            PendingIntent.FLAG_IMMUTABLE
        )

        val volUpIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, SmartDriveService::class.java).apply { action = ACTION_VOL_UP },
            PendingIntent.FLAG_IMMUTABLE
        )

        val muteIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, SmartDriveService::class.java).apply { action = ACTION_TOGGLE_MUTE },
            PendingIntent.FLAG_IMMUTABLE
        )

        val vol = VolumeController.getDisplayVolume(this)
        val boost = SettingsStore.currentVolumeBoost
        val proStatus = if (SettingsStore.voiceAssistantEnabled) {
            AppStrings.tr(" • ${SettingsStore.voiceWakeWord} активен", " • ${SettingsStore.voiceWakeWord} active")
        } else {
            ""
        }

        val title = AppStrings.tr(
            "Громкость: $vol/${SettingsStore.maxVolumeSteps}",
            "Volume: $vol/${SettingsStore.maxVolumeSteps}"
        )
        val text = AppStrings.tr(
            "База: ${SettingsStore.baseVolume} (+$boost)$proStatus",
            "Base: ${SettingsStore.baseVolume} (+$boost)$proStatus"
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_drive)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, "−", volDownIntent)
            .addAction(0, "+", volUpIntent)
            .addAction(0, if (SettingsStore.isMuted) "Unmute" else "Mute", muteIntent)
            .build()
    }

    private fun updateNotificationIfNeeded() {
        val vol = VolumeController.getDisplayVolume(this)
        val sig = "${vol}_${SettingsStore.maxVolumeSteps}_${SettingsStore.baseVolume}_" +
            "${SettingsStore.currentVolumeBoost}_${SettingsStore.isMuted}_" +
            "${SettingsStore.voiceAssistantEnabled}_${SettingsStore.voiceWakeWord}_${SettingsStore.appLanguage}"
        if (sig == lastNotificationSignature) return
        lastNotificationSignature = sig
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, buildNotification())
    }

    private fun dp(value: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            resources.displayMetrics
        ).roundToInt()
    }

    private fun dp(value: Int): Int = dp(value.toFloat())
}
