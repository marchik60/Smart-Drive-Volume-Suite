package com.smartvolume.pro.audio

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import android.os.SystemClock
import android.provider.Settings
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.AudioControlMethod
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.SettingsStore
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

object VolumeController {

    @Volatile
    private var lastAppliedVolume: Int = -1

    @Volatile
    private var manualGraceUntilMs: Long = 0L

    @Volatile
    private var ignoreExternalUntilMs: Long = 0L

    fun resolveAndroidStream(method: AudioControlMethod = SettingsStore.audioControlMethod): Int {
        return when (method) {
            AudioControlMethod.STREAM_VOICE_CALL -> AudioManager.STREAM_VOICE_CALL
            AudioControlMethod.STREAM_SYSTEM -> AudioManager.STREAM_SYSTEM
            AudioControlMethod.STREAM_RING -> AudioManager.STREAM_RING
            AudioControlMethod.STREAM_ALARM -> AudioManager.STREAM_ALARM
            AudioControlMethod.STREAM_NOTIFICATION -> AudioManager.STREAM_NOTIFICATION
            AudioControlMethod.AUTO,
            AudioControlMethod.FYT_MCU,
            AudioControlMethod.STANDARD_STREAM -> AudioManager.STREAM_MUSIC
        }
    }

    fun getAudioMethodShortLabel(method: AudioControlMethod = SettingsStore.audioControlMethod): String {
        return when (method) {
            AudioControlMethod.AUTO -> AppStrings.tr(
                "Авто (${if (HardwareInfo.isHeadUnit()) "FYT MCU" else "Музыка"})",
                "Auto (${if (HardwareInfo.isHeadUnit()) "FYT MCU" else "Music"})"
            )
            AudioControlMethod.FYT_MCU -> "FYT MCU"
            AudioControlMethod.STANDARD_STREAM -> AppStrings.tr("Мультимедиа", "Media")
            AudioControlMethod.STREAM_VOICE_CALL -> AppStrings.tr("Вызов", "Voice Call")
            AudioControlMethod.STREAM_SYSTEM -> AppStrings.tr("Система", "System")
            AudioControlMethod.STREAM_RING -> AppStrings.tr("Звонок", "Ring")
            AudioControlMethod.STREAM_ALARM -> AppStrings.tr("Будильник", "Alarm")
            AudioControlMethod.STREAM_NOTIFICATION -> AppStrings.tr("Уведомления", "Notifications")
        }
    }

    fun getAudioMethodFullLabel(method: AudioControlMethod): String {
        return when (method) {
            AudioControlMethod.AUTO -> AppStrings.tr(
                "Авто (${if (HardwareInfo.isHeadUnit()) "FYT MCU 0..36" else "Музыка"})",
                "Auto (${if (HardwareInfo.isHeadUnit()) "FYT MCU 0..36" else "Music"})"
            )
            AudioControlMethod.FYT_MCU -> AppStrings.tr(
                "FYT MCU / CAN (0..36)",
                "FYT MCU / CAN (0..36)"
            )
            AudioControlMethod.STANDARD_STREAM -> AppStrings.tr(
                "Мультимедиа (STREAM_MUSIC)",
                "Media (STREAM_MUSIC)"
            )
            AudioControlMethod.STREAM_VOICE_CALL -> AppStrings.tr(
                "Голосовой вызов (STREAM_VOICE_CALL)",
                "Voice Call (STREAM_VOICE_CALL)"
            )
            AudioControlMethod.STREAM_SYSTEM -> AppStrings.tr(
                "Системные звуки (STREAM_SYSTEM)",
                "System Sounds (STREAM_SYSTEM)"
            )
            AudioControlMethod.STREAM_RING -> AppStrings.tr(
                "Звонок (STREAM_RING)",
                "Ringtone (STREAM_RING)"
            )
            AudioControlMethod.STREAM_ALARM -> AppStrings.tr(
                "Будильник (STREAM_ALARM)",
                "Alarm (STREAM_ALARM)"
            )
            AudioControlMethod.STREAM_NOTIFICATION -> AppStrings.tr(
                "Уведомления (STREAM_NOTIFICATION)",
                "Notifications (STREAM_NOTIFICATION)"
            )
        }
    }

    fun getMaxVolumeSteps(context: Context): Int {
        return if (SettingsStore.resolvedUseMcuAudio) {
            36
        } else {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val stream = resolveAndroidStream()
            val minFallback = if (stream == AudioManager.STREAM_MUSIC) 15 else 1
            am.getStreamMaxVolume(stream).coerceAtLeast(minFallback)
        }
    }

    fun getDisplayVolume(context: Context): Int {
        val maxSteps = getMaxVolumeSteps(context)
        SettingsStore.maxVolumeSteps = maxSteps
        if (SettingsStore.isMuted) {
            SettingsStore.currentDisplayVolume = 0
            return 0
        }
        val vol = readCurrentSystemVolume(context).coerceIn(0, maxSteps)
        SettingsStore.currentDisplayVolume = vol
        return vol
    }

    fun applySafeStartImmediate(context: Context) {
        val maxSteps = getMaxVolumeSteps(context)
        SettingsStore.maxVolumeSteps = maxSteps
        val currentVol = readCurrentSystemVolume(context)
        if (SettingsStore.isSafeStartActive && currentVol > SettingsStore.safeStartVolume) {
            val safeTarget = SettingsStore.safeStartVolume.coerceIn(0, maxSteps)
            SettingsStore.baseVolume = safeTarget
            SettingsStore.currentVolumeBoost = 0
            writeSystemVolume(context, safeTarget, showUi = false)
            SettingsStore.save(context)
            AppLog.i("AUDIO", "Безопасный старт применён мгновенно: $currentVol -> $safeTarget")
        } else {
            val clamped = currentVol.coerceIn(0, maxSteps)
            SettingsStore.baseVolume = clamped
            SettingsStore.currentDisplayVolume = clamped
        }
    }

    fun onExternalVolumeChanged(context: Context) {
        val now = SystemClock.elapsedRealtime()
        if (now < ignoreExternalUntilMs) return

        val current = readCurrentSystemVolume(context)
        if (current == lastAppliedVolume) return

        val maxSteps = getMaxVolumeSteps(context)
        SettingsStore.maxVolumeSteps = maxSteps
        val newBase = (current - SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
        SettingsStore.baseVolume = newBase
        SettingsStore.isMuted = (current == 0)
        SettingsStore.currentDisplayVolume = if (SettingsStore.isMuted) 0 else current
        SettingsStore.save(context)

        manualGraceUntilMs = now + 4000L
        lastAppliedVolume = current
        AppLog.i("VOL", "Ручное изменение громкости: $current -> новая база=$newBase (grace 4s)")
    }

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
            SettingsStore.currentDisplayVolume = current
            return
        }

        val nextStep = if (target > current) {
            current + 1
        } else {
            (current - min(2, current - target)).coerceAtLeast(target)
        }
        writeSystemVolume(context, nextStep, showUi = false)
    }

    fun stepVolume(context: Context, delta: Int, showUi: Boolean = true) {
        val maxSteps = getMaxVolumeSteps(context)
        SettingsStore.maxVolumeSteps = maxSteps
        val effectiveMax = if (SettingsStore.isValetModeActive) min(5, maxSteps) else maxSteps
        val current = readCurrentSystemVolume(context)
        val target = (current + delta).coerceIn(0, effectiveMax)

        SettingsStore.isMuted = (target == 0)
        SettingsStore.baseVolume = (target - SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
        manualGraceUntilMs = SystemClock.elapsedRealtime() + 4000L
        writeSystemVolume(context, target, showUi = showUi)
        SettingsStore.save(context)
    }

    fun setExactVolume(context: Context, volume: Int, showUi: Boolean = false) {
        val maxSteps = getMaxVolumeSteps(context)
        SettingsStore.maxVolumeSteps = maxSteps
        val clamped = volume.coerceIn(0, maxSteps)
        SettingsStore.isMuted = (clamped == 0)
        writeSystemVolume(context, clamped, showUi = showUi)
    }

    fun toggleMute(context: Context) {
        val maxSteps = getMaxVolumeSteps(context)
        SettingsStore.maxVolumeSteps = maxSteps
        val effectiveMax = if (SettingsStore.isValetModeActive) min(5, maxSteps) else maxSteps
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
            val restore = (SettingsStore.baseVolume + SettingsStore.currentVolumeBoost).coerceIn(1, effectiveMax)
            manualGraceUntilMs = SystemClock.elapsedRealtime() + 4000L
            writeSystemVolume(context, restore, showUi = true)
        }
        SettingsStore.save(context)
    }

    fun readCurrentSystemVolume(context: Context): Int {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (SettingsStore.resolvedUseMcuAudio) {
            val sysKeys = listOf("av_volume", "fyt_volume", "syu_volume", "fyt_volume_music")
            for (key in sysKeys) {
                val v = try {
                    Settings.System.getInt(context.contentResolver, key, -1)
                } catch (_: Exception) {
                    -1
                }
                if (v in 0..36) return v
            }

            val twVol = try {
                Settings.Global.getInt(context.contentResolver, "tw_volume", -1)
            } catch (_: Exception) {
                -1
            }
            if (twVol in 0..36) return twVol

            val paramRaw = am.getParameters("av_volume") ?: am.getParameters("fyt_volume") ?: ""
            val parsed = paramRaw.substringAfter("=", "").trim().toIntOrNull()
            if (parsed != null && parsed in 0..36) return parsed

            val streamMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val streamCur = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, streamMax)
            if (lastAppliedVolume in 0..36) {
                val expectedStream = ((lastAppliedVolume.toFloat() / 36f) * streamMax.toFloat()).roundToInt().coerceIn(0, streamMax)
                if (expectedStream == streamCur) {
                    return lastAppliedVolume
                }
            }
            return ((streamCur.toFloat() / streamMax.toFloat()) * 36f).roundToInt().coerceIn(0, 36)
        }

        val stream = resolveAndroidStream()
        return am.getStreamVolume(stream)
    }

    private fun writeSystemVolume(context: Context, volume: Int, showUi: Boolean) {
        val maxSteps = getMaxVolumeSteps(context)
        val clamped = volume.coerceIn(0, maxSteps)
        lastAppliedVolume = clamped
        SettingsStore.currentDisplayVolume = if (SettingsStore.isMuted) 0 else clamped
        ignoreExternalUntilMs = SystemClock.elapsedRealtime() + 450L

        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val flags = if (showUi) AudioManager.FLAG_SHOW_UI else 0

        if (SettingsStore.resolvedUseMcuAudio) {
            try {
                am.setParameters("av_volume=$clamped")
                am.setParameters("fyt_volume=$clamped")
            } catch (_: Exception) { }

            try {
                context.sendBroadcast(
                    Intent("com.fyt.systemui.action.SET_VOLUME").apply {
                        putExtra("volume", clamped)
                        putExtra("type", 3)
                    }
                )
                context.sendBroadcast(
                    Intent("com.syu.ms.action.SET_VOLUME").apply {
                        putExtra("volume", clamped)
                        putExtra("val", clamped)
                    }
                )
            } catch (_: Exception) { }

            val streamMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val mappedStream = ((clamped.toFloat() / 36f) * streamMax.toFloat()).roundToInt().coerceIn(0, streamMax)
            try {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, mappedStream, flags)
            } catch (_: Exception) { }
        } else {
            val stream = resolveAndroidStream()
            try {
                am.setStreamVolume(stream, clamped, flags)
            } catch (_: Exception) { }
        }
    }

    fun normalizeVoltage(raw: Float): Float? {
        if (raw.isNaN() || raw.isInfinite() || raw <= 0f) return null
        val volts = when {
            raw in 6.0f..32.0f -> raw
            raw in 60f..320f -> raw / 10f
            raw in 600f..3200f -> raw / 100f
            raw in 6000f..32000f -> raw / 1000f
            else -> return null
        }
        return if (volts in 6.0f..32.0f) {
            (volts * 10f).roundToInt() / 10f
        } else {
            null
        }
    }

    fun readVehicleVoltage(context: Context): Pair<Float, String>? {
        val sysKeys = listOf(
            "car_voltage", "mcu_voltage", "battery_voltage",
            "acc_voltage", "fyt_voltage", "syu_voltage", "tw_voltage"
        )
        for (key in sysKeys) {
            val sysRaw = runCatching { Settings.System.getString(context.contentResolver, key) }.getOrNull()
            sysRaw?.trim()?.replace(",", ".")?.toFloatOrNull()?.let { v ->
                normalizeVoltage(v)?.let { return it to "SYS" }
            }
            val globRaw = runCatching { Settings.Global.getString(context.contentResolver, key) }.getOrNull()
            globRaw?.trim()?.replace(",", ".")?.toFloatOrNull()?.let { v ->
                normalizeVoltage(v)?.let { return it to "SYS" }
            }
        }

        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val mcuKeys = listOf("car_voltage", "mcu_voltage", "voltage", "battery_voltage", "acc_voltage")
        for (key in mcuKeys) {
            val raw = runCatching { am.getParameters(key) }.getOrNull().orEmpty()
            val cleaned = raw.substringAfter("=", raw)
                .replace("V", "", ignoreCase = true)
                .replace("В", "", ignoreCase = true)
                .replace(",", ".")
                .trim()
            cleaned.toFloatOrNull()?.let { v ->
                normalizeVoltage(v)?.let { return it to "MCU" }
            }
        }

        val propKeys = listOf(
            "sys.fyt.voltage", "persist.fyt.voltage",
            "sys.syu.voltage", "sys.car.voltage", "sys.mcu.voltage"
        )
        for (prop in propKeys) {
            val propVal = readSystemProperty(prop)
            propVal?.replace(",", ".")?.toFloatOrNull()?.let { v ->
                normalizeVoltage(v)?.let { return it to "MCU" }
            }
        }

        val sysfsPaths = listOf(
            "/sys/class/mcu/voltage",
            "/sys/devices/platform/mcu/voltage",
            "/proc/mcu_voltage"
        )
        for (path in sysfsPaths) {
            val text = runCatching { File(path).takeIf { it.canRead() }?.readText()?.trim() }.getOrNull()
            text?.replace(",", ".")?.toFloatOrNull()?.let { v ->
                normalizeVoltage(v)?.let { return it to "MCU" }
            }
        }

        val batIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val mv = batIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        normalizeVoltage(mv.toFloat())?.let { return it to "BAT" }

        return null
    }

    @SuppressLint("PrivateApi")
    private fun readSystemProperty(key: String): String? {
        return runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            val getMethod = clazz.getMethod("get", String::class.java, String::class.java)
            (getMethod.invoke(null, key, "") as? String)?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }
}
