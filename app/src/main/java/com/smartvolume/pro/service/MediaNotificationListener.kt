package com.smartvolume.pro.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class MediaNotificationListener : NotificationListenerService() {

    companion object {
        @Volatile
        var isConnected: Boolean = false
            private set
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
    }

    override fun onListenerDisconnected() {
        isConnected = false
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        // Игнорируем постоянные фоновые уведомления служб, реагируем только на реальные оповещения
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        val pkg = sbn.packageName ?: return
        ProDriveFeaturesManager.onRadarNotificationDetected(applicationContext, pkg)
    }
}
