package com.smartvolume.pro.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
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
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.speech.RecognitionListener as AndroidSpeechListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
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
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.AudioControlMethod
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.OverlayOrientation
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.SnapAnchor
import com.smartvolume.pro.data.SpeedSourceMode
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener as VoskRecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class SmartDriveService : Service(), LocationListener {

    private lateinit var audioManager: AudioManager
    private lateinit var locationManager: LocationManager
    private lateinit var windowManager: WindowManager
    private val handler = Handler(Looper.getMainLooper())

    private var voiceWakeLock: PowerManager.WakeLock? = null
    private var isVoiceDucked = false
    private var duckStepsApplied = 0
    private var duckFocusRequest: AudioFocusRequest? = null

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

    private var mcuReportedVolume: Int? = null
    private var lastMcuReportTime = 0L
    private var trackedVolume = 12
    private var isStreamMusicFixedMax = false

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

    private var voskModel: Model? = null
    private var voskSpeechService: SpeechService? = null
    private var voiceInitInProgress = false
    private var fallbackRecognizer: SpeechRecognizer? = null
    private var isListeningVoice = false
    private var activeWakeWordInRecognizer = ""
    private var activeLangInRecognizer = false
    private var wakeWordArmedUntilMs = 0L
    private var lastVoiceCommandTimeMs = 0L

    private val restoreDuckRunnable = Runnable {
        releaseVoiceDucking()
    }

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            var usedCount = 0
            for (i in 0 until status.satelliteCount) {
                if (status.usedInFix(i)) usedCount++
            }
            SettingsStore.connectedSatellites = usedCount
        }
    }

    private val systemAndMcuReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val extras = intent.extras

            if (action == "android.media.VOLUME_CHANGED_ACTION" ||
                action.contains("VOLUME", ignoreCase = true) ||
                action.contains("vol", ignoreCase = true)
            ) {
                if (extras != null) {
                    val volKeys = listOf(
                        "volume", "vol", "cur_vol", "current_volume",
                        "android.media.EXTRA_VOLUME_STREAM_VALUE", "value", "arg1"
                    )
                    for (vk in volKeys) {
                        if (extras.containsKey(vk)) {
                            val raw = extras.get(vk)
                            val parsedVol = when (raw) {
                                is Int -> raw
                                is Float -> raw.toInt()
                                is String -> raw.toIntOrNull() ?: -1
                                else -> -1
                            }
                            if (parsedVol in 0..60) {
                                // Игнорируем фейковый 25 от STREAM_MUSIC, если это не MCU-событие на FYT/DUDU
                                val isSystemStreamAction = action == "android.media.VOLUME_CHANGED_ACTION"
                                if (isSystemStreamAction && isStreamMusicFixedMax && parsedVol == audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) {
                                    continue
                                }
                                mcuReportedVolume = parsedVol
                                lastMcuReportTime = System.currentTimeMillis()
                                trackedVolume = parsedVol
                                SettingsStore.baseVolume = parsedVol
                                overlayVolText?.text = if (SettingsStore.isMuted || parsedVol == 0) "MUTE" else "$parsedVol"
                                break
                            }
                        }
                    }
                }
            }

            if (extras != null) {
                val speedKeys = listOf("speed", "car_speed", "vehicle_speed", "value", "data")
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
                        if (spd in 0f..320f && !action.contains("VOLUME", ignoreCase = true)) {
                            if (lastCanTime == 0L) AppLog.i("CAN", "Активен CAN-канал: $action")
                            lastCanSpeed = spd
                            lastCanTime = System.currentTimeMillis()
                            return
                        }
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
            val delay = if (HardwareInfo.isLowEndCpu()) 600L else 300L
            handler.postDelayed(this, delay)
        }
    }

    override fun onCreate() {
        super.onCreate()
        SettingsStore.load(this)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        startForegroundNotification()
        registerReceivers()
        startGpsUpdates()

        detectAndLockAudioMethod(forceRedetect = SettingsStore.audioControlMethod == AudioControlMethod.AUTO)

        val sysVol = readRealCurrentVolume()
        trackedVolume = sysVol
        SettingsStore.baseVolume = sysVol

        if (SettingsStore.safeStartEnabled && trackedVolume > SettingsStore.safeStartVolume) {
            val diff = trackedVolume - SettingsStore.safeStartVolume
            repeat(diff.coerceAtMost(10)) { stepVolumeUniversal(up = false, showUi = false) }
            AppLog.i("AUDIO", "Безопасный старт: снижение на $diff шагов")
        }

        if (SettingsStore.overlayEnabled) showFloatingOverlay()
        if (SettingsStore.voiceAssistantEnabled) startVoiceEngine()

        AppLog.i("SERVICE", "Smart Drive Suite запущен. Метод звука: ${SettingsStore.audioControlMethod.id}")
        handler.post(controlLoop)
    }

    /**
     * Автоматический подбор и запоминание рабочего способа регулировки громкости.
     * На FYT/DUDU/Teyes STREAM_MUSIC всегда зафиксирован на максимуме (например 25/25 или 15/15),
     * поэтому мы определяем это и включаем универсальный MCU + KeyEvent + Broadcast режим.
     */
    fun detectAndLockAudioMethod(forceRedetect: Boolean = false) {
        val sysMusic = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val sysMax = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val isHu = HardwareInfo.isHeadUnit()

        // Проверяем, залочен ли Android микшер на 100% (характерно для Teyes / DUDU / FYT / Topway)
        isStreamMusicFixedMax = isHu && (sysMusic == sysMax) && (sysMax in listOf(15, 25, 30, 36, 40))

        if (!forceRedetect && SettingsStore.audioControlMethod != AudioControlMethod.AUTO) {
            SettingsStore.maxVolumeSteps = if (isStreamMusicFixedMax) 36 else sysMax.coerceAtLeast(15)
            return
        }

        val chosen = when {
            isStreamMusicFixedMax || isHu -> {
                SettingsStore.maxVolumeSteps = 36
                AudioControlMethod.BROADCAST_UNIVERSAL
            }
            else -> {
                // Проверяем реальный отклик стандартного AudioManager без изменения итоговой громкости
                val canAdjustStandard = !audioManager.isVolumeFixed
                SettingsStore.maxVolumeSteps = sysMax.coerceAtLeast(15)
                if (canAdjustStandard) AudioControlMethod.ANDROID_STANDARD else AudioControlMethod.BROADCAST_UNIVERSAL
            }
        }

        SettingsStore.audioControlMethod = chosen
        SettingsStore.detectedAudioBackend = chosen.titleRu
        SettingsStore.save(this)
        AppLog.i("AUDIO", "Автоподбор канала звука завершён и сохранён: ${chosen.id} (fixedMax=$isStreamMusicFixedMax)")
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerReceivers() {
        try {
            val sysFilter = IntentFilter().apply {
                addAction("android.media.VOLUME_CHANGED_ACTION")
                addAction("com.syu.ms.canbus.speed")
                addAction("com.syu.ms.action.VOLUME_CHANGED")
                addAction("com.dudu.canbus.SPEED_CHANGED")
                addAction("com.dudu.VOLUME_CHANGED")
                addAction("com.dudu.action.VOLUME_CHANGED")
                addAction("com.ts.can.SPEED_INFO")
                addAction("com.ts.MainUI.VOLUME_CHANGED")
                addAction("com.tw.canbus.SPEED")
                addAction("android.intent.action.CAR_SPEED")
            }
            val driveFilter = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
                addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(systemAndMcuReceiver, sysFilter, RECEIVER_EXPORTED)
                registerReceiver(driveEventsReceiver, driveFilter, RECEIVER_EXPORTED)
            } else {
                registerReceiver(systemAndMcuReceiver, sysFilter)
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

    @SuppressLint("PrivateApi")
    private fun readSystemPropertyInt(key: String): Int {
        return try {
            val spClass = Class.forName("android.os.SystemProperties")
            val getMethod = spClass.getMethod("get", String::class.java, String::class.java)
            val raw = getMethod.invoke(null, key, "") as? String ?: ""
            raw.trim().toIntOrNull() ?: -1
        } catch (_: Exception) {
            -1
        }
    }

    private fun readRealCurrentVolume(): Int {
        val now = System.currentTimeMillis()
        val mcuVol = mcuReportedVolume
        if (mcuVol != null && (now - lastMcuReportTime) < 15000L) {
            return mcuVol
        }

        // 1. Проверяем системные настройки FYT / DUDU / Teyes / Topway
        val settingKeys = listOf(
            "volume_music_speaker",
            "com.syu.ms.vol",
            "dudu_volume",
            "mcu_volume",
            "car_volume",
            "media_volume"
        )
        for (k in settingKeys) {
            val v = try {
                Settings.System.getInt(contentResolver, k, -1)
            } catch (_: Exception) { -1 }
            if (v in 0..60) return v
        }

        // 2. Проверяем системные свойства FYT / DUDU через SystemProperties
        val propKeys = listOf("persist.sys.fyt.vol", "sys.fyt.cur_vol", "persist.sys.volume", "sys.mcu.volume")
        for (pk in propKeys) {
            val pv = readSystemPropertyInt(pk)
            if (pv in 0..60) return pv
        }

        // 3. Если на ГУ STREAM_MUSIC жёстко зафиксирован на 25, возвращаем наш отслеживаемый MCU-уровень
        val sysMusic = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val sysMax = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (isStreamMusicFixedMax && sysMusic == sysMax) {
            return trackedVolume.coerceIn(0, SettingsStore.maxVolumeSteps)
        }

        SettingsStore.maxVolumeSteps = sysMax.coerceAtLeast(15)
        return sysMusic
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
                gpsValid -> {
                    SettingsStore.activeSpeedSource = "GPS"
                    lastGpsSpeed
                }
                canValid -> {
                    SettingsStore.activeSpeedSource = "CAN"
                    lastCanSpeed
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

            val curVol = readRealCurrentVolume()
            trackedVolume = curVol
            SettingsStore.baseVolume = curVol
            overlayVolText?.text = if (SettingsStore.isMuted || curVol == 0) "MUTE" else "$curVol"
            overlayPinBtn?.text = if (SettingsStore.overlayPinned) "📌" else "🔓"

            val musicPlaying = audioManager.isMusicActive
            val vis = if (musicPlaying) View.VISIBLE else View.GONE
            if (btnPrevTrack?.visibility != vis) btnPrevTrack?.visibility = vis
            if (btnNextTrack?.visibility != vis) btnNextTrack?.visibility = vis
        } else if (overlayView != null) {
            removeFloatingOverlay()
        }

        val currentWake = SettingsStore.wakeWord.trim().lowercase().ifEmpty { "марчик" }
        val wantEn = AppStrings.isEnglish()
        if (SettingsStore.voiceAssistantEnabled) {
            acquireVoiceWakeLock()
            if (!isListeningVoice && !voiceInitInProgress) {
                startVoiceEngine()
            } else if (voskModel != null && (activeWakeWordInRecognizer != currentWake || activeLangInRecognizer != wantEn)) {
                stopVoiceEngine()
                startVoiceEngine()
            }
        } else {
            releaseVoiceWakeLock()
            if (isListeningVoice) stopVoiceEngine()
            SettingsStore.voiceEngineStatus = AppStrings.tr("Выключен", "Disabled")
        }

        if (!SettingsStore.isEnabled) {
            SettingsStore.currentVolumeBoost = 0
            return
        }

        if (SettingsStore.trafficLightMuteEnabled && calibratedSpeed < 2f && SettingsStore.activeSpeedSource != "ПОИСК") {
            if (stoppedSince == 0L) stoppedSince = now
            if (!isTrafficMuted && (now - stoppedSince) > 5000L) {
                isTrafficMuted = true
                repeat(2) { stepVolumeUniversal(up = false, showUi = false) }
                AppLog.i("AUDIO", "Умный светофор: приглушение -2")
            }
        } else {
            stoppedSince = 0L
            if (isTrafficMuted) {
                isTrafficMuted = false
                repeat(2) { stepVolumeUniversal(up = true, showUi = false) }
            }
        }

        val targetBoost = SettingsStore.calculateTargetBoost(calibratedSpeed)
        if (targetBoost != pendingTargetBoost) {
            pendingTargetBoost = targetBoost
            speedStableSince = now
        }

        val holdMillis = SettingsStore.smoothingSeconds * 1000L
        if (pendingTargetBoost != lastAppliedBoost && (now - speedStableSince) >= holdMillis) {
            if (pendingTargetBoost > lastAppliedBoost) {
                lastAppliedBoost += 1
                if (!isTrafficMuted && !isVoiceDucked) stepVolumeUniversal(up = true, showUi = false)
            } else {
                lastAppliedBoost -= 1
                if (!isTrafficMuted && !isVoiceDucked) stepVolumeUniversal(up = false, showUi = false)
            }
            SettingsStore.currentVolumeBoost = lastAppliedBoost
            speedStableSince = now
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

    private fun triggerVoiceWakeDucking() {
        handler.removeCallbacks(restoreDuckRunnable)
        handler.postDelayed(restoreDuckRunnable, 1800L)

        if (isVoiceDucked) return
        isVoiceDucked = true

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .build()
                duckFocusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }

            val cur = readRealCurrentVolume()
            val steps = cur.coerceAtMost(3)
            duckStepsApplied = steps
            repeat(steps) {
                stepVolumeUniversal(up = false, showUi = false)
            }
        } catch (_: Exception) { }
    }

    private fun releaseVoiceDucking() {
        if (!isVoiceDucked) return
        isVoiceDucked = false
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                duckFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                duckFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(null)
            }
            val steps = duckStepsApplied
            duckStepsApplied = 0
            repeat(steps) {
                stepVolumeUniversal(up = true, showUi = false)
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

    private fun saveParkingLocation() {
        val lat = SettingsStore.lastLatitude ?: return
        val lon = SettingsStore.lastLongitude ?: return
        SettingsStore.parkedLat = lat
        SettingsStore.parkedLon = lon
        SettingsStore.parkedTime = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date())
        SettingsStore.save(this)
        AppLog.i("PARK", "Авто припарковано: $lat, $lon (${SettingsStore.parkedTime})")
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
            val isNight = SettingsStore.isNightActive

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

            val btnMinus = makeBtn("−") { stepVolumeUniversal(up = false, showUi = true) }
            val btnPlus = makeBtn("+") { stepVolumeUniversal(up = true, showUi = true) }

            val curVol = readRealCurrentVolume()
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

            val btnMute = makeBtn("🔇") { toggleMute() }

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
            AppLog.e("OVERLAY", "Ошибка создания пилюли", e)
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

    private fun findVoskModelDir(rootDir: File): File? {
        if (!rootDir.exists() || !rootDir.isDirectory) return null
        if (File(rootDir, "am/final.mdl").exists() || File(rootDir, "conf/model.conf").exists()) {
            return rootDir
        }
        rootDir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                val found = findVoskModelDir(child)
                if (found != null) return found
            }
        }
        return null
    }

    private fun copyAssetFolder(assetPath: String, targetDir: File): Boolean {
        val list = try {
            assets.list(assetPath)
        } catch (_: Exception) {
            null
        } ?: return false

        if (list.isEmpty()) {
            targetDir.parentFile?.mkdirs()
            assets.open(assetPath).use { input ->
                FileOutputStream(targetDir).use { output ->
                    input.copyTo(output)
                }
            }
            return true
        } else {
            targetDir.mkdirs()
            var copiedAny = false
            for (child in list) {
                val subAsset = if (assetPath.isEmpty()) child else "$assetPath/$child"
                val subTarget = File(targetDir, child)
                if (copyAssetFolder(subAsset, subTarget)) {
                    copiedAny = true
                }
            }
            return copiedAny
        }
    }

    private fun startVoiceEngine() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            SettingsStore.voiceEngineStatus = AppStrings.tr("Нет разрешения на микрофон!", "Microphone permission denied!")
            AppLog.e("VOICE", "Не выдано разрешение RECORD_AUDIO", null)
            return
        }
        if (isListeningVoice || voiceInitInProgress) return

        val wantEn = AppStrings.isEnglish()
        if (voskModel != null && activeLangInRecognizer == wantEn) {
            startVoskRecognizer(voskModel!!)
            return
        } else if (voskModel != null && activeLangInRecognizer != wantEn) {
            voskModel = null
        }

        voiceInitInProgress = true
        SettingsStore.voiceEngineStatus = AppStrings.tr("Проверка офлайн-модели...", "Checking offline model...")

        Thread {
            val folderName = if (wantEn) "vosk-model-en" else "vosk-model-ru"
            val assetName = if (wantEn) "model-en" else "model-ru"
            val localModelsRoot = File(filesDir, folderName)
            var readyModelDir = findVoskModelDir(localModelsRoot)

            if (readyModelDir == null) {
                handler.post {
                    SettingsStore.voiceEngineStatus = AppStrings.tr("Установка встроенной модели...", "Installing built-in voice model...")
                }
                val copied = try {
                    copyAssetFolder(assetName, localModelsRoot)
                } catch (e: Exception) {
                    AppLog.w("VOICE", "Ошибка копирования assets/$assetName: ${e.message}")
                    false
                }
                if (copied) {
                    readyModelDir = findVoskModelDir(localModelsRoot)
                }
            }

            if (readyModelDir == null && wantEn) {
                val ruRoot = File(filesDir, "vosk-model-ru")
                readyModelDir = findVoskModelDir(ruRoot)
                if (readyModelDir == null && copyAssetFolder("model-ru", ruRoot)) {
                    readyModelDir = findVoskModelDir(ruRoot)
                }
            }

            if (readyModelDir != null) {
                try {
                    val model = Model(readyModelDir!!.absolutePath)
                    voskModel = model
                    activeLangInRecognizer = wantEn
                    handler.post {
                        voiceInitInProgress = false
                        if (SettingsStore.voiceAssistantEnabled) {
                            startVoskRecognizer(model)
                        }
                    }
                    return@Thread
                } catch (e: Exception) {
                    AppLog.w("VOICE", "Ошибка инициализации Model: ${e.message}")
                }
            }

            handler.post {
                voiceInitInProgress = false
                SettingsStore.voiceEngineStatus = AppStrings.tr("Системное распознавание речи", "System speech recognizer")
                startFallbackSpeechRecognizer()
            }
        }.start()
    }

    private fun startVoskRecognizer(model: Model) {
        if (isListeningVoice) return
        try {
            val rawWake = SettingsStore.wakeWord.trim().lowercase().ifEmpty { "марчик" }
            activeWakeWordInRecognizer = rawWake
            val wakeVariants = AppStrings.getWakeWordVariants(rawWake)

            val allTokens = LinkedHashSet<String>()
            wakeVariants.forEach { variant ->
                variant.split(" ").filter { it.isNotBlank() }.forEach { allTokens.add(it) }
                allTokens.add(variant)
            }
            allTokens.addAll(
                listOf(
                    "громче", "тише", "выключи звук", "включи звук",
                    "дальше", "следующий трек", "назад", "предыдущий трек", "пауза", "продолжи",
                    "louder", "volume up", "quieter", "volume down", "mute", "unmute",
                    "next track", "skip track", "previous track", "pause music", "play music", "resume music",
                    "[unk]"
                )
            )
            val grammarJson = allTokens.joinToString(prefix = "[", postfix = "]") { "\"$it\"" }

            val recognizer = Recognizer(model, 16000.0f, grammarJson)
            voskSpeechService = SpeechService(recognizer, 16000.0f).apply {
                startListening(object : VoskRecognitionListener {
                    override fun onPartialResult(hypothesis: String?) {
                        val partial = try {
                            JSONObject(hypothesis ?: "{}").optString("partial", "")
                        } catch (_: Exception) { "" }
                        if (partial.isNotEmpty() && partial != "[unk]") {
                            val variants = AppStrings.getWakeWordVariants(SettingsStore.wakeWord)
                            val pLow = partial.lowercase().trim()
                            if (variants.any { v -> v.length >= 3 && pLow.split(" ").any { w -> w == v } }) {
                                wakeWordArmedUntilMs = System.currentTimeMillis() + 4500L
                                handler.post { triggerVoiceWakeDucking() }
                            }
                        }
                    }
                    override fun onResult(hypothesis: String?) {
                        val text = try {
                            JSONObject(hypothesis ?: "{}").optString("text", "")
                        } catch (_: Exception) { "" }
                        if (text.isNotEmpty() && text != "[unk]") {
                            processVoicePhrase(text)
                        }
                    }
                    override fun onFinalResult(hypothesis: String?) {}
                    override fun onError(e: Exception?) {
                        isListeningVoice = false
                        AppLog.w("VOICE", "Ошибка Vosk (${e?.message})")
                    }
                    override fun onTimeout() {}
                })
            }
            isListeningVoice = true
            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Офлайн Vosk активен · «$rawWake»",
                "Offline Vosk active · «$rawWake»"
            )
        } catch (e: Exception) {
            isListeningVoice = false
            SettingsStore.voiceEngineStatus = "Vosk error: ${e.message}"
        }
    }

    private fun startFallbackSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            SettingsStore.voiceEngineStatus = AppStrings.tr("Системный голос недоступен", "System voice unavailable")
            return
        }
        val wake = SettingsStore.wakeWord.trim().lowercase().ifEmpty { "марчик" }
        activeWakeWordInRecognizer = wake
        isListeningVoice = true
        SettingsStore.voiceEngineStatus = AppStrings.tr("Системный голос · «$wake»", "System voice · «$wake»")

        try {
            fallbackRecognizer?.destroy()
            fallbackRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : AndroidSpeechListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onError(error: Int) {
                        isListeningVoice = false
                        if (SettingsStore.voiceAssistantEnabled) {
                            handler.postDelayed({
                                if (SettingsStore.voiceAssistantEnabled) startFallbackSpeechRecognizer()
                            }, 1200L)
                        }
                    }
                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        matches?.firstOrNull()?.let { processVoicePhrase(it) }
                        isListeningVoice = false
                        if (SettingsStore.voiceAssistantEnabled) {
                            handler.postDelayed({ startFallbackSpeechRecognizer() }, 400L)
                        }
                    }
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (AppStrings.isEnglish()) "en-US" else "ru-RU")
                }
                startListening(intent)
            }
        } catch (e: Exception) {
            isListeningVoice = false
            SettingsStore.voiceEngineStatus = "Mic error: ${e.message}"
        }
    }

    private fun processVoicePhrase(phrase: String) {
        val clean = phrase.lowercase().replace("[unk]", "").trim()
        if (clean.length < 4) return

        val variants = AppStrings.getWakeWordVariants(SettingsStore.wakeWord)
        val now = System.currentTimeMillis()
        val words = clean.split(Regex("\\s+")).filter { it.isNotBlank() }

        // Проверяем точное совпадение слова-имени (а не случайной подстроки внутри шума)
        val hasWake = variants.any { v ->
            v.length >= 3 && (words.contains(v) || clean.startsWith("$v ") || clean == v)
        }

        if (hasWake) {
            wakeWordArmedUntilMs = now + 4500L
            triggerVoiceWakeDucking()
            SettingsStore.lastVoiceHeard = clean
        }

        val canExecute = !SettingsStore.voiceRequireWakeWord ||
            hasWake ||
            now <= wakeWordArmedUntilMs

        if (!canExecute) return

        // Анти-дребезг: защита от повторного срабатывания на эхо/шум чаще чем раз в 1.8 сек
        if ((now - lastVoiceCommandTimeMs) < 1800L) return

        // Если имя не требовалось и не произносилось, игнорируем одиночные короткие слова при играющем динамике телефона
        if (!hasWake && now > wakeWordArmedUntilMs) {
            val isPhoneSpeakerPlaying = !HardwareInfo.isHeadUnit() && !SettingsStore.isCarConnected && audioManager.isMusicActive
            if (isPhoneSpeakerPlaying && words.size < 2) {
                return
            }
        }

        var hasCommand = true
        when {
            clean.contains("громче") || clean.contains("louder") || clean.contains("volume up") -> {
                releaseVoiceDucking()
                repeat(2) { stepVolumeUniversal(up = true, showUi = true) }
            }
            clean.contains("тише") || clean.contains("quieter") || clean.contains("volume down") -> {
                releaseVoiceDucking()
                repeat(2) { stepVolumeUniversal(up = false, showUi = true) }
            }
            clean.contains("выключи звук") || clean.contains("включи звук") ||
                clean.contains("mute") || clean.contains("unmute") -> {
                releaseVoiceDucking()
                toggleMute()
            }
            clean.contains("дальше") || clean.contains("следующий") ||
                clean.contains("next track") || clean.contains("skip track") ||
                (hasWake && (clean.contains("next") || clean.contains("skip"))) -> {
                releaseVoiceDucking()
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
            }
            clean.contains("назад") || clean.contains("предыдущий") ||
                clean.contains("previous track") ||
                (hasWake && (clean.contains("previous") || clean.contains("back"))) -> {
                releaseVoiceDucking()
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            }
            clean.contains("пауза") || clean.contains("pause music") ||
                (hasWake && (clean.contains("pause") || clean.contains("stop"))) -> {
                releaseVoiceDucking()
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
            }
            clean.contains("продолжи") || clean.contains("play music") || clean.contains("resume music") ||
                (hasWake && (clean.contains("play") || clean.contains("resume"))) -> {
                releaseVoiceDucking()
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
            }
            else -> hasCommand = false
        }

        if (hasCommand) {
            wakeWordArmedUntilMs = 0L
            lastVoiceCommandTimeMs = now
            SettingsStore.lastVoiceHeard = clean
            AppLog.i("VOICE", "Выполнена команда: «$clean»")
        }
    }

    private fun stopVoiceEngine() {
        isListeningVoice = false
        releaseVoiceDucking()
        try {
            voskSpeechService?.stop()
            voskSpeechService?.shutdown()
            voskSpeechService = null
        } catch (_: Exception) { }
        try {
            fallbackRecognizer?.stopListening()
            fallbackRecognizer?.destroy()
            fallbackRecognizer = null
        } catch (_: Exception) { }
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
            // Бродкасты для DUDU OS / FYT / Teyes / Topway
            sendBroadcast(Intent("com.syu.ms.action.SHOW_VOLUME"))
            sendBroadcast(Intent("com.dudu.action.SHOW_VOLUME_BAR"))
            sendBroadcast(Intent("com.dudu.os.SHOW_VOLUME"))
            sendBroadcast(Intent("com.ts.MainUI.SHOW_VOLUME"))
            sendBroadcast(Intent("com.tw.service.SHOW_VOLUME"))

            // Если на FYT/DUDU системный ползунок не всплыл — открываем экран звука или системный контроллер
            if (isStreamMusicFixedMax) {
                val volPanelIntent = Intent("android.settings.panel.action.VOLUME").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (volPanelIntent.resolveActivity(packageManager) != null) {
                    startActivity(volPanelIntent)
                }
            }
        } catch (e: Exception) {
            AppLog.e("AUDIO", "Не удалось открыть системный слайдер", e)
        }
    }

    private fun writeSystemVolumeIfAllowed(newVol: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(this)) return
        try {
            Settings.System.putInt(contentResolver, "volume_music_speaker", newVol)
            Settings.System.putInt(contentResolver, "com.syu.ms.vol", newVol)
            Settings.System.putInt(contentResolver, "dudu_volume", newVol)
        } catch (_: Exception) { }
    }

    private fun stepVolumeUniversal(up: Boolean, showUi: Boolean) {
        if (SettingsStore.isMuted && up) {
            SettingsStore.isMuted = false
        }
        val direction = if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        val keyCode = if (up) KeyEvent.KEYCODE_VOLUME_UP else KeyEvent.KEYCODE_VOLUME_DOWN
        val flags = if (showUi) AudioManager.FLAG_SHOW_UI else 0
        val method = SettingsStore.audioControlMethod

        try {
            // 1. Стандартный Android AudioManager (по всем основным потокам для совместимости с ГУ)
            if (method == AudioControlMethod.ANDROID_STANDARD || method == AudioControlMethod.BROADCAST_UNIVERSAL || method == AudioControlMethod.AUTO) {
                audioManager.adjustSuggestedStreamVolume(direction, AudioManager.STREAM_MUSIC, flags)
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, flags)
                if (isStreamMusicFixedMax) {
                    audioManager.adjustStreamVolume(AudioManager.STREAM_SYSTEM, direction, 0)
                    audioManager.adjustStreamVolume(AudioManager.STREAM_NOTIFICATION, direction, 0)
                }
            }

            // 2. Аппаратные KeyEvent (работают в DUDU OS / FYT / Teyes MCU)
            val now = SystemClock.uptimeMillis()
            audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))

            // 3. MCU / CAN / OEM бродкасты (FYT / SYU / DUDU / Topway / TS / Microntek)
            if (method == AudioControlMethod.FYT_DUDU_MCU || method == AudioControlMethod.BROADCAST_UNIVERSAL || isStreamMusicFixedMax) {
                val volActions = if (up) {
                    listOf(
                        "com.syu.ms.action.VOLUME_UP",
                        "com.dudu.service.VOLUME_UP",
                        "com.dudu.action.VOLUME_UP",
                        "com.ts.MainUI.VOLUME_UP",
                        "com.tw.service.VOLUME_UP",
                        "com.microntek.VOLUME_UP"
                    )
                } else {
                    listOf(
                        "com.syu.ms.action.VOLUME_DOWN",
                        "com.dudu.service.VOLUME_DOWN",
                        "com.dudu.action.VOLUME_DOWN",
                        "com.ts.MainUI.VOLUME_DOWN",
                        "com.tw.service.VOLUME_DOWN",
                        "com.microntek.VOLUME_DOWN"
                    )
                }
                volActions.forEach { act ->
                    sendBroadcast(Intent(act).apply {
                        putExtra("key", if (up) 24 else 25)
                        putExtra("cmd", if (up) "vol_up" else "vol_down")
                    })
                }
            }

            val maxSteps = SettingsStore.maxVolumeSteps.coerceAtLeast(15)
            val currentRead = readRealCurrentVolume()
            val sysMax = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

            trackedVolume = if (!isStreamMusicFixedMax && currentRead != trackedVolume && currentRead != sysMax) {
                currentRead
            } else {
                (trackedVolume + if (up) 1 else -1).coerceIn(0, maxSteps)
            }

            if (isStreamMusicFixedMax) {
                writeSystemVolumeIfAllowed(trackedVolume)
            }

            SettingsStore.baseVolume = trackedVolume
            overlayVolText?.text = if (SettingsStore.isMuted || trackedVolume == 0) "MUTE" else "$trackedVolume"
        } catch (e: Exception) {
            AppLog.e("AUDIO", "Ошибка изменения громкости", e)
        }
    }

    private fun toggleMute() {
        try {
            val current = readRealCurrentVolume()
            if (!SettingsStore.isMuted && current > 0) {
                SettingsStore.volumeBeforeMute = current
                SettingsStore.isMuted = true
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                val now = SystemClock.uptimeMillis()
                audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, 0))
                audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_VOLUME_MUTE, 0))
                sendBroadcast(Intent("com.syu.ms.action.MUTE"))
                sendBroadcast(Intent("com.dudu.action.MUTE"))
                trackedVolume = 0
            } else {
                SettingsStore.isMuted = false
                val restore = SettingsStore.volumeBeforeMute.coerceAtLeast(4)
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                val now = SystemClock.uptimeMillis()
                audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, 0))
                audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_VOLUME_MUTE, 0))
                sendBroadcast(Intent("com.syu.ms.action.UNMUTE"))
                sendBroadcast(Intent("com.dudu.action.UNMUTE"))
                trackedVolume = restore
            }
            SettingsStore.baseVolume = trackedVolume
            overlayVolText?.text = if (SettingsStore.isMuted || trackedVolume == 0) "MUTE" else "$trackedVolume"
        } catch (e: Exception) {
            AppLog.e("AUDIO", "Ошибка переключения Mute", e)
        }
    }

    private fun sendMediaKey(keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }

    private fun startForegroundNotification() {
        val channelId = "smart_drive_suite_channel"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(channelId, "Smart Drive Suite", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Smart Drive Suite")
            .setContentText(AppStrings.tr("Автогромкость, пилюля и голосовой ассистент", "Auto volume, floating pill & voice assistant"))
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                startForeground(
                    1001,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } catch (_: Exception) {
                startForeground(1001, notification)
            }
        } else {
            startForeground(1001, notification)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(controlLoop)
        handler.removeCallbacks(restoreDuckRunnable)
        releaseVoiceWakeLock()
        removeFloatingOverlay()
        stopVoiceEngine()
        try {
            unregisterReceiver(systemAndMcuReceiver)
            unregisterReceiver(driveEventsReceiver)
            locationManager.removeUpdates(this)
            locationManager.unregisterGnssStatusCallback(gnssCallback)
        } catch (_: Exception) { }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
