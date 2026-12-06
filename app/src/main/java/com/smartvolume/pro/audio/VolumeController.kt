package com.smartvolume.pro.audio

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.SystemClock
import android.provider.Settings
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.SettingsStore
import kotlin.math.roundToInt

object VolumeController {

    @Volatile
    private var lastAppliedVolume: Int = -1

    @Volatile
    private var manualGraceUntilMs: Long = 0L

    fun getMaxVolumeSteps(context: Context): Int {
        return if (HardwareInfo.isHeadUnit()) {
            36 // Шкала Teyes CC3 2K / FYT / UIS7862
        } else {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(15)
        }
    }

    fun getDisplayVolume(context: Context): Int {
        if (SettingsStore.isMuted) return 0
        return readCurrentSystemVolume(context)
    }

    /**
     * Вызывать из BroadcastReceiver на android.media.VOLUME_CHANGED_ACTION
     * или при изменении громкости с кнопок руля.
     */
    fun onExternalVolumeChanged(context: Context) {
        val current = readCurrentSystemVolume(context)
        if (current == lastAppliedVolume) return

        val maxSteps = getMaxVolumeSteps(context)
        // Пересчитываем базовую громкость, чтобы сохранить текущую дельту от скорости
        val newBase = (current - SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
        SettingsStore.baseVolume = newBase
        SettingsStore.isMuted = (current == 0)

        // Блокируем авто-перезапись на 4 секунды после ручного вмешательства водителя
        manualGraceUntilMs = SystemClock.elapsedRealtime() + 4000L
        lastAppliedVolume = current
        AppLog.i("VOL", "Ручное изменение громкости: $current -> новая база=$newBase (grace 4s)")
    }

    /**
     * Вызывается периодически (раз в 500–1000 мс) из SmartDriveService.
     */
    fun applyAutoVolumeTick(context: Context, speedBoost: Int) {
        if (!SettingsStore.isEnabled || SettingsStore.isMuted) return
        if (SystemClock.elapsedRealtime() < manualGraceUntilMs) return

        val maxSteps = getMaxVolumeSteps(context)
        SettingsStore.maxVolumeSteps = maxSteps
        SettingsStore.currentVolumeBoost = speedBoost

        val target = (SettingsStore.baseVolume + speedBoost).coerceIn(0, maxSteps)
        val current = readCurrentSystemVolume(context)

        if (current == target) {
            lastAppliedVolume = current
            return
        }

        // Плавный шаг по 1 делению за тик, чтобы не было резких скачков звука
        val nextStep = if (target > current) current + 1 else current - 1
        writeSystemVolume(context, nextStep, showUi = false)
    }

    fun stepVolume(context: Context, delta: Int, showUi: Boolean = true) {
        val maxSteps = getMaxVolumeSteps(context)
        val current = readCurrentSystemVolume(context)
        val target = (current + delta).coerceIn(0, maxSteps)

        SettingsStore.isMuted = (target == 0)
        SettingsStore.baseVolume = (target - SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
        manualGraceUntilMs = SystemClock.elapsedRealtime() + 4000L
        writeSystemVolume(context, target, showUi = showUi)
    }

    fun toggleMute(context: Context) {
        val maxSteps = getMaxVolumeSteps(context)
        if (!SettingsStore.isMuted) {
            val current = readCurrentSystemVolume(context)
            if (current > 0) {
                SettingsStore.baseVolume = (current - SettingsStore.currentVolumeBoost).coerceIn(1, maxSteps)
            }
            SettingsStore.isMuted = true
            manualGraceUntilMs = SystemClock.elapsedRealtime() + 4000L
            writeSystemVolume(context, 0, showUi = true)
        } else {
            SettingsStore.isMuted = false
            val restore = (SettingsStore.baseVolume + SettingsStore.currentVolumeBoost).coerceIn(1, maxSteps)
            manualGraceUntilMs = SystemClock.elapsedRealtime() + 4000L
            writeSystemVolume(context, restore, showUi = true)
        }
    }

    fun readCurrentSystemVolume(context: Context): Int {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (HardwareInfo.isHeadUnit()) {
            // 1. Прямое чтение шкалы 0..36 из системных настроек FYT / Teyes
            val fytVol = try {
                Settings.System.getInt(context.contentResolver, "fyt_volume_music", -1)
                    .takeIf { it in 0..36 }
                    ?: Settings.Global.getInt(context.contentResolver, "tw_volume", -1)
                        .takeIf { it in 0..36 }
            } catch (_: Exception) {
                null
            }
            if (fytVol != null) return fytVol

            // 2. Пересчёт из стандартного Android stream (0..15 -> 0..36)
            val streamMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val streamCur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            return ((streamCur.toFloat() / streamMax.toFloat()) * 36f).roundToInt().coerceIn(0, 36)
        }

        return am.getStreamVolume(AudioManager.STREAM_MUSIC)
    }

    private fun writeSystemVolume(context: Context, volume: Int, showUi: Boolean) {
        val maxSteps = getMaxVolumeSteps(context)
        val clamped = volume.coerceIn(0, maxSteps)
        lastAppliedVolume = clamped

        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val flags = if (showUi) AudioManager.FLAG_SHOW_UI else 0

        if (HardwareInfo.isHeadUnit()) {
            // Отправка команды в MCU / FYT сервис Teyes CC3 (шкала 0..36)
            try {
                context.sendBroadcast(
                    Intent("com.fyt.systemui.action.SET_VOLUME").apply {
                        putExtra("volume", clamped)
                        putExtra("type", 3) // STREAM_MUSIC
                    }
                )
            } catch (_: Exception) { }

            // Синхронизация стандартного Android AudioManager (0..36 -> 0..15)
            val streamMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val mappedStream = ((clamped.toFloat() / 36f) * streamMax.toFloat()).roundToInt().coerceIn(0, streamMax)
            try {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, mappedStream, flags)
            } catch (_: Exception) { }
        } else {
            try {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, flags)
            } catch (_: Exception) { }
        }
    }
}
