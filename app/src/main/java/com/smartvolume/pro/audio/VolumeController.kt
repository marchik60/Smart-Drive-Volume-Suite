package com.smartvolume.pro.audio

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.SettingsStore
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.math.abs
import kotlin.math.roundToInt

object VolumeController {

    const val MODE_AUTO = 0
    const val MODE_ANDROID_STREAM = 1
    const val MODE_MEDIA_KEY_EVENT = 2
    const val MODE_SHELL_INPUT_KEY = 3
    const val MODE_FYT_CAN_BROADCAST = 4
    const val MODE_SETTINGS_SYSTEM = 5

    const val FEEDBACK_STREAM = "STREAM"
    const val FEEDBACK_SETTINGS_SYS = "SYS"
    const val FEEDBACK_SETTINGS_GLOBAL = "GLOBAL"
    const val FEEDBACK_SETTINGS_SECURE = "SECURE"
    const val FEEDBACK_PROP = "PROP"
    const val FEEDBACK_BROADCAST = "BCAST"
    const val FEEDBACK_LOCAL_TRACK = "LOCAL"

    @Volatile
    private var lastManualStepElapsedMs: Long = 0L

    @Volatile
    private var lastObservedBroadcastVol: Int = -1

    @Volatile
    var discoveredBroadcastAction: String = ""

    private val candidateSysKeys = listOf(
        "volume_music",
        "volume_music_speaker",
        "volume_music_headset",
        "volume_music_bt_a2dp",
        "persist.fyt.volume",
        "sys.fyt.volume",
        "fyt_volume_music",
        "syu_volume_music",
        "dudu_volume_music",
        "car_volume_music",
        "mcu_volume"
    )

    private val candidateProps = listOf(
        "persist.fyt.volume",
        "sys.fyt.volume",
        "persist.syu.volume",
        "sys.syu.volume",
        "persist.dudu.volume",
        "sys.mcu.volume"
    )

    private val allAudioStreams = listOf(
        AudioManager.STREAM_MUSIC to "STREAM_MUSIC(3)",
        AudioManager.STREAM_RING to "STREAM_RING(2)",
        AudioManager.STREAM_ALARM to "STREAM_ALARM(4)",
        AudioManager.STREAM_NOTIFICATION to "STREAM_NOTIF(5)",
        AudioManager.STREAM_VOICE_CALL to "STREAM_CALL(0)",
        AudioManager.STREAM_SYSTEM to "STREAM_SYS(1)",
        11 to "STREAM_ACCESSIBILITY(11)"
    )

    fun getDisplayVolume(context: Context): Int {
        val maxSteps = SettingsStore.maxVolumeSteps.coerceIn(10, 60)
        val cur = SettingsStore.currentDisplayVolume
        if (cur in 0..maxSteps) return cur
        val read = readCurrentSystemVolume(context)
        SettingsStore.currentDisplayVolume = read
        return read
    }

    /**
     * Читает текущую громкость без принудительного перетирания шкалы 0..36 из стандартного 0..15 Android-потока,
     * если реальный MCU-источник не найден или зафиксирован режим ручного/локального трекинга.
     */
    fun readCurrentSystemVolume(context: Context): Int {
        val maxSteps = SettingsStore.maxVolumeSteps.coerceIn(10, 60)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

        // 1. Если из Broadcast пришёл реальный уровень MCU
        if (SettingsStore.learnedFeedbackType == FEEDBACK_BROADCAST && lastObservedBroadcastVol in 0..maxSteps) {
            return lastObservedBroadcastVol
        }

        // 2. Если при калибровке найден рабочий ключ в Settings (System / Global / Secure)
        val fbKey = SettingsStore.learnedFeedbackKey
        if (fbKey.isNotEmpty()) {
            val rawFromSettings = when (SettingsStore.learnedFeedbackType) {
                FEEDBACK_SETTINGS_SYS -> runCatching { Settings.System.getInt(context.contentResolver, fbKey) }.getOrNull()
                FEEDBACK_SETTINGS_GLOBAL -> runCatching { Settings.Global.getInt(context.contentResolver, fbKey) }.getOrNull()
                FEEDBACK_SETTINGS_SECURE -> runCatching { Settings.Secure.getInt(context.contentResolver, fbKey) }.getOrNull()
                FEEDBACK_PROP -> readSystemPropInt(fbKey)
                else -> null
            }
            if (rawFromSettings != null && rawFromSettings >= 0) {
                return normalizeRawToDisplay(rawFromSettings, SettingsStore.learnedFeedbackMax, maxSteps)
            }
        }

        // 3. Проверяем известные ключи MCU (FYT / SYU / DUDU) в Settings.System
        for (key in candidateSysKeys) {
            val v = runCatching { Settings.System.getInt(context.contentResolver, key) }.getOrNull()
            if (v != null && v in 0..maxSteps) {
                return v
            }
        }

        // 4. На автомагнитолах (Teyes / FYT / UIS7862), где Android STREAM_MUSIC имеет шкалу 0..15,
        // а MCU 0..36 и не отдаёт цифру в Settings — НЕ перетираем текущее значение через (10/15)*36=24..25!
        if (HardwareInfo.isHeadUnit() || SettingsStore.learnedFeedbackType == FEEDBACK_LOCAL_TRACK) {
            val stream = SettingsStore.learnedAndroidStream.takeIf { it >= 0 } ?: AudioManager.STREAM_MUSIC
            val rawStream = am?.getStreamVolume(stream) ?: 0
            val streamMax = am?.getStreamMaxVolume(stream)?.coerceAtLeast(1) ?: 15
            if (rawStream == 0) return 0
            if (streamMax == maxSteps) return rawStream.coerceIn(0, maxSteps)
            val saved = SettingsStore.currentDisplayVolume
            if (saved in 1..maxSteps) {
                return saved
            }
            return SettingsStore.baseVolume.coerceIn(1, maxSteps)
        }

        // 5. Обычный смартфон / планшет со стандартным микшером Android
        val stream = SettingsStore.learnedAndroidStream.takeIf { it >= 0 } ?: AudioManager.STREAM_MUSIC
        val raw = am?.getStreamVolume(stream) ?: 0
        val streamMax = am?.getStreamMaxVolume(stream)?.coerceAtLeast(1) ?: 15
        return normalizeRawToDisplay(raw, streamMax, maxSteps)
    }

    private fun normalizeRawToDisplay(raw: Int, sourceMax: Int, targetMax: Int): Int {
        if (raw <= 0) return 0
        val sMax = sourceMax.coerceAtLeast(1)
        if (sMax == targetMax) return raw.coerceIn(0, targetMax)
        if (raw <= targetMax && sMax >= targetMax) return raw.coerceIn(0, targetMax)
        return ((raw.toFloat() / sMax.toFloat()) * targetMax.toFloat())
            .roundToInt()
            .coerceIn(0, targetMax)
    }

    fun applySafeStartImmediate(context: Context) {
        if (!SettingsStore.safeStartEnabled) {
            val cur = readCurrentSystemVolume(context)
            SettingsStore.currentDisplayVolume = cur
            return
        }
        val maxSteps = SettingsStore.maxVolumeSteps.coerceIn(10, 60)
        val safeTarget = SettingsStore.safeStartVolume.coerceIn(1, maxSteps)
        val current = readCurrentSystemVolume(context)
        if (current > safeTarget) {
            AppLog.i("VOL", "Безопасный старт: снижение громкости с $current до $safeTarget")
            setExactVolume(context, safeTarget, showUi = false)
        } else {
            SettingsStore.currentDisplayVolume = current
        }
    }

    /**
     * Устанавливает точную целевую громкость в шкале 0..maxVolumeSteps без рывков.
     */
    fun setExactVolume(context: Context, targetDisplayVolume: Int, showUi: Boolean = false) {
        val maxSteps = SettingsStore.maxVolumeSteps.coerceIn(10, 60)
        val clampedTarget = if (SettingsStore.isValetModeActive) {
            targetDisplayVolume.coerceIn(0, 5)
        } else {
            targetDisplayVolume.coerceIn(0, maxSteps)
        }
        val current = getDisplayVolume(context)
        val delta = clampedTarget - current
        if (delta == 0 && SettingsStore.currentDisplayVolume == clampedTarget) return
        stepVolume(context, delta, showUi = showUi)
    }

    fun stepVolume(context: Context, deltaSteps: Int, showUi: Boolean = false) {
        if (deltaSteps == 0) return
        val maxSteps = SettingsStore.maxVolumeSteps.coerceIn(10, 60)
        val oldVal = getDisplayVolume(context)
        var target = (oldVal + deltaSteps).coerceIn(0, maxSteps)
        if (SettingsStore.isValetModeActive && target > 5) {
            target = 5
        }
        val effectiveDelta = target - oldVal
        if (effectiveDelta == 0) return

        lastManualStepElapsedMs = SystemClock.elapsedRealtime()
        SettingsStore.currentDisplayVolume = target
        if (target > 0) {
            SettingsStore.isMuted = false
            SettingsStore.volumeBeforeMute = target
        }

        val mode = resolveEffectiveControlMode()
        val stepsCount = abs(effectiveDelta)
        val isUp = effectiveDelta > 0

        when (mode) {
            MODE_MEDIA_KEY_EVENT -> {
                sendMediaVolumeKeySteps(context, isUp, stepsCount)
            }
            MODE_SHELL_INPUT_KEY -> {
                sendShellKeyEventSteps(isUp, stepsCount)
            }
            MODE_FYT_CAN_BROADCAST -> {
                sendFytMcuVolumeBroadcast(context, isUp, stepsCount, target)
            }
            MODE_SETTINGS_SYSTEM -> {
                writeSettingsSystemVolume(context, target, maxSteps)
            }
            else -> {
                applyAndroidStreamSteps(context, target, maxSteps, showUi)
            }
        }
    }

    fun toggleMute(context: Context) {
        val maxSteps = SettingsStore.maxVolumeSteps.coerceIn(10, 60)
        if (!SettingsStore.isMuted) {
            val cur = getDisplayVolume(context)
            SettingsStore.volumeBeforeMute = if (cur > 0) cur else SettingsStore.baseVolume.coerceIn(1, maxSteps)
            SettingsStore.isMuted = true
            setExactVolume(context, 0, showUi = true)
            AppLog.i("VOL", "Звук выключен (MUTE), сохранено: ${SettingsStore.volumeBeforeMute}")
        } else {
            SettingsStore.isMuted = false
            val restore = SettingsStore.volumeBeforeMute.coerceIn(1, maxSteps)
            setExactVolume(context, restore, showUi = true)
            AppLog.i("VOL", "Звук включён: восстановлено $restore")
        }
    }

    fun showStandardVolumeSlider(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val stream = SettingsStore.learnedAndroidStream.takeIf { it >= 0 } ?: AudioManager.STREAM_MUSIC
        runCatching {
            am.adjustStreamVolume(stream, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
        }
    }

    fun applyAutoVolumeTick(context: Context, boostSteps: Int) {
        if (!SettingsStore.autoVolumeEnabled || SettingsStore.isMuted) return
        // Не мешаем пользователю в течение 3.5 секунд после ручной регулировки
        if (SystemClock.elapsedRealtime() - lastManualStepElapsedMs < 3500L) return

        SettingsStore.currentVolumeBoost = boostSteps
        val maxSteps = SettingsStore.maxVolumeSteps.coerceIn(10, 60)
        val desired = (SettingsStore.baseVolume + boostSteps).coerceIn(1, maxSteps)
        val current = getDisplayVolume(context)
        if (desired != current) {
            val step = if (desired > current) 1 else -1
            stepVolume(context, step, showUi = false)
        }
    }

    fun onExternalVolumeChanged(context: Context, intent: Intent? = null) {
        // Игнорируем системное эхо в течение 900 мс после собственного шага, чтобы не было скачка в 25
        if (SystemClock.elapsedRealtime() - lastManualStepElapsedMs < 900L) {
            return
        }

        if (intent != null) {
            val action = intent.action.orEmpty()
            if (action.isNotEmpty() && action != "android.media.VOLUME_CHANGED_ACTION") {
                discoveredBroadcastAction = action
            }
            val bcastVol = extractVolumeFromIntent(intent)
            if (bcastVol != null && bcastVol in 0..SettingsStore.maxVolumeSteps) {
                lastObservedBroadcastVol = bcastVol
                SettingsStore.currentDisplayVolume = bcastVol
                if (bcastVol > 0) SettingsStore.isMuted = false
                return
            }
        }

        // Если источник обратной связи — только локальный трекер (на Teyes STREAM_MUSIC=15), не перетираем
        if (HardwareInfo.isHeadUnit() &&
            (SettingsStore.learnedFeedbackType == FEEDBACK_LOCAL_TRACK || SettingsStore.learnedFeedbackType == FEEDBACK_STREAM)
        ) {
            return
        }

        val fresh = readCurrentSystemVolume(context)
        if (fresh != SettingsStore.currentDisplayVolume) {
            SettingsStore.currentDisplayVolume = fresh
            if (fresh > 0) SettingsStore.isMuted = false
        }
    }

    fun pollExternalVolume(context: Context) {
        if (SystemClock.elapsedRealtime() - lastManualStepElapsedMs < 1500L) return
        if (HardwareInfo.isHeadUnit() &&
            (SettingsStore.learnedFeedbackType == FEEDBACK_LOCAL_TRACK || SettingsStore.learnedFeedbackType == FEEDBACK_STREAM)
        ) {
            return
        }
        val fresh = readCurrentSystemVolume(context)
        if (fresh != SettingsStore.currentDisplayVolume) {
            SettingsStore.currentDisplayVolume = fresh
        }
    }

    private fun resolveEffectiveControlMode(): Int {
        return when (SettingsStore.volumeControlMode) {
            MODE_ANDROID_STREAM,
            MODE_MEDIA_KEY_EVENT,
            MODE_SHELL_INPUT_KEY,
            MODE_FYT_CAN_BROADCAST,
            MODE_SETTINGS_SYSTEM -> SettingsStore.volumeControlMode
            else -> {
                if (SettingsStore.learnedControlMode != MODE_AUTO) {
                    SettingsStore.learnedControlMode
                } else if (HardwareInfo.isHeadUnit()) {
                    MODE_MEDIA_KEY_EVENT
                } else {
                    MODE_ANDROID_STREAM
                }
            }
        }
    }

    private fun applyAndroidStreamSteps(context: Context, targetDisplay: Int, maxDisplay: Int, showUi: Boolean) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val stream = SettingsStore.learnedAndroidStream.takeIf { it >= 0 } ?: AudioManager.STREAM_MUSIC
        val streamMax = am.getStreamMaxVolume(stream).coerceAtLeast(1)
        val targetRaw = ((targetDisplay.toFloat() / maxDisplay.toFloat()) * streamMax.toFloat())
            .roundToInt()
            .coerceIn(0, streamMax)
        val flags = if (showUi) AudioManager.FLAG_SHOW_UI else 0
        runCatching {
            am.setStreamVolume(stream, targetRaw, flags)
        }
    }

    private fun sendMediaVolumeKeySteps(context: Context, isUp: Boolean, steps: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val keyCode = if (isUp) KeyEvent.KEYCODE_VOLUME_UP else KeyEvent.KEYCODE_VOLUME_DOWN
        val count = steps.coerceIn(1, 36)
        repeat(count) {
            val now = SystemClock.uptimeMillis()
            runCatching {
                am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
                am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
            }
        }
    }

    private fun sendShellKeyEventSteps(isUp: Boolean, steps: Int) {
        val code = if (isUp) 24 else 25
        val count = steps.coerceIn(1, 36)
        Thread {
            repeat(count) {
                runCatching {
                    Runtime.getRuntime().exec(arrayOf("input", "keyevent", code.toString())).waitFor()
                }
            }
        }.start()
    }

    private fun sendFytMcuVolumeBroadcast(context: Context, isUp: Boolean, steps: Int, targetVal: Int) {
        val keyCode = if (isUp) KeyEvent.KEYCODE_VOLUME_UP else KeyEvent.KEYCODE_VOLUME_DOWN
        repeat(steps.coerceIn(1, 36)) {
            runCatching {
                context.sendBroadcast(Intent("com.fyt.systemui.action.KEY_EVENT").putExtra("key_code", keyCode))
                context.sendBroadcast(Intent("com.syu.ms.action.VOLUME_STEP").putExtra("step", if (isUp) 1 else -1))
                context.sendBroadcast(Intent("com.dudu.action.SET_VOLUME").putExtra("volume", targetVal))
            }
        }
        sendMediaVolumeKeySteps(context, isUp, steps)
    }

    private fun writeSettingsSystemVolume(context: Context, targetDisplay: Int, maxDisplay: Int) {
        val key = SettingsStore.learnedFeedbackKey.ifBlank { "volume_music" }
        val targetRaw = normalizeRawToDisplay(targetDisplay, maxDisplay, SettingsStore.learnedFeedbackMax)
        val ok = runCatching {
            Settings.System.putInt(context.contentResolver, key, targetRaw)
        }.getOrDefault(false)
        if (!ok) {
            sendMediaVolumeKeySteps(context, targetDisplay >= SettingsStore.currentDisplayVolume, 1)
        }
    }

    private fun extractVolumeFromIntent(intent: Intent): Int? {
        val extras = intent.extras ?: return null
        val keys = listOf(
            "volume",
            "vol",
            "value",
            "android.media.EXTRA_VOLUME_STREAM_VALUE",
            "com.syu.ms.EXTRA_VOLUME",
            "fyt_volume"
        )
        for (k in keys) {
            if (extras.containsKey(k)) {
                val v = extras.getInt(k, -1)
                if (v >= 0) return v
            }
        }
        return null
    }

    private fun readSystemPropInt(propName: String): Int? {
        return runCatching {
            val p = Runtime.getRuntime().exec(arrayOf("getprop", propName))
            val line = BufferedReader(InputStreamReader(p.inputStream)).readLine()?.trim()
            p.waitFor()
            line?.toIntOrNull()
        }.getOrNull()
    }

    /**
     * Полное диагностическое авто-сканирование каналов громкости ГУ с подробным дампом в журнал AppLog.
     */
    fun runAutoCalibrationProbe(context: Context, onComplete: (String) -> Unit) {
        Thread {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val maxSteps = SettingsStore.maxVolumeSteps.coerceIn(10, 60)

            AppLog.i("SCAN", "=== СТАРТ ДИАГНОСТИКИ ЗВУКА ГУ (модель=${Build.MODEL}, MCU/HU=${HardwareInfo.isHeadUnit()}, шкала=0..$maxSteps) ===")

            // Снимок 1: все потоки AudioManager
            val streamsBefore = mutableMapOf<Int, Pair<Int, Int>>()
            val streamReport = StringBuilder()
            for ((streamId, label) in allAudioStreams) {
                val cur = runCatching { am.getStreamVolume(streamId) }.getOrDefault(-1)
                val max = runCatching { am.getStreamMaxVolume(streamId) }.getOrDefault(-1)
                streamsBefore[streamId] = cur to max
                streamReport.append("$label=$cur/$max; ")
            }
            AppLog.i("SCAN", "Потоки AudioManager ДО: $streamReport")

            // Снимок 2: ключи Settings.System / Global / Secure и getprop
            val sysBefore = mutableMapOf<String, String>()
            for (k in candidateSysKeys) {
                val v = runCatching { Settings.System.getString(context.contentResolver, k) }.getOrNull()
                if (v != null) sysBefore[k] = v
            }
            val propsBefore = mutableMapOf<String, String>()
            for (p in candidateProps) {
                val v = readSystemPropInt(p)?.toString()
                if (v != null) propsBefore[p] = v
            }
            AppLog.i("SCAN", "Settings.System ключи ДО: ${if (sysBefore.isEmpty()) "не найдены" else sysBefore.toString()}")
            AppLog.i("SCAN", "SystemProperties (getprop) ДО: ${if (propsBefore.isEmpty()) "не найдены" else propsBefore.toString()}")

            // Тест 1: пробуем MediaKeyEvent +1 / -1
            var detectedMode = if (HardwareInfo.isHeadUnit()) MODE_MEDIA_KEY_EVENT else MODE_ANDROID_STREAM
            var detectedFeedbackType = if (HardwareInfo.isHeadUnit()) FEEDBACK_LOCAL_TRACK else FEEDBACK_STREAM
            var detectedFeedbackKey = ""
            var detectedFeedbackMax = maxSteps
            var detectedStream = AudioManager.STREAM_MUSIC

            val now = SystemClock.uptimeMillis()
            runCatching {
                am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP, 0))
                am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_VOLUME_UP, 0))
            }
            Thread.sleep(320L)

            val changedSysAfterUp = mutableListOf<String>()
            for (k in candidateSysKeys) {
                val after = runCatching { Settings.System.getString(context.contentResolver, k) }.getOrNull()
                val before = sysBefore[k]
                if (after != null && after != before) {
                    changedSysAfterUp.add("$k: $before -> $after")
                    val numAfter = after.toIntOrNull()
                    if (numAfter != null) {
                        detectedFeedbackType = FEEDBACK_SETTINGS_SYS
                        detectedFeedbackKey = k
                        detectedFeedbackMax = if (numAfter > 15) maxSteps else 15
                    }
                }
            }

            val changedStreamsAfterUp = mutableListOf<String>()
            for ((streamId, label) in allAudioStreams) {
                val after = runCatching { am.getStreamVolume(streamId) }.getOrDefault(-1)
                val (before, sMax) = streamsBefore[streamId] ?: (-1 to -1)
                if (after != before) {
                    changedStreamsAfterUp.add("$label: $before -> $after (max=$sMax)")
                    if (detectedFeedbackKey.isEmpty()) {
                        detectedStream = streamId
                        if (sMax == maxSteps) {
                            detectedFeedbackType = FEEDBACK_STREAM
                            detectedFeedbackMax = sMax
                        }
                    }
                }
            }

            AppLog.i("SCAN", "Реакция на KEYCODE_VOLUME_UP (+1): Settings=${if (changedSysAfterUp.isEmpty()) "без изменений" else changedSysAfterUp}; Streams=${if (changedStreamsAfterUp.isEmpty()) "без изменений" else changedStreamsAfterUp}")

            // Возвращаем тестовый шаг -1 назад
            val now2 = SystemClock.uptimeMillis()
            runCatching {
                am.dispatchMediaKeyEvent(KeyEvent(now2, now2, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN, 0))
                am.dispatchMediaKeyEvent(KeyEvent(now2, now2, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_VOLUME_DOWN, 0))
            }
            Thread.sleep(250L)

            if (discoveredBroadcastAction.isNotEmpty() && lastObservedBroadcastVol >= 0) {
                detectedFeedbackType = FEEDBACK_BROADCAST
                detectedFeedbackKey = discoveredBroadcastAction
                detectedFeedbackMax = maxSteps
                AppLog.i("SCAN", "Обнаружен системный Broadcast ГУ: action=$discoveredBroadcastAction, val=$lastObservedBroadcastVol")
            }

            SettingsStore.learnedControlMode = detectedMode
            SettingsStore.learnedFeedbackType = detectedFeedbackType
            SettingsStore.learnedFeedbackKey = detectedFeedbackKey
            SettingsStore.learnedFeedbackMax = detectedFeedbackMax
            SettingsStore.learnedAndroidStream = detectedStream

            val modeLabel = when (detectedMode) {
                MODE_MEDIA_KEY_EVENT -> "MediaKey (Аппаратный шаг ГУ)"
                MODE_SHELL_INPUT_KEY -> "Shell KeyEvent (24/25)"
                MODE_FYT_CAN_BROADCAST -> "FYT/MCU Broadcast"
                MODE_SETTINGS_SYSTEM -> "Settings.System"
                else -> "Android AudioStream"
            }
            val sourceLabel = when (detectedFeedbackType) {
                FEEDBACK_SETTINGS_SYS -> "Settings.System[$detectedFeedbackKey] (0..$detectedFeedbackMax)"
                FEEDBACK_BROADCAST -> "Broadcast[$detectedFeedbackKey]"
                FEEDBACK_STREAM -> "AudioStream #$detectedStream (0..$detectedFeedbackMax)"
                else -> "Локальная шкала ГУ (0..$maxSteps, защита от отскока 0..15)"
            }

            val summary = "Канал: $modeLabel • Источник цифры: $sourceLabel"
            SettingsStore.calibrationSummary = summary
            SettingsStore.save(context)

            AppLog.i("SCAN", "=== ИТОГ КАЛИБРОВКИ: $summary ===")
            onComplete(summary)
        }.start()
    }
}
