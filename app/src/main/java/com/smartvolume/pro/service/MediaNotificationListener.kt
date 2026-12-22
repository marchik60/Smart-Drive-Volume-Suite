package com.smartvolume.pro.service

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.DashboardLayoutManager
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.pro.ProDriveFeaturesManager

data class ActiveMessengerReplySession(
    val notificationKey: String,
    val packageName: String,
    val sender: String,
    val messageText: String,
    val replyPendingIntent: PendingIntent?,
    val remoteInput: RemoteInput?,
    val receivedAtMs: Long
) {
    val canReplyDirectly: Boolean
        get() = replyPendingIntent != null && remoteInput != null
}

class MediaNotificationListener : NotificationListenerService() {

    private var sessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            updateTrackFromMetadata(metadata)
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            val playing = state?.state == PlaybackState.STATE_PLAYING
            SettingsStore.isTrackPlaying = playing
            if (!playing && SettingsStore.currentTrackTitle.isBlank()) {
                SettingsStore.currentTrackTitle = ""
            }
        }
    }

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            bindBestController(controllers)
        }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
        AppLog.i("MEDIA", "NotificationListener подключён к системным медиа-сессиям и уведомлениям")
        try {
            sessionManager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            val cn = ComponentName(this, MediaNotificationListener::class.java)
            sessionManager?.addOnActiveSessionsChangedListener(sessionsChangedListener, cn)
            val current = sessionManager?.getActiveSessions(cn)
            bindBestController(current)
            runCatching {
                activeNotifications?.forEach { onNotificationPosted(it) }
            }
        } catch (e: Exception) {
            AppLog.w("MEDIA", "Не удалось подписаться на MediaSession: ${e.message}")
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        isConnected = false
        try {
            activeController?.unregisterCallback(controllerCallback)
            sessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) { }
        activeController = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName?.lowercase().orEmpty()
        if (pkg.isBlank() || pkg == packageName.lowercase()) return

        val extras = notification.extras ?: return
        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val rawBigTitle = extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()?.trim().orEmpty()
        val rawBigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val rawText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val rawSubText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val rawInfoText = extras.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString()?.trim().orEmpty()

        val effectiveTitle = rawBigTitle.ifBlank { rawTitle }
        val bodyText = listOf(rawBigText, rawText, rawSubText, rawInfoText)
            .filter { it.isNotBlank() && it != effectiveTitle }
            .distinct()
            .joinToString(" • ")

        // 1. Перехват подсказок навигатора для встроенного HUD-виджета
        if (isNavigatorPackage(pkg)) {
            if (effectiveTitle.isNotBlank() || bodyText.isNotBlank()) {
                DashboardLayoutManager.updateNavigationHudFromNotification(
                    packageName = pkg,
                    appName = resolveNavigatorDisplayName(pkg),
                    title = effectiveTitle,
                    text = bodyText,
                    subText = rawSubText.ifBlank { rawInfoText }
                )
            }
            return
        }

        // 2. Перехват уведомлений мессенджеров (сохраняем контекст для чтения/ответа голосом и озвучиваем)
        if (!isSupportedMessengerPackage(pkg)) return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        val rawConversationTitle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim().orEmpty()
        } else {
            ""
        }

        val sender = when {
            rawConversationTitle.isNotBlank() && rawTitle.isNotBlank() && rawConversationTitle != rawTitle ->
                "$rawConversationTitle, $rawTitle"
            rawTitle.isNotBlank() -> rawTitle
            else -> ""
        }

        val msgBody = rawBigText.ifBlank { rawText }
        if (sender.isBlank() && msgBody.isBlank()) return
        if (isServiceNoiseNotification(sender, msgBody)) return

        val (replyIntent, replyInput) = extractDirectReplyAction(notification)
        lastMessengerSession = ActiveMessengerReplySession(
            notificationKey = sbn.key.orEmpty(),
            packageName = pkg,
            sender = sender,
            messageText = msgBody,
            replyPendingIntent = replyIntent,
            remoteInput = replyInput,
            receivedAtMs = System.currentTimeMillis()
        )

        if (!SettingsStore.isProActive || !SettingsStore.messengerTtsEnabled) return

        ProDriveFeaturesManager.onMessengerNotificationDetected(
            context = applicationContext,
            packageName = pkg,
            sender = sender,
            messageText = msgBody
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName?.lowercase().orEmpty()
        if (isNavigatorPackage(pkg) && DashboardLayoutManager.navHud.packageName == pkg) {
            DashboardLayoutManager.clearNavigationHud()
        }
    }

    private fun extractDirectReplyAction(notification: Notification): Pair<PendingIntent?, RemoteInput?> {
        val actions = notification.actions ?: return Pair(null, null)
        for (action in actions) {
            val inputs = action.remoteInputs ?: continue
            val textInput = inputs.firstOrNull { it.allowFreeFormInput } ?: inputs.firstOrNull()
            if (textInput != null && action.actionIntent != null) {
                return Pair(action.actionIntent, textInput)
            }
        }
        return Pair(null, null)
    }

    private fun isNavigatorPackage(pkg: String): Boolean {
        return pkg in setOf(
            "ru.yandex.yandexnavi",
            "ru.yandex.yandexmaps",
            "ru.dublgis.dgismobile",
            "com.google.android.apps.maps",
            "com.waze",
            "com.navitel"
        ) || pkg.contains("yandexnavi") || pkg.contains("yandexmaps") || pkg.contains("dgismobile")
    }

    private fun resolveNavigatorDisplayName(pkg: String): String {
        return when {
            pkg.contains("yandexnavi") -> "Яндекс Навигатор"
            pkg.contains("yandexmaps") -> "Яндекс Карты"
            pkg.contains("dgismobile") -> "2ГИС"
            pkg.contains("google") -> "Google Карты"
            pkg.contains("waze") -> "Waze"
            pkg.contains("navitel") -> "Навител"
            else -> "Навигатор"
        }
    }

    private fun isSupportedMessengerPackage(pkg: String): Boolean {
        return pkg in setOf(
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "org.telegram.plus",
            "org.thunderdog.challegram",
            "com.radolyn.ayugram",
            "org.thunderstorm.kgram",
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.vkontakte.android",
            "com.viber.voip",
            "ru.oneme.app",
            "com.android.bluetooth",
            "com.syu.bt"
        ) || pkg.contains("telegram") || pkg.contains("ayugram")
    }

    private fun isServiceNoiseNotification(sender: String, body: String): Boolean {
        val combined = "$sender $body".lowercase()
        val noisePatterns = listOf(
            "проверка новых сообщений",
            "checking for new messages",
            "telegram запущен",
            "подключение",
            "connecting",
            "ожидание сети",
            "waiting for network",
            "резервное копирование",
            "backup in progress",
            "синхронизация"
        )
        return noisePatterns.any { combined.contains(it) }
    }

    private fun bindBestController(controllers: List<MediaController>?) {
        if (controllers.isNullOrEmpty()) return
        val chosen = controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers.firstOrNull() ?: return

        if (activeController?.sessionToken != chosen.sessionToken) {
            try {
                activeController?.unregisterCallback(controllerCallback)
            } catch (_: Exception) { }
            activeController = chosen
            chosen.registerCallback(controllerCallback)
        }
        SettingsStore.isTrackPlaying = chosen.playbackState?.state == PlaybackState.STATE_PLAYING
        updateTrackFromMetadata(chosen.metadata)
    }

    private fun updateTrackFromMetadata(metadata: MediaMetadata?) {
        if (metadata == null) return
        val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim().orEmpty()
        val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)?.trim().orEmpty()
        val display = when {
            artist.isNotBlank() && title.isNotBlank() -> "$artist — $title"
            title.isNotBlank() -> title
            artist.isNotBlank() -> artist
            else -> ""
        }
        if (display.isNotBlank()) {
            SettingsStore.currentTrackTitle = display
        }
    }

    companion object {
        @Volatile
        var isConnected: Boolean = false

        @Volatile
        var lastMessengerSession: ActiveMessengerReplySession? = null

        fun sendDirectReply(context: Context, replyText: String): Boolean {
            val session = lastMessengerSession ?: return false
            val pendingIntent = session.replyPendingIntent ?: return false
            val remoteInput = session.remoteInput ?: return false
            if (replyText.isBlank()) return false

            return runCatching {
                val fillIntent = Intent()
                val resultsBundle = Bundle().apply {
                    putCharSequence(remoteInput.resultKey, replyText.trim())
                }
                RemoteInput.addResultsToIntent(arrayOf(remoteInput), fillIntent, resultsBundle)
                pendingIntent.send(context.applicationContext, 0, fillIntent)
                AppLog.i("MEDIA-REPLY", "Отправлен голосовой ответ в ${session.packageName} (${session.sender}): $replyText")
                true
            }.getOrElse { e ->
                AppLog.w("MEDIA-REPLY", "Ошибка отправки RemoteInput: ${e.message}")
                false
            }
        }

        fun isNotificationAccessGranted(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            return flat.contains(context.packageName)
        }
    }
}
