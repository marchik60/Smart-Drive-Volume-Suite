package com.smartvolume.pro.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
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
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.OverlayOrientation
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.SnapAnchor
import com.smartvolume.pro.data.SpeedSourceMode
import com.smartvolume.pro.ui.getActivePalette
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener as VoskRecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class SmartDriveService : Service(), LocationListener {

    private lateinit var audioManager: AudioManager
    private lateinit var locationManager: LocationManager
    private lateinit var windowManager: WindowManager
    private val handler = Handler(Looper.getMainLooper())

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

    private var hasRootAccess: Boolean? = null
    private var overlayView: View? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var overlayVolText: TextView? = null
    private var overlayPinBtn: TextView? = null
    private var btnPrevTrack: TextView? = null
    private var btnNextTrack: TextView? = null
    private var lastOverlayScale = 1.0f
    private var lastOverlayOrientation = OverlayOrientation.VERTICAL
    private var lastOverlayAnchor = SnapAnchor.LEFT
    private var lastNightState = true

    private var voskModel: Model? = null
    private var voskSpeechService: SpeechService? = null
    private var voskUnpackAttempted = false
    private var fallbackRecognizer: SpeechRecognizer? = null
    private var isListeningVoice = false
    private var activeWakeWordInRecognizer = ""

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            var usedCount = 0
            for (i in 0 until status.satelliteCount) {
                if (status.usedInFix(i)) usedCount++
            }
            SettingsStore.connectedSatellites = usedCount
        }
    }

    private val canReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val extras = intent.extras ?: return
            val keys = listOf("speed", "car_speed", "vehicle_speed", "value", "data")
            for (k in keys) {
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
                    if (devName.isNotEmpty() && (SettingsStore.carBluetoothName.isEmpty() ||
                                devName.contains(SettingsStore.carBluetoothName, ignoreCase = true))) {
                        SettingsStore.isCarConnected = true
                        AppLog.i("BT", "Подключено к авто: $devName")
                        if (SettingsStore.autoHotspotOnBt && !HardwareInfo.isHeadUnit()) {
                            HotspotAccessibilityService.triggerHotspotToggle(this@SmartDriveService, true)
                        }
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
                    if (SettingsStore.isCarConnected && (SettingsStore.carBluetoothName.isEmpty() ||
                                devName.contains(SettingsStore.carBluetoothName, ignoreCase = true))) {
                        SettingsStore.isCarConnected = false
                        saveParkingLocation()
                        if (SettingsStore.autoHotspotOnBt && !HardwareInfo.isHeadUnit()) {
                            HotspotAccessibilityService.triggerHotspotToggle(this@SmartDriveService, false)
                        }
                    }
                }
                TelephonyManager.ACTION_PHONE_STATE_CHANGED -> {
                    handleCallRouting(intent.getStringExtra(TelephonyManager.EXTRA_STATE))
                }
            }
        }
    }

    private val controlLoop = object : Runnable {
        override fun run() {
            updateMainLoop()
            val delay = if (HardwareInfo.isLowEndCpu()) 700L else 350L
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

        val initialVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        SettingsStore.baseVolume = initialVol
        if (SettingsStore.safeStartEnabled && SettingsStore.baseVolume > SettingsStore.safeStartVolume) {
            val diff = SettingsStore.baseVolume - SettingsStore.safeStartVolume
            repeat(diff.coerceAtMost(10)) { stepVolumeUniversal(up = false) }
            AppLog.i("AUDIO", "Безопасный старт: снижение на $diff шагов")
        }

        if (SettingsStore.overlayEnabled) showFloatingOverlay()
        if (SettingsStore.voiceAssistantEnabled) startVoiceEngine()

        AppLog.i("SERVICE", "Smart Drive Suite запущен. ${HardwareInfo.getPlatformSummary(this)}")
        handler.post(controlLoop)
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerReceivers() {
        try {
            val canFilter = IntentFilter().apply {
                addAction("com.syu.ms.canbus.speed")
                addAction("com.dudu.canbus.SPEED_CHANGED")
                addAction("com.ts.can.SPEED_INFO")
                addAction("com.tw.canbus.SPEED")
                addAction("android.intent.action.CAR_SPEED")
            }
            val driveFilter = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(canReceiver, canFilter, RECEIVER_EXPORTED)
                registerReceiver(driveEventsReceiver, driveFilter, RECEIVER_EXPORTED)
            } else {
                registerReceiver(canReceiver, canFilter)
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
        val resolvedNight = SettingsStore.resolveIsNight()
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

        // Авто-модем на смартфоне при скорости > 20 км/ч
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

        // Обновление плавающей панели: масштаб, ориентация, привязка, тема День/Ночь, живая громкость и кнопки треков
        if (SettingsStore.overlayEnabled) {
            val needRebuild = overlayView == null ||
                abs(lastOverlayScale - SettingsStore.overlayScale) > 0.02f ||
                lastOverlayOrientation != SettingsStore.overlayOrientation ||
                lastOverlayAnchor != SettingsStore.overlaySnapAnchor ||
                lastNightState != resolvedNight

            if (needRebuild) {
                removeFloatingOverlay()
                showFloatingOverlay()
            }

            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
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

        // Управление голосовым ассистентом
        val currentWake = SettingsStore.wakeWord.trim().lowercase().ifEmpty { "марчик" }
        if (SettingsStore.voiceAssistantEnabled) {
            if (!isListeningVoice) {
                startVoiceEngine()
            } else if (voskModel != null && activeWakeWordInRecognizer != currentWake) {
                stopVoiceEngine()
                startVoskRecognizer(voskModel!!)
            }
        } else {
            if (isListeningVoice) stopVoiceEngine()
            SettingsStore.voiceEngineStatus = "Выключен"
        }

        if (!SettingsStore.isEnabled) {
            SettingsStore.currentVolumeBoost = 0
            return
        }

        // Умный светофор
        if (SettingsStore.trafficLightMuteEnabled && calibratedSpeed < 2f && SettingsStore.activeSpeedSource != "ПОИСК") {
            if (stoppedSince == 0L) stoppedSince = now
            if (!isTrafficMuted && (now - stoppedSince) > 5000L) {
                isTrafficMuted = true
                repeat(2) { stepVolumeUniversal(up = false) }
                AppLog.i("AUDIO", "Умный светофор: приглушение -2")
            }
        } else {
            stoppedSince = 0L
            if (isTrafficMuted) {
                isTrafficMuted = false
                repeat(2) { stepVolumeUniversal(up = true) }
            }
        }

        // Плавная регулировка по кривой скорости
        val targetBoost = SettingsStore.calculateTargetBoost(calibratedSpeed)
        if (targetBoost != pendingTargetBoost) {
            pendingTargetBoost = targetBoost
            speedStableSince = now
        }

        val holdMillis = SettingsStore.smoothingSeconds * 1000L
        if (pendingTargetBoost != lastAppliedBoost && (now - speedStableSince) >= holdMillis) {
            if (pendingTargetBoost > lastAppliedBoost) {
                lastAppliedBoost += 1
                if (!isTrafficMuted) stepVolumeUniversal(up = true)
            } else {
                lastAppliedBoost -= 1
                if (!isTrafficMuted) stepVolumeUniversal(up = false)
            }
            SettingsStore.currentVolumeBoost = lastAppliedBoost
            speedStableSince = now
        }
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
                        AppLog.i("ROUTE", "Звонок перенаправлен в Bluetooth-гарнитуру: ${headset.productName}")
                    }
                }
            }
            TelephonyManager.EXTRA_STATE_IDLE -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    audioManager.clearCommunicationDevice()
                }
                handler.postDelayed({
                    sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
                    AppLog.i("ROUTE", "Звонок завершён: автовозобновление музыки")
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

    private fun applySnapAnchorToParams(params: WindowManager.LayoutParams) {
        val dm = resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        when (SettingsStore.overlaySnapAnchor) {
            SnapAnchor.LEFT -> {
                params.x = 12
                params.y = params.y.coerceIn(120, (h - 320).coerceAtLeast(120))
            }
            SnapAnchor.CENTER_V -> {
                params.x = (w / 2) - 90
                params.y = params.y.coerceIn(120, (h - 320).coerceAtLeast(120))
            }
            SnapAnchor.RIGHT -> {
                params.x = (w - 170).coerceAtLeast(12)
                params.y = params.y.coerceIn(120, (h - 320).coerceAtLeast(120))
            }
            SnapAnchor.TOP -> {
                params.y = 110
                params.x = params.x.coerceIn(24, (w - 420).coerceAtLeast(24))
            }
            SnapAnchor.CENTER_H -> {
                params.y = (h / 2) - 90
                params.x = params.x.coerceIn(24, (w - 420).coerceAtLeast(24))
            }
            SnapAnchor.BOTTOM -> {
                params.y = (h - 220).coerceAtLeast(110)
                params.x = params.x.coerceIn(24, (w - 420).coerceAtLeast(24))
            }
        }
        SettingsStore.overlayX = params.x
        SettingsStore.overlayY = params.y
    }

    /**
     * Плавающая панель («Пилюля»):
     * - Синхронизируется с темой День/Ночь
     * - Вертикальная или горизонтальная ориентация
     * - Ручка перетаскивания сверху + жёсткая привязка к краям/центру + кнопка «Закреп» снизу
     * - Реальная громкость + открытие системного слайдера при нажатии на цифру
     * - Кнопки треков только во время воспроизведения музыки + свайпы
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun showFloatingOverlay() {
        if (!Settings.canDrawOverlays(this) || overlayView != null) return
        try {
            val sc = SettingsStore.overlayScale
            val isHoriz = SettingsStore.overlayOrientation == OverlayOrientation.HORIZONTAL
            val palette = getActivePalette()

            lastOverlayScale = sc
            lastOverlayOrientation = SettingsStore.overlayOrientation
            lastOverlayAnchor = SettingsStore.overlaySnapAnchor
            lastNightState = SettingsStore.isNightActive

            val bgColorInt = if (SettingsStore.isNightActive) {
                Color.parseColor("#EB0F172A")
            } else {
                Color.parseColor("#F5FFFFFF")
            }
            val borderColorInt = when (SettingsStore.isNightActive) {
                true -> Color.parseColor("#38BDF8")
                false -> Color.parseColor("#0284C7")
            }
            val textColorInt = if (SettingsStore.isNightActive) Color.WHITE else Color.parseColor("#0F172A")
            val accentColorInt = if (SettingsStore.isNightActive) Color.parseColor("#38BDF8") else Color.parseColor("#2563EB")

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
                textSize = 16f * sc
                setTextColor(colorOverride ?: textColorInt)
                gravity = Gravity.CENTER
                setPadding((8 * sc).toInt(), (8 * sc).toInt(), (8 * sc).toInt(), (8 * sc).toInt())
                setOnClickListener { onClick() }
            }

            // Ручка перетаскивания сверху (или слева при горизонтальной ориентации)
            val dragHandle = TextView(this).apply {
                text = if (isHoriz) "⋮" else "⋯"
                textSize = 14f * sc
                setTextColor(accentColorInt)
                gravity = Gravity.CENTER
                setPadding((6 * sc).toInt(), (4 * sc).toInt(), (6 * sc).toInt(), (4 * sc).toInt())
            }

            val btnMinus = makeBtn("−") { stepVolumeUniversal(false) }

            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val volLabel = TextView(this).apply {
                text = if (SettingsStore.isMuted || curVol == 0) "MUTE" else "$curVol"
                textSize = 14f * sc
                setTextColor(accentColorInt)
                gravity = Gravity.CENTER
                setPadding((8 * sc).toInt(), (6 * sc).toInt(), (8 * sc).toInt(), (6 * sc).toInt())
                setOnClickListener {
                    // Открывает стандартную системную панель регулировки звука с ползунком
                    try {
                        audioManager.adjustStreamVolume(
                            AudioManager.STREAM_MUSIC,
                            AudioManager.ADJUST_SAME,
                            AudioManager.FLAG_SHOW_UI
                        )
                    } catch (_: Exception) { }
                }
            }
            overlayVolText = volLabel

            val btnPlus = makeBtn("+") { stepVolumeUniversal(true) }

            val initialMusicVis = if (audioManager.isMusicActive) View.VISIBLE else View.GONE
            val prevBtn = makeBtn("⏮") { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }.apply {
                visibility = initialMusicVis
            }
            val nextBtn = makeBtn("⏭") { sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) }.apply {
                visibility = initialMusicVis
            }
            btnPrevTrack = prevBtn
            btnNextTrack = nextBtn

            val btnMute = makeBtn("🔇") { toggleMute() }

            val pinBtn = makeBtn(if (SettingsStore.overlayPinned) "📌" else "🔓", accentColorInt) {
                SettingsStore.overlayPinned = !SettingsStore.overlayPinned
                overlayPinBtn?.text = if (SettingsStore.overlayPinned) "📌" else "🔓"
                SettingsStore.save(this)
            }
            overlayPinBtn = pinBtn

            container.addView(dragHandle)
            container.addView(btnMinus)
            container.addView(volLabel)
            container.addView(btnPlus)
            container.addView(prevBtn)
            container.addView(nextBtn)
            container.addView(btnMute)
            container.addView(pinBtn)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = SettingsStore.overlayX
                y = SettingsStore.overlayY
            }
            applySnapAnchorToParams(params)
            overlayParams = params

            var initX = 0
            var initY = 0
            var downX = 0f
            var downY = 0f
            var isDragging = false

            val dragAndSwipeListener = View.OnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initX = params.x
                        initY = params.y
                        downX = event.rawX
                        downY = event.rawY
                        isDragging = false
                        false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (SettingsStore.overlayPinned) return@OnTouchListener false
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        if (SettingsStore.overlaySwipesEnabled && !isHoriz && abs(dx) > 45f && abs(dx) > abs(dy) * 1.4f) {
                            true
                        } else if (abs(dx) > 16f || abs(dy) > 16f) {
                            isDragging = true
                            params.x = (initX + dx.toInt()).coerceAtLeast(0)
                            params.y = (initY + dy.toInt()).coerceAtLeast(0)
                            windowManager.updateViewLayout(container, params)
                            true
                        } else {
                            false
                        }
                    }
                    MotionEvent.ACTION_UP -> {
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        if (SettingsStore.overlaySwipesEnabled && abs(dx) > 60f && abs(dx) > abs(dy) * 1.3f) {
                            if (dx > 0) sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                            else sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                            true
                        } else if (isDragging && !SettingsStore.overlayPinned) {
                            SettingsStore.overlayX = params.x
                            SettingsStore.overlayY = params.y
                            applySnapAnchorToParams(params)
                            windowManager.updateViewLayout(container, params)
                            SettingsStore.save(this)
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }

            dragHandle.setOnTouchListener(dragAndSwipeListener)
            container.setOnTouchListener(dragAndSwipeListener)

            windowManager.addView(container, params)
            overlayView = container
            AppLog.i("OVERLAY", "Пилюля активна (${SettingsStore.overlayOrientation.title}, привязка: ${SettingsStore.overlaySnapAnchor.title})")
        } catch (e: Exception) {
            AppLog.e("OVERLAY", "Ошибка создания оверлея", e)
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

    /**
     * Запуск голосового ассистента: приоритетно встроенная офлайн-модель Vosk,
     * при отсутствии файлов модели в APK — автоматический переход на системный SpeechRecognizer.
     */
    private fun startVoiceEngine() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            SettingsStore.voiceEngineStatus = "Нет доступа к микрофону!"
            AppLog.e("VOICE", "Не выдано разрешение RECORD_AUDIO")
            return
        }
        if (isListeningVoice) return

        if (voskModel != null) {
            startVoskRecognizer(voskModel!!)
            return
        }

        if (voskUnpackAttempted) {
            startFallbackSpeechRecognizer()
            return
        }

        voskUnpackAttempted = true
        isListeningVoice = true
        SettingsStore.voiceEngineStatus = "Проверка офлайн-модели..."

        val hasModelFiles = try {
            val list = assets.list("model-ru")
            !list.isNullOrEmpty()
        } catch (_: Exception) { false }

        if (!hasModelFiles) {
            AppLog.w("VOICE", "Модель model-ru не найдена в assets, включаю системный распознаватель")
            isListeningVoice = false
            startFallbackSpeechRecognizer()
            return
        }

        StorageService.unpack(
            this,
            "model-ru",
            "model-ru",
            { model ->
                voskModel = model
                isListeningVoice = false
                if (SettingsStore.voiceAssistantEnabled) {
                    startVoskRecognizer(model)
                }
            },
            { exception ->
                isListeningVoice = false
                AppLog.w("VOICE", "Vosk недоступен (${exception.message}), резервный распознаватель")
                startFallbackSpeechRecognizer()
            }
        )
    }

    private fun startVoskRecognizer(model: Model) {
        if (isListeningVoice) return
        try {
            val wake = SettingsStore.wakeWord.trim().lowercase().ifEmpty { "марчик" }
            activeWakeWordInRecognizer = wake
            val grammar = """["$wake", "громче", "тише", "мут", "выключи звук", "включи звук", "дальше", "следующий", "назад", "предыдущий", "пауза", "стоп", "играй", "продолжи", "[unk]"]"""
            val recognizer = Recognizer(model, 16000.0f, grammar)
            voskSpeechService = SpeechService(recognizer, 16000.0f).apply {
                startListening(object : VoskRecognitionListener {
                    override fun onPartialResult(hypothesis: String?) {}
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
                        AppLog.w("VOICE", "Ошибка Vosk SpeechService, переход на системный")
                        startFallbackSpeechRecognizer()
                    }
                    override fun onTimeout() {}
                })
            }
            isListeningVoice = true
            SettingsStore.voiceEngineStatus = "Офлайн Vosk · имя «$wake»"
        } catch (e: Exception) {
            isListeningVoice = false
            AppLog.w("VOICE", "Ошибка создания Vosk Recognizer", e)
            startFallbackSpeechRecognizer()
        }
    }

    private fun startFallbackSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            SettingsStore.voiceEngineStatus = "Распознаватель речи недоступен на устройстве"
            return
        }
        val wake = SettingsStore.wakeWord.trim().lowercase().ifEmpty { "марчик" }
        activeWakeWordInRecognizer = wake
        isListeningVoice = true
        SettingsStore.voiceEngineStatus = "Системный голос · имя «$wake»"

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
                        if (SettingsStore.voiceAssistantEnabled) {
                            handler.postDelayed({
                                isListeningVoice = false
                                if (SettingsStore.voiceAssistantEnabled) startFallbackSpeechRecognizer()
                            }, 600L)
                        } else {
                            isListeningVoice = false
                        }
                    }
                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        matches?.firstOrNull()?.let { processVoicePhrase(it) }
                        isListeningVoice = false
                        if (SettingsStore.voiceAssistantEnabled) {
                            handler.postDelayed({ startFallbackSpeechRecognizer() }, 300L)
                        }
                    }
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }
                startListening(intent)
            }
        } catch (e: Exception) {
            isListeningVoice = false
            SettingsStore.voiceEngineStatus = "Ошибка запуска микрофона: ${e.message}"
        }
    }

    private fun processVoicePhrase(phrase: String) {
        val clean = phrase.lowercase().trim()
        val wake = SettingsStore.wakeWord.trim().lowercase().ifEmpty { "марчик" }
        SettingsStore.lastVoiceHeard = clean
        if (!clean.contains(wake)) return
        AppLog.i("VOICE", "Команда ($wake): «$clean»")

        when {
            clean.contains("громче") -> repeat(2) { stepVolumeUniversal(true) }
            clean.contains("тише") -> repeat(2) { stepVolumeUniversal(false) }
            clean.contains("выключи звук") || clean.contains("включи звук") || clean.contains("мут") -> toggleMute()
            clean.contains("дальше") || clean.contains("следующий") -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
            clean.contains("назад") || clean.contains("предыдущий") -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            clean.contains("пауза") || clean.contains("стоп") -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
            clean.contains("играй") || clean.contains("продолжи") -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
        }
    }

    private fun stopVoiceEngine() {
        isListeningVoice = false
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

    private fun stepVolumeUniversal(up: Boolean) {
        if (SettingsStore.isMuted && up) {
            SettingsStore.isMuted = false
        }
        val keyCode = if (up) KeyEvent.KEYCODE_VOLUME_UP else KeyEvent.KEYCODE_VOLUME_DOWN
        val direction = if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        try {
            val now = SystemClock.uptimeMillis()
            audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
            sendBroadcast(Intent(if (up) "com.syu.ms.action.VOLUME_UP" else "com.syu.ms.action.VOLUME_DOWN"))
            sendBroadcast(Intent(if (up) "com.ts.MainUI.VOLUME_UP" else "com.ts.MainUI.VOLUME_DOWN"))
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
            SettingsStore.baseVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (checkRootAvailable()) {
                Runtime.getRuntime().exec(arrayOf("su", "-c", "input keyevent $keyCode"))
            }
        } catch (e: Exception) {
            AppLog.e("AUDIO", "Ошибка шага громкости", e)
        }
    }

    private fun toggleMute() {
        try {
            val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (!SettingsStore.isMuted && current > 0) {
                SettingsStore.volumeBeforeMute = current
                SettingsStore.isMuted = true
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
            } else {
                SettingsStore.isMuted = false
                val restore = SettingsStore.volumeBeforeMute.coerceAtLeast(4)
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, restore, 0)
            }
            SettingsStore.baseVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        } catch (e: Exception) {
            AppLog.e("AUDIO", "Ошибка переключения Mute", e)
        }
    }

    private fun sendMediaKey(keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }

    private fun checkRootAvailable(): Boolean {
        hasRootAccess?.let { return it }
        val found = try {
            Runtime.getRuntime().exec(arrayOf("which", "su")).waitFor() == 0
        } catch (_: Exception) { false }
        hasRootAccess = found
        return found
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
            .setContentTitle("Smart Drive Suite активен")
            .setContentText("Автогромкость, оверлей и ассистент водителя")
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setOngoing(true)
            .build()
        startForeground(1001, notification)
    }

    override fun onDestroy() {
        handler.removeCallbacks(controlLoop)
        removeFloatingOverlay()
        stopVoiceEngine()
        try {
            unregisterReceiver(canReceiver)
            unregisterReceiver(driveEventsReceiver)
            locationManager.removeUpdates(this)
            locationManager.unregisterGnssStatusCallback(gnssCallback)
        } catch (_: Exception) { }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
