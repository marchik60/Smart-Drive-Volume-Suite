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
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaRecorder
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.smartvolume.pro.MainActivity
import com.smartvolume.pro.R
import com.smartvolume.pro.ai.OnlineAssistantClient
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.TripRepository
import com.smartvolume.pro.network.HotspotController
import com.smartvolume.pro.projection.CarProjectionManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color as ComposeColor

class SmartDriveService : Service(), LifecycleOwner, SavedStateRegistryOwner {

    companion object {
        const val ACTION_START = "com.smartvolume.pro.action.START"
        const val ACTION_STOP = "com.smartvolume.pro.action.STOP"
        const val ACTION_REFRESH_UI = "com.smartvolume.pro.action.REFRESH_UI"
        const val ACTION_START_VOICE = "com.smartvolume.pro.action.START_VOICE"
        const val ACTION_START_INSPECTOR_REC = "com.smartvolume.pro.action.START_INSPECTOR_REC"
        const val ACTION_STOP_INSPECTOR_REC = "com.smartvolume.pro.action.STOP_INSPECTOR_REC"

        private const val CHANNEL_ID = "smart_drive_channel_v2"
        private const val NOTIF_ID = 1001
        private const val MIN_VOICE_DUCK_VOLUME = 2
    }

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    private lateinit var windowManager: WindowManager
    private lateinit var audioManager: AudioManager
    private var locationManager: LocationManager? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var overlayView: ComposeView? = null
    private var overlayContainer: FrameLayout? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var inspectorView: ComposeView? = null

    private var currentSpeedKmh by mutableFloatStateOf(0f)
    private var currentVolume by mutableIntStateOf(0)
    private var maxVolume by mutableIntStateOf(15)
    private var isMuted by mutableStateOf(false)
    private var isVoiceActive by mutableStateOf(false)
    private var voiceStatusText by mutableStateOf("")
    private var isRecordingInspector by mutableStateOf(false)
    private var inspectorStatusText by mutableStateOf("")

    private var preMuteVolume: Int = 5
    private var baseSpeedVolume: Int = -1
    private var lastAutoVolumeApplied: Int = -1
    private var lastSpeedUpdateMs: Long = 0L

    private var preDuckVolume: Int = -1
    private var isAudioDucked: Boolean = false
    private var voiceFocusRequest: AudioFocusRequest? = null

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isWakeWordLoopActive = false
    private var isCommandListening = false

    private var mediaRecorder: MediaRecorder? = null
    private var cameraDevice: CameraDevice? = null
    private var cameraSession: CameraCaptureSession? = null
    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var currentRecordingFile: File? = null
    private var isAudioOnlyRecording = false
    private var autoHotspotTriggeredForSession = false

    private val stopInspectorRunnable = Runnable {
        if (isRecordingInspector) {
            stopInspectorRecording()
        }
    }

    private val projectionHardwareReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED,
                UsbManager.ACTION_USB_ACCESSORY_ATTACHED -> {
                    AppLog.i("PROJECTION", "Обнаружено подключение по USB кабелю")
                    CarProjectionManager.refreshStatusSummary(context)
                    CarProjectionManager.evaluateAutoConnect(context, "USB_ATTACHED")
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED,
                UsbManager.ACTION_USB_ACCESSORY_DETACHED -> {
                    AppLog.i("PROJECTION", "USB-кабель отключён")
                    CarProjectionManager.isCarProjectionConnected = false
                    CarProjectionManager.refreshStatusSummary(context)
                }
                CarProjectionManager.ACTION_USB_PERMISSION -> {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    val acc: UsbAccessory? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(UsbManager.EXTRA_ACCESSORY, UsbAccessory::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(UsbManager.EXTRA_ACCESSORY)
                    }
                    if (granted && acc != null) {
                        AppLog.i("PROJECTION", "Разрешение на USB Accessory получено")
                        CarProjectionManager.connectAndroidAuto(context, isAuto = true)
                    }
                }
                BluetoothDevice.ACTION_ACL_CONNECTED,
                BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED,
                WifiManager.WIFI_STATE_CHANGED_ACTION,
                "android.net.wifi.WIFI_AP_STATE_CHANGED" -> {
                    mainHandler.postDelayed({
                        CarProjectionManager.refreshStatusSummary(context)
                        CarProjectionManager.evaluateAutoConnect(context, intent.action ?: "HW_EVENT")
                    }, 1500L)
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    autoHotspotTriggeredForSession = false
                    mainHandler.postDelayed({
                        CarProjectionManager.refreshStatusSummary(context)
                    }, 800L)
                }
            }
        }
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val speedKmh = if (location.hasSpeed()) {
                (location.speed * 3.6f).coerceIn(0f, 300f)
            } else {
                0f
            }
            val cleanSpeed = if (speedKmh < 2.5f) 0f else speedKmh
            currentSpeedKmh = cleanSpeed
            SettingsStore.currentSpeedKmh = cleanSpeed
            lastSpeedUpdateMs = System.currentTimeMillis()

            TripRepository.onLocationUpdate(
                context = this@SmartDriveService,
                lat = location.latitude,
                lon = location.longitude,
                speedKmh = cleanSpeed
            )
            applySpeedVolumeControl(cleanSpeed)
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    private val periodicMonitor = object : Runnable {
        override fun run() {
            syncSystemVolume()
            if (System.currentTimeMillis() - lastSpeedUpdateMs > 5000L && currentSpeedKmh > 0f) {
                currentSpeedKmh = 0f
                SettingsStore.currentSpeedKmh = 0f
            }

            val env = CarProjectionManager.refreshStatusSummary(this@SmartDriveService)
            SettingsStore.isHotspotActive = HotspotController.isHotspotCurrentlyEnabled(this@SmartDriveService)
            SettingsStore.isCarConnected = env.btPhoneConnected
            if (env.connectedBtName.isNotBlank()) {
                SettingsStore.carBluetoothName = env.connectedBtName
            }

            if (SettingsStore.autoHotspotOnBt && env.btPhoneConnected && !SettingsStore.isHotspotActive && !autoHotspotTriggeredForSession) {
                autoHotspotTriggeredForSession = true
                HotspotController.triggerHotspotToggle(this@SmartDriveService, enable = true)
            } else if (!env.btPhoneConnected) {
                autoHotspotTriggeredForSession = false
            }

            CarProjectionManager.evaluateAutoConnect(this@SmartDriveService, "PERIODIC")
            mainHandler.postDelayed(this, 2000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)

        SettingsStore.load(this)
        TripRepository.init(this)
        CarProjectionManager.ensurePrefsLoaded(this)

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        locationManager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager

        maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        baseSpeedVolume = currentVolume

        acquireWakeLock()
        createNotificationChannel()
        startForegroundSafely()
        registerProjectionHardwareReceiver()

        initTts()
        startGpsTracking()
        setupOrUpdateOverlay()

        if (SettingsStore.voiceAssistantEnabled) {
            startWakeWordLoop()
        }

        CarProjectionManager.refreshStatusSummary(this)
        CarProjectionManager.evaluateAutoConnect(this, "SERVICE_BOOT")

        mainHandler.post(periodicMonitor)
        AppLog.i("SERVICE", "SmartDriveService запущен")
    }

    private fun registerProjectionHardwareReceiver() {
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(UsbManager.ACTION_USB_ACCESSORY_ATTACHED)
            addAction(UsbManager.ACTION_USB_ACCESSORY_DETACHED)
            addAction(CarProjectionManager.ACTION_USB_PERMISSION)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction("android.net.wifi.WIFI_AP_STATE_CHANGED")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(projectionHardwareReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(projectionHardwareReceiver, filter)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_REFRESH_UI -> {
                SettingsStore.load(this)
                setupOrUpdateOverlay()
                if (SettingsStore.voiceAssistantEnabled) {
                    if (!isWakeWordLoopActive && !isCommandListening) startWakeWordLoop()
                } else {
                    stopVoiceRecognition()
                }
            }
            ACTION_START_VOICE -> {
                startDirectVoiceCommand()
            }
            ACTION_START_INSPECTOR_REC -> {
                startInspectorRecording(preferVideo = true)
            }
            ACTION_STOP_INSPECTOR_REC -> {
                stopInspectorRecording()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        mainHandler.removeCallbacks(periodicMonitor)
        mainHandler.removeCallbacks(stopInspectorRunnable)
        restoreAudioAfterVoice()
        stopVoiceRecognition()
        stopInspectorRecording()
        runCatching { unregisterReceiver(projectionHardwareReceiver) }
        runCatching { tts?.stop(); tts?.shutdown() }
        runCatching { locationManager?.removeUpdates(locationListener) }
        removeOverlay()
        removeInspectorOverlay()
        TripRepository.finishCurrentTrip(this)
        releaseWakeLock()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        AppLog.i("SERVICE", "SmartDriveService остановлен")
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SmartDrive::ServiceLock").apply {
                setReferenceCounted(false)
                acquire(12 * 60 * 60 * 1000L)
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Smart Drive Suite Background",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Управление громкостью, ассистентом и телеметрией"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun startForegroundSafely() {
        val openIntent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Smart Drive Suite")
            .setContentText(AppStrings.tr("Фоновый контроль звука, GPS и ассистента активен", "Background audio, GPS & assistant active"))
            .setSmallIcon(R.drawable.ic_app_launcher)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                var types = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                ) {
                    types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                }
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                }
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                }
                startForeground(NOTIF_ID, notif, types)
            } catch (_: Exception) {
                startForeground(NOTIF_ID, notif)
            }
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startGpsTracking() {
        val hasFine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) {
            AppLog.w("GPS", "Нет разрешения на геолокацию")
            return
        }
        val lm = locationManager ?: return
        runCatching {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1f, locationListener, Looper.getMainLooper())
            }
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 3000L, 5f, locationListener, Looper.getMainLooper())
            }
            val last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (last != null) {
                locationListener.onLocationChanged(last)
            }
            AppLog.i("GPS", "GPS мониторинг скорости и пробега активирован")
        }.onFailure {
            AppLog.e("GPS", "Ошибка запуска GPS: ${it.message}")
        }
    }

    private fun syncSystemVolume() {
        if (isAudioDucked) return

        val sysVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        if (sysVol != currentVolume) {
            currentVolume = sysVol
            isMuted = sysVol == 0
            if (sysVol != lastAutoVolumeApplied && sysVol > 0) {
                baseSpeedVolume = sysVol
            }
        }
    }

    private fun changeVolumeBy(delta: Int) {
        if (isAudioDucked) {
            restoreAudioAfterVoice()
        }
        maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val target = (cur + delta).coerceIn(0, maxVolume)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        currentVolume = target
        isMuted = target == 0
        if (target > 0) {
            baseSpeedVolume = target
            preMuteVolume = target
        }
        lastAutoVolumeApplied = target
    }

    private fun toggleMute() {
        if (isAudioDucked) {
            restoreAudioAfterVoice()
        }
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (cur > 0) {
            preMuteVolume = cur
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
            currentVolume = 0
            isMuted = true
        } else {
            val restore = preMuteVolume.coerceIn(1, maxVolume)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, restore, 0)
            currentVolume = restore
            baseSpeedVolume = restore
            isMuted = false
        }
    }

    private fun applySpeedVolumeControl(speedKmh: Float) {
        if (!SettingsStore.speedVolumeEnabled || isMuted || isAudioDucked) return
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (cur == 0) return

        if (baseSpeedVolume <= 0) baseSpeedVolume = cur

        val sensitivity = SettingsStore.speedSensitivity.coerceIn(1, 10)
        val boost = when {
            speedKmh < 30f -> 0
            speedKmh < 55f -> ((sensitivity * 0.25f).roundToInt()).coerceAtLeast(1)
            speedKmh < 80f -> ((sensitivity * 0.50f).roundToInt()).coerceAtLeast(1)
            speedKmh < 105f -> ((sensitivity * 0.75f).roundToInt()).coerceAtLeast(2)
            else -> sensitivity
        }

        val target = (baseSpeedVolume + boost).coerceIn(1, maxVolume)
        if (target != cur) {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            currentVolume = target
            lastAutoVolumeApplied = target
        }
    }

    private fun duckAudioForVoice() {
        if (!SettingsStore.voiceDuckingEnabled) return

        maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val currentMusicVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

        if (!isAudioDucked) {
            preDuckVolume = currentMusicVol
            isAudioDucked = true
        }

        val targetDuckVol = if (currentMusicVol > MIN_VOICE_DUCK_VOLUME) {
            val ratio = (SettingsStore.voiceDuckingPercent.coerceIn(5, 70)) / 100f
            (currentMusicVol * ratio).roundToInt().coerceIn(MIN_VOICE_DUCK_VOLUME, currentMusicVol)
        } else {
            currentMusicVol
        }

        if (targetDuckVol < currentMusicVol) {
            runCatching {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetDuckVol, 0)
                currentVolume = targetDuckVol
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .setWillPauseWhenDucked(false)
                .build()
            voiceFocusRequest = req
            runCatching { audioManager.requestAudioFocus(req) }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        }
    }

    private fun restoreAudioAfterVoice() {
        if (!isAudioDucked) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            voiceFocusRequest?.let { req ->
                runCatching { audioManager.abandonAudioFocusRequest(req) }
            }
            voiceFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            runCatching { audioManager.abandonAudioFocus(null) }
        }

        val restoreVol = preDuckVolume
        isAudioDucked = false
        preDuckVolume = -1

        if (restoreVol > 0 && !isMuted) {
            val safeTarget = restoreVol.coerceIn(1, maxVolume)
            runCatching {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, safeTarget, 0)
                currentVolume = safeTarget
                lastAutoVolumeApplied = safeTarget
            }
        }
    }

    private fun sendMediaKey(keyCode: Int) {
        val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        val controllers: List<MediaController> = runCatching {
            msm?.getActiveSessions(null).orEmpty()
        }.getOrDefault(emptyList())

        val activeCtrl = controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers.firstOrNull()

        if (activeCtrl != null) {
            when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    if (activeCtrl.playbackState?.state == PlaybackState.STATE_PLAYING) {
                        activeCtrl.transportControls.pause()
                    } else {
                        activeCtrl.transportControls.play()
                    }
                    return
                }
                KeyEvent.KEYCODE_MEDIA_NEXT -> {
                    activeCtrl.transportControls.skipToNext()
                    return
                }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                    activeCtrl.transportControls.skipToPrevious()
                    return
                }
            }
        }

        val down = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
        val up = KeyEvent(KeyEvent.ACTION_UP, keyCode)
        audioManager.dispatchMediaKeyEvent(down)
        audioManager.dispatchMediaKeyEvent(up)
    }

    private fun initTts() {
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val locale = if (SettingsStore.appLanguage == "en") Locale.US else Locale("ru", "RU")
                tts?.language = locale
                tts?.setSpeechRate(SettingsStore.ttsSpeed)
                tts?.setPitch(SettingsStore.ttsPitch)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post { duckAudioForVoice() }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post {
                            restoreAudioAfterVoice()
                            isVoiceActive = false
                            voiceStatusText = ""
                            if (SettingsStore.voiceAssistantEnabled) {
                                startWakeWordLoop()
                            }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post {
                            restoreAudioAfterVoice()
                            isVoiceActive = false
                            voiceStatusText = ""
                            if (SettingsStore.voiceAssistantEnabled) {
                                startWakeWordLoop()
                            }
                        }
                    }
                })
                ttsReady = true
            }
        }
    }

    private fun speak(text: String) {
        if (text.isBlank()) {
            restoreAudioAfterVoice()
            return
        }
        AppLog.i("TTS", "Ответ: $text")
        isVoiceActive = true
        voiceStatusText = text
        duckAudioForVoice()

        if (ttsReady && tts != null) {
            tts?.setSpeechRate(SettingsStore.ttsSpeed)
            tts?.setPitch(SettingsStore.ttsPitch)
            val params = Bundle().apply {
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
            }
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, "utt_${System.currentTimeMillis()}")
        } else {
            Toast.makeText(this, text, Toast.LENGTH_LONG).show()
            mainHandler.postDelayed({
                restoreAudioAfterVoice()
                isVoiceActive = false
                voiceStatusText = ""
                if (SettingsStore.voiceAssistantEnabled) startWakeWordLoop()
            }, 3500L)
        }
    }

    private fun startWakeWordLoop() {
        if (!SettingsStore.voiceAssistantEnabled) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        if (isCommandListening) return

        mainHandler.post {
            runCatching {
                destroySpeechRecognizer()
                if (!SpeechRecognizer.isRecognitionAvailable(this)) return@runCatching

                isWakeWordLoopActive = true
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {}
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() {}

                        override fun onError(error: Int) {
                            isWakeWordLoopActive = false
                            if (SettingsStore.voiceAssistantEnabled && !isCommandListening) {
                                mainHandler.postDelayed({ startWakeWordLoop() }, 1200L)
                            }
                        }

                        override fun onResults(results: Bundle?) {
                            isWakeWordLoopActive = false
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                            val wake = SettingsStore.wakeWord.trim().lowercase()
                            val matchedText = matches.firstOrNull { wake.isNotEmpty() && it.lowercase().contains(wake) }

                            if (matchedText != null) {
                                val afterWake = matchedText.lowercase().substringAfter(wake).trim()
                                if (afterWake.length > 2) {
                                    duckAudioForVoice()
                                    processVoiceCommand(afterWake)
                                } else {
                                    startDirectVoiceCommand()
                                }
                            } else if (SettingsStore.voiceAssistantEnabled) {
                                mainHandler.postDelayed({ startWakeWordLoop() }, 500L)
                            }
                        }

                        override fun onPartialResults(partialResults: Bundle?) {
                            val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                            val wake = SettingsStore.wakeWord.trim().lowercase()
                            if (wake.isNotEmpty() && partial.any { it.lowercase().contains(wake) }) {
                                duckAudioForVoice()
                                isVoiceActive = true
                                voiceStatusText = AppStrings.tr("Слушаю...", "Listening...")
                            }
                        }

                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                }

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (SettingsStore.appLanguage == "en") "en-US" else "ru-RU")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                }
                speechRecognizer?.startListening(intent)
            }
        }
    }

    private fun startDirectVoiceCommand() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, AppStrings.tr("Нет разрешения на микрофон", "Microphone permission missing"), Toast.LENGTH_SHORT).show()
            return
        }

        mainHandler.post {
            isWakeWordLoopActive = false
            isCommandListening = true
            isVoiceActive = true
            voiceStatusText = AppStrings.tr("Слушаю команду...", "Listening for command...")

            duckAudioForVoice()

            destroySpeechRecognizer()
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                isCommandListening = false
                isVoiceActive = false
                restoreAudioAfterVoice()
                return@post
            }

            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        voiceStatusText = AppStrings.tr("Говорите...", "Speak now...")
                    }

                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {
                        voiceStatusText = AppStrings.tr("Обработка...", "Processing...")
                    }

                    override fun onError(error: Int) {
                        isCommandListening = false
                        isVoiceActive = false
                        voiceStatusText = ""
                        restoreAudioAfterVoice()
                        if (SettingsStore.voiceAssistantEnabled) {
                            mainHandler.postDelayed({ startWakeWordLoop() }, 1000L)
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        isCommandListening = false
                        val cmd = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                        if (cmd.isNotBlank()) {
                            processVoiceCommand(cmd)
                        } else {
                            isVoiceActive = false
                            restoreAudioAfterVoice()
                            if (SettingsStore.voiceAssistantEnabled) startWakeWordLoop()
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val txt = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!txt.isNullOrBlank()) voiceStatusText = txt
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (SettingsStore.appLanguage == "en") "en-US" else "ru-RU")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            }
            speechRecognizer?.startListening(intent)
        }
    }

    private fun destroySpeechRecognizer() {
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    private fun stopVoiceRecognition() {
        isWakeWordLoopActive = false
        isCommandListening = false
        isVoiceActive = false
        voiceStatusText = ""
        restoreAudioAfterVoice()
        destroySpeechRecognizer()
    }

    private fun processVoiceCommand(rawCommand: String) {
        val cmd = rawCommand.trim().lowercase()
        AppLog.i("VOICE", "Распознана команда: $cmd")
        voiceStatusText = rawCommand

        when {
            cmd.contains("громче") || cmd.contains("прибавь") || cmd.contains("volume up") -> {
                restoreAudioAfterVoice()
                changeVolumeBy(2)
                speak(AppStrings.tr("Прибавил громкость", "Volume increased"))
            }
            cmd.contains("тише") || cmd.contains("убавь") || cmd.contains("volume down") -> {
                restoreAudioAfterVoice()
                changeVolumeBy(-2)
                speak(AppStrings.tr("Убавил громкость", "Volume decreased"))
            }
            cmd.contains("выключи звук") || cmd.contains("без звука") || cmd.contains("mute") -> {
                restoreAudioAfterVoice()
                if (!isMuted) toggleMute()
                isVoiceActive = false
                voiceStatusText = ""
                if (SettingsStore.voiceAssistantEnabled) startWakeWordLoop()
            }
            cmd.contains("включи звук") || cmd.contains("верни звук") || cmd.contains("unmute") -> {
                restoreAudioAfterVoice()
                if (isMuted) toggleMute()
                speak(AppStrings.tr("Звук включён", "Sound unmuted"))
            }
            cmd.contains("следующий") || cmd.contains("дальше") || cmd.contains("next") -> {
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                speak(AppStrings.tr("Следующий трек", "Next track"))
            }
            cmd.contains("предыдущий") || cmd.contains("назад") || cmd.contains("previous") -> {
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                speak(AppStrings.tr("Предыдущий трек", "Previous track"))
            }
            cmd.contains("пауза") || cmd.contains("стоп") || cmd.contains("pause") -> {
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                restoreAudioAfterVoice()
                isVoiceActive = false
                voiceStatusText = ""
                if (SettingsStore.voiceAssistantEnabled) startWakeWordLoop()
            }
            cmd.contains("играй") || cmd.contains("продолжи") || cmd.contains("музык") || cmd.contains("play") -> {
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                restoreAudioAfterVoice()
                isVoiceActive = false
                voiceStatusText = ""
                if (SettingsStore.voiceAssistantEnabled) startWakeWordLoop()
            }
            cmd.contains("инспектор") || cmd.contains("запись") || cmd.contains("inspector") -> {
                startInspectorRecording(preferVideo = true)
                speak(AppStrings.tr("Режим инспектора активирован, запись начата", "Inspector mode activated, recording started"))
            }
            cmd.contains("раздач") || cmd.contains("точку доступа") || cmd.contains("wi-fi") || cmd.contains("hotspot") -> {
                HotspotController.triggerHotspotToggle(this)
                speak(AppStrings.tr("Переключаю точку доступа Wi-Fi", "Toggling Wi-Fi hotspot"))
            }
            cmd.contains("зеркало") || cmd.contains("airplay") || cmd.contains("повтор экрана") || cmd.contains("mirror") -> {
                val ok = CarProjectionManager.connectIphoneMirror(this, isAuto = false)
                speak(
                    if (ok) AppStrings.tr("Включаю зеркало iPhone. Нажмите повтор экрана на телефоне", "Opening iPhone Mirror. Tap Screen Mirroring on your iPhone")
                    else AppStrings.tr("Не удалось запустить режим зеркала", "Unable to start iPhone Mirror")
                )
            }
            cmd.contains("android auto") || cmd.contains("андроид авто") -> {
                val ok = CarProjectionManager.connectAndroidAuto(this, isAuto = false)
                speak(
                    if (ok) AppStrings.tr("Запускаю Android Auto", "Launching Android Auto")
                    else AppStrings.tr("Не удалось запустить Android Auto", "Unable to start Android Auto")
                )
            }
            cmd.contains("carplay") || cmd.contains("карплей") -> {
                val ok = CarProjectionManager.connectCarPlay(this, isAuto = false)
                if (ok) {
                    speak(AppStrings.tr("Запускаю Apple CarPlay", "Launching Apple CarPlay"))
                } else {
                    CarProjectionManager.connectIphoneMirror(this, isAuto = false)
                    speak(AppStrings.tr("Штатного CarPlay нет, открываю зеркало iPhone", "No native CarPlay, opening iPhone Mirror"))
                }
            }
            cmd.contains("пробег") || cmd.contains("поездк") || cmd.contains("сколько проехал") -> {
                val dist = String.format(Locale.US, "%.1f", TripRepository.todayDistanceKm)
                speak(AppStrings.tr("Сегодня вы проехали $dist километров", "Today you drove $dist kilometers"))
            }
            cmd.contains("маршрут") || cmd.contains("поехали") || cmd.contains("навигатор") -> {
                val dest = cmd
                    .replace("построй маршрут", "")
                    .replace("маршрут до", "")
                    .replace("маршрут", "")
                    .replace("поехали в", "")
                    .replace("поехали", "")
                    .replace("навигатор", "")
                    .trim()
                openNavigation(dest)
                speak(
                    if (dest.isNotEmpty()) AppStrings.tr("Строю маршрут: $dest", "Navigating to $dest")
                    else AppStrings.tr("Открываю навигатор", "Opening navigation")
                )
            }
            else -> {
                if (SettingsStore.aiOnlineFallbackEnabled) {
                    voiceStatusText = AppStrings.tr("Спрашиваю ИИ...", "Asking AI...")
                    Thread {
                        val reply = OnlineAssistantClient.askAssistant(
                            query = rawCommand,
                            speedKmh = currentSpeedKmh,
                            todayKm = TripRepository.todayDistanceKm
                        )
                        mainHandler.post { speak(reply) }
                    }.start()
                } else {
                    speak(AppStrings.tr("Команда не распознана. Включите онлайн ИИ в настройках.", "Command not recognized. Enable online AI in settings."))
                }
            }
        }
    }

    private fun openNavigation(destination: String) {
        val uri = if (destination.isNotEmpty()) {
            Uri.parse("geo:0,0?q=${Uri.encode(destination)}")
        } else {
            Uri.parse("geo:0,0")
        }
        val mapIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(mapIntent) }.onFailure {
            AppLog.e("NAV", "Не найдено приложение навигации")
        }
    }

    private fun startInspectorRecording(preferVideo: Boolean) {
        if (isRecordingInspector) return

        val hasAudio = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val hasCamera = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

        if (!hasAudio) {
            Toast.makeText(this, AppStrings.tr("Нет разрешения на микрофон для записи!", "Microphone permission required!"), Toast.LENGTH_LONG).show()
            return
        }

        val dir = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), "InspectorRecords").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

        isRecordingInspector = true
        showInspectorOverlay()

        if (preferVideo && hasCamera) {
            val outFile = File(dir, "INSPECTOR_VID_$stamp.mp4")
            currentRecordingFile = outFile
            isAudioOnlyRecording = false
            inspectorStatusText = AppStrings.tr("ЗАПИСЬ ВИДЕО + АУДИО (Камера ГУ)", "RECORDING VIDEO + AUDIO (HU Camera)")
            startCamera2VideoRecording(outFile)
        } else {
            val outFile = File(dir, "INSPECTOR_AUD_$stamp.m4a")
            currentRecordingFile = outFile
            isAudioOnlyRecording = true
            inspectorStatusText = AppStrings.tr("ЗАПИСЬ АУДИО-ДОКАЗАТЕЛЬСТВА", "RECORDING AUDIO EVIDENCE")
            startAudioOnlyRecording(outFile)
        }

        mainHandler.removeCallbacks(stopInspectorRunnable)
        mainHandler.postDelayed(stopInspectorRunnable, 180_000L)
    }

    private fun startAudioOnlyRecording(outFile: File) {
        runCatching {
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(128_000)
                setAudioSamplingRate(44_100)
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
            AppLog.i("INSPECTOR", "Аудиозапись запущена: ${outFile.name}")
        }.onFailure {
            AppLog.e("INSPECTOR", "Ошибка старта аудиозаписи: ${it.message}")
            isRecordingInspector = false
            removeInspectorOverlay()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startCamera2VideoRecording(outFile: File) {
        try {
            val camManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val camId = camManager.cameraIdList.firstOrNull { id ->
                val facing = camManager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING)
                facing == CameraCharacteristics.LENS_FACING_FRONT
            } ?: camManager.cameraIdList.firstOrNull()

            if (camId == null) {
                AppLog.w("INSPECTOR", "Камеры не обнаружены, переключение на аудиозапись")
                isAudioOnlyRecording = true
                inspectorStatusText = AppStrings.tr("Камера не найдена — пишем АУДИО", "No camera found — recording AUDIO")
                startAudioOnlyRecording(outFile)
                return
            }

            cameraThread = HandlerThread("InspectorCameraThread").apply { start() }
            cameraHandler = Handler(cameraThread!!.looper)

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setVideoSource(MediaRecorder.VideoSource.SURFACE)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setOutputFile(outFile.absolutePath)
                setVideoEncodingBitRate(3_500_000)
                setVideoFrameRate(24)
                setVideoSize(1280, 720)
                setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                prepare()
            }
            mediaRecorder = recorder

            camManager.openCamera(camId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    val surface: Surface = recorder.surface
                    val reqBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                        addTarget(surface)
                    }
                    @Suppress("DEPRECATION")
                    camera.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(session: CameraCaptureSession) {
                            cameraSession = session
                            session.setRepeatingRequest(reqBuilder.build(), null, cameraHandler)
                            recorder.start()
                            AppLog.i("INSPECTOR", "Видеозапись инспектора запущена: ${outFile.name}")
                        }

                        override fun onConfigureFailed(session: CameraCaptureSession) {
                            AppLog.e("INSPECTOR", "Ошибка конфигурации камеры, откат на аудио")
                            isAudioOnlyRecording = true
                            startAudioOnlyRecording(outFile)
                        }
                    }, cameraHandler)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    AppLog.e("INSPECTOR", "Ошибка камеры ($error), откат на аудио")
                    mainHandler.post {
                        isAudioOnlyRecording = true
                        startAudioOnlyRecording(outFile)
                    }
                }
            }, cameraHandler)
        } catch (e: Exception) {
            AppLog.e("INSPECTOR", "Исключение Camera2: ${e.message}, пишем аудио")
            isAudioOnlyRecording = true
            startAudioOnlyRecording(outFile)
        }
    }

    private fun stopInspectorRecording() {
        mainHandler.removeCallbacks(stopInspectorRunnable)
        if (!isRecordingInspector) return
        isRecordingInspector = false

        runCatching { cameraSession?.stopRepeating(); cameraSession?.close() }
        cameraSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { cameraThread?.quitSafely() }
        cameraThread = null

        runCatching {
            mediaRecorder?.stop()
            mediaRecorder?.release()
        }
        mediaRecorder = null

        val savedName = currentRecordingFile?.name ?: ""
        removeInspectorOverlay()
        if (savedName.isNotEmpty()) {
            AppLog.i("INSPECTOR", "Файл сохранён: $savedName")
            Toast.makeText(
                this,
                AppStrings.tr("Запись сохранена: $savedName", "Saved: $savedName"),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun showInspectorOverlay() {
        if (!Settings.canDrawOverlays(this)) return
        if (inspectorView != null) return

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 32
        }

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@SmartDriveService)
            setViewTreeSavedStateRegistryOwner(this@SmartDriveService)
            setContent {
                InspectorRecordingBanner(
                    status = inspectorStatusText,
                    onStop = { stopInspectorRecording() }
                )
            }
        }
        inspectorView = view
        runCatching { windowManager.addView(view, params) }
    }

    private fun removeInspectorOverlay() {
        inspectorView?.let { v ->
            runCatching { windowManager.removeView(v) }
        }
        inspectorView = null
    }

    private fun setupOrUpdateOverlay() {
        if (!SettingsStore.overlayEnabled || !Settings.canDrawOverlays(this)) {
            removeOverlay()
            return
        }

        if (overlayContainer == null) {
            val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = SettingsStore.overlayX
                y = SettingsStore.overlayY
            }
            overlayParams = params

            val container = DraggableOverlayContainer(this)
            val composeView = ComposeView(this).apply {
                setViewTreeLifecycleOwner(this@SmartDriveService)
                setViewTreeSavedStateRegistryOwner(this@SmartDriveService)
                setContent {
                    FloatingVolumeOverlayUi(
                        currentVolume = currentVolume,
                        maxVolume = maxVolume,
                        isMuted = isMuted,
                        speedKmh = currentSpeedKmh,
                        isVoiceActive = isVoiceActive,
                        voiceStatus = voiceStatusText,
                        onVolumeUp = { changeVolumeBy(1) },
                        onVolumeDown = { changeVolumeBy(-1) },
                        onToggleMute = { toggleMute() },
                        onPrevTrack = { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) },
                        onPlayPause = { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) },
                        onNextTrack = { sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) },
                        onVoiceClick = { startDirectVoiceCommand() },
                        onOpenApp = {
                            val open = Intent(this@SmartDriveService, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            startActivity(open)
                        }
                    )
                }
            }

            container.addView(composeView)
            overlayView = composeView
            overlayContainer = container
            runCatching { windowManager.addView(container, params) }
        } else {
            overlayParams?.let { p ->
                p.x = SettingsStore.overlayX
                p.y = SettingsStore.overlayY
                runCatching { windowManager.updateViewLayout(overlayContainer, p) }
            }
        }
    }

    private fun removeOverlay() {
        overlayContainer?.let { c ->
            runCatching { windowManager.removeView(c) }
        }
        overlayContainer = null
        overlayView = null
        overlayParams = null
    }

    private inner class DraggableOverlayContainer(context: Context) : FrameLayout(context) {
        private var initialX = 0
        private var initialY = 0
        private var initialTouchX = 0f
        private var initialTouchY = 0f
        private var isDragging = false
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = overlayParams?.x ?: 0
                    initialY = overlayParams?.y ?: 0
                    initialTouchX = ev.rawX
                    initialTouchY = ev.rawY
                    isDragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - initialTouchX
                    val dy = ev.rawY - initialTouchY
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        if (!SettingsStore.overlayLocked || SettingsStore.overlaySwipesEnabled) {
                            isDragging = true
                            return true
                        }
                    }
                }
            }
            return false
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            val params = overlayParams ?: return false
            when (event.action) {
                MotionEvent.ACTION_MOVE -> {
                    if (!SettingsStore.overlayLocked) {
                        val dx = (event.rawX - initialTouchX).toInt()
                        val dy = (event.rawY - initialTouchY).toInt()
                        params.x = initialX + dx
                        params.y = initialY + dy
                        runCatching { windowManager.updateViewLayout(this, params) }
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val totalDx = event.rawX - initialTouchX
                    val totalDy = event.rawY - initialTouchY
                    if (SettingsStore.overlaySwipesEnabled && SettingsStore.overlayLocked) {
                        if (abs(totalDx) > 70f && abs(totalDx) > abs(totalDy)) {
                            if (totalDx > 0) {
                                sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                            } else {
                                sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                            }
                        }
                    } else if (!SettingsStore.overlayLocked && isDragging) {
                        SettingsStore.overlayX = params.x
                        SettingsStore.overlayY = params.y
                        SettingsStore.save(this@SmartDriveService)
                    }
                    isDragging = false
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }
}

@Composable
private fun InspectorRecordingBanner(
    status: String,
    onStop: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = ComposeColor(0xFF991B1B),
        border = BorderStroke(2.dp, ComposeColor(0xFFFCA5A5)),
        shadowElevation = 10.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.FiberManualRecord,
                contentDescription = null,
                tint = ComposeColor(0xFFFEF08A),
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = status,
                color = ComposeColor.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 13.sp
            )
            Button(
                onClick = onStop,
                colors = ButtonDefaults.buttonColors(containerColor = ComposeColor(0xFF111827)),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Default.Stop, contentDescription = null, tint = ComposeColor.White, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("СТОП", color = ComposeColor.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun FloatingVolumeOverlayUi(
    currentVolume: Int,
    maxVolume: Int,
    isMuted: Boolean,
    speedKmh: Float,
    isVoiceActive: Boolean,
    voiceStatus: String,
    onVolumeUp: () -> Unit,
    onVolumeDown: () -> Unit,
    onToggleMute: () -> Unit,
    onPrevTrack: () -> Unit,
    onPlayPause: () -> Unit,
    onNextTrack: () -> Unit,
    onVoiceClick: () -> Unit,
    onOpenApp: () -> Unit
) {
    val alpha = SettingsStore.overlayOpacity.coerceIn(0.35f, 1.0f)
    val scale = SettingsStore.overlayScale.coerceIn(0.75f, 1.45f)
    val isNight = SettingsStore.resolveIsNight(androidx.compose.ui.platform.LocalContext.current)

    val bgColor = if (isNight) {
        ComposeColor(0xFF0B1120).copy(alpha = alpha)
    } else {
        ComposeColor(0xFFFFFFFF).copy(alpha = alpha)
    }
    val borderColor = if (isNight) ComposeColor(0xFF334155) else ComposeColor(0xFFCBD5E1)
    val textColor = if (isNight) ComposeColor(0xFFF8FAFC) else ComposeColor(0xFF0F172A)
    val accentBlue = if (isNight) ComposeColor(0xFF38BDF8) else ComposeColor(0xFF2563EB)

    val cardWidth = (74f * scale).dp
    val btnHeight = (46f * scale).dp
    val iconSize = (24f * scale).dp
    val volFraction = (currentVolume.toFloat() / maxVolume.coerceAtLeast(1)).coerceIn(0f, 1f)

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = bgColor,
        border = BorderStroke(1.2.dp, borderColor),
        shadowElevation = 12.dp,
        modifier = Modifier.width(cardWidth)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (SettingsStore.overlayShowSpeed) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(accentBlue.copy(alpha = 0.14f))
                        .clickable { onOpenApp() }
                        .padding(vertical = 4.dp)
                ) {
                    Text(
                        text = "${speedKmh.roundToInt()}",
                        color = accentBlue,
                        fontWeight = FontWeight.Black,
                        fontSize = (18f * scale).sp,
                        lineHeight = (19f * scale).sp
                    )
                    Text(
                        text = AppStrings.tr("км/ч", "km/h"),
                        color = textColor.copy(alpha = 0.75f),
                        fontSize = (9f * scale).sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            OverlayActionButton(
                icon = Icons.Default.Add,
                tint = textColor,
                bg = textColor.copy(alpha = 0.08f),
                height = btnHeight,
                iconSize = iconSize,
                onClick = onVolumeUp
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height((58f * scale).dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(textColor.copy(alpha = 0.07f))
                    .clickable { onToggleMute() },
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(if (isMuted) 0f else volFraction)
                        .background(
                            Brush.verticalGradient(
                                listOf(accentBlue.copy(alpha = 0.75f), accentBlue.copy(alpha = 0.35f))
                            )
                        )
                )
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                        contentDescription = null,
                        tint = if (isMuted) ComposeColor(0xFFEF4444) else textColor,
                        modifier = Modifier.size((18f * scale).dp)
                    )
                    Text(
                        text = if (isMuted) "MUTE" else "$currentVolume",
                        color = textColor,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = (13f * scale).sp
                    )
                }
            }

            OverlayActionButton(
                icon = Icons.Default.Remove,
                tint = textColor,
                bg = textColor.copy(alpha = 0.08f),
                height = btnHeight,
                iconSize = iconSize,
                onClick = onVolumeDown
            )

            if (SettingsStore.overlayShowMedia) {
                Spacer(Modifier.height(2.dp))
                OverlayActionButton(
                    icon = Icons.Default.SkipNext,
                    tint = textColor,
                    bg = textColor.copy(alpha = 0.06f),
                    height = (38f * scale).dp,
                    iconSize = (20f * scale).dp,
                    onClick = onNextTrack
                )
                OverlayActionButton(
                    icon = Icons.Default.PlayArrow,
                    tint = accentBlue,
                    bg = accentBlue.copy(alpha = 0.14f),
                    height = (40f * scale).dp,
                    iconSize = (22f * scale).dp,
                    onClick = onPlayPause
                )
                OverlayActionButton(
                    icon = Icons.Default.SkipPrevious,
                    tint = textColor,
                    bg = textColor.copy(alpha = 0.06f),
                    height = (38f * scale).dp,
                    iconSize = (20f * scale).dp,
                    onClick = onPrevTrack
                )
            }

            if (SettingsStore.overlayShowMic) {
                Box(
                    modifier = Modifier
                        .size((46f * scale).dp)
                        .clip(CircleShape)
                        .background(
                            if (isVoiceActive) ComposeColor(0xFFEF4444) else accentBlue
                        )
                        .clickable { onVoiceClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Voice",
                        tint = ComposeColor.White,
                        modifier = Modifier.size((22f * scale).dp)
                    )
                }
                if (isVoiceActive && voiceStatus.isNotBlank()) {
                    Text(
                        text = voiceStatus,
                        color = textColor,
                        fontSize = 9.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun OverlayActionButton(
    icon: ImageVector,
    tint: ComposeColor,
    bg: ComposeColor,
    height: androidx.compose.ui.unit.Dp,
    iconSize: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}
