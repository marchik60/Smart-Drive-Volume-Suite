package com.smartvolume.pro

import android.Manifest
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.DashboardLayoutManager
import com.smartvolume.pro.data.DashboardWallpaperMode
import com.smartvolume.pro.data.ProLicenseManager
import com.smartvolume.pro.data.ScreenOrientationMode
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.VehicleGarageCatalog
import com.smartvolume.pro.network.LogTransferManager
import com.smartvolume.pro.service.MediaNotificationListener
import com.smartvolume.pro.service.SmartDriveService
import com.smartvolume.pro.ui.MainScreen
import com.smartvolume.pro.ui.SplashCarScene
import com.smartvolume.pro.ui.VehicleFirstRunSetupDialog
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private var permissionRevision by mutableIntStateOf(0)

    private var isFirstRunSetupPending by mutableStateOf(false)
    private var isSplashVisible by mutableStateOf(false)
    private var splashSessionKey by mutableIntStateOf(0)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionRevision++
        LogTransferManager.ensureReceiverStarted(this)
        startSmartDriveService()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        SettingsStore.load(this)
        ProLicenseManager.refreshLicenseState(this)
        VehicleGarageCatalog.ensureLoaded(this)
        VehicleGarageCatalog.normalizeStoredSelection(this)

        isFirstRunSetupPending = !SettingsStore.vehicleSetupCompleted
        isSplashVisible = SettingsStore.vehicleSetupCompleted && SettingsStore.splashEnabled
        splashSessionKey = 1

        SettingsStore.maxVolumeSteps = VolumeController.getMaxVolumeSteps(this)
        SettingsStore.currentDisplayVolume = VolumeController.getDisplayVolume(this)
        SettingsStore.resolveIsNight(this)

        applyWindowWallpaperFlags()
        applyOrientationMode(SettingsStore.screenOrientationMode)
        requestRuntimePermissionsIfNeeded()
        LogTransferManager.ensureReceiverStarted(this)
        startSmartDriveService()

        setContent {
            val isNightTheme = SettingsStore.isNightThemeActive || permissionRevision < 0

            LaunchedEffect(isSplashVisible, splashSessionKey) {
                if (isSplashVisible) {
                    val safeDuration = SettingsStore.splashDurationMs.coerceIn(1200, 6000).toLong()
                    delay(safeDuration + 250L)
                    isSplashVisible = false
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                MainScreen(
                    context = this@MainActivity,
                    permissionRevision = permissionRevision,
                    splashVisible = isSplashVisible || isFirstRunSetupPending,
                    hasOverlayPermission = Settings.canDrawOverlays(this@MainActivity),
                    hasMediaNotificationAccess = MediaNotificationListener.isNotificationAccessGranted(this@MainActivity),
                    hasWriteSettingsPermission = Settings.System.canWrite(this@MainActivity),
                    hasBtConnectPermission = hasBluetoothPermission(),
                    hasMicPermission = hasMicrophonePermission(),
                    hasAccessibilityService = isAccessibilityEnabled(),
                    onRequestAllPermissions = { requestAllMissingPermissions() },
                    onOrientationUpdated = { applyOrientationMode(it) },
                    onThemeUpdated = {
                        SettingsStore.resolveIsNight(this@MainActivity)
                        applyWindowWallpaperFlags()
                        permissionRevision++
                    },
                    onExitApp = { exitApplicationCleanly() }
                )

                if (isFirstRunSetupPending) {
                    VehicleFirstRunSetupDialog(
                        context = this@MainActivity,
                        splashVisible = false,
                        isNight = isNightTheme,
                        onCompleted = {
                            isFirstRunSetupPending = false
                            isSplashVisible = SettingsStore.splashEnabled
                            splashSessionKey++
                            permissionRevision++
                        }
                    )
                }

                SplashCarScene(
                    visible = isSplashVisible,
                    onFinished = { isSplashVisible = false }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        DashboardLayoutManager.layoutRevision++
        permissionRevision++
    }

    override fun onResume() {
        super.onResume()
        ProLicenseManager.refreshLicenseState(this)
        SettingsStore.maxVolumeSteps = VolumeController.getMaxVolumeSteps(this)
        SettingsStore.currentDisplayVolume = VolumeController.getDisplayVolume(this)
        SettingsStore.resolveIsNight(this)
        applyWindowWallpaperFlags()
        LogTransferManager.ensureReceiverStarted(this)
        DashboardLayoutManager.layoutRevision++
        permissionRevision++
    }

    private fun applyWindowWallpaperFlags() {
        if (SettingsStore.dashboardWallpaperMode == DashboardWallpaperMode.SYSTEM_LIVE) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            window.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            val solidColor = if (SettingsStore.isNightThemeActive) {
                AndroidColor.parseColor("#060B14")
            } else {
                AndroidColor.parseColor("#EFF4FB")
            }
            window.setBackgroundDrawable(ColorDrawable(solidColor))
        }
    }

    private fun startSmartDriveService() {
        val intent = Intent(this, SmartDriveService::class.java)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }.onFailure {
            AppLog.e("APP", "Ошибка запуска фоновой службы", it)
        }
    }

    private fun exitApplicationCleanly() {
        AppLog.i("APP", "Пользователь завершил работу Smart Drive Suite")
        SettingsStore.save(this)
        LogTransferManager.stopReceiver()
        runCatching {
            stopService(Intent(this, SmartDriveService::class.java))
        }
        finishAndRemoveTask()
    }

    private fun applyOrientationMode(mode: ScreenOrientationMode) {
        requestedOrientation = when (mode) {
            ScreenOrientationMode.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            ScreenOrientationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            ScreenOrientationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
    }

    private fun hasBluetoothPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun hasMicrophonePermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun isAccessibilityEnabled(): Boolean {
        val expected = "$packageName/${com.smartvolume.pro.service.HotspotAccessibilityService::class.java.canonicalName}"
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabledServices.contains(expected)
    }

    private fun requestRuntimePermissionsIfNeeded() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (!hasMicrophonePermission()) {
            needed.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !hasBluetoothPermission()) {
            needed.add(Manifest.permission.BLUETOOTH_CONNECT)
            needed.add(Manifest.permission.BLUETOOTH_SCAN)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    private fun requestAllMissingPermissions() {
        requestRuntimePermissionsIfNeeded()
        if (!Settings.canDrawOverlays(this)) {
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
}
