package com.smartvolume.pro.audio

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.AudioControlMethod
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.SettingsStore
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

object VolumeController {

    @Volatile
    private var lastAppliedVolume: Int = -1

    @Volatile
    private var lastBroadcastMcuVolume: Int = -1

    @Volatile
    private var lastBroadcastMcuAtMs: Long = 0L

    @Volatile
    private var manualGraceUntilMs: Long = 0L

    @Volatile
    private var ignoreExternalUntilMs: Long = 0L

    fun getAudioMethodShortLabel(method: AudioControlMethod = SettingsStore.audioControlMethod): String {
        return when (method) {
            AudioControlMethod.AUTO -> AppStrings.tr(
                "Авто (${if (HardwareInfo.isHeadUnit()) "Teyes/FYT" else "Android"})",
                "Auto (${if (HardwareInfo.isHeadUnit()) "Teyes/FYT" else "Android"})"
            )
            AudioControlMethod.UNIVERSAL_MULTI_PROBE -> AppStrings.tr(
                "Универсальный (12)",
                "Universal Multi (12)"
            )
            AudioControlMethod.FYT_TEYES_MCU -> "Teyes / FYT / SYU"
            AudioControlMethod.FYT_MCU_BROADCAST -> "Teyes / FYT Broadcast"
            AudioControlMethod.FYT_ROOT_DIRECT -> "Teyes / FYT Root Direct"
            AudioControlMethod.FYT_SERIAL_SYSFS_ROOT -> "FYT Serial / Sysfs (Root)"
            AudioControlMethod.TOPWAY_TW -> "Topway / TS10 / TS18"
            AudioControlMethod.QF_ALLWINNER -> "Allwinner / QF / T3"
            AudioControlMethod.MTK_MICRONTEK -> "MTK / Microntek"
            AudioControlMethod.ANDROID_STREAM_MUSIC -> "Android Stream"
            AudioControlMethod.ANDROID_ADJUST_STEP -> AppStrings.tr("Кнопки +/−", "Step Adjust +/−")
            AudioControlMethod.ROOT_SERVICE_AUDIO -> "Root AudioService"
        }
    }

    fun getAudioMethodFullLabel(method: AudioControlMethod): String {
        return when (method) {
            AudioControlMethod.AUTO -> AppStrings.tr(
                "Авто (${if (HardwareInfo.isHeadUnit()) "Teyes/FYT 0..36" else "Android Stream"})",
                "Auto (${if (HardwareInfo.isHeadUnit()) "Teyes/FYT 0..36" else "Android Stream"})"
            )
            AudioControlMethod.UNIVERSAL_MULTI_PROBE -> AppStrings.tr(
                "Универсальный мульти-метод (все потоки + ГУ/MCU)",
                "Universal Multi-Probe (all streams + HU/MCU)"
            )
            AudioControlMethod.FYT_TEYES_MCU -> AppStrings.tr(
                "Teyes / FYT / SYU MCU (0..36)",
                "Teyes / FYT / SYU MCU (0..36)"
            )
            AudioControlMethod.FYT_MCU_BROADCAST -> AppStrings.tr(
                "Teyes / FYT MCU Broadcast (без Root)",
                "Teyes / FYT MCU Broadcast (no Root)"
            )
            AudioControlMethod.FYT_ROOT_DIRECT -> AppStrings.tr(
                "Teyes / FYT Root Direct (input keyevent + MCU)",
                "Teyes / FYT Root Direct (input keyevent + MCU)"
            )
            AudioControlMethod.FYT_SERIAL_SYSFS_ROOT -> AppStrings.tr(
                "FYT Serial / Sysfs MCU Write (Root)",
                "FYT Serial / Sysfs MCU Write (Root)"
            )
            AudioControlMethod.TOPWAY_TW -> AppStrings.tr(
                "Topway / TS9 / TS10 / TS18 (0..30)",
                "Topway / TS9 / TS10 / TS18 (0..30)"
            )
            AudioControlMethod.QF_ALLWINNER -> AppStrings.tr(
                "Allwinner / QF / T3 / T5 (0..40)",
                "Allwinner / QF / T3 / T5 (0..40)"
            )
            AudioControlMethod.MTK_MICRONTEK -> AppStrings.tr(
                "MTK / Microntek / HCT (0..30)",
                "MTK / Microntek / HCT (0..30)"
            )
            AudioControlMethod.ANDROID_STREAM_MUSIC -> AppStrings.tr(
                "Android STREAM_MUSIC (прямой)",
                "Android STREAM_MUSIC (direct)"
            )
            AudioControlMethod.ANDROID_ADJUST_STEP -> AppStrings.tr(
                "Android Кнопки +/− (adjustStreamVolume)",
                "Android Step +/− (adjustStreamVolume)"
            )
            AudioControlMethod.ROOT_SERVICE_AUDIO -> AppStrings.tr(
                "Root / Системный сервис (service call audio)",
                "Root / System AudioService (su)"
            )
        }
    }

    fun getMaxVolumeSteps(context: Context): Int {
        return when (SettingsStore.resolvedAudioMethod) {
            AudioControlMethod.FYT_TEYES_MCU,
            AudioControlMethod.FYT_MCU_BROADCAST,
            AudioControlMethod.FYT_ROOT_DIRECT,
            AudioControlMethod.FYT_SERIAL_SYSFS_ROOT -> 36
            AudioControlMethod.TOPWAY_TW -> 30
            AudioControlMethod.QF_ALLWINNER -> 40
            AudioControlMethod.MTK_MICRONTEK -> 30
            AudioControlMethod.UNIVERSAL_MULTI_PROBE,
            AudioControlMethod.AUTO,
            AudioControlMethod.ANDROID_STREAM_MUSIC,
            AudioControlMethod.ANDROID_ADJUST_STEP,
            AudioControlMethod.ROOT_SERVICE_AUDIO -> {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(15)
            }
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

    fun showStandardVolumeSlider(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        runCatching {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
        }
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
            AppLog.i("AUDIO", "Безопасный старт применён мгновенно: $currentVol ->$safeTarget")
        } else {
            val clamped = currentVol.coerceIn(0, maxSteps)
            lastAppliedVolume = clamped
            SettingsStore.baseVolume = clamped
            SettingsStore.currentDisplayVolume = clamped
        }
    }

    /**
     * Вызывается из BroadcastReceiver или ContentObserver при изменении громкости с кнопок руля / шторки ГУ.
     */
    fun onExternalVolumeChanged(context: Context, intent: Intent? = null) {
        val maxSteps = getMaxVolumeSteps(context)
        SettingsStore.maxVolumeSteps = maxSteps

        var explicitMcuVol: Int? = null
        if (intent != null) {
            val action = intent.action.orEmpty().lowercase()
            val extraVol = extractVolumeFromIntent(intent, maxSteps)
            if (extraVol != null && (action.contains("fyt") || action.contains("syu") || action.contains("dudu") || action.contains("mcu"))) {
                explicitMcuVol = extraVol
                lastBroadcastMcuVolume = extraVol
                lastBroadcastMcuAtMs = SystemClock.elapsedRealtime()
            }
        }

        val now = SystemClock.elapsedRealtime()
        if (now < ignoreExternalUntilMs) {
            if (lastBroadcastMcuVolume in 0..maxSteps) {
                lastAppliedVolume = lastBroadcastMcuVolume
                SettingsStore.currentDisplayVolume = if (SettingsStore.isMuted) 0 else lastBroadcastMcuVolume
            }
            return
        }

        // Если пришёл прямой MCU broadcast с точным шагом 0..36 (например, с кнопок руля Teyes/DUDU), доверяем ему напрямую
        val current = explicitMcuVol ?: readCurrentSystemVolume(context, forceFresh = true)
        if (current == lastAppliedVolume) return

        val newBase = (current - SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
        SettingsStore.baseVolume = newBase
        SettingsStore.isMuted = (current == 0)
        SettingsStore.currentDisplayVolume = if (SettingsStore.isMuted) 0 else current
        SettingsStore.save(context)

        manualGraceUntilMs = now + 4000L
        lastAppliedVolume = current
        AppLog.i("VOL", "Ручное изменение громкости: $current -> новая база=$newBase (grace 4s)")
    }

    private fun extractVolumeFromIntent(intent: Intent, maxSteps: Int): Int? {
        val keys = listOf(
            "volume", "val", "value", "cur_volume", "mcu_volume", "av_volume",
            "fyt_volume", "syu_volume", "dudu_volume", "android.media.EXTRA_VOLUME_STREAM_VALUE"
        )
        for (k in keys) {
            if (intent.hasExtra(k)) {
                val v = intent.getIntExtra(k, -1)
                if (v in 0..maxSteps) return v
            }
        }
        return null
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
        SettingsStore.baseVolume = (clamped - SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
        manualGraceUntilMs = SystemClock.elapsedRealtime() + 4000L
        writeSystemVolume(context, clamped, showUi = showUi)
        SettingsStore.save(context)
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

    @SuppressLint("PrivateApi")
    private fun readSystemPropertyInt(keys: List<String>, maxVal: Int): Int? {
        return runCatching {
            val spClass = Class.forName("android.os.SystemProperties")
            val getMethod = spClass.getMethod("get", String::class.java, String::class.java)
            for (key in keys) {
                val raw = (getMethod.invoke(null, key, "") as? String)?.trim().orEmpty()
                val parsed = raw.toIntOrNull()
                if (parsed != null && parsed in 0..maxVal) {
                    return@runCatching parsed
                }
            }
            null
        }.getOrNull()
    }

    private fun readKeysInRange(context: Context, keys: List<String>, maxVal: Int): Int? {
        for (key in keys) {
            val sysVal = runCatching { Settings.System.getInt(context.contentResolver, key, -1) }.getOrDefault(-1)
            if (sysVal in 0..maxVal) return sysVal

            val globVal = runCatching { Settings.Global.getInt(context.contentResolver, key, -1) }.getOrDefault(-1)
            if (globVal in 0..maxVal) return globVal
        }
        return null
    }

    private fun mapStreamToVirtualMax(am: AudioManager, virtualMax: Int, forceFresh: Boolean): Int {
        val streamMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val streamCur = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, streamMax)

        // В DUDU OS и свежих FYT/Teyes прошивках системный STREAM_MUSIC сам имеет 36 шагов
        if (streamMax == virtualMax) {
            return streamCur
        }

        // Удерживаем точный шаг 0..36 между округлениями 36 -> 15 -> 36
        if (!forceFresh && lastAppliedVolume in 0..virtualMax) {
            val expectedStream = ((lastAppliedVolume.toFloat() / virtualMax.toFloat()) * streamMax.toFloat())
                .roundToInt()
                .coerceIn(0, streamMax)
            if (expectedStream == streamCur) {
                return lastAppliedVolume
            }
        }

        return ((streamCur.toFloat() / streamMax.toFloat()) * virtualMax.toFloat())
            .roundToInt()
            .coerceIn(0, virtualMax)
    }

    fun readCurrentSystemVolume(context: Context, forceFresh: Boolean = false): Int {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val streamMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val streamCur = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, streamMax)

        return when (SettingsStore.resolvedAudioMethod) {
            AudioControlMethod.FYT_TEYES_MCU,
            AudioControlMethod.FYT_MCU_BROADCAST,
            AudioControlMethod.FYT_ROOT_DIRECT,
            AudioControlMethod.FYT_SERIAL_SYSFS_ROOT -> {
                // 1. Прямая 36-шаговая шкала STREAM_MUSIC (DUDU OS / Teyes CC3 2K)
                if (streamMax == 36) {
                    return streamCur
                }

                // 2. Системные свойства FYT / SYU / DUDU (обновляются службой com.syu.ms в реальном времени)
                readSystemPropertyInt(
                    listOf("sys.fyt.volume", "persist.fyt.volume", "persist.syu.volume", "sys.syu.volume", "sys.dudu.volume"),
                    36
                )?.let { return it }

                // 3. Свежее значение из broadcast от com.syu.ms / com.fyt.systemui
                if (lastBroadcastMcuVolume in 0..36 && (SystemClock.elapsedRealtime() - lastBroadcastMcuAtMs) < 15_000L) {
                    val expectedStream = ((lastBroadcastMcuVolume.toFloat() / 36f) * streamMax.toFloat())
                        .roundToInt()
                        .coerceIn(0, streamMax)
                    if (expectedStream == streamCur) {
                        return lastBroadcastMcuVolume
                    }
                }

                // 4. Ключи в Settings.System / Settings.Global
                readKeysInRange(
                    context,
                    listOf("av_volume", "fyt_volume", "syu_volume", "dudu_volume", "fyt_volume_music", "music_volume", "car_volume", "tw_volume"),
                    36
                )?.let { return it }

                // 5. Параметры Audio HAL
                for (k in listOf("av_volume", "fyt_volume", "syu_volume", "get_volume")) {
                    val paramRaw = runCatching { am.getParameters(k) }.getOrNull().orEmpty()
                    val parsed = paramRaw.substringAfter("=", "").trim().toIntOrNull()
                    if (parsed != null && parsed in 0..36) return parsed
                }

                // 6. Масштабирование STREAM_MUSIC с удержанием точного шага lastAppliedVolume
                mapStreamToVirtualMax(am, 36, forceFresh)
            }
            AudioControlMethod.TOPWAY_TW -> {
                if (streamMax == 30) return streamCur
                readSystemPropertyInt(listOf("sys.tw.volume", "persist.tw.volume", "sys.ts.volume"), 30)?.let { return it }
                readKeysInRange(context, listOf("tw_volume", "ts_volume", "car_volume", "av_volume"), 30)?.let { return it }
                for (k in listOf("tw_volume", "ts_volume", "car_volume")) {
                    val paramRaw = runCatching { am.getParameters(k) }.getOrNull().orEmpty()
                    val parsed = paramRaw.substringAfter("=", "").trim().toIntOrNull()
                    if (parsed != null && parsed in 0..30) return parsed
                }
                mapStreamToVirtualMax(am, 30, forceFresh)
            }
            AudioControlMethod.QF_ALLWINNER -> {
                if (streamMax == 40) return streamCur
                readSystemPropertyInt(listOf("sys.qf.volume", "persist.qf.volume", "sys.car.volume"), 40)?.let { return it }
                readKeysInRange(context, listOf("qf_volume", "car_volume", "aw_volume", "av_volume"), 40)?.let { return it }
                for (k in listOf("qf_volume", "car_volume")) {
                    val paramRaw = runCatching { am.getParameters(k) }.getOrNull().orEmpty()
                    val parsed = paramRaw.substringAfter("=", "").trim().toIntOrNull()
                    if (parsed != null && parsed in 0..40) return parsed
                }
                mapStreamToVirtualMax(am, 40, forceFresh)
            }
            AudioControlMethod.MTK_MICRONTEK -> {
                if (streamMax == 30) return streamCur
                readKeysInRange(context, listOf("microntek_volume", "hct_volume", "mtk_volume", "car_volume"), 30)?.let { return it }
                val paramRaw = runCatching { am.getParameters("av_volume=") }.getOrNull().orEmpty()
                val parsed = paramRaw.substringAfter("=", "").trim().toIntOrNull()
                if (parsed != null && parsed in 0..30) return parsed
                mapStreamToVirtualMax(am, 30, forceFresh)
            }
            AudioControlMethod.UNIVERSAL_MULTI_PROBE,
            AudioControlMethod.AUTO,
            AudioControlMethod.ANDROID_STREAM_MUSIC,
            AudioControlMethod.ANDROID_ADJUST_STEP,
            AudioControlMethod.ROOT_SERVICE_AUDIO -> {
                streamCur
            }
        }
    }

    private fun writeSystemVolume(context: Context, volume: Int, showUi: Boolean) {
        val prevVol = readCurrentSystemVolume(context)
        val maxSteps = getMaxVolumeSteps(context)
        val clamped = volume.coerceIn(0, maxSteps)
        lastAppliedVolume = clamped
        lastBroadcastMcuVolume = clamped
        lastBroadcastMcuAtMs = SystemClock.elapsedRealtime()
        SettingsStore.currentDisplayVolume = if (SettingsStore.isMuted) 0 else clamped
        ignoreExternalUntilMs = SystemClock.elapsedRealtime() + 550L

        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val flags = if (showUi) AudioManager.FLAG_SHOW_UI else 0
        val streamMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

        when (SettingsStore.resolvedAudioMethod) {
            AudioControlMethod.UNIVERSAL_MULTI_PROBE -> {
                val delta = clamped - prevVol
                val isUp = delta >= 0
                val keyCode = if (isUp) KeyEvent.KEYCODE_VOLUME_UP else KeyEvent.KEYCODE_VOLUME_DOWN
                val steps = abs(delta).coerceIn(1, 8)
                val scaled36 = ((clamped.toFloat() / maxSteps.coerceAtLeast(1).toFloat()) * 36f)
                    .roundToInt()
                    .coerceIn(0, 36)

                runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, flags) }
                runCatching {
                    val dir = if (isUp) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                    if (delta != 0) {
                        repeat(steps) {
                            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, if (showUi && it == steps - 1) flags else 0)
                        }
                    }
                }
                runCatching {
                    am.setParameters("av_volume=$scaled36")
                    am.setParameters("fyt_volume=$scaled36")
                    am.setParameters("syu_volume=$scaled36")
                    am.setParameters("tw_volume=$scaled36")
                    am.setParameters("qf_volume=$scaled36")
                    am.setParameters("car_volume=$scaled36")
                }
                runCatching {
                    context.sendBroadcast(
                        Intent("com.fyt.systemui.action.SET_VOLUME").apply {
                            putExtra("volume", scaled36)
                            putExtra("type", 3)
                        }
                    )
                    context.sendBroadcast(
                        Intent("com.syu.ms.action.SET_VOLUME").apply {
                            putExtra("volume", scaled36)
                            putExtra("val", scaled36)
                        }
                    )
                    context.sendBroadcast(
                        Intent("com.dudu.action.SET_VOLUME").apply {
                            putExtra("volume", scaled36)
                        }
                    )
                }
                if (delta != 0) {
                    runCatching {
                        val now = SystemClock.uptimeMillis()
                        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
                        am.dispatchMediaKeyEvent(KeyEvent(now + 10L, now + 10L, KeyEvent.ACTION_UP, keyCode, 0))
                    }
                }
            }

            AudioControlMethod.FYT_TEYES_MCU -> {
                runCatching {
                    am.setParameters("av_volume=$clamped")
                    am.setParameters("fyt_volume=$clamped")
                    am.setParameters("syu_volume=$clamped")
                }
                runCatching {
                    Settings.System.putInt(context.contentResolver, "av_volume", clamped)
                    Settings.System.putInt(context.contentResolver, "fyt_volume", clamped)
                    Settings.System.putInt(context.contentResolver, "syu_volume", clamped)
                }
                runCatching {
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
                    context.sendBroadcast(
                        Intent("com.dudu.action.SET_VOLUME").apply {
                            putExtra("volume", clamped)
                        }
                    )
                }
                val mappedStream = ((clamped.toFloat() / 36f) * streamMax.toFloat()).roundToInt().coerceIn(0, streamMax)
                runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, mappedStream, flags) }
            }

            AudioControlMethod.FYT_MCU_BROADCAST -> {
                val delta = clamped - prevVol
                val isUp = delta >= 0
                val keyCode = if (isUp) KeyEvent.KEYCODE_VOLUME_UP else KeyEvent.KEYCODE_VOLUME_DOWN
                val steps = abs(delta).coerceIn(1, 12)

                runCatching {
                    context.sendBroadcast(
                        Intent("com.syu.ms.action.SET_VOLUME").apply {
                            putExtra("volume", clamped)
                            putExtra("val", clamped)
                            putExtra("stream", AudioManager.STREAM_MUSIC)
                        }
                    )
                    context.sendBroadcast(
                        Intent("com.fyt.systemui.action.SET_VOLUME").apply {
                            putExtra("volume", clamped)
                            putExtra("type", AudioManager.STREAM_MUSIC)
                        }
                    )
                    context.sendBroadcast(
                        Intent("com.dudu.action.SET_VOLUME").apply {
                            putExtra("volume", clamped)
                        }
                    )
                    val stepAction = if (isUp) "com.syu.ms.action.VOL_UP" else "com.syu.ms.action.VOL_DOWN"
                    val fytStepAction = if (isUp) "com.fyt.action.VOL_UP" else "com.fyt.action.VOL_DOWN"
                    repeat(steps) {
                        context.sendBroadcast(Intent(stepAction))
                        context.sendBroadcast(Intent(fytStepAction))
                        val now = SystemClock.uptimeMillis()
                        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
                        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
                    }
                }
                val mappedStream = ((clamped.toFloat() / 36f) * streamMax.toFloat()).roundToInt().coerceIn(0, streamMax)
                runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, mappedStream, flags) }
            }

            AudioControlMethod.FYT_ROOT_DIRECT -> {
                val delta = clamped - prevVol
                val steps = abs(delta).coerceIn(0, 36)
                val keyCode = if (delta >= 0) 24 else 25
                val mappedStream = ((clamped.toFloat() / 36f) * streamMax.toFloat()).roundToInt().coerceIn(0, streamMax)

                runCatching {
                    val cmd = buildString {
                        append("settings put system av_volume $clamped; ")
                        append("settings put system fyt_volume $clamped; ")
                        append("settings put system syu_volume $clamped; ")
                        if (steps > 0) {
                            repeat(steps) {
                                append("input keyevent $keyCode; ")
                            }
                        } else {
                            append("service call audio 10 i32 3 i32 $mappedStream i32 $flags; ")
                        }
                    }
                    Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
                }
                runCatching {
                    am.setParameters("av_volume=$clamped")
                    am.setParameters("fyt_volume=$clamped")
                    am.setParameters("syu_volume=$clamped")
                    if (steps == 0) {
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, mappedStream, flags)
                    }
                }
            }

            AudioControlMethod.FYT_SERIAL_SYSFS_ROOT -> {
                val mappedStream = ((clamped.toFloat() / 36f) * streamMax.toFloat()).roundToInt().coerceIn(0, streamMax)
                runCatching {
                    val script = """
                        for f in /sys/class/fyt/volume /sys/class/mcu/volume /sys/devices/platform/mcu/volume /proc/fyt_volume /proc/mcu_volume; do
                            [ -e "${'$'}f" ] && echo $clamped > "${'$'}f"
                        done
                        for tty in /dev/ttyS0 /dev/ttyS1 /dev/ttyS2 /dev/ttyS3 /dev/ttyS4; do
                            [ -c "${'$'}tty" ] && printf '\xAA\x55\x03\x01%b\x00' "\$(printf '\\x%02x' $clamped)" > "${'$'}tty" 2>/dev/null
                        done
                        settings put system av_volume $clamped
                    """.trimIndent()
                    Runtime.getRuntime().exec(arrayOf("su", "-c", script))
                }
                runCatching {
                    am.setParameters("av_volume=$clamped")
                    am.setParameters("fyt_volume=$clamped")
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, mappedStream, flags)
                }
            }

            AudioControlMethod.TOPWAY_TW -> {
                runCatching {
                    am.setParameters("tw_volume=$clamped")
                    am.setParameters("ts_volume=$clamped")
                }
                runCatching {
                    Settings.System.putInt(context.contentResolver, "tw_volume", clamped)
                    Settings.Global.putInt(context.contentResolver, "tw_volume", clamped)
                }
                runCatching {
                    context.sendBroadcast(
                        Intent("com.tw.carinfoservice.action.SET_VOLUME").apply {
                            putExtra("volume", clamped)
                            putExtra("val", clamped)
                        }
                    )
                    context.sendBroadcast(
                        Intent("com.ts.main.SET_VOLUME").apply {
                            putExtra("volume", clamped)
                        }
                    )
                }
                val mappedStream = ((clamped.toFloat() / 30f) * streamMax.toFloat()).roundToInt().coerceIn(0, streamMax)
                runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, mappedStream, flags) }
            }

            AudioControlMethod.QF_ALLWINNER -> {
                runCatching {
                    am.setParameters("qf_volume=$clamped")
                    am.setParameters("car_volume=$clamped")
                }
                runCatching {
                    Settings.System.putInt(context.contentResolver, "qf_volume", clamped)
                    Settings.System.putInt(context.contentResolver, "car_volume", clamped)
                }
                runCatching {
                    context.sendBroadcast(
                        Intent("com.qf.action.SET_VOLUME").apply {
                            putExtra("volume", clamped)
                            putExtra("value", clamped)
                        }
                    )
                }
                val mappedStream = ((clamped.toFloat() / 40f) * streamMax.toFloat()).roundToInt().coerceIn(0, streamMax)
                runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, mappedStream, flags) }
            }

            AudioControlMethod.MTK_MICRONTEK -> {
                runCatching {
                    am.setParameters("av_volume=$clamped")
                }
                runCatching {
                    Settings.System.putInt(context.contentResolver, "microntek_volume", clamped)
                    Settings.System.putInt(context.contentResolver, "hct_volume", clamped)
                }
                runCatching {
                    context.sendBroadcast(
                        Intent("com.microntek.SET_VOLUME").apply {
                            putExtra("volume", clamped)
                            putExtra("val", clamped)
                        }
                    )
                }
                val mappedStream = ((clamped.toFloat() / 30f) * streamMax.toFloat()).roundToInt().coerceIn(0, streamMax)
                runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, mappedStream, flags) }
            }

            AudioControlMethod.AUTO,
            AudioControlMethod.ANDROID_STREAM_MUSIC -> {
                runCatching {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, flags)
                }
            }

            AudioControlMethod.ANDROID_ADJUST_STEP -> {
                val curStream = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                val diff = clamped - curStream
                val steps = abs(diff).coerceAtMost(10)
                val dir = if (diff > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                repeat(steps) {
                    runCatching { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, flags) }
                }
            }

            AudioControlMethod.ROOT_SERVICE_AUDIO -> {
                runCatching {
                    Runtime.getRuntime().exec(arrayOf("su", "-c", "service call audio 10 i32 3 i32 $clamped i32 $flags"))
                }
                runCatching {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, flags)
                }
            }
        }
    }
}
