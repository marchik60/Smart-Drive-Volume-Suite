package com.smartvolume.pro.audio

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AudioControlMethod
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.SettingsStore

object VolumeController {

    private var virtualHeadUnitVolume: Int = -1
    private var lastAppliedSystemVolume: Int = -1
    private var isAutoScanned = false

    fun autoDetectAndInit(context: Context) {
        if (isAutoScanned) return
        isAutoScanned = true

        val pm = context.packageManager
        fun hasPkg(pkg: String): Boolean = try {
            pm.getPackageInfo(pkg, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

        val isFytOrDudu = hasPkg("com.syu.ms") || hasPkg("com.dudu.service") || hasPkg("com.dudu.launcher")
        val isTopway = hasPkg("com.tw.carinfoservice") || hasPkg("com.ts.main")
        val isMtc = hasPkg("com.microntek.service") || hasPkg("android.microntek.service")

        val detected = when {
            isFytOrDudu || isTopway || isMtc -> AudioControlMethod.FYT_DUDU_MCU
            HardwareInfo.isHeadUnit() -> AudioControlMethod.BROADCAST_UNIVERSAL
            else -> AudioControlMethod.ANDROID_STANDARD
        }

        SettingsStore.audioControlMethod = detected
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val sysMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(15)
        SettingsStore.maxVolumeSteps = if (detected == AudioControlMethod.ANDROID_STANDARD) sysMax else 36
        SettingsStore.save(context)

        AppLog.i("AUDIO", "Автоопределение канала звука: $detected (шкала 0..${SettingsStore.maxVolumeSteps})")
    }

    fun syncFromSystem(context: Context) {
        if (!isAutoScanned) autoDetectAndInit(context)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val isHuMethod = isHeadUnitBusActive()

        if (isHuMethod) {
            val maxSteps = SettingsStore.maxVolumeSteps.coerceAtLeast(36)
            if (SettingsStore.maxVolumeSteps < 36) {
                SettingsStore.maxVolumeSteps = 36
            }
            if (virtualHeadUnitVolume !in 0..maxSteps) {
                val sysCur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                val sysMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                virtualHeadUnitVolume = ((sysCur.toFloat() / sysMax) * maxSteps).toInt().coerceIn(0, maxSteps)
            }
            if (!SettingsStore.isMuted) {
                val boost = if (SettingsStore.isEnabled) SettingsStore.currentVolumeBoost else 0
                SettingsStore.baseVolume = (virtualHeadUnitVolume - boost).coerceIn(0, maxSteps)
            }
            return
        }

        val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        SettingsStore.maxVolumeSteps = max

        if (lastAppliedSystemVolume != -1 && current != lastAppliedSystemVolume && !SettingsStore.isMuted) {
            val boost = if (SettingsStore.isEnabled) SettingsStore.currentVolumeBoost else 0
            SettingsStore.baseVolume = (current - boost).coerceIn(0, max)
        } else if (lastAppliedSystemVolume == -1 && !SettingsStore.isMuted) {
            val boost = if (SettingsStore.isEnabled) SettingsStore.currentVolumeBoost else 0
            SettingsStore.baseVolume = (current - boost).coerceIn(0, max)
        }
        lastAppliedSystemVolume = current
    }

    fun getDisplayVolume(context: Context): Int {
        if (SettingsStore.isMuted) return 0
        val boost = if (SettingsStore.isEnabled) SettingsStore.currentVolumeBoost else 0
        val max = SettingsStore.maxVolumeSteps.coerceAtLeast(15)
        return (SettingsStore.baseVolume + boost).coerceIn(0, max)
    }

    fun applyTargetVolume(context: Context, targetVol: Int, showSystemUi: Boolean = false) {
        if (!isAutoScanned) autoDetectAndInit(context)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = SettingsStore.maxVolumeSteps.coerceAtLeast(15)
        val clamped = targetVol.coerceIn(0, max)
        val flags = if (showSystemUi) AudioManager.FLAG_SHOW_UI else 0

        val method = resolveMethod()
        val sysMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

        when (method) {
            AudioControlMethod.ANDROID_STANDARD -> {
                val sysTarget = clamped.coerceIn(0, sysMax)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, sysTarget, flags)
                lastAppliedSystemVolume = sysTarget
            }

            AudioControlMethod.FYT_DUDU_MCU -> {
                val prev = if (virtualHeadUnitVolume >= 0) virtualHeadUnitVolume else clamped
                virtualHeadUnitVolume = clamped
                sendHeadUnitMcuVolume(context, clamped, max, clamped - prev)
                val scaledSys = ((clamped.toFloat() / max) * sysMax).toInt().coerceIn(0, sysMax)
                try {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, scaledSys, 0)
                } catch (_: Exception) { }
                lastAppliedSystemVolume = scaledSys
            }

            AudioControlMethod.ACCESSIBILITY_KEY,
            AudioControlMethod.BROADCAST_UNIVERSAL,
            AudioControlMethod.AUTO -> {
                val prev = if (virtualHeadUnitVolume >= 0) virtualHeadUnitVolume else clamped
                virtualHeadUnitVolume = clamped
                val scaledSys = if (max == sysMax) clamped else ((clamped.toFloat() / max) * sysMax).toInt().coerceIn(0, sysMax)
                try {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, scaledSys, flags)
                } catch (_: Exception) { }
                lastAppliedSystemVolume = scaledSys
                sendHeadUnitMcuVolume(context, clamped, max, clamped - prev)
            }
        }
    }

    fun stepVolume(context: Context, delta: Int, showUi: Boolean = true) {
        val max = SettingsStore.maxVolumeSteps.coerceAtLeast(15)
        if (SettingsStore.isMuted && delta > 0) {
            SettingsStore.isMuted = false
            SettingsStore.baseVolume = (SettingsStore.volumeBeforeMute + delta).coerceIn(0, max)
        } else {
            SettingsStore.isMuted = false
            SettingsStore.baseVolume = (SettingsStore.baseVolume + delta).coerceIn(0, max)
        }
        SettingsStore.save(context)
        val boost = if (SettingsStore.isEnabled) SettingsStore.currentVolumeBoost else 0
        applyTargetVolume(context, (SettingsStore.baseVolume + boost).coerceIn(0, max), showSystemUi = showUi)
    }

    fun toggleMute(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (!SettingsStore.isMuted) {
            SettingsStore.volumeBeforeMute = SettingsStore.baseVolume
            SettingsStore.isMuted = true
            applyTargetVolume(context, 0, showSystemUi = true)
            try {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
            } catch (_: Exception) { }
        } else {
            SettingsStore.isMuted = false
            SettingsStore.baseVolume = SettingsStore.volumeBeforeMute.coerceAtLeast(2)
            try {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
            } catch (_: Exception) { }
            val boost = if (SettingsStore.isEnabled) SettingsStore.currentVolumeBoost else 0
            applyTargetVolume(context, SettingsStore.baseVolume + boost, showSystemUi = true)
        }
        SettingsStore.save(context)
    }

    private fun resolveMethod(): AudioControlMethod {
        return if (SettingsStore.audioControlMethod == AudioControlMethod.AUTO) {
            if (HardwareInfo.isHeadUnit()) AudioControlMethod.FYT_DUDU_MCU else AudioControlMethod.ANDROID_STANDARD
        } else {
            SettingsStore.audioControlMethod
        }
    }

    private fun isHeadUnitBusActive(): Boolean {
        val m = resolveMethod()
        return m == AudioControlMethod.FYT_DUDU_MCU ||
            (m == AudioControlMethod.BROADCAST_UNIVERSAL && HardwareInfo.isHeadUnit())
    }

    private fun sendHeadUnitMcuVolume(context: Context, vol: Int, maxVol: Int, delta: Int) {
        try {
            if (Settings.System.canWrite(context)) {
                Settings.System.putInt(context.contentResolver, "volume_music_speaker", vol)
                Settings.System.putInt(context.contentResolver, "av_volume", vol)
                Settings.System.putInt(context.contentResolver, "com.syu.ms.vol", vol)
            }
        } catch (_: Exception) { }

        val broadcasts = listOf(
            Intent("com.syu.ms.action.VOLUME").apply {
                putExtra("volume", vol)
                putExtra("max", maxVol)
            },
            Intent("com.dudu.action.SET_VOLUME").apply {
                putExtra("volume", vol)
            },
            Intent("com.android.ecar.recv").apply {
                putExtra("ecarSendKey", "SetVolume")
                putExtra("volume", vol)
            },
            Intent("com.tw.carinfoservice.action.VOLUME").apply {
                putExtra("volume", vol)
            }
        )
        for (intent in broadcasts) {
            try {
                context.sendBroadcast(intent)
            } catch (_: Exception) { }
        }

        if (delta != 0) {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val steps = kotlin.math.abs(delta).coerceAtMost(5)
            val keyCode = if (delta > 0) 19 else 20
            val androidKey = if (delta > 0) KeyEvent.KEYCODE_VOLUME_UP else KeyEvent.KEYCODE_VOLUME_DOWN
            val actFyt = if (delta > 0) "com.syu.ms.action.VOLUME_UP" else "com.syu.ms.action.VOLUME_DOWN"
            val actDudu = if (delta > 0) "com.dudu.service.VOLUME_UP" else "com.dudu.service.VOLUME_DOWN"

            repeat(steps) {
                val now = SystemClock.uptimeMillis()
                am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, androidKey, 0))
                am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, androidKey, 0))
                try {
                    context.sendBroadcast(Intent(actFyt))
                    context.sendBroadcast(Intent(actDudu))
                    context.sendBroadcast(Intent("com.microntek.irkeyDown").apply {
                        putExtra("keyCode", keyCode)
                    })
                } catch (_: Exception) { }
            }
        }
    }
}
