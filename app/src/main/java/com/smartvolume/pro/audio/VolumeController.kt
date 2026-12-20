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

    private val rootExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var lastAppliedVolume: Int = -1

    @Volatile
    private var smoothedBoost: Float = 0f

    @Volatile
    private var lastTickMs: Long = 0L

    @Volatile
    private var lastWriteAtMs: Long = 0L

    @Volatile
    private var lastObservedExternalVol: Int = -1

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
        "car_volume"
    )

    private val fytSysfsPaths = listOf(
        "/sys/fyt/volume",
        "/sys/class/fyt/volume",
        "/sys/devices/platform/fyt/volume",
        "/proc/fyt/volume",
        "/sys/mcu/volume"
    )

    fun getMaxSteps(context: Context): Int {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val sysMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val method = SettingsStore.resolvedAudioMethod
        val isFytLike = HardwareInfo.isHeadUnit() && (
            method == AudioControlMethod.FYT_TEYES_MCU ||
                method == AudioControlMethod.FYT_MCU_BROADCAST ||
                method == AudioControlMethod.FYT_ROOT_DIRECT ||
                method == AudioControlMethod.FYT_SERIAL_SYSFS_ROOT ||
                method == AudioControlMethod.UNIVERSAL_MULTI_PROBE
            )
        return if (isFytLike) {
            SettingsStore.maxVolumeSteps.coerceIn(15, 40)
        } else {
            sysMax
        }
    }

    fun getMaxVolumeSteps(context: Context): Int = getMaxSteps(context)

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
        AudioControlMethod.UNIVERSAL_MULTI_PROBE -> AppStrings.tr("Универсальный мульти-канал (MCU + Android)", "Universal Multi-Channel (MCU + Android)")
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

    fun getDisplayVolume(context: Context): Int {
        val maxSteps = getMaxSteps(context)
        if (lastAppliedVolume in 0..maxSteps) {
            return lastAppliedVolume
        }
        val sysVol = readCurrentSystemVolume(context)
        if (sysVol in 0..maxSteps) {
            lastAppliedVolume = sysVol
            return sysVol
        }
        return (SettingsStore.baseVolume + SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
    }

    fun setDuckVolumeTemporary(context: Context, targetVolume: Int) {
        val maxSteps = getMaxSteps(context)
        val clamped = targetVolume.coerceIn(0, maxSteps)
        applyTargetVolume(context, clamped, showUi = false, reason = "VOICE_DUCK")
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

        applyTargetVolume(context, targetSafe, showUi = false, reason = "SAFE_START")
        lastObservedExternalVol = targetSafe
        SettingsStore.save(context)
        AppLog.i("AUDIO", "Безопасный старт применён: $targetSafe/$maxSteps (было $sysVol)")
    }

    fun stepVolume(context: Context, delta: Int, showUi: Boolean = false) {
        val maxSteps = getMaxSteps(context)
        val currentActual = if (lastAppliedVolume in 0..maxSteps) {
            lastAppliedVolume
        } else {
            readCurrentSystemVolume(context).coerceIn(0, maxSteps)
        }

        if (SettingsStore.isMuted && delta > 0) {
            SettingsStore.isMuted = false
        }

        val targetTotal = (currentActual + delta).coerceIn(0, maxSteps)
        val newBase = (targetTotal - SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
        SettingsStore.baseVolume = newBase
        SettingsStore.isSafeStartActive = false

        val beforeProbe = probeLiveSources(context, maxSteps)
        applyTargetVolume(context, targetTotal, showUi = showUi, reason = "USER_STEP")

        val afterProbe = probeLiveSources(context, maxSteps)
        afterProbe.forEach { (sourceId, afterVal) ->
            val beforeVal = beforeProbe[sourceId]
            if (afterVal == targetTotal && beforeVal != targetTotal) {
                if (SettingsStore.learnedVolumeSource != sourceId) {
                    SettingsStore.learnedVolumeSource = sourceId
                    AppLog.i("AUDIO", "Зафиксирован живой канал громкости ГУ: $sourceId")
                }
            }
        }
        lastObservedExternalVol = targetTotal
        SettingsStore.save(context)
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
        applyTargetVolume(context, targetTotal, showUi = showUi, reason = "SLIDER_SET")
        lastObservedExternalVol = targetTotal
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
            applyTargetVolume(context, 0, showUi = true, reason = "MUTE_ON")
            lastObservedExternalVol = 0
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
            applyTargetVolume(context, restoreVol, showUi = true, reason = "MUTE_OFF")
            lastObservedExternalVol = restoreVol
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
        if (System.currentTimeMillis() - lastWriteAtMs < 3500L) return

        val maxSteps = getMaxSteps(context)
        val rawFromIntent = extractVolumeFromIntent(intent, maxSteps)
        val externalVol = rawFromIntent ?: readCurrentSystemVolume(context)
        if (externalVol !in 0..maxSteps) return

        if (rawFromIntent == null && externalVol == lastObservedExternalVol) return
        lastObservedExternalVol = externalVol

        if (externalVol == lastAppliedVolume) return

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
        if (System.currentTimeMillis() - lastWriteAtMs < 3500L) return
        val maxSteps = getMaxSteps(context)
        val externalVol = readCurrentSystemVolume(context)
        if (externalVol !in 0..maxSteps) return

        if (lastObservedExternalVol == -1) {
            lastObservedExternalVol = externalVol
            return
        }
        if (externalVol == lastObservedExternalVol) {
            return
        }

        lastObservedExternalVol = externalVol
        if (externalVol != lastAppliedVolume) {
            onExternalVolumeChanged(context, null)
        }
    }

    fun applyAutoVolumeTick(context: Context, targetBoost: Int) {
        if (!SettingsStore.isEnabled) return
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
            applyTargetVolume(context, desiredTotal, showUi = false, reason = "GPS_AUTO")
            lastObservedExternalVol = desiredTotal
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

    private fun probeLiveSources(context: Context, maxSteps: Int): Map<String, Int> {
        val result = linkedMapOf<String, Int>()
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        val sysMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val sysCur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val mapped = if (sysMax == maxSteps) {
            sysCur
        } else {
            ((sysCur.toFloat() / sysMax.toFloat()) * maxSteps.toFloat()).roundToInt()
        }.coerceIn(0, maxSteps)
        result["STREAM_MUSIC"] = mapped

        readSyuMsVolume(context, maxSteps)?.let { result["SYU_MS"] = it }

        for (key in fytPropKeys) {
            val raw = getSystemProperty(key).trim()
            val parsed = raw.toIntOrNull()
            if (parsed != null && parsed in 0..maxSteps) {
                result["PROP:$key"] = parsed
            }
        }

        for (paramKey in fytAudioParamKeys) {
            val kv = runCatching { am.getParameters(paramKey) }.getOrNull().orEmpty()
            val num = kv.substringAfter('=', "").trim().toIntOrNull()
            if (num != null && num in 0..maxSteps) {
                result["PARAM:$paramKey"] = num
            }
        }

        for (settingKey in listOf("volume_music_speaker", "volume_music")) {
            val v = runCatching { Settings.System.getInt(context.contentResolver, settingKey) }.getOrNull()
            if (v != null && v in 0..maxSteps && sysMax == maxSteps) {
                result["SYS:$settingKey"] = v
            }
        }
        return result
    }

    fun readCurrentSystemVolume(context: Context, forceFresh: Boolean = false): Int {
        val maxSteps = getMaxSteps(context)
        val learned = SettingsStore.learnedVolumeSource

        if (!forceFresh && learned.isNotBlank()) {
            val probes = probeLiveSources(context, maxSteps)
            probes[learned]?.let { return it }
        }

        readSyuMsVolume(context, maxSteps)?.let { return it }

        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val sysMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val sysCur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (sysMax == maxSteps) {
            return sysCur.coerceIn(0, maxSteps)
        }

        for (key in fytPropKeys) {
            val raw = getSystemProperty(key).trim()
            val parsed = raw.toIntOrNull()
            if (parsed != null && parsed in 0..maxSteps) {
                return parsed
            }
        }

        return ((sysCur.toFloat() / sysMax.toFloat()) * maxSteps.toFloat())
            .roundToInt()
            .coerceIn(0, maxSteps)
    }

    private fun applyTargetVolume(
        context: Context,
        targetVolume: Int,
        showUi: Boolean,
        reason: String
    ) {
        val maxSteps = getMaxSteps(context)
        val clamped = targetVolume.coerceIn(0, maxSteps)
        lastWriteAtMs = System.currentTimeMillis()
        lastAppliedVolume = clamped
        SettingsStore.currentDisplayVolume = clamped

        val method = SettingsStore.resolvedAudioMethod
        when (method) {
            AudioControlMethod.UNIVERSAL_MULTI_PROBE -> {
                applyStandardAndroidStream(context, clamped, maxSteps, showUi)
                applyFytTeyesMcu(context, clamped, showUi)
                applyFytMcuBroadcast(context, clamped)
                applyTopwayTw(context, clamped)
                applyQfAllwinner(context, clamped)
                applyMtkMicrontek(context, clamped)
                if (isRootAvailable()) {
                    applyFytRootDirectAsync(clamped)
                    applyRootServiceAudioAsync(clamped, maxSteps)
                }
            }
            AudioControlMethod.FYT_TEYES_MCU -> {
                applyStandardAndroidStream(context, clamped, maxSteps, showUi)
                applyFytTeyesMcu(context, clamped, showUi)
                applyFytMcuBroadcast(context, clamped)
                if (isRootAvailable()) {
                    applyFytRootDirectAsync(clamped)
                }
            }
            AudioControlMethod.FYT_MCU_BROADCAST -> {
                applyStandardAndroidStream(context, clamped, maxSteps, showUi)
                applyFytMcuBroadcast(context, clamped)
            }
            AudioControlMethod.FYT_ROOT_DIRECT -> {
                applyStandardAndroidStream(context, clamped, maxSteps, showUi)
                applyFytTeyesMcu(context, clamped, showUi)
                applyFytRootDirectAsync(clamped)
            }
            AudioControlMethod.FYT_SERIAL_SYSFS_ROOT -> {
                applyStandardAndroidStream(context, clamped, maxSteps, showUi)
                applyFytTeyesMcu(context, clamped, showUi)
                applyFytSerialSysfsRootAsync(clamped)
            }
            AudioControlMethod.TOPWAY_TW -> {
                applyStandardAndroidStream(context, clamped, maxSteps, showUi)
                applyTopwayTw(context, clamped)
            }
            AudioControlMethod.QF_ALLWINNER -> {
                applyStandardAndroidStream(context, clamped, maxSteps, showUi)
                applyQfAllwinner(context, clamped)
            }
            AudioControlMethod.MTK_MICRONTEK -> {
                applyStandardAndroidStream(context, clamped, maxSteps, showUi)
                applyMtkMicrontek(context, clamped)
            }
            AudioControlMethod.ANDROID_STREAM_MUSIC -> {
                applyStandardAndroidStream(context, clamped, maxSteps, showUi)
            }
            AudioControlMethod.ANDROID_ADJUST_STEP -> {
                applyAndroidAdjustStep(context, clamped, maxSteps, showUi)
            }
            AudioControlMethod.ROOT_SERVICE_AUDIO -> {
                applyStandardAndroidStream(context, clamped, maxSteps, showUi)
                applyRootServiceAudioAsync(clamped, maxSteps)
            }
            AudioControlMethod.AUTO -> {
                applyStandardAndroidStream(context, clamped, maxSteps, showUi)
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
        val desiredSys = ((targetVolume.toFloat() / maxSteps.toFloat()) * sysMax.toFloat()).roundToInt().coerceIn(0, sysMax)
        val currentSys = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val diff = desiredSys - currentSys
        if (diff == 0) return
        val dir = if (diff > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        val steps = abs(diff).coerceAtMost(15)
        repeat(steps) { idx ->
            val flags = if (showUi && idx == steps - 1) AudioManager.FLAG_SHOW_UI else 0
            runCatching { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, flags) }
        }
    }

    private fun applyFytTeyesMcu(context: Context, volume: Int, showUi: Boolean) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        runCatching {
            am.setParameters("fyt_volume=$volume")
            am.setParameters("syu_volume=$volume")
            am.setParameters("mcu_volume=$volume")
        }
        sendSyuMsVolume(context, volume)
        if (showUi) {
            runCatching {
                context.sendBroadcast(Intent("com.fyt.systemui.action.SHOW_VOLUME_BAR"))
            }
        }
    }

    private fun applyFytMcuBroadcast(context: Context, volume: Int) {
        val actions = listOf(
            "com.syu.ms.action.SET_VOLUME",
            "com.fyt.systemui.action.SET_VOLUME",
            "com.dudu.action.SET_VOLUME",
            "com.qf.action.SET_VOLUME"
        )
        for (act in actions) {
            runCatching {
                context.sendBroadcast(Intent(act).apply {
                    putExtra("volume", volume)
                    putExtra("vol", volume)
                    putExtra("value", volume)
                })
            }
        }
    }

    private fun applyTopwayTw(context: Context, volume: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        runCatching {
            am.setParameters("tw_volume=$volume")
            context.sendBroadcast(Intent("com.tw.action.SET_VOLUME").apply {
                putExtra("volume", volume)
            })
        }
    }

    private fun applyQfAllwinner(context: Context, volume: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        runCatching {
            am.setParameters("qf_volume=$volume")
            context.sendBroadcast(Intent("com.qf.mcu.SET_VOLUME").apply {
                putExtra("volume", volume)
            })
        }
    }

    private fun applyMtkMicrontek(context: Context, volume: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        runCatching {
            am.setParameters("av_volume=$volume")
            context.sendBroadcast(Intent("com.microntek.VOLUME_SET").apply {
                putExtra("volume", volume)
            })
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
                val syuCtx = context.createPackageContext("com.syu.ms", Context.CONTEXT_INCLUDE_CODE or Context.CONTEXT_IGNORE_SECURITY)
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

    private fun readSyuMsVolume(context: Context, maxSteps: Int): Int? {
        resolveSyuMsToolkit(context)
        val module = cachedSyuService ?: return null
        val getMethod = cachedSyuGetMethod ?: return null
        return runCatching {
            val obj = getMethod.invoke(module, 0, intArrayOf(), floatArrayOf()) ?: return@runCatching null
            val intsField = obj.javaClass.fields.firstOrNull { it.type == IntArray::class.java }
            val arr = intsField?.get(obj) as? IntArray
            val v = arr?.firstOrNull() ?: -1
            if (v in 0..maxSteps) v else null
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

    private fun applyFytRootDirectAsync(volume: Int) {
        val cmds = mutableListOf<String>()
        for (prop in fytPropKeys) {
            cmds.add("setprop $prop $volume")
        }
        cmds.add("tinymix 'Master Playback Volume' $volume 2>/dev/null || true")
        cmds.add("tinymix 'Digital Volume' $volume 2>/dev/null || true")
        executeRootCommandsAsync(cmds)
    }

    private fun applyFytSerialSysfsRootAsync(volume: Int) {
        val cmds = mutableListOf<String>()
        for (path in fytSysfsPaths) {
            cmds.add("if [ -e $path ]; then echo $volume > $path; fi")
        }
        for (prop in fytPropKeys) {
            cmds.add("setprop $prop $volume")
        }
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
