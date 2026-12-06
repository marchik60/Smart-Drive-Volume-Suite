package com.smartvolume.pro.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AudioControlMethod
import com.smartvolume.pro.data.SettingsStore
import kotlin.math.roundToInt

object VolumeController {

    private var isInitialized = false
    private var lastAppliedActualVolume = -1
    private var lastInternalWriteTimeMs = 0L
    private var volumeReceiverRegistered = false

    private val externalVolumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == "android.media.VOLUME_CHANGED_ACTION") {
                val streamType = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                if (streamType == AudioManager.STREAM_MUSIC) {
                    syncExternalVolumeChange(context)
                }
            }
        }
    }

    fun autoDetectAndInit(context: Context) {
        val appCtx = context.applicationContext
        val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val androidStreamMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(15)

        val isFytOrDudu = isFytOrDuduHeadUnit(appCtx)
        val isMtcOrGenericHu = isGenericCarHeadUnit(appCtx)

        when {
            isFytOrDudu -> {
                SettingsStore.audioControlMethod = AudioControlMethod.FYT_MCU
                SettingsStore.maxVolumeSteps = 36
            }
            isMtcOrGenericHu -> {
                SettingsStore.audioControlMethod = AudioControlMethod.HEAD_UNIT_HYBRID
                SettingsStore.maxVolumeSteps = maxOf(30, androidStreamMax)
            }
            else -> {
                SettingsStore.audioControlMethod = AudioControlMethod.ANDROID_STREAM
                SettingsStore.maxVolumeSteps = androidStreamMax
            }
        }

        if (!isInitialized) {
            val currentVol = readHardwareOrStreamVolume(appCtx, am)
            SettingsStore.baseVolume = currentVol.coerceIn(0, SettingsStore.maxVolumeSteps)
            lastAppliedActualVolume = SettingsStore.baseVolume
            isInitialized = true
            AppLog.i(
                "AUDIO",
                "Канал звука: ${SettingsStore.audioControlMethod.name}, шкала: 0..${SettingsStore.maxVolumeSteps}, база: ${SettingsStore.baseVolume}"
            )
        }

        if (!volumeReceiverRegistered) {
            try {
                val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    appCtx.registerReceiver(externalVolumeReceiver, filter, Context.RECEIVER_EXPORTED)
                } else {
                    appCtx.registerReceiver(externalVolumeReceiver, filter)
                }
                volumeReceiverRegistered = true
            } catch (_: Exception) { }
        }
    }

    fun syncFromSystem(context: Context) {
        autoDetectAndInit(context)
        syncExternalVolumeChange(context)
    }

    private fun isFytOrDuduHeadUnit(context: Context): Boolean {
        val board = Build.BOARD.lowercase()
        val hardware = Build.HARDWARE.lowercase()
        val manufacturer = Build.MANUFACTURER.lowercase()
        val model = Build.MODEL.lowercase()
        val hasFytProps = board.contains("uis7862") || board.contains("ums512") ||
            board.contains("sp9853") || hardware.contains("uis7862") ||
            manufacturer.contains("fyt") || manufacturer.contains("teyes") ||
            model.contains("cc3") || model.contains("dudu")

        if (hasFytProps) return true

        val fytPackages = listOf("com.syu.ms", "com.syu.canbus", "com.dudu.launcher", "com.teyes.launcher")
        return fytPackages.any { pkg ->
            try {
                context.packageManager.getPackageInfo(pkg, 0)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun isGenericCarHeadUnit(context: Context): Boolean {
        val huPackages = listOf("com.microntek.service", "com.tw.service", "com.ts.main")
        return huPackages.any { pkg ->
            try {
                context.packageManager.getPackageInfo(pkg, 0)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun readHardwareOrStreamVolume(context: Context, am: AudioManager): Int {
        if (SettingsStore.audioControlMethod == AudioControlMethod.FYT_MCU) {
            val sysKeys = listOf("fyt_volume", "syu_volume", "av_volume", "com.syu.ms.volume")
            for (key in sysKeys) {
                val v = Settings.System.getInt(context.contentResolver, key, -1)
                if (v in 0..36) return v
            }
            val paramRaw = am.getParameters("av_volume") ?: am.getParameters("fyt_volume") ?: ""
            val parsed = paramRaw.substringAfter("=", "").trim().toIntOrNull()
            if (parsed != null && parsed in 0..36) return parsed

            if (lastAppliedActualVolume in 0..36) return lastAppliedActualVolume
        }

        val streamMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val streamCur = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, streamMax)
        val uiMax = SettingsStore.maxVolumeSteps.coerceAtLeast(1)
        return ((streamCur.toFloat() / streamMax.toFloat()) * uiMax).roundToInt().coerceIn(0, uiMax)
    }

    private fun syncExternalVolumeChange(context: Context) {
        if (SystemClock.elapsedRealtime() - lastInternalWriteTimeMs < 450L) return
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val actual = readHardwareOrStreamVolume(context, am)
        if (actual == lastAppliedActualVolume) return

        lastAppliedActualVolume = actual
        val boost = if (SettingsStore.isEnabled) SettingsStore.currentVolumeBoost else 0
        SettingsStore.baseVolume = (actual - boost).coerceIn(0, SettingsStore.maxVolumeSteps)
        SettingsStore.isMuted = (actual == 0)
    }

    fun getDisplayVolume(context: Context): Int {
        val max = SettingsStore.maxVolumeSteps.coerceAtLeast(15)
        if (SettingsStore.isMuted) return 0
        val boost = if (SettingsStore.isEnabled) SettingsStore.currentVolumeBoost else 0
        return (SettingsStore.baseVolume + boost).coerceIn(0, max)
    }

    fun stepVolume(context: Context, delta: Int, showUi: Boolean = true) {
        autoDetectAndInit(context)
        val max = SettingsStore.maxVolumeSteps.coerceAtLeast(15)

        if (SettingsStore.isMuted && delta > 0) {
            SettingsStore.isMuted = false
        }

        SettingsStore.baseVolume = (SettingsStore.baseVolume + delta).coerceIn(0, max)
        if (SettingsStore.baseVolume == 0 && delta < 0) {
            SettingsStore.isMuted = true
        }

        val targetTotal = getDisplayVolume(context)
        applyTargetVolume(context, targetTotal, showSystemUi = showUi)
        SettingsStore.save(context)
    }

    fun toggleMute(context: Context) {
        autoDetectAndInit(context)
        SettingsStore.isMuted = !SettingsStore.isMuted
        val target = if (SettingsStore.isMuted) {
            0
        } else {
            if (SettingsStore.baseVolume == 0) SettingsStore.baseVolume = 6
            getDisplayVolume(context)
        }
        applyTargetVolume(context, target, showSystemUi = true)
        SettingsStore.save(context)
    }

    fun applyTargetVolume(context: Context, targetUiVolume: Int, showSystemUi: Boolean = false) {
        val appCtx = context.applicationContext
        val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val uiMax = SettingsStore.maxVolumeSteps.coerceAtLeast(15)
        val clampedUiVol = targetUiVolume.coerceIn(0, uiMax)

        val prevVol = if (lastAppliedActualVolume >= 0) lastAppliedActualVolume else clampedUiVol
        val stepDelta = clampedUiVol - prevVol

        lastInternalWriteTimeMs = SystemClock.elapsedRealtime()
        lastAppliedActualVolume = clampedUiVol

        if (SettingsStore.audioControlMethod == AudioControlMethod.FYT_MCU ||
            SettingsStore.audioControlMethod == AudioControlMethod.HEAD_UNIT_HYBRID
        ) {
            applyToCarHeadUnitMcu(appCtx, am, clampedUiVol, stepDelta)
        }

        val streamMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val scaledStreamVol = if (uiMax == streamMax) {
            clampedUiVol
        } else {
            ((clampedUiVol.toFloat() / uiMax.toFloat()) * streamMax).roundToInt().coerceIn(0, streamMax)
        }

        val flags = if (showSystemUi) AudioManager.FLAG_SHOW_UI else 0
        try {
            if (clampedUiVol == 0) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, flags)
            } else {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, scaledStreamVol, flags)
            }
        } catch (e: Exception) {
            AppLog.e("AUDIO", "Ошибка setStreamVolume: ${e.message}")
        }
    }

    private fun applyToCarHeadUnitMcu(
        context: Context,
        am: AudioManager,
        targetVol36: Int,
        delta: Int
    ) {
        try {
            am.setParameters("av_volume=$targetVol36")
            am.setParameters("fyt_volume=$targetVol36")
            am.setParameters("syu_volume=$targetVol36")
        } catch (_: Exception) { }

        try {
            if (Settings.System.canWrite(context)) {
                Settings.System.putInt(context.contentResolver, "fyt_volume", targetVol36)
                Settings.System.putInt(context.contentResolver, "syu_volume", targetVol36)
                Settings.System.putInt(context.contentResolver, "av_volume", targetVol36)
            }
        } catch (_: Exception) { }

        val broadcasts = listOf(
            Intent("com.syu.ms.action.SET_VOLUME").apply {
                putExtra("volume", targetVol36)
                putExtra("val", targetVol36)
            },
            Intent("com.dudu.action.SET_VOLUME").apply {
                putExtra("volume", targetVol36)
                putExtra("value", targetVol36)
            },
            Intent("com.microntek.VOLUME_SET").apply {
                putExtra("volume", targetVol36)
            }
        )
        broadcasts.forEach { intent ->
            try {
                context.sendBroadcast(intent)
            } catch (_: Exception) { }
        }

        if (delta != 0 && kotlin.math.abs(delta) <= 10) {
            val direction = if (delta > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            val steps = kotlin.math.abs(delta)
            repeat(steps) {
                try {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
                } catch (_: Exception) { }
            }
        }
    }
}
