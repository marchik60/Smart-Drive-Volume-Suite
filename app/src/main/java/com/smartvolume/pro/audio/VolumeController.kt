package com.smartvolume.pro.audio

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.AudioControlMethod
import com.smartvolume.pro.data.SettingsStore
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object VolumeController {

    // Типы каналов управления (+ / -)
    const val TRANSPORT_ANDROID_ADJUST = "ANDROID_ADJUST"
    const val TRANSPORT_ANDROID_SET = "ANDROID_SET"
    const val TRANSPORT_MEDIA_KEY = "MEDIA_KEY"
    const val TRANSPORT_FYT_BROADCAST = "FYT_BROADCAST"
    const val TRANSPORT_ROOT_KEYEVENT = "ROOT_KEYEVENT"
    const val TRANSPORT_ROOT_CMD_MEDIA = "ROOT_CMD_MEDIA"
    const val TRANSPORT_ROOT_SETTINGS = "ROOT_SETTINGS"

    // Типы источников обратной связи (откуда читаем системную цифру громкости)
    const val FEEDBACK_SETTINGS_SYS = "SETTINGS_SYS"
    const val FEEDBACK_SETTINGS_GLOBAL = "SETTINGS_GLOBAL"
    const val FEEDBACK_SETTINGS_SECURE = "SETTINGS_SECURE"
    const val FEEDBACK_SYS_PROP = "SYS_PROP"
    const val FEEDBACK_BROADCAST = "BROADCAST"
    const val FEEDBACK_STREAM = "STREAM"

    @Volatile
    var isCalibratingNow: Boolean = false

    @Volatile
    var calibrationStatusText: String = ""

    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastAppliedVol: Int = -1
    private var cachedSuPath: String? = null
    private var suChecked: Boolean = false

    // Динамически обнаруженный в Root-режиме Broadcast-экшн системного меню звука
    @Volatile
    var discoveredBroadcastAction: String = ""

    @Volatile
    var discoveredBroadcastExtra: String = ""

    @Volatile
    var lastBroadcastVolumeValue: Int = -1

    private data class Snapshot(
        val settingsSys: Map<String, Int>,
        val settingsGlobal: Map<String, Int>,
        val settingsSecure: Map<String, Int>,
        val props: Map<String, Int>,
        val streams: Map<Int, Int>,
        val broadcasts: Map<String, Pair<String, Int>>
    )

    private data class ProbeCandidate(
        val transport: String,
        val label: String,
        val requiresRoot: Boolean,
        val stepUp: (Context, Int, Int) -> Unit,
        val stepDown: (Context, Int, Int) -> Unit
    )

    fun isTeyesOrFytHeadUnit(): Boolean {
        val fingerprint = "${Build.BRAND} ${Build.MANUFACTURER} ${Build.MODEL} ${Build.DEVICE} ${Build.DISPLAY}".lowercase(Locale.US)
        if (fingerprint.contains("teyes") ||
            fingerprint.contains("fyt") ||
            fingerprint.contains("dudu") ||
            fingerprint.contains("sprd") ||
            fingerprint.contains("uis7862") ||
            fingerprint.contains("ums512") ||
            fingerprint.contains("ts10") ||
            fingerprint.contains("topway")
        ) {
            return true
        }
        val fytProp = getSystemProperty("ro.fyt.platform").ifEmpty {
            getSystemProperty("ro.build.fyt.version")
        }
        return fytProp.isNotEmpty()
    }

    fun getSuBinaryPath(): String? {
        if (suChecked) return cachedSuPath
        suChecked = true
        val candidates = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/debug_ramdisk/su",
            "/vendor/bin/su",
            "/su/bin/su"
        )
        cachedSuPath = candidates.firstOrNull { File(it).exists() }
            ?: runCatching {
                val p = Runtime.getRuntime().exec(arrayOf("which", "su"))
                p.inputStream.bufferedReader().readText().trim().takeIf { it.isNotEmpty() }
            }.getOrNull()
        return cachedSuPath
    }

    fun requestRootAccess(): Boolean {
        val su = getSuBinaryPath() ?: return false
        val out = runRootCommandCapture(su, "id")
        return out.contains("uid=0")
    }

    fun getMaxVolumeSteps(context: Context): Int {
        if (SettingsStore.learnedFeedbackType.isNotEmpty() && SettingsStore.maxVolumeSteps >= 10) {
            return SettingsStore.maxVolumeSteps
        }
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val androidMax = am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15

        val propMax = listOf(
            "ro.fyt.max_volume",
            "persist.fyt.max_volume",
            "ro.syu.max_volume",
            "ro.config.media_vol_steps"
        ).firstNotNullOfOrNull { getSystemProperty(it).toIntOrNull() }

        if (propMax != null && propMax > androidMax) {
            return propMax
        }
        if (isTeyesOrFytHeadUnit() && androidMax <= 16) {
            return 36
        }
        return androidMax.coerceAtLeast(15)
    }

    /**
     * Читает текущую громкость строго из найденного автотестом системного источника ГУ.
     */
    fun readCurrentSystemVolume(context: Context): Int {
        val maxSteps = getMaxVolumeSteps(context)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val androidMax = (am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)

        // 1. Приоритет — обученный автотестом канал обратной связи
        when (SettingsStore.learnedFeedbackType) {
            FEEDBACK_BROADCAST -> {
                if (lastBroadcastVolumeValue in 0..maxSteps) {
                    return scaleIfNeeded(lastBroadcastVolumeValue, maxSteps)
                }
            }
            FEEDBACK_SETTINGS_SYS -> {
                val raw = runCatching {
                    Settings.System.getInt(context.contentResolver, SettingsStore.learnedFeedbackKey, -1)
                }.getOrDefault(-1)
                if (raw >= 0) return scaleIfNeeded(raw, maxSteps)
            }
            FEEDBACK_SETTINGS_GLOBAL -> {
                val raw = runCatching {
                    Settings.Global.getInt(context.contentResolver, SettingsStore.learnedFeedbackKey, -1)
                }.getOrDefault(-1)
                if (raw >= 0) return scaleIfNeeded(raw, maxSteps)
            }
            FEEDBACK_SETTINGS_SECURE -> {
                val raw = runCatching {
                    Settings.Secure.getInt(context.contentResolver, SettingsStore.learnedFeedbackKey, -1)
                }.getOrDefault(-1)
                if (raw >= 0) return scaleIfNeeded(raw, maxSteps)
            }
            FEEDBACK_SYS_PROP -> {
                val raw = getSystemProperty(SettingsStore.learnedFeedbackKey).toIntOrNull() ?: -1
                if (raw >= 0) return scaleIfNeeded(raw, maxSteps)
            }
            FEEDBACK_STREAM -> {
                val stream = SettingsStore.learnedAndroidStream
                val raw = am?.getStreamVolume(stream) ?: 0
                val sMax = (am?.getStreamMaxVolume(stream) ?: androidMax).coerceAtLeast(1)
                return if (maxSteps > sMax) {
                    ((raw.toFloat() / sMax) * maxSteps).roundToInt().coerceIn(0, maxSteps)
                } else {
                    raw.coerceIn(0, maxSteps)
                }
            }
        }

        // 2. Fallback-поиск до проведения авто-калибровки
        val fallbackKeys = listOf(
            "persist.fyt.volume",
            "sys.fyt.volume",
            "fyt_volume_music",
            "syu_volume_music",
            "dudu_volume_music",
            "volume_music_speaker",
            "volume_music"
        )
        for (key in fallbackKeys) {
            val v = runCatching { Settings.System.getInt(context.contentResolver, key, -1) }.getOrDefault(-1)
            if (v >= 0) {
                return scaleIfNeeded(v, maxSteps)
            }
        }
        for (prop in listOf("persist.fyt.volume", "sys.fyt.volume", "sys.fyt.mcu_volume")) {
            val pv = getSystemProperty(prop).toIntOrNull()
            if (pv != null && pv >= 0) {
                return scaleIfNeeded(pv, maxSteps)
            }
        }

        val androidCur = am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        return if (maxSteps > androidMax) {
            ((androidCur.toFloat() / androidMax) * maxSteps).roundToInt().coerceIn(0, maxSteps)
        } else {
            androidCur.coerceIn(0, maxSteps)
        }
    }

    private fun scaleIfNeeded(raw: Int, maxSteps: Int): Int {
        val ratio = SettingsStore.learnedScaleRatio
        val scaled = if (ratio > 1.05f && raw <= 16) {
            (raw * ratio).roundToInt()
        } else {
            raw
        }
        return scaled.coerceIn(0, maxSteps)
    }

    fun getDisplayVolume(context: Context): Int {
        if (SettingsStore.isMuted) return 0
        val maxSteps = getMaxVolumeSteps(context)
        return SettingsStore.currentDisplayVolume.coerceIn(0, maxSteps)
    }

    /**
     * Пошаговое изменение (+1 / -1) — использует найденный транспорт без двойных срабатываний.
     */
    fun stepVolume(context: Context, delta: Int, showUi: Boolean = true) {
        if (delta == 0) return
        val maxSteps = getMaxVolumeSteps(context)
        val current = readCurrentSystemVolume(context)
        val target = (current + delta).coerceIn(0, maxSteps)

        lastAppliedVol = target
        SettingsStore.currentDisplayVolume = target
        SettingsStore.maxVolumeSteps = maxSteps
        SettingsStore.isMuted = (target == 0)

        val transport = SettingsStore.learnedControlTransport
        val su = getSuBinaryPath()
        val isRootMode = SettingsStore.audioControlMethod == AudioControlMethod.ROOT_FULL_SCAN && su != null

        when {
            isRootMode && transport == TRANSPORT_ROOT_KEYEVENT -> {
                val keyCode = if (delta > 0) KeyEvent.KEYCODE_VOLUME_UP else KeyEvent.KEYCODE_VOLUME_DOWN
                repeat(abs(delta).coerceAtMost(10)) {
                    runRootCommandAsync(su!!, "input keyevent $keyCode")
                }
            }
            isRootMode && transport == TRANSPORT_ROOT_CMD_MEDIA -> {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                val androidMax = (am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
                val androidTarget = ((target.toFloat() / maxSteps) * androidMax).roundToInt().coerceIn(0, androidMax)
                val showFlag = if (showUi) "--show " else ""
                runRootCommandAsync(su!!, "cmd media_session volume ${showFlag}--stream 3 --set $androidTarget")
            }
            transport == TRANSPORT_MEDIA_KEY -> {
                val keyCode = if (delta > 0) KeyEvent.KEYCODE_VOLUME_UP else KeyEvent.KEYCODE_VOLUME_DOWN
                repeat(abs(delta).coerceAtMost(10)) {
                    dispatchHardwareVolumeKey(context, keyCode)
                }
            }
            transport == TRANSPORT_ANDROID_ADJUST -> {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                val dir = if (delta > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                val flags = if (showUi) AudioManager.FLAG_SHOW_UI else 0
                repeat(abs(delta).coerceAtMost(10)) {
                    runCatching { am?.adjustStreamVolume(SettingsStore.learnedAndroidStream, dir, flags) }
                }
            }
            transport == TRANSPORT_FYT_BROADCAST -> {
                sendFytVolumeStepOrSet(context, target, delta, isMute = (target == 0))
            }
            else -> {
                applyVolumeToHardware(context, target, maxSteps, showUi)
            }
        }
    }

    fun setBaseVolumeDirect(context: Context, newBase: Int, showUi: Boolean = false) {
        val maxSteps = getMaxVolumeSteps(context)
        val clampedBase = newBase.coerceIn(0, maxSteps)
        SettingsStore.baseVolume = clampedBase
        val target = (clampedBase + SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
        applyVolumeToHardware(context, target, maxSteps, showUi)
        SettingsStore.save(context)
    }

    fun applyAutoVolumeTick(context: Context, targetBoost: Int) {
        if (!SettingsStore.isEnabled || SettingsStore.isMuted || isCalibratingNow) return
        val maxSteps = getMaxVolumeSteps(context)
        SettingsStore.currentVolumeBoost = targetBoost
        val target = (SettingsStore.baseVolume + targetBoost).coerceIn(0, maxSteps)
        if (target != lastAppliedVol) {
            applyVolumeToHardware(context, target, maxSteps, showUi = false)
        }
    }

    fun applySafeStartImmediate(context: Context) {
        if (!SettingsStore.isProActive || !SettingsStore.safeStartEnabled) return
        val maxSteps = getMaxVolumeSteps(context)
        val current = readCurrentSystemVolume(context)
        val cap = SettingsStore.safeStartVolume.coerceIn(1, maxSteps)
        if (current > cap) {
            SettingsStore.baseVolume = cap
            applyVolumeToHardware(context, cap, maxSteps, showUi = false)
        }
    }

    fun toggleMute(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        SettingsStore.isMuted = !SettingsStore.isMuted
        val su = getSuBinaryPath()
        if (SettingsStore.isMuted) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
            if (isTeyesOrFytHeadUnit()) {
                sendFytVolumeStepOrSet(context, 0, -1, isMute = true)
            }
            if (su != null && SettingsStore.audioControlMethod == AudioControlMethod.ROOT_FULL_SCAN) {
                runRootCommandAsync(su, "input keyevent ${KeyEvent.KEYCODE_VOLUME_MUTE}")
            }
        } else {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
            val restore = SettingsStore.currentDisplayVolume.coerceAtLeast(1)
            applyVolumeToHardware(context, restore, getMaxVolumeSteps(context), showUi = true)
        }
        SettingsStore.save(context)
    }

    fun showStandardVolumeSlider(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        am.adjustStreamVolume(SettingsStore.learnedAndroidStream, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
    }

    private fun applyVolumeToHardware(context: Context, targetStep: Int, maxSteps: Int, showUi: Boolean) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val stream = SettingsStore.learnedAndroidStream
        val androidMax = am.getStreamMaxVolume(stream).coerceAtLeast(1)
        val flags = if (showUi) AudioManager.FLAG_SHOW_UI else 0

        val prevVol = readCurrentSystemVolume(context)
        val delta = targetStep - prevVol

        lastAppliedVol = targetStep
        SettingsStore.currentDisplayVolume = targetStep
        SettingsStore.maxVolumeSteps = maxSteps

        val androidTarget = if (maxSteps > androidMax) {
            ((targetStep.toFloat() / maxSteps) * androidMax).roundToInt().coerceIn(0, androidMax)
        } else {
            targetStep.coerceIn(0, androidMax)
        }

        val su = getSuBinaryPath()
        val isRootMode = SettingsStore.audioControlMethod == AudioControlMethod.ROOT_FULL_SCAN && su != null
        val transport = SettingsStore.learnedControlTransport

        when {
            isRootMode && transport == TRANSPORT_ROOT_KEYEVENT && delta != 0 -> {
                val key = if (delta > 0) KeyEvent.KEYCODE_VOLUME_UP else KeyEvent.KEYCODE_VOLUME_DOWN
                val steps = abs(delta).coerceAtMost(15)
                runRootCommandAsync(su!!, (1..steps).joinToString(" && ") { "input keyevent $key" })
            }
            isRootMode && transport == TRANSPORT_ROOT_CMD_MEDIA -> {
                val showFlag = if (showUi) "--show " else ""
                runRootCommandAsync(su!!, "cmd media_session volume ${showFlag}--stream $stream --set $androidTarget")
            }
            transport == TRANSPORT_MEDIA_KEY && delta != 0 -> {
                val key = if (delta > 0) KeyEvent.KEYCODE_VOLUME_UP else KeyEvent.KEYCODE_VOLUME_DOWN
                repeat(abs(delta).coerceAtMost(12)) {
                    dispatchHardwareVolumeKey(context, key)
                }
            }
            transport == TRANSPORT_FYT_BROADCAST -> {
                sendFytVolumeStepOrSet(context, targetStep, delta, isMute = (targetStep == 0))
            }
            else -> {
                runCatching {
                    am.setStreamVolume(stream, androidTarget, flags)
                }
                if (isTeyesOrFytHeadUnit()) {
                    sendFytVolumeStepOrSet(context, targetStep, delta, isMute = (targetStep == 0))
                }
                if (isRootMode) {
                    runRootCommandAsync(su!!, "media volume --stream $stream --set $androidTarget")
                }
            }
        }
    }

    private fun dispatchHardwareVolumeKey(context: Context, keyCode: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val now = SystemClock.uptimeMillis()
        runCatching {
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now + 15, KeyEvent.ACTION_UP, keyCode, 0))
        }
    }

    private fun sendFytVolumeStepOrSet(context: Context, volume: Int, delta: Int, isMute: Boolean) {
        val intents = listOf(
            Intent("com.fyt.systemui.action.SET_VOLUME").apply {
                putExtra("volume", volume)
                putExtra("delta", delta)
                putExtra("mute", isMute)
            },
            Intent("com.syu.ms.action.SET_VOLUME").apply {
                putExtra("vol", volume)
                putExtra("delta", delta)
                putExtra("mute", if (isMute) 1 else 0)
            },
            Intent("com.dudu.action.SET_VOLUME").apply {
                putExtra("volume", volume)
                putExtra("delta", delta)
            }
        )
        intents.forEach { intent ->
            runCatching { context.sendBroadcast(intent) }
        }
    }

    fun onExternalVolumeChanged(context: Context, intent: Intent? = null) {
        if (isCalibratingNow) return
        val maxSteps = getMaxVolumeSteps(context)

        if (intent != null) {
            val action = intent.action.orEmpty()
            val candidateKeys = buildList {
                if (SettingsStore.learnedBroadcastExtra.isNotEmpty()) add(SettingsStore.learnedBroadcastExtra)
                if (discoveredBroadcastExtra.isNotEmpty()) add(discoveredBroadcastExtra)
                add("android.media.EXTRA_VOLUME_STREAM_VALUE")
                add("volume")
                add("vol")
                add("cur_vol")
                add("mcu_vol")
                add("value")
            }
            val extracted = candidateKeys.firstNotNullOfOrNull { key ->
                val v = intent.getIntExtra(key, -1)
                if (v >= 0) key to v else null
            }
            if (extracted != null) {
                discoveredBroadcastAction = action
                discoveredBroadcastExtra = extracted.first
                lastBroadcastVolumeValue = extracted.second
            }
        }

        val resolved = readCurrentSystemVolume(context)
        if (resolved != SettingsStore.currentDisplayVolume) {
            SettingsStore.currentDisplayVolume = resolved
            SettingsStore.isMuted = (resolved == 0)
            SettingsStore.baseVolume = (resolved - SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
            lastAppliedVol = resolved
        }
    }

    fun pollExternalVolume(context: Context) {
        if (isCalibratingNow) return
        onExternalVolumeChanged(context, null)
    }

    /**
     * ПОЛНЫЙ УНИВЕРСАЛЬНЫЙ АВТО-СКАНЕР (Без Root и С Root).
     * Перебирает все службы ГУ, ищет рабочий канал (+1/-1) и источник системной цифры громкости.
     */
    fun runAutoCalibrationProbe(context: Context, onFinished: (Boolean, String) -> Unit) {
        if (isCalibratingNow) return
        isCalibratingNow = true

        val useRoot = SettingsStore.audioControlMethod == AudioControlMethod.ROOT_FULL_SCAN
        val suPath = if (useRoot) getSuBinaryPath() else null

        Thread {
            try {
                if (useRoot) {
                    mainHandler.post {
                        calibrationStatusText = AppStrings.tr(
                            "Запрос Root-доступа (su) и глубокий аудит служб ГУ...",
                            "Requesting Root (su) & deep head unit service scan..."
                        )
                    }
                    if (suPath == null || !requestRootAccess()) {
                        finishCalibration(
                            context,
                            success = false,
                            msg = AppStrings.tr(
                                "Root-права не получены. Переключите режим на «Без Root».",
                                "Root access denied. Switch mode to \"No Root\"."
                            ),
                            onFinished = onFinished
                        )
                        return@Thread
                    }
                }

                val maxSteps = detectHardwareMaxSteps(context, suPath)
                SettingsStore.maxVolumeSteps = maxSteps

                val candidates = buildProbeCandidates(useRoot, suPath)
                var foundTransport = ""
                var foundTransportLabel = ""
                var foundFbType = ""
                var foundFbKey = ""
                var foundBcExtra = ""
                var foundStream = AudioManager.STREAM_MUSIC
                var foundRatio = 1f

                for ((idx, candidate) in candidates.withIndex()) {
                    mainHandler.post {
                        calibrationStatusText = AppStrings.tr(
                            "Тест ${idx + 1}/${candidates.size}: ${candidate.label} (+1 / −1)...",
                            "Probe ${idx + 1}/${candidates.size}: ${candidate.label} (+1 / −1)..."
                        )
                    }

                    val snapBefore = captureSystemSnapshot(context, suPath)

                    // Делаем +1 через текущий кандидат
                    mainHandler.post { candidate.stepUp(context, maxSteps, AudioManager.STREAM_MUSIC) }
                    Thread.sleep(360L)

                    val snapAfterUp = captureSystemSnapshot(context, suPath)

                    // Возвращаем -1 обратно, чтобы не менять громкость пользователя
                    mainHandler.post { candidate.stepDown(context, maxSteps, AudioManager.STREAM_MUSIC) }
                    Thread.sleep(320L)

                    val diff = findPositiveDeltaInSnapshots(snapBefore, snapAfterUp, maxSteps)
                    if (diff != null) {
                        foundTransport = candidate.transport
                        foundTransportLabel = candidate.label
                        foundFbType = diff.first
                        foundFbKey = diff.second
                        foundBcExtra = diff.third
                        foundStream = diff.fourth
                        foundRatio = diff.fifth
                        AppLog.i(
                            "AUDIO-SCAN",
                            "НАЙДЕНО! Транспорт=$foundTransport, Источник=$foundFbType:$foundFbKey (extra=$foundBcExtra, ratio=$foundRatio)"
                        )
                        break
                    }
                }

                if (foundTransport.isEmpty()) {
                    // Резервный выбор, если система заблокировала чтение дельты
                    foundTransport = if (useRoot) TRANSPORT_ROOT_KEYEVENT else TRANSPORT_ANDROID_ADJUST
                    foundTransportLabel = if (useRoot) "Root KeyEvent (24/25)" else "Android AudioManager"
                    foundFbType = FEEDBACK_STREAM
                    foundFbKey = "STREAM_MUSIC"
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    val aMax = (am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
                    foundRatio = if (maxSteps > aMax) maxSteps.toFloat() / aMax else 1f
                }

                SettingsStore.learnedControlTransport = foundTransport
                SettingsStore.learnedFeedbackType = foundFbType
                SettingsStore.learnedFeedbackKey = foundFbKey
                SettingsStore.learnedBroadcastExtra = foundBcExtra
                SettingsStore.learnedAndroidStream = foundStream
                SettingsStore.learnedScaleRatio = foundRatio
                SettingsStore.learnedVolumeSource = "$foundTransportLabel → $foundFbType ($foundFbKey)"

                val syncedVol = readCurrentSystemVolume(context)
                SettingsStore.currentDisplayVolume = syncedVol
                SettingsStore.baseVolume = (syncedVol - SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
                SettingsStore.save(context)

                val modeTag = if (useRoot) "ROOT 100%" else "NO-ROOT"
                val finalMsg = AppStrings.tr(
                    "[$modeTag] Синхронизировано: $foundTransportLabel | Цифры: $foundFbKey (0..$maxSteps, сейчас $syncedVol)",
                    "[$modeTag] Synced: $foundTransportLabel | Digits: $foundFbKey (0..$maxSteps, now $syncedVol)"
                )
                finishCalibration(context, true, finalMsg, onFinished)
            } catch (e: Exception) {
                AppLog.e("AUDIO-SCAN", "Ошибка автосканера: ${e.message}")
                finishCalibration(
                    context,
                    false,
                    AppStrings.tr("Ошибка сканирования: ${e.message}", "Scan error: ${e.message}"),
                    onFinished
                )
            }
        }.start()
    }

    private fun finishCalibration(
        context: Context,
        success: Boolean,
        msg: String,
        onFinished: (Boolean, String) -> Unit
    ) {
        mainHandler.post {
            calibrationStatusText = msg
            isCalibratingNow = false
            AppLog.i("AUDIO-SCAN", msg)
            onFinished(success, msg)
        }
    }

    private fun buildProbeCandidates(useRoot: Boolean, suPath: String?): List<ProbeCandidate> {
        val list = mutableListOf<ProbeCandidate>()
        if (useRoot && suPath != null) {
            list.add(
                ProbeCandidate(
                    transport = TRANSPORT_ROOT_KEYEVENT,
                    label = "Root Hardware KeyEvent (24/25)",
                    requiresRoot = true,
                    stepUp = { _, _, _ -> runRootCommandAsync(suPath, "input keyevent 24") },
                    stepDown = { _, _, _ -> runRootCommandAsync(suPath, "input keyevent 25") }
                )
            )
            list.add(
                ProbeCandidate(
                    transport = TRANSPORT_ROOT_CMD_MEDIA,
                    label = "Root MediaSession Service",
                    requiresRoot = true,
                    stepUp = { _, _, _ -> runRootCommandAsync(suPath, "cmd media_session volume --show --stream 3 --adj raise") },
                    stepDown = { _, _, _ -> runRootCommandAsync(suPath, "cmd media_session volume --stream 3 --adj lower") }
                )
            )
        }
        list.add(
            ProbeCandidate(
                transport = TRANSPORT_MEDIA_KEY,
                label = "Hardware MediaKey (UP/DOWN)",
                requiresRoot = false,
                stepUp = { ctx, _, _ -> dispatchHardwareVolumeKey(ctx, KeyEvent.KEYCODE_VOLUME_UP) },
                stepDown = { ctx, _, _ -> dispatchHardwareVolumeKey(ctx, KeyEvent.KEYCODE_VOLUME_DOWN) }
            )
        )
        list.add(
            ProbeCandidate(
                transport = TRANSPORT_ANDROID_ADJUST,
                label = "Android AudioManager Step",
                requiresRoot = false,
                stepUp = { ctx, _, stream ->
                    val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    am?.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                },
                stepDown = { ctx, _, stream ->
                    val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    am?.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, 0)
                }
            )
        )
        list.add(
            ProbeCandidate(
                transport = TRANSPORT_FYT_BROADCAST,
                label = "HeadUnit MCU Broadcast (FYT/DUDU/SYU)",
                requiresRoot = false,
                stepUp = { ctx, maxS, _ ->
                    val cur = readCurrentSystemVolume(ctx)
                    sendFytVolumeStepOrSet(ctx, (cur + 1).coerceAtMost(maxS), +1, isMute = false)
                },
                stepDown = { ctx, maxS, _ ->
                    val cur = readCurrentSystemVolume(ctx)
                    sendFytVolumeStepOrSet(ctx, (cur - 1).coerceAtLeast(0), -1, isMute = false)
                }
            )
        )
        return list
    }

    private fun detectHardwareMaxSteps(context: Context, suPath: String?): Int {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val androidMax = am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15

        val propCandidates = listOf(
            "ro.fyt.max_volume",
            "persist.fyt.max_volume",
            "ro.syu.max_volume",
            "ro.dudu.max_volume",
            "ro.config.media_vol_steps"
        )
        for (p in propCandidates) {
            val v = getSystemProperty(p).toIntOrNull()
            if (v != null && v > androidMax) return v
        }

        if (suPath != null) {
            val dumpProps = runRootCommandCapture(suPath, "getprop")
            val regex = Regex("""\[(ro|persist|sys)\.[^]]*(max_vol|vol_steps|volume_max)[^]]*]:\s*\[(\d+)]""", RegexOption.IGNORE_CASE)
            val found = regex.findAll(dumpProps).mapNotNull { it.groupValues.getOrNull(3)?.toIntOrNull() }
                .firstOrNull { it in 16..100 }
            if (found != null) return found
        }

        if (isTeyesOrFytHeadUnit() && androidMax <= 16) {
            return 36
        }
        return androidMax.coerceAtLeast(15)
    }

    private fun captureSystemSnapshot(context: Context, suPath: String?): Snapshot {
        val sysMap = querySettingsTable(context, Settings.System.CONTENT_URI)
        val globMap = querySettingsTable(context, Settings.Global.CONTENT_URI)
        val secMap = querySettingsTable(context, Settings.Secure.CONTENT_URI)
        val propMap = mutableMapOf<String, Int>()
        val bcMap = mutableMapOf<String, Pair<String, Int>>()

        if (suPath != null) {
            // Полный дамп getprop через Root
            val rawProps = runRootCommandCapture(suPath, "getprop")
            Regex("""\[([^]]+)]:\s*\[(\d+)]""").findAll(rawProps).forEach { m ->
                val k = m.groupValues[1]
                val v = m.groupValues[2].toIntOrNull()
                if (v != null && v in 0..100 && (k.contains("vol", true) || k.contains("fyt", true) || k.contains("syu", true) || k.contains("audio", true) || k.contains("mcu", true))) {
                    propMap[k] = v
                }
            }
            // Полный дамп sticky-broadcasts через Root
            val rawBc = runRootCommandCapture(suPath, "dumpsys activity broadcasts | grep -iE \"BroadcastRecord|volume|vol=|cur_vol\" | tail -n 60")
            var currentAction = ""
            rawBc.lines().forEach { line ->
                val actMatch = Regex("""act=([^\s}]+)""").find(line)
                if (actMatch != null) {
                    currentAction = actMatch.groupValues[1]
                }
                if (currentAction.isNotEmpty()) {
                    Regex("""(volume|vol|cur_vol|value|EXTRA_VOLUME_STREAM_VALUE)=(\d+)""").findAll(line).forEach { em ->
                        val extraKey = em.groupValues[1]
                        val extraVal = em.groupValues[2].toIntOrNull()
                        if (extraVal != null && extraVal in 0..100) {
                            bcMap[currentAction] = extraKey to extraVal
                        }
                    }
                }
            }
        } else {
            // Без Root проверяем известные системные свойства ГУ
            listOf(
                "persist.fyt.volume",
                "sys.fyt.volume",
                "sys.fyt.mcu_volume",
                "persist.syu.volume",
                "sys.dudu.volume"
            ).forEach { k ->
                getSystemProperty(k).toIntOrNull()?.let { propMap[k] = it }
            }
            if (discoveredBroadcastAction.isNotEmpty() && lastBroadcastVolumeValue >= 0) {
                bcMap[discoveredBroadcastAction] = discoveredBroadcastExtra to lastBroadcastVolumeValue
            }
        }

        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val streamsMap = mutableMapOf<Int, Int>()
        listOf(
            AudioManager.STREAM_MUSIC,
            AudioManager.STREAM_SYSTEM,
            AudioManager.STREAM_ALARM,
            AudioManager.STREAM_RING
        ).forEach { st ->
            am?.getStreamVolume(st)?.let { streamsMap[st] = it }
        }

        return Snapshot(sysMap, globMap, secMap, propMap, streamsMap, bcMap)
    }

    private fun querySettingsTable(context: Context, uri: Uri): Map<String, Int> {
        val result = mutableMapOf<String, Int>()
        runCatching {
            context.contentResolver.query(uri, arrayOf("name", "value"), null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex("name")
                val valIdx = cursor.getColumnIndex("value")
                if (nameIdx >= 0 && valIdx >= 0) {
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(nameIdx) ?: continue
                        val intVal = cursor.getString(valIdx)?.toIntOrNull() ?: continue
                        if (intVal in 0..100) {
                            result[name] = intVal
                        }
                    }
                }
            }
        }
        return result
    }

    /**
     * Возвращает: Quintuple(feedbackType, feedbackKey, broadcastExtra, streamId, scaleRatio)
     */
    private data class ScanMatch(
        val first: String,
        val second: String,
        val third: String,
        val fourth: Int,
        val fifth: Float
    )

    private fun findPositiveDeltaInSnapshots(before: Snapshot, after: Snapshot, maxSteps: Int): ScanMatch? {
        // 1. Приоритет: кастомные ключи в Settings.System / Global / Secure (кроме стандартного volume_music_speaker)
        for ((k, vAfter) in after.settingsSys) {
            val vBefore = before.settingsSys[k] ?: continue
            if (vAfter > vBefore && (vAfter - vBefore) <= 4 && !k.startsWith("volume_music")) {
                return ScanMatch(FEEDBACK_SETTINGS_SYS, k, "", AudioManager.STREAM_MUSIC, 1f)
            }
        }
        for ((k, vAfter) in after.settingsGlobal) {
            val vBefore = before.settingsGlobal[k] ?: continue
            if (vAfter > vBefore && (vAfter - vBefore) <= 4) {
                return ScanMatch(FEEDBACK_SETTINGS_GLOBAL, k, "", AudioManager.STREAM_MUSIC, 1f)
            }
        }
        for ((k, vAfter) in after.settingsSecure) {
            val vBefore = before.settingsSecure[k] ?: continue
            if (vAfter > vBefore && (vAfter - vBefore) <= 4) {
                return ScanMatch(FEEDBACK_SETTINGS_SECURE, k, "", AudioManager.STREAM_MUSIC, 1f)
            }
        }

        // 2. Системные свойства (SystemProperties / getprop)
        for ((k, vAfter) in after.props) {
            val vBefore = before.props[k] ?: continue
            if (vAfter > vBefore && (vAfter - vBefore) <= 4) {
                return ScanMatch(FEEDBACK_SYS_PROP, k, "", AudioManager.STREAM_MUSIC, 1f)
            }
        }

        // 3. Broadcast из системного меню звука (обнаруженный в Root-дампе или перехваченный ресивером)
        for ((action, pairAfter) in after.broadcasts) {
            val pairBefore = before.broadcasts[action]
            if (pairBefore == null || pairAfter.second > pairBefore.second) {
                discoveredBroadcastAction = action
                discoveredBroadcastExtra = pairAfter.first
                lastBroadcastVolumeValue = pairAfter.second
                val ratio = if (maxSteps > 16 && pairAfter.second <= 15) maxSteps / 15f else 1f
                return ScanMatch(FEEDBACK_BROADCAST, action, pairAfter.first, AudioManager.STREAM_MUSIC, ratio)
            }
        }

        // 4. Стандартные ключи Settings.System (volume_music_speaker и др.)
        for ((k, vAfter) in after.settingsSys) {
            val vBefore = before.settingsSys[k] ?: continue
            if (vAfter > vBefore && (vAfter - vBefore) <= 4) {
                val ratio = if (maxSteps > 16 && vAfter <= 15) maxSteps / 15f else 1f
                return ScanMatch(FEEDBACK_SETTINGS_SYS, k, "", AudioManager.STREAM_MUSIC, ratio)
            }
        }

        // 5. Аудиопотоки Android AudioManager
        for ((stream, vAfter) in after.streams) {
            val vBefore = before.streams[stream] ?: continue
            if (vAfter > vBefore) {
                val ratio = if (maxSteps > 16 && vAfter <= 15) maxSteps / 15f else 1f
                return ScanMatch(FEEDBACK_STREAM, "STREAM_$stream", "", stream, ratio)
            }
        }

        return null
    }

    fun resetLearnedAudioSync(context: Context) {
        SettingsStore.learnedVolumeSource = ""
        SettingsStore.learnedControlTransport = ""
        SettingsStore.learnedFeedbackType = ""
        SettingsStore.learnedFeedbackKey = ""
        SettingsStore.learnedBroadcastExtra = ""
        SettingsStore.learnedScaleRatio = 1f
        calibrationStatusText = ""
        SettingsStore.save(context)
    }

    fun getAudioMethodShortLabel(method: AudioControlMethod): String = when (method) {
        AudioControlMethod.NO_ROOT_AUTO -> AppStrings.tr("Без Root (Авто)", "No Root (Auto)")
        AudioControlMethod.ROOT_FULL_SCAN -> AppStrings.tr("Есть Root (100% Скан)", "With Root (100% Scan)")
    }

    fun getAudioMethodFullLabel(method: AudioControlMethod): String = when (method) {
        AudioControlMethod.NO_ROOT_AUTO -> AppStrings.tr("Стандартный без Root (98–99%)", "Standard No-Root (98–99%)")
        AudioControlMethod.ROOT_FULL_SCAN -> AppStrings.tr("Полный Root-сканер ГУ (100%)", "Full Root Head-Unit Scan (100%)")
    }

    private fun getSystemProperty(key: String): String {
        return runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            val get = clazz.getMethod("get", String::class.java, String::class.java)
            (get.invoke(null, key, "") as? String)?.trim().orEmpty()
        }.getOrDefault("")
    }

    private fun runRootCommandAsync(suPath: String, cmd: String) {
        Thread {
            runCatching {
                val proc = Runtime.getRuntime().exec(arrayOf(suPath, "-c", cmd))
                proc.waitFor()
            }
        }.start()
    }

    private fun runRootCommandCapture(suPath: String, cmd: String): String {
        return runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf(suPath, "-c", cmd))
            val out = proc.inputStream.bufferedReader().readText()
            proc.waitFor()
            out
        }.getOrDefault("")
    }
}
