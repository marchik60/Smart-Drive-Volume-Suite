package com.smartvolume.pro.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.media.MediaRecorder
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
import com.smartvolume.pro.data.OverlayOrientation
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.pro.ProDriveFeaturesManager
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
    }

    private lateinit var overlayGuard: OverlayLifecycleGuard
    private val mainHandler = Handler(Looper.getMainLooper())

    // Голосовой движок
    private var voiceEngine: OfflineVoiceEngine? = null
    private var isVoiceEngineStarted: Boolean = false

    private var locationManager: LocationManager? = null
    private var volumeTextView: TextView? = null
    private var muteButtonView: ImageButton? = null
    private var trackTickerTextView: TextView? = null
    private var lastOverlayConfigKey: String = ""
    private var lastPlayingState: Boolean? = null

    private var volumeObserver: ContentObserver? = null

    // Экстренная видеозапись (Инспектор)
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var mediaRecorder: MediaRecorder? = null
    private var activeRecordSurface: Surface? = null

    private val systemVolumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == "android.media.VOLUME_CHANGED_ACTION" ||
                action == "com.fyt.systemui.action.VOLUME_CHANGED" ||
                action == "com.syu.ms.action.VOLUME_CHANGED"
            ) {
                VolumeController.onExternalVolumeChanged(this@SmartDriveService)
                updateOverlayVolumeText()
            }
        }
    }

    private val screenUnlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_USER_PRESENT || intent?.action == Intent.ACTION_SCREEN_ON) {
                if (SettingsStore.isSafeStartActive) {
                    VolumeController.applySafeStartImmediate(this@SmartDriveService)
                    updateOverlayVolumeText()
                }
            }
        }
    }

    private val gpsListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val speedKmh = if (location.hasSpeed()) {
                (location.speed * 3.6f).roundToInt().coerceAtLeast(0)
            } else {
                0
            }
            SettingsStore.hasGpsFix = true
            SettingsStore.currentSpeedKmh = speedKmh
            SettingsStore.lastLatitude = location.latitude
            SettingsStore.lastLongitude = location.longitude

            val boost = SettingsStore.calculateTargetBoost(speedKmh.toFloat())
            VolumeController.applyAutoVolumeTick(this@SmartDriveService, boost)
            ProDriveFeaturesManager.onSpeedUpdated(this@SmartDriveService, speedKmh)
            updateOverlayVolumeText()
        }

        override fun onProviderEnabled(provider: String) {
            AppLog.i("GPS", "Провайдер GPS включён")
        }

        override fun onProviderDisabled(provider: String) {
            SettingsStore.hasGpsFix = false
            SettingsStore.currentSpeedKmh = 0
            AppLog.w("GPS", "Провайдер GPS отключён")
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) { }
    }

    private val uiRefreshRunnable = object : Runnable {
        override fun run() {
            syncOverlayState()
            updateOverlayVolumeText()
            syncVoiceAssistantState()
            updateNotification()
            mainHandler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        SettingsStore.load(this)
        overlayGuard = OverlayLifecycleGuard(this)
        voiceEngine = OfflineVoiceEngine(applicationContext)

        createNotificationChannel()
        startForegroundCompat()

        VolumeController.applySafeStartImmediate(this)
        registerSystemReceivers()
        startGpsTracking()

        ProDriveFeaturesManager.initTts(this)
        syncVoiceAssistantState()

        mainHandler.post(uiRefreshRunnable)
        AppLog.i("SERVICE", "SmartDriveService запущен")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_VOL_UP -> {
                VolumeController.stepVolume(this, +1, showUi = true)
                updateOverlayVolumeText()
            }
            ACTION_VOL_DOWN -> {
                VolumeController.stepVolume(this, -1, showUi = true)
                updateOverlayVolumeText()
            }
            ACTION_TOGGLE_MUTE -> {
                VolumeController.toggleMute(this)
                updateOverlayVolumeText()
            }
            ACTION_REFRESH_UI -> {
                lastOverlayConfigKey = ""
                syncOverlayState()
                updateOverlayVolumeText()
                syncVoiceAssistantState()
            }
            ACTION_RELOAD_VOICE -> {
                stopVoiceEngineInternal()
                syncVoiceAssistantState()
            }
            ACTION_START_INSPECTOR_RECORD -> {
                val reason = intent.getStringExtra("reason") ?: "Голосовой триггер"
                startInspectorVideoRecording(reason)
            }
            ACTION_STOP_INSPECTOR_RECORD -> {
                stopInspectorVideoRecording()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacks(uiRefreshRunnable)
        stopInspectorVideoRecording()
        stopVoiceEngineInternal()
        ProDriveFeaturesManager.shutdown()
        overlayGuard.removeSafely()
        runCatching { locationManager?.removeUpdates(gpsListener) }
        runCatching { unregisterReceiver(systemVolumeReceiver) }
        runCatching { unregisterReceiver(screenUnlockReceiver) }
        volumeObserver?.let { runCatching { contentResolver.unregisterContentObserver(it) } }
        AppLog.i("SERVICE", "SmartDriveService остановлен")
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

            if (SettingsStore.isInspectorRecordingNow &&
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
        val volFilter = IntentFilter().apply {
            addAction("android.media.VOLUME_CHANGED_ACTION")
            addAction("com.fyt.systemui.action.VOLUME_CHANGED")
            addAction("com.syu.ms.action.VOLUME_CHANGED")
        }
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

        volumeObserver = object : ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean) {
                VolumeController.onExternalVolumeChanged(this@SmartDriveService)
                updateOverlayVolumeText()
            }
        }
        runCatching {
            contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, volumeObserver!!)
        }
    }

    private fun startGpsTracking() {
        val fineGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fineGranted && !coarseGranted) {
            AppLog.w("GPS", "Нет разрешения на геолокацию")
            return
        }
        try {
            locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            if (locationManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true) {
                locationManager?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1.0f, gpsListener)
            }
            if (locationManager?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true) {
                locationManager?.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2500L, 5.0f, gpsListener)
            }
        } catch (e: Exception) {
            AppLog.e("GPS", "Ошибка запуска GPS: ${e.message}")
        }
    }

    private fun syncVoiceAssistantState() {
        val shouldListen = SettingsStore.voiceAssistantEnabled &&
            !SettingsStore.isInspectorRecordingNow &&
            !VoiceSessionBridge.isSpeaking &&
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

    private fun syncOverlayState() {
        if (!SettingsStore.isOverlayVisible || !Settings.canDrawOverlays(this)) {
            overlayGuard.removeSafely()
            lastOverlayConfigKey = ""
            lastPlayingState = null
            return
        }

        val isNight = SettingsStore.resolveIsNight(this)
        val isPlayingNow = SettingsStore.isTrackPlaying || MediaControlManager.isAnyMusicPlaying(this)
        val configKey = "${SettingsStore.overlayOrientation.name}_${SettingsStore.overlayAlpha}_${SettingsStore.overlayScale}_${SettingsStore.overlayButtonSpacingDp}_${SettingsStore.overlayIconSizeDp}_${SettingsStore.overlayLocked}_${SettingsStore.showTrackTicker}_${SettingsStore.appLanguage}_${isNight}_${SettingsStore.themeScheduleMode.name}_${SettingsStore.manualDarkTheme}_$isPlayingNow"

        if (configKey != lastOverlayConfigKey || lastPlayingState != isPlayingNow || !overlayGuard.isShowing) {
            lastOverlayConfigKey = configKey
            lastPlayingState = isPlayingNow
            overlayGuard.removeSafely()
            overlayGuard.showOrUpdate(
                viewFactory = { buildFloatingOverlayView(isNight, isPlayingNow) },
                x = SettingsStore.overlayX,
                y = SettingsStore.overlayY
            )
            updateOverlayVolumeText()
        }
    }

    private fun buildFloatingOverlayView(isNight: Boolean, isPlayingNow: Boolean): View {
        val isHoriz = SettingsStore.overlayOrientation == OverlayOrientation.HORIZONTAL
        val scale = SettingsStore.overlayScale.coerceIn(0.6f, 2.5f)
        val spacing = dp(SettingsStore.overlayButtonSpacingDp * scale)
        val alphaInt = (SettingsStore.overlayAlpha * 255).roundToInt().coerceIn(64, 255)

        val bgColor = if (isNight) {
            Color.argb(alphaInt, 15, 23, 42)
        } else {
            Color.argb(alphaInt, 248, 250, 252)
        }
        val fgColor = if (isNight) Color.WHITE else Color(0xFF0F172A)
        val mutedFg = if (isNight) Color(0xFF94A3B8) else Color(0xFF475569)
        val accentColor = if (isNight) Color(0xFF38BDF8) else Color(0xFF2563EB)
        val btnBgColor = if (isNight) Color.argb(45, 255, 255, 255) else Color.argb(28, 15, 23, 42)

        val rootContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val padH = dp(10 * scale)
            val padV = dp(8 * scale)
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dp(20 * scale).toFloat()
                setStroke(
                    dp(1.2f),
                    if (SettingsStore.overlayLocked) Color.argb(190, 245, 158, 11)
                    else Color.argb(150, 56, 189, 248)
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                elevation = dp(10).toFloat()
            }
        }

        val controlsRow = LinearLayout(this).apply {
            orientation = if (isHoriz) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val btnSize = dp(SettingsStore.overlayIconSizeDp * scale)

        // 1. Параметры (открывает сразу настройки приложения)
        val settingsBtn = createOverlayIconButton(R.drawable.ic_ov_settings, btnSize, accentColor, btnBgColor) {
            openAppSettings()
        }
        addControlWithSpacing(controlsRow, settingsBtn, isHoriz, spacing)

        // 2. Назад трек (только при проигрывании музыки)
        if (isPlayingNow) {
            val prevTrackBtn = createOverlayIconButton(R.drawable.ic_ov_prev, btnSize, fgColor, btnBgColor) {
                MediaControlManager.previousTrack(this)
            }
            addControlWithSpacing(controlsRow, prevTrackBtn, isHoriz, spacing)
        }

        // 3. Кнопка Mute / Unmute
        val muteBtn = createOverlayIconButton(
            R.drawable.ic_ov_mute,
            btnSize,
            if (SettingsStore.isMuted) Color.parseColor("#F87171") else fgColor,
            btnBgColor
        ) {
            VolumeController.toggleMute(this)
            updateOverlayVolumeText()
        }
        muteButtonView = muteBtn
        addControlWithSpacing(controlsRow, muteBtn, isHoriz, spacing)

        // 4. Громкость минус (−)
        val minusBtn = createOverlayIconButton(R.drawable.ic_ov_prev, btnSize, fgColor, btnBgColor) {
            VolumeController.stepVolume(this, -1, showUi = false)
            updateOverlayVolumeText()
        }
        addControlWithSpacing(controlsRow, minusBtn, isHoriz, spacing)

        // 5. Цифра громкости (по клику открывает стандартный ползунок громкости)
        val volText = TextView(this).apply {
            text = "${VolumeController.getDisplayVolume(this@SmartDriveService)}"
            setTextColor(if (SettingsStore.isMuted) Color.parseColor("#F87171") else fgColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f * scale)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minWidth = dp(32 * scale)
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
                VolumeController.openSystemVolumeSlider(this@SmartDriveService)
            }
        }
        volumeTextView = volText
        controlsRow.addView(volText)

        // 6. Громкость плюс (+)
        val plusBtn = createOverlayIconButton(R.drawable.ic_ov_next, btnSize, fgColor, btnBgColor) {
            VolumeController.stepVolume(this, +1, showUi = false)
            updateOverlayVolumeText()
        }
        addControlWithSpacing(controlsRow, plusBtn, isHoriz, spacing)

        // 7. Вперёд трек (только при проигрывании музыки)
        if (isPlayingNow) {
            val nextTrackBtn = createOverlayIconButton(R.drawable.ic_ov_next, btnSize, fgColor, btnBgColor) {
                MediaControlManager.nextTrack(this)
            }
            addControlWithSpacing(controlsRow, nextTrackBtn, isHoriz, spacing)

            // 8. Кнопка Стоп (только при проигрывании музыки)
            val stopBtn = createOverlayTextButton("■", btnSize, Color.parseColor("#F87171"), btnBgColor) {
                MediaControlManager.pause(this)
                SettingsStore.isTrackPlaying = false
                lastOverlayConfigKey = ""
                syncOverlayState()
            }
            addControlWithSpacing(controlsRow, stopBtn, isHoriz, spacing)
        }

        // 9. Закреп
        val lockBtn = createOverlayIconButton(
            if (SettingsStore.overlayLocked) R.drawable.ic_ov_pin_locked else R.drawable.ic_ov_pin_unlocked,
            btnSize,
            if (SettingsStore.overlayLocked) Color.parseColor("#F59E0B") else mutedFg,
            btnBgColor
        ) {
            SettingsStore.overlayLocked = !SettingsStore.overlayLocked
            SettingsStore.save(this)
            lastOverlayConfigKey = ""
            syncOverlayState()
        }
        controlsRow.addView(lockBtn)

        rootContainer.addView(controlsRow)

        // Единая бегущая строка текущего трека внутри панели (без дублирования при смене ориентации)
        if (SettingsStore.showTrackTicker && isPlayingNow) {
            val divider = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(1f)
                ).apply {
                    topMargin = dp(6 * scale)
                    bottomMargin = dp(5 * scale)
                }
                setBackgroundColor(Color.argb(65, 56, 189, 248))
            }
            rootContainer.addView(divider)

            val tickerTv = TextView(this).apply {
                val track = SettingsStore.currentTrackTitle.ifBlank {
                    AppStrings.tr("Воспроизведение", "Playing")
                }
                text = "♪  $track"
                setTextColor(if (isNight) Color.parseColor("#BAE6FD") else Color(0xFF1E3A8A))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f * scale)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                maxLines = 1
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.MARQUEE
                marqueeRepeatLimit = -1
                isFocusable = true
                isFocusableInTouchMode = true
                isSelected = true
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            trackTickerTextView = tickerTv
            rootContainer.addView(tickerTv)
        } else {
            trackTickerTextView = null
        }

        attachDragListener(rootContainer)
        return rootContainer
    }

    private fun createOverlayIconButton(
        iconResId: Int,
        sizePx: Int,
        tintColor: Int,
        bgColor: Int,
        onClick: () -> Unit
    ): ImageButton {
        return ImageButton(this).apply {
            setImageResource(iconResId)
            setColorFilter(tintColor)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val pad = (sizePx * 0.24f).roundToInt()
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = (sizePx / 2f)
            }
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            setOnClickListener { onClick() }
        }
    }

    private fun createOverlayTextButton(
        label: String,
        sizePx: Int,
        textColor: Int,
        bgColor: Int,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, sizePx * 0.42f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = (sizePx / 2f)
            }
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            setOnClickListener { onClick() }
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
        container.addView(view)
    }

    private fun attachDragListener(view: View) {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val swipeThreshold = dp(56)
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isDragging = false

        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = SettingsStore.overlayX
                    initialY = SettingsStore.overlayY
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (SettingsStore.overlayLocked) return@setOnTouchListener true
                    val dx = (event.rawX - initialTouchX).roundToInt()
                    val dy = (event.rawY - initialTouchY).roundToInt()
                    if (!isDragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        isDragging = true
                    }
                    if (isDragging) {
                        val updated = overlayGuard.updatePosition(initialX + dx, initialY + dy)
                        SettingsStore.overlayX = updated.first
                        SettingsStore.overlayY = updated.second
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val totalDx = event.rawX - initialTouchX
                    val totalDy = event.rawY - initialTouchY
                    if (SettingsStore.overlayLocked &&
                        SettingsStore.isProActive &&
                        SettingsStore.overlaySwipesEnabled &&
                        abs(totalDx) > swipeThreshold &&
                        abs(totalDx) > abs(totalDy) * 1.4f
                    ) {
                        if (totalDx > 0) {
                            MediaControlManager.nextTrack(this@SmartDriveService)
                        } else {
                            MediaControlManager.previousTrack(this@SmartDriveService)
                        }
                    } else if (isDragging) {
                        SettingsStore.save(this@SmartDriveService)
                    }
                    isDragging = false
                    true
                }
                else -> false
            }
        }
    }

    private fun updateOverlayVolumeText() {
        val isNight = SettingsStore.resolveIsNight(this)
        val fgColor = if (isNight) Color.WHITE else Color(0xFF0F172A)
        val vol = VolumeController.getDisplayVolume(this)
        volumeTextView?.text = if (SettingsStore.isMuted) "MUTE" else "$vol"
        volumeTextView?.setTextColor(
            if (SettingsStore.isMuted) Color.parseColor("#F87171") else fgColor
        )
        muteButtonView?.setImageResource(R.drawable.ic_ov_mute)
        muteButtonView?.setColorFilter(
            if (SettingsStore.isMuted) Color.parseColor("#F87171") else fgColor
        )

        val track = SettingsStore.currentTrackTitle.ifBlank {
            AppStrings.tr("Воспроизведение", "Playing")
        }
        val formattedTrack = "♪  $track"
        if (trackTickerTextView?.text?.toString() != formattedTrack) {
            trackTickerTextView?.text = formattedTrack
            trackTickerTextView?.isSelected = true
        }
    }

    private fun openAppSettings() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("open_settings", true)
        }
        startActivity(intent)
    }

    private fun startInspectorVideoRecording(reason: String) {
        if (!SettingsStore.isProActive) {
            AppLog.w("PRO-CAM", "Доступ к Инспектору запрещён: PRO-режим не активирован")
            return
        }
        if (SettingsStore.isInspectorRecordingNow) {
            AppLog.i("PRO-CAM", "Видеозапись инспектора уже запущена")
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
                                mainHandler.postDelayed({
                                    stopInspectorVideoRecording()
                                }, 180_000L)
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
        if (!SettingsStore.isInspectorRecordingNow && mediaRecorder == null && cameraDevice == null) return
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
        AppLog.i("PRO-CAM", "Видеозапись инспектора завершена и сохранена")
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
                    description = "Автоматическая регулировка громкости по скорости"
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

    private fun updateNotification() {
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
