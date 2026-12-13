package com.smartvolume.pro.audio

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.service.MediaNotificationListener

object MediaControlManager {

    private val preferredPackages = listOf(
        "ru.yandex.music",
        "com.vk.music",
        "com.spotify.music",
        "com.google.android.apps.youtube.music",
        "com.maxmpz.audioplayer",
        "com.aimp.player"
    )

    fun isNotificationListenerEnabled(context: Context): Boolean {
        return try {
            val expected = ComponentName(context, MediaNotificationListener::class.java).flattenToString()
            val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
            enabled.contains(expected)
        } catch (_: Exception) {
            false
        }
    }

    fun isAnyMusicPlaying(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (am.isMusicActive) return true
        val controller = findTargetMediaController(context)
        return controller?.playbackState?.state == PlaybackState.STATE_PLAYING
    }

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

        val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        dispatchSingleMediaKey(am, KeyEvent.KEYCODE_MEDIA_PAUSE)
        sendLegacyMusicBroadcast(appCtx, "pause")
    }

    fun stop(context: Context) {
        val appCtx = context.applicationContext
        val controller = findTargetMediaController(appCtx)
        if (controller != null) {
            try {
                controller.transportControls.stop()
                AppLog.i("MEDIA", "MediaSession.stop() -> ${controller.packageName}")
                return
            } catch (_: Exception) {
                runCatching { controller.transportControls.pause() }
            }
        }
        val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        dispatchSingleMediaKey(am, KeyEvent.KEYCODE_MEDIA_STOP)
        sendLegacyMusicBroadcast(appCtx, "stop")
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
            val listenerComponent = ComponentName(context, MediaNotificationListener::class.java)
            val sessions = msm.getActiveSessions(listenerComponent)
            if (sessions.isEmpty()) return null

            sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: sessions.firstOrNull { it.packageName in preferredPackages }
                ?: sessions.firstOrNull()
        } catch (_: SecurityException) {
            null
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
