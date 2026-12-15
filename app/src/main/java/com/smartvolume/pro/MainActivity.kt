package com.smartvolume.pro

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.ScreenOrientationMode
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.projection.CarProjectionManager
import com.smartvolume.pro.service.SmartDriveService
import com.smartvolume.pro.ui.MainScreen

class MainActivity : ComponentActivity() {

    private var openSettingsRequestId by mutableIntStateOf(0)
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

        if (intent?.getBooleanExtra("OPEN_SETTINGS", false) == true) {
            openSettingsRequestId = 1
        }

        startDriveService()
        CarProjectionManager.refreshStatusSummary(this)
        CarProjectionManager.evaluateAutoConnect(this, triggerSource = "APP_LAUNCH")

        setContent {
            LaunchedEffect(orientationModeState) {
                applyScreenOrientation(orientationModeState)
            }

            MainScreen(
                openSettingsRequestId = openSettingsRequestId,
                onRequestPermissions = { startDriveService() },
                onOrientationChanged = { newMode ->
                    orientationModeState = newMode
                    applyScreenOrientation(newMode)
                },
                onExitApp = { exitApplication() }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("OPEN_SETTINGS", false)) {
            openSettingsRequestId++
        }
        CarProjectionManager.refreshStatusSummary(this)
        CarProjectionManager.evaluateAutoConnect(this, triggerSource = "NEW_INTENT")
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
        } catch (_: Throwable) { }
    }

    private fun exitApplication() {
        try {
            stopService(Intent(this, SmartDriveService::class.java))
        } catch (_: Throwable) { }
        finishAffinity()
    }
}
