package com.smartvolume.pro.projection

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.smartvolume.pro.R

class ScreenCaptureService : Service() {

    companion object {
        const val CHANNEL_ID = "smart_drive_screen_capture"
        const val NOTIFICATION_ID = 4109
        const val ACTION_START = "com.smartvolume.pro.projection.START_CAPTURE"
        const val ACTION_STOP = "com.smartvolume.pro.projection.STOP_CAPTURE"

        @Volatile
        var isForegroundActive: Boolean = false
            private set

        @Volatile
        var onServiceReady: (() -> Unit)? = null

        fun start(context: Context, onReady: () -> Unit) {
            onServiceReady = onReady
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            onServiceReady = null
            isForegroundActive = false
            runCatching {
                context.stopService(Intent(context, ScreenCaptureService::class.java))
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            isForegroundActive = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        createChannel()
        val notification = buildNotification()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        isForegroundActive = true
        val callback = onServiceReady
        onServiceReady = null
        callback?.invoke()

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isForegroundActive = false
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Трансляция экрана",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Показывается во время передачи экрана смартфона на магнитолу"
                }
                nm.createNotificationChannel(ch)
            }
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_app_launcher)
            .setContentTitle("Smart Drive Suite")
            .setContentText("Идёт трансляция экрана на магнитолу")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
}
