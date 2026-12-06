package com.smartvolume.pro.audio

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.view.KeyEvent
import com.smartvolume.pro.data.AppLog

object MediaControlManager {

    private val preferredPackages = listOf(
        "ru.yandex.music",
        "com.vk.music",
        "com.spotify.music",
        "com.google.android.apps.youtube.music",
        "com.maxmpz.audioplayer",
        "com.aimp.player"
    )

    fun isAnyMusicPlaying(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (am.isMusicActive) return true
        val controller = findTargetMediaController(context)
        return controller?.playbackState?.state == PlaybackState.STATE_PLAYING
    }

    /**
     * Ставит музыку на паузу перед прослушиванием голосовой команды.
     * Возвращает true, если музыка действительно играла и её нужно возобновить после ответа.
     */
    fun pauseForAssistant(context: Context): Boolean {
        val wasPlaying = isAnyMusicPlaying(context)
        if (wasPlaying) {
            pause(context)
        }
        return wasPlaying
    }

    fun resumeAfterAssistant(context: Context) {
        play(context)
    }

    fun play(context: Context) {
        val appCtx = context.applicationContext
        val controller = findTargetMediaController(appCtx)
        if (controller != null) {
            try {
                controller.transportControls.play()
                AppLog.i("MEDIA", "MediaSession.play() -> ${controller.packageName}")
                return
            } catch (e: Exception) {
                AppLog.w("MEDIA", "Ошибка MediaSession.play(): ${e.message}")
            }
        }

        // Резервный способ без двойного переключения
        val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (!am.isMusicActive) {
            dispatchSingleMediaKey(am, KeyEvent.KEYCODE_MEDIA_PLAY)
            sendLegacyMusicBroadcast(appCtx, "play")
        }
    }

    fun pause(context: Context) {
        val appCtx = context.applicationContext
        val controller = findTargetMediaController(appCtx)
        if (controller != null) {
            try {
                controller.transportControls.pause()
                AppLog.i("MEDIA", "MediaSession.pause() -> ${controller.packageName}")
                return
            } catch (e: Exception) {
                AppLog.w("MEDIA", "Ошибка MediaSession.pause(): ${e.message}")
            }
        }

        // Отправляем строго PAUSE (никогда не PLAY_PAUSE, чтобы не включить музыку обратно)
        val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        dispatchSingleMediaKey(am, KeyEvent.KEYCODE_MEDIA_PAUSE)
        sendLegacyMusicBroadcast(appCtx, "pause")
    }

    fun nextTrack(context: Context) {
        val appCtx = context.applicationContext
        val controller = findTargetMediaController(appCtx)
        if (controller != null) {
            try {
                controller.transportControls.skipToNext()
                return
            } catch (_: Exception) { }
        }
        val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        dispatchSingleMediaKey(am, KeyEvent.KEYCODE_MEDIA_NEXT)
    }

    fun previousTrack(context: Context) {
        val appCtx = context.applicationContext
        val controller = findTargetMediaController(appCtx)
        if (controller != null) {
            try {
                controller.transportControls.skipToPrevious()
                return
            } catch (_: Exception) { }
        }
        val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        dispatchSingleMediaKey(am, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    }

    private fun findTargetMediaController(context: Context): MediaController? {
        return try {
            val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return null
            // Ищем любой зарегистрированный NotificationListenerService в пакете приложения
            val listenerComponent = findNotificationListenerComponent(context) ?: return null
            val sessions = msm.getActiveSessions(listenerComponent)
            if (sessions.isEmpty()) return null

            // 1. Приоритет — сессия, которая прямо сейчас играет
            sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                // 2. Приоритет — Яндекс Музыка или другой известный плеер на паузе
                ?: sessions.firstOrNull { it.packageName in preferredPackages }
                // 3. Любая последняя активная медиа-сессия
                ?: sessions.firstOrNull()
        } catch (_: SecurityException) {
            // Доступ к уведомлениям ещё не выдан пользователем
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun findNotificationListenerComponent(context: Context): ComponentName? {
        return try {
            val pm = context.packageManager
            val intent = Intent("android.service.notification.NotificationListenerService").apply {
                setPackage(context.packageName)
            }
            val resolveInfo = pm.queryIntentServices(intent, 0).firstOrNull()?.serviceInfo ?: return null
            ComponentName(resolveInfo.packageName, resolveInfo.name)
        } catch (_: Exception) {
            null
        }
    }

    private fun dispatchSingleMediaKey(am: AudioManager, keyCode: Int) {
        try {
            val now = SystemClock.uptimeMillis()
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now + 15L, now + 15L, KeyEvent.ACTION_UP, keyCode, 0))
        } catch (_: Exception) { }
    }

    private fun sendLegacyMusicBroadcast(context: Context, command: String) {
        try {
            context.sendBroadcast(
                Intent("com.android.music.musicservicecommand").apply {
                    putExtra("command", command)
                }
            )
        } catch (_: Exception) { }
    }
}
