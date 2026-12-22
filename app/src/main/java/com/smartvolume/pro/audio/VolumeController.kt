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

    private const val PREF_SYNC_FILE = "smart_volume_hw_sync_v4"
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
    var isCalibratingNow: Boolean = false
        private set

    @Volatile
    var calibrationStatusText: String = ""
        private set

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
        SYU_MS_IPC("SYU_MS_IPC", "Teyes / FYT IPC (com.syu.ms)"),
        FYT_PARAMETERS("FYT_PARAMETERS", "Teyes / FYT AudioParams"),
        FYT_BROADCAST("FYT_BROADCAST", "Teyes / DUDU Broadcast"),
        ANDROID_STREAM_MUSIC("ANDROID_STREAM_MUSIC", "Android STREAM_MUSIC"),
        ANDROID_ADJUST_STEP("ANDROID_ADJUST_STEP", "Android Step Adjust"),
        ROOT_SYSFS_PROP("ROOT_SYSFS_PROP", "Root FYT / Sysfs"),
        ROOT_SERVICE_AUDIO("ROOT_SERVICE_AUDIO", "Root Audio Service")
    }

    private val fytPropKeys = listOf(
        "persist.sys.fyt.volume",
        "persist.sys.syu.volume",
        "persist.fyt.audio.volume",
        "sys.fyt.volume",
        "persist.sys.mcu.volume",
        "persist.dudu.volume"
    )

    private val fytMaxPropKeys = listOf(
        "persist.sys.fyt.max_volume",
        "persist.sys.syu.max_volume",
        "ro.fyt.max_volume",
        "ro.syu.max_volume",
        "persist.sys.mcu.max_volume"
    )

    private val fytAudioParamKeys = listOf(
        "fyt_volume",
        "syu_volume",
        "mcu_volume",
        "car_volume",
        "dudu_volume"
    )

    private val fytSystemSettingKeys = listOf(
        "fyt_volume",
        "syu_volume",
        "mcu_volume",
        "car_volume",
        "volume_music_speaker",
        "volume_music"
    )

    private val fytSysfsPaths = listOf(
        "/sys/fyt/volume",
        "/sys/class/fyt/volume",
        "/sys/devices/platform/fyt/volume",
        "/proc/fyt/volume",
        "/sys/mcu/volume"
    )

    private fun detectTeyesOrFytMaxSteps(context: Context): Int {
        for (key in fytMaxPropKeys) {
            val v = getSystemProperty(key).trim().toIntOrNull()
            if (v != null && v in 20..60) return v
        }
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        for (pKey in listOf("fyt_max_volume", "syu_max_volume", "mcu_max_volume")) {
            val kv = runCatching { am.getParameters(pKey) }.getOrNull().orEmpty()
            val num = kv.substringAfter('=', "").trim().toIntOrNull()
            if (num != null && num in 20..60) return num
        }
        // На Teyes CC2 / CC3 / CC3 2K / DUDU OS стандартная шкала MCU равна 36
        return 36
    }

    fun getMaxSteps(context: Context): Int {
        val prefs = context.getSharedPreferences(PREF_SYNC_FILE, Context.MODE_PRIVATE)
        val savedMax = prefs.getInt(KEY_VERIFIED_MAX_STEPS, -1)
        if (savedMax in 10..60) {
            return savedMax
        }

        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val sysMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

        val manual = SettingsStore.audioControlMethod
        if (manual == AudioControlMethod.ANDROID_STREAM_MUSIC) {
            return sysMax
        }

        val syuRaw = readSyuMsVolumeRaw(context)
        val hasTeyesHardware = HardwareInfo.isTeyesHeadUnit() || syuRaw != null ||
            fytPropKeys.any { getSystemProperty(it).trim().toIntOrNull() != null } ||
            fytAudioParamKeys.any { key ->
                val kv = runCatching { am.getParameters(key) }.getOrNull().orEmpty()
                kv.substringAfter('=', "").trim().toIntOrNull() != null
            }

        return if (manual == AudioControlMethod.FYT_TEYES_MCU || hasTeyesHardware) {
            val detected = detectTeyesOrFytMaxSteps(context)
            if (syuRaw != null && syuRaw > detected) syuRaw else detected
        } else {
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
        calibrationStatusText = ""
        lastAppliedVolume = -1
        lastObservedExternalVol = -1
        AppLog.i("AUDIO", "Калибровка канала громкости сброшена")
    }

    /**
     * Живая авто-калибровка прошивки:
     * сканирует все каналы (com.syu.ms, AudioManager params, Settings.System/Global, STREAM_MUSIC),
     * делает тестовый шаг +1 (или -1 на максимуме) -> проверяет реальный отклик ГУ -> возвращает обратно.
     */
    fun runAutoCalibrationProbe(
        context: Context,
        onFinished: ((success: Boolean, summary: String) -> Unit)? = null
    ) {
        if (isCalibratingNow) return
        val appCtx = context.applicationContext
        isCalibratingNow = true
        writeEchoGuardUntilMs = System.currentTimeMillis() + 7000L
        calibrationStatusText = AppStrings.tr(
            "Сканирование каналов ГУ (+1 / −1)...",
            "Probing Head Unit channels (+1 / −1)..."
        )

        probeExecutor.execute {
            try {
                val initialChannels = probeAllHardwareChannels(appCtx)
                val candidates = buildDriverCandidates()

                AppLog.i(
                    "AUDIO-CAL",
                    "Старт авто-калибровки: каналы=${initialChannels.mapValues { "${it.value.first}/${it.value.second}" }}"
                )

                for (driver in candidates) {
                    val before = probeAllHardwareChannels(appCtx)
                    val baseEntry = pickBestInitialChannelForDriver(driver, before) ?: continue
                    val (seedChannelId, seedVal, seedMax) = baseEntry

                    val testDelta = if (seedVal < seedMax - 1) +1 else -1
                    val testTarget = (seedVal + testDelta).coerceIn(0, seedMax)
                    if (testTarget == seedVal) continue

                    calibrationStatusText = AppStrings.tr(
                        "Проверка: ${driver.title} ($seedVal→$testTarget / $seedMax)...",
                        "Testing: ${driver.title} ($seedVal→$testTarget / $seedMax)..."
                    )

                    writeEchoGuardUntilMs = System.currentTimeMillis() + 2500L
                    executeSingleWriteDriver(appCtx, driver, testTarget, seedMax, showUi = false)
                    runCatching { Thread.sleep(120L) }

                    val afterStep1 = probeAllHardwareChannels(appCtx)
                    val step1Match = findExactStepMatch(
                        before = before,
                        after = afterStep1,
                        expectedDelta = testDelta,
                        preferredChannel = seedChannelId
                    )

                    if (step1Match != null) {
                        val (matchedChannelId, steppedVal, detectedMax) = step1Match

                        // Возвращаем исходную громкость и подтверждаем двустороннюю синхронизацию
                        writeEchoGuardUntilMs = System.currentTimeMillis() + 2500L
                        executeSingleWriteDriver(appCtx, driver, seedVal, detectedMax, showUi = false)
                        runCatching { Thread.sleep(120L) }

                        val afterStep2 = probeAllHardwareChannels(appCtx)
                        val returnedVal = afterStep2[matchedChannelId]?.first ?: steppedVal

                        val verifiedOk = (returnedVal == seedVal) ||
                            (if (testDelta > 0) returnedVal < steppedVal else returnedVal > steppedVal)

                        if (verifiedOk) {
                            appCtx.getSharedPreferences(PREF_SYNC_FILE, Context.MODE_PRIVATE)
                                .edit()
                                .putString(KEY_VERIFIED_WRITE_DRIVER, driver.id)
                                .putString(KEY_VERIFIED_READ_CHANNEL, matchedChannelId)
                                .putInt(KEY_VERIFIED_MAX_STEPS, detectedMax)
                                .apply()

                            val finalVol = returnedVal.coerceIn(0, detectedMax)
                            SettingsStore.maxVolumeSteps = detectedMax
                            SettingsStore.learnedVolumeSource = "$matchedChannelId • ${driver.title}"
                            lastAppliedVolume = finalVol
                            lastObservedExternalVol = finalVol
                            SettingsStore.currentDisplayVolume = finalVol
                            SettingsStore.baseVolume = (finalVol - SettingsStore.currentVolumeBoost).coerceIn(0, detectedMax)
                            SettingsStore.isSafeStartActive = false
                            SettingsStore.save(appCtx)

                            val summary = AppStrings.tr(
                                "Синхронизировано: ${driver.title} [$matchedChannelId], шкала 0..$detectedMax, громкость=$finalVol",
                                "Synced: ${driver.title} [$matchedChannelId], scale 0..$detectedMax, vol=$finalVol"
                            )
                            calibrationStatusText = summary
                            AppLog.i("AUDIO-CAL", "УСПЕХ: $summary")
                            onFinished?.invoke(true, summary)
                            return@execute
                        }
                    }
                }

                // Если прямой ответ MCU не пришёл — корректно определяем шкалу (36 для Teyes/FYT или sysMax)
                val fallbackMax = getMaxSteps(appCtx)
                val fallbackVol = readCurrentSystemVolume(appCtx).coerceIn(0, fallbackMax)
                SettingsStore.maxVolumeSteps = fallbackMax
                lastAppliedVolume = fallbackVol
                lastObservedExternalVol = fallbackVol
                SettingsStore.currentDisplayVolume = fallbackVol
                SettingsStore.baseVolume = (fallbackVol - SettingsStore.currentVolumeBoost).coerceIn(0, fallbackMax)
                SettingsStore.save(appCtx)

                val failMsg = AppStrings.tr(
                    "Автотест завершён: шкала 0..$fallbackMax, текущая громкость $fallbackVol/$fallbackMax",
                    "Probe finished: scale 0..$fallbackMax, current volume $fallbackVol/$fallbackMax"
                )
                calibrationStatusText = failMsg
                AppLog.w("AUDIO-CAL", failMsg)
                onFinished?.invoke(false, failMsg)
            } finally {
                writeEchoGuardUntilMs = System.currentTimeMillis() + 600L
                isCalibratingNow = false
            }
        }
    }

    private fun pickBestInitialChannelForDriver(
        driver: WriteDriver,
        channels: Map<String, Pair<Int, Int>>
    ): Triple<String, Int, Int>? {
        val preferredKey = when (driver) {
            WriteDriver.SYU_MS_IPC -> "SYU_MS"
            WriteDriver.FYT_PARAMETERS -> channels.keys.firstOrNull { it.startsWith("PARAM:") } ?: "SYU_MS"
            WriteDriver.FYT_BROADCAST -> channels.keys.firstOrNull { it != "STREAM_MUSIC" } ?: "STREAM_MUSIC"
            WriteDriver.ANDROID_STREAM_MUSIC,
            WriteDriver.ANDROID_ADJUST_STEP,
            WriteDriver.ROOT_SERVICE_AUDIO -> "STREAM_MUSIC"
            WriteDriver.ROOT_SYSFS_PROP -> channels.keys.firstOrNull { it != "STREAM_MUSIC" } ?: "STREAM_MUSIC"
        }
        val pair = channels[preferredKey] ?: channels.values.firstOrNull() ?: return null
        val key = if (channels.containsKey(preferredKey)) preferredKey else channels.keys.first()
        return Triple(key, pair.first, pair.second)
    }

    private fun findExactStepMatch(
        before: Map<String, Pair<Int, Int>>,
        after: Map<String, Pair<Int, Int>>,
        expectedDelta: Int,
        preferredChannel: String
    ): ChannelMatch? {
        val orderedKeys = (listOf(preferredChannel, "SYU_MS") +
            after.keys.filter { it != "STREAM_MUSIC" } +
            listOf("STREAM_MUSIC")).distinct()

        for (key in orderedKeys) {
            val b = before[key] ?: continue
            val a = after[key] ?: continue
            val diff = a.first - b.first
            if (diff == expectedDelta) {
                return ChannelMatch(key, a.first, a.second)
            }
        }
        for (key in orderedKeys) {
            val b = before[key] ?: continue
            val a = after[key] ?: continue
            val diff = a.first - b.first
            if ((expectedDelta > 0 && diff > 0) || (expectedDelta < 0 && diff < 0)) {
                return ChannelMatch(key, a.first, a.second)
            }
        }
        return null
    }

    fun getAudioMethodShortLabel(method: AudioControlMethod): String = when (method) {
        AudioControlMethod.AUTO -> AppStrings.tr("Авто", "Auto")
        AudioControlMethod.FYT_TEYES_MCU -> "Teyes / FYT (0..36)"
        AudioControlMethod.ANDROID_STREAM_MUSIC -> AppStrings.tr("Стандарт Android", "Standard Android")
        AudioControlMethod.ROOT_SERVICE_AUDIO -> "Root Audio"
    }

    fun getAudioMethodFullLabel(method: AudioControlMethod): String = when (method) {
        AudioControlMethod.AUTO -> AppStrings.tr("Автоопределение ГУ (тест +1 / −1)", "Auto-detect Head Unit (+1 / −1 probe)")
        AudioControlMethod.FYT_TEYES_MCU -> "Teyes / FYT / DUDU (MCU 0..36)"
        AudioControlMethod.ANDROID_STREAM_MUSIC -> AppStrings.tr("Стандартный Android (Телефон / ГУ)", "Standard Android Stream")
        AudioControlMethod.ROOT_SERVICE_AUDIO -> AppStrings.tr("Root-режим (прямой системный доступ)", "Root Direct Audio")
    }

    fun getDisplayVolume(context: Context): Int {
        val maxSteps = getMaxSteps(context)
        if (SettingsStore.maxVolumeSteps != maxSteps) {
            SettingsStore.maxVolumeSteps = maxSteps
        }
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
        SettingsStore.maxVolumeSteps = maxSteps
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

    fun stepVolume(context: Context, delta: Int, showUi: Boolean = false) {
        if (delta == 0 || isCalibratingNow) return
        val appCtx = context.applicationContext
        val maxSteps = getMaxSteps(appCtx)
        SettingsStore.maxVolumeSteps = maxSteps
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

        val manualMethod = SettingsStore.audioControlMethod
        if (manualMethod != AudioControlMethod.AUTO) {
            applyWithVerifiedOrPreferredDriver(appCtx, targetTotal, showUi = showUi)
            val actualAfter = readCurrentSystemVolume(appCtx).coerceIn(0, maxSteps)
            lastAppliedVolume = actualAfter
            lastObservedExternalVol = actualAfter
            SettingsStore.currentDisplayVolume = actualAfter
            SettingsStore.baseVolume = (actualAfter - SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
            SettingsStore.save(appCtx)
            return
        }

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

        isCalibratingNow = true
        writeEchoGuardUntilMs = System.currentTimeMillis() + 3000L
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
                isCalibratingNow = false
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

        for (driver in candidates) {
            writeEchoGuardUntilMs = System.currentTimeMillis() + 1200L
            executeSingleWriteDriver(context, driver, targetVolume, maxSteps, showUi)
            runCatching { Thread.sleep(85L) }

            val afterChannels = probeAllHardwareChannels(context)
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

                SettingsStore.maxVolumeSteps = detectedMax
                SettingsStore.learnedVolumeSource = "$channelId • ${driver.title}"
                lastAppliedVolume = newVal
                lastObservedExternalVol = newVal
                SettingsStore.currentDisplayVolume = newVal
                SettingsStore.baseVolume = (newVal - SettingsStore.currentVolumeBoost).coerceIn(0, detectedMax)
                SettingsStore.save(context)

                AppLog.i(
                    "AUDIO-PROBE",
                    "Подошёл метод [${driver.title}], источник=[$channelId], значение=$newVal/$detectedMax"
                )
                return
            }
        }

        val fallbackVol = readCurrentSystemVolume(context).coerceIn(0, maxSteps)
        lastAppliedVolume = fallbackVol
        lastObservedExternalVol = fallbackVol
        SettingsStore.currentDisplayVolume = fallbackVol
        SettingsStore.baseVolume = (fallbackVol - SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
        SettingsStore.save(context)
    }

    private fun buildDriverCandidates(): List<WriteDriver> {
        val list = mutableListOf<WriteDriver>()
        if (HardwareInfo.isHeadUnit() || HardwareInfo.isTeyesHeadUnit()) {
            list.add(WriteDriver.SYU_MS_IPC)
            list.add(WriteDriver.FYT_PARAMETERS)
            list.add(WriteDriver.FYT_BROADCAST)
            list.add(WriteDriver.ANDROID_STREAM_MUSIC)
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
        val orderedKeys = (listOf("SYU_MS") +
            after.keys.filter { it != "SYU_MS" && it != "STREAM_MUSIC" } +
            listOf("STREAM_MUSIC")).distinct()

        for (key in orderedKeys) {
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
        if (isCalibratingNow) return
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
        if (isCalibratingNow) return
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

    fun onExternalVolumeChanged(context: Context, intent: Intent? = null) {
        if (isCalibratingNow) return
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
        if (isCalibratingNow) return
        if (System.currentTimeMillis() < writeEchoGuardUntilMs) return

        val maxSteps = getMaxSteps(context)
        val externalVol = readCurrentSystemVolume(context)
        if (externalVol !in 0..maxSteps) return

        if (lastObservedExternalVol == -1) {
            lastObservedExternalVol = externalVol
            lastAppliedVolume = externalVol
            SettingsStore.currentDisplayVolume = externalVol
            SettingsStore.baseVolume = (externalVol - SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
            return
        }

        if (externalVol != lastObservedExternalVol || externalVol != lastAppliedVolume) {
            onExternalVolumeChanged(context, null)
        }
    }

    fun applyAutoVolumeTick(context: Context, targetBoost: Int) {
        if (!SettingsStore.isEnabled || isCalibratingNow) return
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

    private fun probeAllHardwareChannels(context: Context): Map<String, Pair<Int, Int>> {
        val result = linkedMapOf<String, Pair<Int, Int>>()
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val teyesMax = detectTeyesOrFytMaxSteps(context)

        val syuRaw = readSyuMsVolumeRaw(context)
        if (syuRaw != null && syuRaw in 0..60) {
            val resolvedMax = maxOf(teyesMax, syuRaw)
            result["SYU_MS"] = syuRaw to resolvedMax
        }

        for (key in fytPropKeys) {
            val parsed = getSystemProperty(key).trim().toIntOrNull()
            if (parsed != null && parsed in 0..60) {
                result["PROP:$key"] = parsed to maxOf(teyesMax, parsed)
            }
        }

        for (paramKey in fytAudioParamKeys) {
            val kv = runCatching { am.getParameters(paramKey) }.getOrNull().orEmpty()
            val num = kv.substringAfter('=', "").trim().toIntOrNull()
            if (num != null && num in 0..60) {
                result["PARAM:$paramKey"] = num to maxOf(teyesMax, num)
            }
        }

        for (settingKey in fytSystemSettingKeys) {
            val sysV = runCatching { Settings.System.getInt(context.contentResolver, settingKey) }.getOrNull()
            if (sysV != null && sysV in 0..60) {
                val maxForKey = if (settingKey.startsWith("volume_music")) {
                    am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                } else {
                    maxOf(teyesMax, sysV)
                }
                result["SYS:$settingKey"] = sysV.coerceIn(0, maxForKey) to maxForKey
            }

            val globV = runCatching { Settings.Global.getInt(context.contentResolver, settingKey) }.getOrNull()
            if (globV != null && globV in 0..60) {
                val maxForKey = if (settingKey.startsWith("volume_music")) {
                    am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                } else {
                    maxOf(teyesMax, globV)
                }
                result["GLOB:$settingKey"] = globV.coerceIn(0, maxForKey) to maxForKey
            }
        }

        val sysMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val sysCur = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, sysMax)
        result["STREAM_MUSIC"] = sysCur to sysMax

        return result
    }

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

        readSyuMsVolumeRaw(context)?.let { syuVal ->
            if (syuVal in 0..maxSteps) return syuVal
        }

        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        for (paramKey in fytAudioParamKeys) {
            val kv = runCatching { am.getParameters(paramKey) }.getOrNull().orEmpty()
            val num = kv.substringAfter('=', "").trim().toIntOrNull()
            if (num != null && num in 0..maxSteps) return num
        }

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

        when (SettingsStore.audioControlMethod) {
            AudioControlMethod.FYT_TEYES_MCU -> {
                executeSingleWriteDriver(context, WriteDriver.SYU_MS_IPC, clamped, maxSteps, showUi)
                executeSingleWriteDriver(context, WriteDriver.FYT_PARAMETERS, clamped, maxSteps, false)
                return
            }
            AudioControlMethod.ANDROID_STREAM_MUSIC -> {
                executeSingleWriteDriver(context, WriteDriver.ANDROID_STREAM_MUSIC, clamped, maxSteps, showUi)
                return
            }
            AudioControlMethod.ROOT_SERVICE_AUDIO -> {
                executeSingleWriteDriver(context, WriteDriver.ROOT_SYSFS_PROP, clamped, maxSteps, false)
                executeSingleWriteDriver(context, WriteDriver.ROOT_SERVICE_AUDIO, clamped, maxSteps, showUi)
                return
            }
            AudioControlMethod.AUTO -> Unit
        }

        val prefs = context.getSharedPreferences(PREF_SYNC_FILE, Context.MODE_PRIVATE)
        val savedDriverId = prefs.getString(KEY_VERIFIED_WRITE_DRIVER, null)
        val savedDriver = WriteDriver.entries.firstOrNull { it.id == savedDriverId }

        if (savedDriver != null) {
            executeSingleWriteDriver(context, savedDriver, clamped, maxSteps, showUi)
        } else if (HardwareInfo.isTeyesHeadUnit() || readSyuMsVolumeRaw(context) != null) {
            executeSingleWriteDriver(context, WriteDriver.SYU_MS_IPC, clamped, maxSteps, showUi)
            executeSingleWriteDriver(context, WriteDriver.FYT_PARAMETERS, clamped, maxSteps, false)
        } else {
            executeSingleWriteDriver(context, WriteDriver.ANDROID_STREAM_MUSIC, clamped, maxSteps, showUi)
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
                    am.setParameters("dudu_volume=$targetVolume")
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
        val steps = abs(diff).coerceAtMost(12)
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
        for (cmdCode in listOf(0, 1)) {
            val parsed = runCatching {
                val obj = getMethod.invoke(module, cmdCode, intArrayOf(), floatArrayOf()) ?: return@runCatching null
                val intsField = obj.javaClass.fields.firstOrNull { it.type == IntArray::class.java }
                val arr = intsField?.get(obj) as? IntArray
                val v = arr?.firstOrNull() ?: -1
                if (v in 0..60) v else null
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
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
