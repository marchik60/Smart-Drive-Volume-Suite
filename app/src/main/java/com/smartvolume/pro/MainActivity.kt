package com.smartvolume.pro

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.ScreenOrientationMode
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.projection.CarProjectionManager
import com.smartvolume.pro.projection.PhoneScreenSender
import com.smartvolume.pro.projection.RemoteControlAccessibilityService
import com.smartvolume.pro.service.MediaNotificationListener
import com.smartvolume.pro.service.SmartDriveService
import com.smartvolume.pro.ui.MainScreen
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private var permissionRefreshTick by mutableIntStateOf(0)
    private var orientationModeState by mutableStateOf(ScreenOrientationMode.AUTO)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                AppLog.e("CRASH", "Неперехваченная ошибка: ${throwable.message}", throwable)
                getSharedPreferences("smart_drive_crash", MODE_PRIVATE)
                    .edit()
                    .putString("last_crash", throwable.stackTraceToString().take(3500))
                    .commit()
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }

        runCatching { SettingsStore.load(this) }
        orientationModeState = SettingsStore.screenOrientationMode

        startDriveService()
        CarProjectionManager.refreshStatusSummary(this)
        CarProjectionManager.evaluateAutoConnect(this, triggerSource = "APP_LAUNCH")

        setContent {
            var isScreenStreaming by remember { mutableStateOf(false) }
            var screenStreamStatus by remember {
                mutableStateOf(
                    AppStrings.tr(
                        "Готов к передаче экрана на магнитолу",
                        "Ready to mirror screen to Head Unit"
                    )
                )
            }

            val screenSender = remember {
                PhoneScreenSender(this) { running, status ->
                    isScreenStreaming = running
                    screenStreamStatus = status
                }
            }

            DisposableEffect(Unit) {
                onDispose { screenSender.stopStreaming() }
            }

            val captureLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { result ->
                val data = result.data
                if (data != null) {
                    screenSender.startStreaming(
                        resultCode = result.resultCode,
                        resultData = data,
                        targetHost = SettingsStore.lastHuIp.trim().ifBlank { "192.168.43.1" }
                    )
                } else {
                    screenStreamStatus = AppStrings.tr(
                        "Захват экрана отменён",
                        "Screen capture cancelled"
                    )
                }
            }

            val runtimePermissionsLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) {
                permissionRefreshTick++
                startDriveService()
            }

            LaunchedEffect(Unit) {
                while (true) {
                    delay(1200L)
                    permissionRefreshTick++
                }
            }

            LaunchedEffect(orientationModeState) {
                applyScreenOrientation(orientationModeState)
            }

            val tick = permissionRefreshTick
            val hasOverlay = remember(tick) { checkOverlayPermission() }
            val hasNotificationAccess = remember(tick) { checkMediaNotificationAccess() }
            val hasWriteSettings = remember(tick) { checkWriteSettingsPermission() }
            val hasBtConnect = remember(tick) { checkBtConnectPermission() }
            val hasMic = remember(tick) { checkMicPermission() }
            val hasAccessibility = remember(tick) { RemoteControlAccessibilityService.isConnected() }

            MainScreen(
                hasOverlayPermission = hasOverlay,
                hasMediaNotificationAccess = hasNotificationAccess,
                hasWriteSettingsPermission = hasWriteSettings,
                hasBtConnectPermission = hasBtConnect,
                hasMicPermission = hasMic,
                hasAccessibilityService = hasAccessibility,
                isScreenStreaming = isScreenStreaming,
                screenStreamStatus = screenStreamStatus,
                createCaptureIntent = { screenSender.createCaptureIntent() },
                onStartScreenCapture = { captureIntent ->
                    captureLauncher.launch(captureIntent)
                },
                onStopScreenCapture = {
                    screenSender.stopStreaming()
                },
                onRequestPermissions = {
                    requestMissingPermissions(runtimePermissionsLauncher::launch)
                    startDriveService()
                },
                onOrientationUpdated = { newMode ->
                    orientationModeState = newMode
                    applyScreenOrientation(newMode)
                },
                splashVisible = false,
                onExitApp = { exitApplication() }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        permissionRefreshTick++
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        permissionRefreshTick++
        CarProjectionManager.refreshStatusSummary(this)
        CarProjectionManager.evaluateAutoConnect(this, triggerSource = "NEW_INTENT")
    }

    private fun checkOverlayPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(this)
        } else {
            true
        }
    }

    private fun checkWriteSettingsPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.System.canWrite(this)
        } else {
            true
        }
    }

    private fun checkMediaNotificationAccess(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty()
        val myComponent = ComponentName(this, MediaNotificationListener::class.java).flattenToString()
        return enabled.contains(myComponent) || enabled.contains(packageName)
    }

    private fun checkBtConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
            adapter != null || true
        }
    }

    private fun checkMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun requestMissingPermissions(launchRuntimeRequest: (Array<String>) -> Unit) {
        val needed = mutableListOf<String>()
        if (!checkMicPermission()) {
            needed.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !checkBtConnectPermission()) {
            needed.add(Manifest.permission.BLUETOOTH_CONNECT)
            needed.add(Manifest.permission.BLUETOOTH_SCAN)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (needed.isNotEmpty()) {
            runCatching { launchRuntimeRequest(needed.toTypedArray()) }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !checkOverlayPermission()) {
            runCatching {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }
    }

    private fun applyScreenOrientation(mode: ScreenOrientationMode) {
        runCatching {
            requestedOrientation = when (mode) {
                ScreenOrientationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                ScreenOrientationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                ScreenOrientationMode.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    private fun startDriveService() {
        try {
            val serviceIntent = Intent(this, SmartDriveService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(this, serviceIntent)
            } else {
                startService(serviceIntent)
            }
        } catch (_: Throwable) {
        }
    }

    private fun exitApplication() {
        try {
            stopService(Intent(this, SmartDriveService::class.java))
        } catch (_: Throwable) {
        }
        finishAffinity()
    }
}
