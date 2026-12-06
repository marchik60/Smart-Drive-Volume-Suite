package com.smartvolume.pro.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.service.SmartDriveService

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == "android.intent.action.QUICKBOOT_POWERON" ||
            action == "com.htc.intent.action.QUICKBOOT_POWERON"
        ) {
            SettingsStore.load(context)
            if (!SettingsStore.autoStartOnBoot) return

            try {
                val serviceIntent = Intent(context, SmartDriveService::class.java).apply {
                    putExtra(SmartDriveService.EXTRA_FROM_BOOT, true)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ContextCompat.startForegroundService(context, serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }
                AppLog.i("BOOT", "Автозапуск службы выполнен ($action)")
            } catch (e: Exception) {
                AppLog.e("BOOT", "Система ограничила фоновый автозапуск: ${e.message}")
            }
        }
    }
}
