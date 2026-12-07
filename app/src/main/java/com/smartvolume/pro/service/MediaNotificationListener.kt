package com.smartvolume.pro.service

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class MediaNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn?.packageName?.let { pkg ->
            ProDriveFeaturesManager.onRadarNotificationDetected(applicationContext, pkg)
        }
    }
}
