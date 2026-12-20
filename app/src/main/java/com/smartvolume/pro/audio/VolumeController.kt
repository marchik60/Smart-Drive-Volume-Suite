package com.smartvolume.pro.audio

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.AudioControlMethod
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.SettingsStore
import java.io.DataOutputStream
import java.io.File
import java.lang.reflect.Method
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

object VolumeController {

    private val probeExecutor = Executors.newSingleThreadExecutor()
    private val rootExecutor = Executors.newSingleThreadExecutor()

    private const val PREF_SYNC_FILE = "smart_volume_hw_sync_v2"
    private const val KEY_VERIFIED_WRITE_DRIVER = "verified_write_driver"
    private const val KEY_VERIFIED_READ_CHANNEL = "verified_read_channel"
    private const val KEY_VERIFIED_MAX_STEPS = "verified_max_steps"

    @Volatile
    private var lastAppliedVolume: Int = -1

    @Volatile
    private var smoothedBoost: Float = 0f

    @Volatile
    private var lastTickMs: Long = 0L

    @Volatile
    private var writeEchoGuardUntilMs: Long = 0L

    @Volatile
    private var lastObservedExternalVol: Int = -1

    @Volatile
    private var isProbingInProgress: Boolean = false

    @Volatile
    private var cachedSyuService: Any? = null

    @Volatile
    private var cachedSyuSetMethod: Method? = null

    @Volatile
    private var cachedSyuGetMethod: Method? = null

    @Volatile
    private var cachedSyuResolved: Boolean = false

    @Volatile
    private var cachedRootSuPath: String? = null

    @Volatile
    private var rootProbeCompleted: Boolean = false

    private enum class WriteDriver(val id: String, val title: String) {
        SYU_MS_IPC("SYU_MS_IPC", "FYT/Teyes IPC (com.syu.ms)"),
        ANDROID_STREAM_MUSIC("ANDROID_STREAM_MUSIC", "Android STREAM_MUSIC"),
        FYT_PARAMETERS("FYT_PARAMETERS", "AudioManager FYT/SYU Params"),
        TOPWAY_TW("TOPWAY_TW", "Topway / TS10 / TS18 (TW)"),
        QF_ALLWINNER("QF_ALLWINNER", "QF / Allwinner MCU"),
        MTK_MICRONTEK("MTK_MICRONTEK", "MTK / Microntek MCU"),
        FYT_BROADCAST("FYT_BROADCAST", "FYT / DUDU Broadcast"),
        ANDROID_ADJUST_STEP("ANDROID_ADJUST_STEP", "Android Step Adjust"),
        ROOT_SYSFS_PROP("ROOT_SYSFS_PROP", "Root Sysfs / SystemProperties"),
        ROOT_SERVICE_AUDIO("ROOT_SERVICE_AUDIO", "Root Service Call Audio")
    }

    private val fytPropKeys = listOf(
        "persist.sys.fyt.volume",
        "persist.sys.syu.volume",
        "persist.fyt.audio.volume",
        "sys.fyt.volume",
        "persist.sys.mcu.volume"
    )

    private val fytAudioParamKeys = listOf(
        "fyt_volume",
        "syu_volume",
        "mcu_volume",
        "car_volume",
        "tw_volume",
        "qf_volume",
        "av_volume"
    )

    private val fytSysfsPaths = listOf(
        "/sys/fyt/volume",
        "/sys/class/fyt/volume",
        "/sys/devices/platform/fyt/volume",
        "/proc/fyt/volume",
        "/sys/mcu/volume"
    )

    /**
     * Определяет честную шкалу громкости текущей прошивки (например 15, 25, 30 или 36),
     * чтобы цифра в приложении 1-в-1 совпадала с системной шторкой без пересчётов 15 <-> 36.
     */
    fun getMaxSteps(context: Context): Int {
        val prefs = context.getSharedPreferences(PREF_SYNC_FILE, Context.MODE_PRIVATE)
        val savedMax = prefs.getInt(KEY_VERIFIED_MAX_STEPS, -1)
        if (savedMax in 10..60) {
            return savedMax
        }

        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val sysMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

        // Если на устройстве есть живой IPC-модуль FYT/Teyes (com.syu.ms), берём шкалу ГУ (обычно 36)
        val hasSyu = readSyuMsVolumeRaw(context) != null
        if (hasSyu) {
            return SettingsStore.maxVolumeSteps.coerceIn(15, 40)
        }

        // Проверяем, отдаёт ли прошивка реальную отдельную шкалу MCU через properties/parameters
        val hasMcuProp = fytPropKeys.any { getSystemProperty(it).trim().toIntOrNull() != null }
        val hasMcuParam = fytAudioParamKeys.any { key ->
            val kv = runCatching { am.getParameters(key) }.getOrNull().orEmpty()
            kv.substringAfter('=', "").trim().toIntOrNull() != null
        }

        return if (HardwareInfo.isHeadUnit() && (hasMcuProp || hasMcuParam)) {
            SettingsStore.maxVolumeSteps.coerceIn(15, 40)
        } else {
            // На обычных прошивках, смартфонах и кастомных ROM без отдельного MCU-регистра
            // используем родную системную шкалу STREAM_MUSIC (15, 25 или 30)
            sysMax
        }
    }

    fun getMaxVolumeSteps(context: Context): Int = getMaxSteps(context)

    fun resetLearnedAudioSync(context: Context) {
        context.getSharedPreferences(PREF_SYNC_FILE, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
        SettingsStore.learnedVolumeSource = ""
        lastAppliedVolume = -1
        lastObservedExternalVol = -1
        AppLog.i("AUDIO", "Калибровка канала громкости сброшена — при следующем +/- выполнится автопоиск")
    }

    fun getAudioMethodShortLabel(method: AudioControlMethod): String = when (method) {
        AudioControlMethod.AUTO -> AppStrings.tr("Авто", "Auto")
        AudioControlMethod.UNIVERSAL_MULTI_PROBE -> "Multi-MCU"
        AudioControlMethod.FYT_TEYES_MCU -> "FYT/Teyes"
        AudioControlMethod.FYT_MCU_BROADCAST -> "FYT Broadcast"
        AudioControlMethod.FYT_ROOT_DIRECT -> "FYT Root"
        AudioControlMethod.FYT_SERIAL_SYSFS_ROOT -> "FYT Sysfs"
        AudioControlMethod.TOPWAY_TW -> "Topway TW"
        AudioControlMethod.QF_ALLWINNER -> "QF Allwinner"
        AudioControlMethod.MTK_MICRONTEK -> "MTK MCU"
        AudioControlMethod.ANDROID_STREAM_MUSIC -> "Stream Music"
        AudioControlMethod.ANDROID_ADJUST_STEP -> "Adjust Step"
        AudioControlMethod.ROOT_SERVICE_AUDIO -> "Root Audio"
    }

    fun getAudioMethodFullLabel(method: AudioControlMethod): String = when (method) {
        AudioControlMethod.AUTO -> AppStrings.tr("Автоопределение ГУ", "Auto-detect Head Unit")
        AudioControlMethod.UNIVERSAL_MULTI_PROBE -> AppStrings.tr("Универсальный автопоиск (MCU + Android)", "Universal Auto-Probe (MCU + Android)")
        AudioControlMethod.FYT_TEYES_MCU -> "FYT / Teyes / DUDU (IPC + MCU)"
        AudioControlMethod.FYT_MCU_BROADCAST -> "FYT / Teyes Broadcast"
        AudioControlMethod.FYT_ROOT_DIRECT -> "FYT / Teyes Root Direct"
        AudioControlMethod.FYT_SERIAL_SYSFS_ROOT -> "FYT Serial / Sysfs (Root)"
        AudioControlMethod.TOPWAY_TW -> "Topway / TS10 / TS18 (TW)"
        AudioControlMethod.QF_ALLWINNER -> "QF / Allwinner MCU"
        AudioControlMethod.MTK_MICRONTEK -> "MTK / Microntek MCU"
        AudioControlMethod.ANDROID_STREAM_MUSIC -> "Android STREAM_MUSIC"
        AudioControlMethod.ANDROID_ADJUST_STEP -> "Android Step Adjust"
        AudioControlMethod.ROOT_SERVICE_AUDIO -> "Android Root Service Audio"
    }

    /**
     * Всегда возвращает актуальную синхронизированную громкость из живого системного канала.
     */
    fun getDisplayVolume(context: Context): Int {
        val maxSteps = getMaxSteps(context)
        val sysVol = readCurrentSystemVolume(context)
        if (sysVol in 0..maxSteps) {
            lastAppliedVolume = sysVol
            SettingsStore.currentDisplayVolume = sysVol
            return sysVol
        }
        if (lastAppliedVolume in 0..maxSteps) {
            return lastAppliedVolume
        }
        return SettingsStore.baseVolume.coerceIn(0, maxSteps)
    }

    fun setDuckVolumeTemporary(context: Context, targetVolume: Int) {
        val maxSteps = getMaxSteps(context)
        val clamped = targetVolume.coerceIn(0, maxSteps)
        applyWithVerifiedOrPreferredDriver(context, clamped, showUi = false)
        lastObservedExternalVol = clamped
    }

    fun applySafeStartImmediate(context: Context) {
        val maxSteps = getMaxSteps(context)
        val sysVol = readCurrentSystemVolume(context).coerceIn(0, maxSteps)

        if (!SettingsStore.safeStartEnabled) {
            lastAppliedVolume = sysVol
            lastObservedExternalVol = sysVol
            SettingsStore.baseVolume = sysVol
            SettingsStore.currentVolumeBoost = 0
            SettingsStore.currentDisplayVolume = sysVol
            SettingsStore.isSafeStartActive = false
            return
        }

        val targetSafe = SettingsStore.safeStartVolume.coerceIn(1, maxSteps)
        SettingsStore.baseVolume = targetSafe
        SettingsStore.currentVolumeBoost = 0
        SettingsStore.isSafeStartActive = true
        SettingsStore.isMuted = false
        smoothedBoost = 0f

        applyWithVerifiedOrPreferredDriver(context, targetSafe, showUi = false)
        lastObservedExternalVol = targetSafe
        SettingsStore.save(context)
        AppLog.i("AUDIO", "Безопасный старт применён: $targetSafe/$maxSteps (было $sysVol)")
    }

    /**
     * Обработка нажатия + или - пользователем.
     * Если рабочий метод прошивки ещё не определён — при первом нажатии последовательно перебирает
     * все возможные методы, после каждого сверяет, изменилась ли системная цифра,
     * и запоминает подошедший драйвер + канал чтения для дальнейшей работы.
     */
    fun stepVolume(context: Context, delta: Int, showUi: Boolean = false) {
        if (delta == 0) return
        val appCtx = context.applicationContext
        val maxSteps = getMaxSteps(appCtx)
        val currentActual = readCurrentSystemVolume(appCtx).coerceIn(0, maxSteps)

        if (SettingsStore.isMuted && delta > 0) {
            SettingsStore.isMuted = false
        }

        val targetTotal = (currentActual + delta).coerceIn(0, maxSteps)
        val newBase = (targetTotal - SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
        SettingsStore.baseVolume = newBase
        SettingsStore.isSafeStartActive = false

        val prefs = appCtx.getSharedPreferences(PREF_SYNC_FILE, Context.MODE_PRIVATE)
        val savedDriverId = prefs.getString(KEY_VERIFIED_WRITE_DRIVER, null)
        val savedDriver = WriteDriver.entries.firstOrNull { it.id == savedDriverId }

        // Если метод задан вручную в настройках (не AUTO и не UNIVERSAL_MULTI_PROBE) — используем его
        val manualMethod = SettingsStore.resolvedAudioMethod
        if (manualMethod != AudioControlMethod.AUTO && manualMethod != AudioControlMethod.UNIVERSAL_MULTI_PROBE) {
            applyWithVerifiedOrPreferredDriver(appCtx, targetTotal, showUi = showUi)
            lastObservedExternalVol = readCurrentSystemVolume(appCtx).coerceIn(0, maxSteps)
            SettingsStore.save(appCtx)
            return
        }

        // Если уже нашли и запомнили рабочий метод ранее — сразу применяем только его
        if (savedDriver != null) {
            writeEchoGuardUntilMs = System.currentTimeMillis() + 900L
            executeSingleWriteDriver(appCtx, savedDriver, targetTotal, maxSteps, showUi)
            val confirmed = readCurrentSystemVolume(appCtx).coerceIn(0, maxSteps)
            lastAppliedVolume = confirmed
            lastObservedExternalVol = confirmed
            SettingsStore.currentDisplayVolume = confirmed
            SettingsStore.baseVolume = (confirmed - SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
            SettingsStore.save(appCtx)
            return
        }

        // Первый запуск + / -: перебираем все методы по очереди в фоновом потоке,
        // сверяем изменение системной цифры и запоминаем подошедший.
        if (isProbingInProgress) return
        isProbingInProgress = true
        writeEchoGuardUntilMs = System.currentTimeMillis() + 2500L

        // Мгновенно обновляем UI-цифру до подтверждения от железа
        lastAppliedVolume = targetTotal
        SettingsStore.currentDisplayVolume = targetTotal

        probeExecutor.execute {
            try {
                runSequentialDiscoveryAndApply(
                    context = appCtx,
                    initialVolume = currentActual,
                    targetVolume = targetTotal,
                    delta = delta,
                    maxSteps = maxSteps,
                    showUi = showUi
                )
            } finally {
                isProbingInProgress = false
            }
        }
    }

    private fun runSequentialDiscoveryAndApply(
        context: Context,
        initialVolume: Int,
        targetVolume: Int,
        delta: Int,
        maxSteps: Int,
        showUi: Boolean
    ) {
        val beforeChannels = probeAllHardwareChannels(context)
        val candidates = buildDriverCandidates()

        AppLog.i(
            "AUDIO-PROBE",
            "Старт автоподбора канала громкости: текущая=$initialVolume -> цель=$targetVolume (шаг $delta), каналов=${beforeChannels.keys}"
        )

        for (driver in candidates) {
            writeEchoGuardUntilMs = System.currentTimeMillis() + 1200L
            executeSingleWriteDriver(context, driver, targetVolume, maxSteps, showUi)

            // Даём MCU / AudioService 55 мс на применение нового значения в системном регистре
            runCatching { Thread.sleep(55L) }

            val afterChannels = probeAllHardwareChannels(context)

            // Ищем канал, в котором цифра реально сдвинулась в сторону нажатия (+ или -)
            val matchedChannel = findChangedChannel(
                before = beforeChannels,
                after = afterChannels,
                initialVal = initialVolume,
                targetVal = targetVolume,
                delta = delta
            )

            if (matchedChannel != null) {
                val (channelId, newVal, detectedMax) = matchedChannel
                context.getSharedPreferences(PREF_SYNC_FILE, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_VERIFIED_WRITE_DRIVER, driver.id)
                    .putString(KEY_VERIFIED_READ_CHANNEL, channelId)
                    .putInt(KEY_VERIFIED_MAX_STEPS, detectedMax)
                    .apply()

                SettingsStore.learnedVolumeSource = "$channelId via ${driver.id}"
                lastAppliedVolume = newVal
                lastObservedExternalVol = newVal
                SettingsStore.currentDisplayVolume = newVal
                SettingsStore.baseVolume = (newVal - SettingsStore.currentVolumeBoost).coerceIn(0, detectedMax)
                SettingsStore.save(context)

                AppLog.i(
                    "AUDIO-PROBE",
                    "Подошёл метод [${driver.title}], источник цифры=[$channelId], системное значение=$newVal/$detectedMax. Запомнено!"
                )
                return
            }
        }

        // Если ни один из каналов не дал подтверждённого сдвига (например, упёрлись в 0 или max)
        val fallbackVol = readCurrentSystemVolume(context).coerceIn(0, maxSteps)
        lastAppliedVolume = fallbackVol
        lastObservedExternalVol = fallbackVol
        SettingsStore.currentDisplayVolume = fallbackVol
        SettingsStore.save(context)
        AppLog.w("AUDIO-PROBE", "Автоподбор завершён без смены канала (значение=$fallbackVol)")
    }

    private fun buildDriverCandidates(): List<WriteDriver> {
        val list = mutableListOf<WriteDriver>()
        if (HardwareInfo.isHeadUnit()) {
            list.add(WriteDriver.SYU_MS_IPC)
            list.add(WriteDriver.ANDROID_STREAM_MUSIC)
            list.add(WriteDriver.FYT_PARAMETERS)
            list.add(WriteDriver.TOPWAY_TW)
            list.add(WriteDriver.QF_ALLWINNER)
            list.add(WriteDriver.MTK_MICRONTEK)
            list.add(WriteDriver.FYT_BROADCAST)
            list.add(WriteDriver.ANDROID_ADJUST_STEP)
        } else {
            list.add(WriteDriver.ANDROID_STREAM_MUSIC)
            list.add(WriteDriver.ANDROID_ADJUST_STEP)
            list.add(WriteDriver.SYU_MS_IPC)
            list.add(WriteDriver.FYT_PARAMETERS)
        }
        if (isRootAvailable()) {
            list.add(WriteDriver.ROOT_SYSFS_PROP)
            list.add(WriteDriver.ROOT_SERVICE_AUDIO)
        }
        return list
    }

    private data class ChannelMatch(
        val channelId: String,
        val currentValue: Int,
        val maxSteps: Int
    )

    private fun findChangedChannel(
        before: Map<String, Pair<Int, Int>>,
        after: Map<String, Pair<Int, Int>>,
        initialVal: Int,
        targetVal: Int,
        delta: Int
    ): ChannelMatch? {
        // Приоритет отдаём точному попаданию в targetVal, затем любому сдвигу в правильную сторону
        val orderedKeys = listOf("SYU_MS", "STREAM_MUSIC") + after.keys.filter { it != "SYU_MS" && it != "STREAM_MUSIC" }

        for (key in orderedKeys.distinct()) {
            val b = before[key] ?: continue
            val a = after[key] ?: continue
            val beforeVal = b.first
            val afterVal = a.first
            val maxVal = a.second

            if (afterVal == beforeVal) continue

            val movedRightWay = if (delta > 0) afterVal > beforeVal else afterVal < beforeVal
            if (movedRightWay && (afterVal == targetVal || abs(afterVal - initialVal) >= 1)) {
                return ChannelMatch(key, afterVal, maxVal)
            }
        }
        return null
    }

    fun setBaseVolumeDirect(context: Context, newBase: Int, showUi: Boolean = false) {
        val maxSteps = getMaxSteps(context)
        val clampedBase = newBase.coerceIn(0, maxSteps)
        SettingsStore.baseVolume = clampedBase
        SettingsStore.isSafeStartActive = false
        if (clampedBase > 0 && SettingsStore.isMuted) {
            SettingsStore.isMuted = false
        }
        val targetTotal = (clampedBase + SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
        applyWithVerifiedOrPreferredDriver(context, targetTotal, showUi = showUi)
        val actual = readCurrentSystemVolume(context).coerceIn(0, maxSteps)
        lastAppliedVolume = actual
        lastObservedExternalVol = actual
        SettingsStore.currentDisplayVolume = actual
        SettingsStore.save(context)
    }

    fun toggleMute(context: Context) {
        val maxSteps = getMaxSteps(context)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        SettingsStore.isMuted = !SettingsStore.isMuted

        if (SettingsStore.isMuted) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
                } else {
                    @Suppress("DEPRECATION")
                    am.setStreamMute(AudioManager.STREAM_MUSIC, true)
                }
            }
            applyWithVerifiedOrPreferredDriver(context, 0, showUi = true)
            lastObservedExternalVol = 0
            SettingsStore.currentDisplayVolume = 0
        } else {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
                } else {
                    @Suppress("DEPRECATION")
                    am.setStreamMute(AudioManager.STREAM_MUSIC, false)
                }
            }
            val restoreVol = (SettingsStore.baseVolume + SettingsStore.currentVolumeBoost).coerceIn(1, maxSteps)
            applyWithVerifiedOrPreferredDriver(context, restoreVol, showUi = true)
            val actual = readCurrentSystemVolume(context).coerceIn(0, maxSteps)
            lastObservedExternalVol = actual
            SettingsStore.currentDisplayVolume = actual
        }
        SettingsStore.save(context)
    }

    fun showStandardVolumeSlider(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        runCatching {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
        }
        runCatching {
            context.sendBroadcast(Intent("com.fyt.systemui.action.SHOW_VOLUME_BAR"))
            context.sendBroadcast(Intent("com.syu.ms.action.SHOW_VOLUME"))
        }
    }

    /**
     * Пассивная синхронизация при изменении громкости кнопками на руле, крутилкой ГУ или системной шторкой.
     * НИКОГДА не отправляет встречную команду записи в систему, чтобы не было откатов к 8 или 36.
     */
    fun onExternalVolumeChanged(context: Context, intent: Intent? = null) {
        if (isProbingInProgress) return
        if (System.currentTimeMillis() < writeEchoGuardUntilMs) return

        val maxSteps = getMaxSteps(context)
        val rawFromIntent = extractVolumeFromIntent(intent, maxSteps)
        val externalVol = rawFromIntent ?: readCurrentSystemVolume(context)
        if (externalVol !in 0..maxSteps) return

        if (externalVol == lastObservedExternalVol && externalVol == lastAppliedVolume) return
        lastObservedExternalVol = externalVol

        if (externalVol == 0 && !SettingsStore.isMuted && SettingsStore.baseVolume > 2) {
            SettingsStore.isMuted = true
            lastAppliedVolume = 0
            SettingsStore.currentDisplayVolume = 0
            return
        }

        if (externalVol > 0 && SettingsStore.isMuted) {
            SettingsStore.isMuted = false
        }

        lastAppliedVolume = externalVol
        SettingsStore.currentDisplayVolume = externalVol
        SettingsStore.isSafeStartActive = false

        val newBase = (externalVol - SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
        if (abs(newBase - SettingsStore.baseVolume) >= 1) {
            SettingsStore.baseVolume = newBase
            SettingsStore.save(context)
        }
    }

    fun pollExternalVolume(context: Context) {
        if (isProbingInProgress) return
        if (System.currentTimeMillis() < writeEchoGuardUntilMs) return

        val maxSteps = getMaxSteps(context)
        val externalVol = readCurrentSystemVolume(context)
        if (externalVol !in 0..maxSteps) return

        if (lastObservedExternalVol == -1) {
            lastObservedExternalVol = externalVol
            lastAppliedVolume = externalVol
            SettingsStore.currentDisplayVolume = externalVol
            return
        }

        if (externalVol != lastObservedExternalVol || externalVol != lastAppliedVolume) {
            onExternalVolumeChanged(context, null)
        }
    }

    fun applyAutoVolumeTick(context: Context, targetBoost: Int) {
        if (!SettingsStore.isEnabled || isProbingInProgress) return
        if (SettingsStore.isMuted) {
            SettingsStore.currentDisplayVolume = 0
            return
        }

        val now = System.currentTimeMillis()
        val dtSec = if (lastTickMs == 0L) 1.0f else ((now - lastTickMs) / 1000f).coerceIn(0.1f, 3.0f)
        lastTickMs = now

        val tau = SettingsStore.smoothingSeconds.coerceIn(1, 6).toFloat()
        val alpha = (dtSec / tau).coerceIn(0.12f, 1.0f)
        smoothedBoost += (targetBoost - smoothedBoost) * alpha

        val roundedBoost = smoothedBoost.roundToInt()
        SettingsStore.currentVolumeBoost = roundedBoost

        val maxSteps = getMaxSteps(context)
        val desiredTotal = (SettingsStore.baseVolume + roundedBoost).coerceIn(0, maxSteps)

        if (desiredTotal != lastAppliedVolume) {
            applyWithVerifiedOrPreferredDriver(context, desiredTotal, showUi = false)
            val confirmed = readCurrentSystemVolume(context).coerceIn(0, maxSteps)
            lastAppliedVolume = confirmed
            lastObservedExternalVol = confirmed
            SettingsStore.currentDisplayVolume = confirmed
        } else {
            SettingsStore.currentDisplayVolume = desiredTotal
        }
    }

    private fun extractVolumeFromIntent(intent: Intent?, maxSteps: Int): Int? {
        if (intent == null) return null
        val keys = listOf(
            "android.media.EXTRA_VOLUME_STREAM_VALUE",
            "volume",
            "vol",
            "value",
            "curVolume",
            "current_volume",
            "mcu_volume"
        )
        for (k in keys) {
            if (intent.hasExtra(k)) {
                val v = intent.getIntExtra(k, -1)
                if (v in 0..maxSteps) return v
            }
        }
        return null
    }

    /**
     * Снимает срез всех живых каналов громкости на устройстве с их родным диапазоном (value to maxSteps).
     */
    private fun probeAllHardwareChannels(context: Context): Map<String, Pair<Int, Int>> {
        val result = linkedMapOf<String, Pair<Int, Int>>()
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        // 1. Системный поток Android STREAM_MUSIC (без искусственного перемасштабирования)
        val sysMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val sysCur = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, sysMax)
        result["STREAM_MUSIC"] = sysCur to sysMax

        // 2. Прямой IPC-модуль FYT / Teyes / DUDU (com.syu.ms)
        val syuRaw = readSyuMsVolumeRaw(context)
        if (syuRaw != null && syuRaw in 0..60) {
            val mcuMax = SettingsStore.maxVolumeSteps.coerceIn(15, 40)
            result["SYU_MS"] = syuRaw.coerceIn(0, mcuMax) to mcuMax
        }

        // 3. SystemProperties FYT/MCU
        for (key in fytPropKeys) {
            val parsed = getSystemProperty(key).trim().toIntOrNull()
            if (parsed != null && parsed in 0..60) {
                val mcuMax = SettingsStore.maxVolumeSteps.coerceIn(15, 40)
                result["PROP:$key"] = parsed.coerceIn(0, mcuMax) to mcuMax
            }
        }

        // 4. AudioManager.getParameters
        for (paramKey in fytAudioParamKeys) {
            val kv = runCatching { am.getParameters(paramKey) }.getOrNull().orEmpty()
            val num = kv.substringAfter('=', "").trim().toIntOrNull()
            if (num != null && num in 0..60) {
                val mcuMax = SettingsStore.maxVolumeSteps.coerceIn(15, 40)
                result["PARAM:$paramKey"] = num.coerceIn(0, mcuMax) to mcuMax
            }
        }

        // 5. Settings.System
        for (settingKey in listOf("volume_music_speaker", "volume_music")) {
            val v = runCatching { Settings.System.getInt(context.contentResolver, settingKey) }.getOrNull()
            if (v != null && v in 0..sysMax) {
                result["SYS:$settingKey"] = v to sysMax
            }
        }

        return result
    }

    /**
     * Читает актуальную цифру громкости из запомненного или наиболее точного системного канала.
     */
    fun readCurrentSystemVolume(context: Context): Int {
        val prefs = context.getSharedPreferences(PREF_SYNC_FILE, Context.MODE_PRIVATE)
        val verifiedChannel = prefs.getString(KEY_VERIFIED_READ_CHANNEL, null)
        val maxSteps = getMaxSteps(context)

        if (!verifiedChannel.isNullOrBlank()) {
            val channels = probeAllHardwareChannels(context)
            channels[verifiedChannel]?.let { (valNow, _) ->
                return valNow.coerceIn(0, maxSteps)
            }
        }

        // Если канал ещё не зафиксирован — берём SYU_MS (если это FYT/Teyes), иначе родной STREAM_MUSIC
        readSyuMsVolumeRaw(context)?.let { syuVal ->
            if (syuVal in 0..maxSteps) return syuVal
        }

        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val sysMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val sysCur = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, sysMax)
        return if (sysMax == maxSteps) {
            sysCur
        } else {
            ((sysCur.toFloat() / sysMax.toFloat()) * maxSteps.toFloat()).roundToInt().coerceIn(0, maxSteps)
        }
    }

    private fun applyWithVerifiedOrPreferredDriver(
        context: Context,
        targetVolume: Int,
        showUi: Boolean
    ) {
        val maxSteps = getMaxSteps(context)
        val clamped = targetVolume.coerceIn(0, maxSteps)
        writeEchoGuardUntilMs = System.currentTimeMillis() + 900L
        lastAppliedVolume = clamped
        SettingsStore.currentDisplayVolume = clamped

        val manualMethod = SettingsStore.resolvedAudioMethod
        if (manualMethod != AudioControlMethod.AUTO && manualMethod != AudioControlMethod.UNIVERSAL_MULTI_PROBE) {
            when (manualMethod) {
                AudioControlMethod.FYT_TEYES_MCU -> executeSingleWriteDriver(context, WriteDriver.SYU_MS_IPC, clamped, maxSteps, showUi)
                AudioControlMethod.FYT_MCU_BROADCAST -> executeSingleWriteDriver(context, WriteDriver.FYT_BROADCAST, clamped, maxSteps, showUi)
                AudioControlMethod.FYT_ROOT_DIRECT,
                AudioControlMethod.FYT_SERIAL_SYSFS_ROOT -> executeSingleWriteDriver(context, WriteDriver.ROOT_SYSFS_PROP, clamped, maxSteps, showUi)
                AudioControlMethod.TOPWAY_TW -> executeSingleWriteDriver(context, WriteDriver.TOPWAY_TW, clamped, maxSteps, showUi)
                AudioControlMethod.QF_ALLWINNER -> executeSingleWriteDriver(context, WriteDriver.QF_ALLWINNER, clamped, maxSteps, showUi)
                AudioControlMethod.MTK_MICRONTEK -> executeSingleWriteDriver(context, WriteDriver.MTK_MICRONTEK, clamped, maxSteps, showUi)
                AudioControlMethod.ANDROID_STREAM_MUSIC -> executeSingleWriteDriver(context, WriteDriver.ANDROID_STREAM_MUSIC, clamped, maxSteps, showUi)
                AudioControlMethod.ANDROID_ADJUST_STEP -> executeSingleWriteDriver(context, WriteDriver.ANDROID_ADJUST_STEP, clamped, maxSteps, showUi)
                AudioControlMethod.ROOT_SERVICE_AUDIO -> executeSingleWriteDriver(context, WriteDriver.ROOT_SERVICE_AUDIO, clamped, maxSteps, showUi)
                else -> executeSingleWriteDriver(context, WriteDriver.ANDROID_STREAM_MUSIC, clamped, maxSteps, showUi)
            }
            return
        }

        val prefs = context.getSharedPreferences(PREF_SYNC_FILE, Context.MODE_PRIVATE)
        val savedDriverId = prefs.getString(KEY_VERIFIED_WRITE_DRIVER, null)
        val savedDriver = WriteDriver.entries.firstOrNull { it.id == savedDriverId }

        if (savedDriver != null) {
            executeSingleWriteDriver(context, savedDriver, clamped, maxSteps, showUi)
        } else {
            // До первого нажатия + / - используем стандартный безопасный канал без скачков
            val defaultDriver = if (readSyuMsVolumeRaw(context) != null) {
                WriteDriver.SYU_MS_IPC
            } else {
                WriteDriver.ANDROID_STREAM_MUSIC
            }
            executeSingleWriteDriver(context, defaultDriver, clamped, maxSteps, showUi)
        }
    }

    private fun executeSingleWriteDriver(
        context: Context,
        driver: WriteDriver,
        targetVolume: Int,
        maxSteps: Int,
        showUi: Boolean
    ) {
        when (driver) {
            WriteDriver.SYU_MS_IPC -> {
                sendSyuMsVolume(context, targetVolume)
                if (showUi) {
                    runCatching {
                        context.sendBroadcast(Intent("com.fyt.systemui.action.SHOW_VOLUME_BAR"))
                    }
                }
            }
            WriteDriver.ANDROID_STREAM_MUSIC -> {
                applyStandardAndroidStream(context, targetVolume, maxSteps, showUi)
            }
            WriteDriver.ANDROID_ADJUST_STEP -> {
                applyAndroidAdjustStep(context, targetVolume, maxSteps, showUi)
            }
            WriteDriver.FYT_PARAMETERS -> {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                runCatching {
                    am.setParameters("fyt_volume=$targetVolume")
                    am.setParameters("syu_volume=$targetVolume")
                    am.setParameters("mcu_volume=$targetVolume")
                }
            }
            WriteDriver.TOPWAY_TW -> {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                runCatching {
                    am.setParameters("tw_volume=$targetVolume")
                    context.sendBroadcast(Intent("com.tw.action.SET_VOLUME").apply {
                        putExtra("volume", targetVolume)
                    })
                }
            }
            WriteDriver.QF_ALLWINNER -> {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                runCatching {
                    am.setParameters("qf_volume=$targetVolume")
                    context.sendBroadcast(Intent("com.qf.mcu.SET_VOLUME").apply {
                        putExtra("volume", targetVolume)
                    })
                }
            }
            WriteDriver.MTK_MICRONTEK -> {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                runCatching {
                    am.setParameters("av_volume=$targetVolume")
                    context.sendBroadcast(Intent("com.microntek.VOLUME_SET").apply {
                        putExtra("volume", targetVolume)
                    })
                }
            }
            WriteDriver.FYT_BROADCAST -> {
                val actions = listOf(
                    "com.syu.ms.action.SET_VOLUME",
                    "com.fyt.systemui.action.SET_VOLUME",
                    "com.dudu.action.SET_VOLUME"
                )
                for (act in actions) {
                    runCatching {
                        context.sendBroadcast(Intent(act).apply {
                            putExtra("volume", targetVolume)
                            putExtra("vol", targetVolume)
                            putExtra("value", targetVolume)
                        })
                    }
                }
            }
            WriteDriver.ROOT_SYSFS_PROP -> {
                applyFytSerialSysfsRootAsync(targetVolume)
            }
            WriteDriver.ROOT_SERVICE_AUDIO -> {
                applyRootServiceAudioAsync(targetVolume, maxSteps)
            }
        }
    }

    private fun applyStandardAndroidStream(
        context: Context,
        targetVolume: Int,
        maxSteps: Int,
        showUi: Boolean
    ) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val sysMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val scaled = if (maxSteps == sysMax) {
            targetVolume.coerceIn(0, sysMax)
        } else {
            ((targetVolume.toFloat() / maxSteps.toFloat()) * sysMax.toFloat()).roundToInt().coerceIn(0, sysMax)
        }
        val flags = if (showUi) AudioManager.FLAG_SHOW_UI else 0
        runCatching {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, scaled, flags)
        }
    }

    private fun applyAndroidAdjustStep(
        context: Context,
        targetVolume: Int,
        maxSteps: Int,
        showUi: Boolean
    ) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val sysMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val desiredSys = if (maxSteps == sysMax) {
            targetVolume.coerceIn(0, sysMax)
        } else {
            ((targetVolume.toFloat() / maxSteps.toFloat()) * sysMax.toFloat()).roundToInt().coerceIn(0, sysMax)
        }
        val currentSys = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val diff = desiredSys - currentSys
        if (diff == 0) return
        val dir = if (diff > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        val steps = abs(diff).coerceAtMost(10)
        repeat(steps) { idx ->
            val flags = if (showUi && idx == steps - 1) AudioManager.FLAG_SHOW_UI else 0
            runCatching { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, flags) }
        }
    }

    private fun resolveSyuMsToolkit(context: Context) {
        if (cachedSyuResolved) return
        cachedSyuResolved = true
        runCatching {
            val smClass = Class.forName("android.os.ServiceManager")
            val getService = smClass.getMethod("getService", String::class.java)
            val binder = getService.invoke(null, "syu.ms")
                ?: getService.invoke(null, "com.syu.ms")
                ?: return@runCatching

            val stubClass = runCatching {
                Class.forName("com.syu.ipc.IRemoteToolkit\$Stub")
            }.getOrNull() ?: runCatching {
                val syuCtx = context.createPackageContext(
                    "com.syu.ms",
                    Context.CONTEXT_INCLUDE_CODE or Context.CONTEXT_IGNORE_SECURITY
                )
                syuCtx.classLoader.loadClass("com.syu.ipc.IRemoteToolkit\$Stub")
            }.getOrNull() ?: return@runCatching

            val asInterface = stubClass.getMethod("asInterface", android.os.IBinder::class.java)
            val toolkit = asInterface.invoke(null, binder) ?: return@runCatching
            val getRemoteModule = toolkit.javaClass.getMethod("getRemoteModule", Int::class.javaPrimitiveType)
            val soundModule = getRemoteModule.invoke(toolkit, 4) ?: return@runCatching

            cachedSyuService = soundModule
            cachedSyuSetMethod = soundModule.javaClass.methods.firstOrNull {
                it.name == "cmd" && it.parameterTypes.size == 4
            }
            cachedSyuGetMethod = soundModule.javaClass.methods.firstOrNull {
                it.name == "get" && it.parameterTypes.size == 3
            }
            AppLog.i("AUDIO", "Подключён прямой IPC-модуль FYT/Teyes (com.syu.ms)")
        }
    }

    private fun readSyuMsVolumeRaw(context: Context): Int? {
        resolveSyuMsToolkit(context)
        val module = cachedSyuService ?: return null
        val getMethod = cachedSyuGetMethod ?: return null
        return runCatching {
            val obj = getMethod.invoke(module, 0, intArrayOf(), floatArrayOf()) ?: return@runCatching null
            val intsField = obj.javaClass.fields.firstOrNull { it.type == IntArray::class.java }
            val arr = intsField?.get(obj) as? IntArray
            val v = arr?.firstOrNull() ?: -1
            if (v in 0..60) v else null
        }.getOrNull()
    }

    private fun sendSyuMsVolume(context: Context, volume: Int) {
        resolveSyuMsToolkit(context)
        val module = cachedSyuService ?: return
        val cmdMethod = cachedSyuSetMethod ?: return
        runCatching {
            cmdMethod.invoke(module, 0, intArrayOf(volume), floatArrayOf(), arrayOf<String>())
        }
    }

    fun isRootAvailable(): Boolean {
        if (rootProbeCompleted) return cachedRootSuPath != null
        rootProbeCompleted = true
        val candidates = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/vendor/bin/su",
            "/magisk/.core/bin/su"
        )
        cachedRootSuPath = candidates.firstOrNull { File(it).exists() }
        return cachedRootSuPath != null
    }

    private fun executeRootCommandsAsync(commands: List<String>) {
        val su = cachedRootSuPath ?: if (isRootAvailable()) cachedRootSuPath else null
        if (su == null) return
        rootExecutor.execute {
            runCatching {
                val proc = Runtime.getRuntime().exec(su)
                DataOutputStream(proc.outputStream).use { os ->
                    for (cmd in commands) {
                        os.writeBytes("$cmd\n")
                    }
                    os.writeBytes("exit\n")
                    os.flush()
                }
                proc.waitFor()
            }
        }
    }

    private fun applyFytSerialSysfsRootAsync(volume: Int) {
        val cmds = mutableListOf<String>()
        for (path in fytSysfsPaths) {
            cmds.add("if [ -e $path ]; then echo $volume > $path; fi")
        }
        for (prop in fytPropKeys) {
            cmds.add("setprop $prop $volume")
        }
        cmds.add("tinymix 'Master Playback Volume' $volume 2>/dev/null || true")
        cmds.add("tinymix 'Digital Volume' $volume 2>/dev/null || true")
        executeRootCommandsAsync(cmds)
    }

    private fun applyRootServiceAudioAsync(volume: Int, maxSteps: Int) {
        val scaled15 = ((volume.toFloat() / maxSteps.toFloat()) * 15f).roundToInt().coerceIn(0, 15)
        val cmds = listOf(
            "service call audio 10 i32 3 i32 $scaled15 i32 0",
            "media volume --stream 3 --set $scaled15 2>/dev/null || true"
        )
        executeRootCommandsAsync(cmds)
    }

    private fun getSystemProperty(key: String): String {
        return runCatching {
            val sp = Class.forName("android.os.SystemProperties")
            val get = sp.getMethod("get", String::class.java, String::class.java)
            get.invoke(null, key, "") as? String ?: ""
        }.getOrDefault("")
    }
}
