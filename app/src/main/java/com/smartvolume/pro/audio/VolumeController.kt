package com.smartvolume.pro.audio

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.AudioControlMethod
import com.smartvolume.pro.data.SettingsStore
import java.io.File
import kotlin.math.roundToInt

object VolumeController {

    @Volatile
    var isCalibratingNow: Boolean = false

    @Volatile
    var calibrationStatusText: String = ""

    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastAppliedVol: Int = -1
    private var cachedSuPath: String? = null
    private var suChecked: Boolean = false

    // Системные ключи, в которые пишут Teyes / FYT / DUDU / TS10
    private val fytSystemKeys = listOf(
        "persist.fyt.volume",
        "sys.fyt.volume",
        "fyt_volume_music",
        "syu_volume_music",
        "dudu_volume_music",
        "volume_music_speaker",
        "volume_music"
    )

    fun isTeyesOrFytHeadUnit(): Boolean {
        val fingerprint = "${Build.BRAND} ${Build.MANUFACTURER} ${Build.MODEL} ${Build.DEVICE} ${Build.DISPLAY}".lowercase()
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

    fun getMaxVolumeSteps(context: Context): Int {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val androidMax = am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15

        // Проверяем кастомный максимум прошивки Teyes / DUDU / FYT
        val propMax = listOf("ro.fyt.max_volume", "persist.fyt.max_volume", "ro.config.media_vol_steps")
            .firstNotNullOfOrNull { getSystemProperty(it).toIntOrNull() }

        if (propMax != null && propMax > androidMax) {
            return propMax
        }
        // На Teyes CC3 / DUDU стандартная шкала MCU — 36 шагов, даже если Android API отдает 15
        if (isTeyesOrFytHeadUnit() && androidMax <= 16) {
            return 36
        }
        return androidMax.coerceAtLeast(15)
    }

    fun readCurrentSystemVolume(context: Context): Int {
        val maxSteps = getMaxVolumeSteps(context)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val androidCur = am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        val androidMax = (am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)

        // 1. Сначала читаем из системных ключей ГУ (если прошивка пишет реальный шаг 0..36)
        for (key in fytSystemKeys) {
            val v = runCatching { Settings.System.getInt(context.contentResolver, key, -1) }.getOrDefault(-1)
            if (v in 0..maxSteps) {
                // Если ключ "volume_music" и он в масштабе 0..15, пересчитываем в 0..36
                if ((key == "volume_music" || key == "volume_music_speaker") && maxSteps > androidMax && v <= androidMax) {
                    return ((v.toFloat() / androidMax) * maxSteps).roundToInt().coerceIn(0, maxSteps)
                }
                return v
            }
        }

        // 2. Проверяем системные свойства FYT/DUDU
        for (prop in listOf("persist.fyt.volume", "sys.fyt.volume")) {
            val pv = getSystemProperty(prop).toIntOrNull()
            if (pv != null && pv in 0..maxSteps) {
                return pv
            }
        }

        // 3. Масштабируем стандартный поток Android под реальную шкалу ГУ
        return if (maxSteps > androidMax) {
            ((androidCur.toFloat() / androidMax) * maxSteps).roundToInt().coerceIn(0, maxSteps)
        } else {
            androidCur.coerceIn(0, maxSteps)
        }
    }

    fun getDisplayVolume(context: Context): Int {
        if (SettingsStore.isMuted) return 0
        val maxSteps = getMaxVolumeSteps(context)
        return SettingsStore.currentDisplayVolume.coerceIn(0, maxSteps)
    }

    fun stepVolume(context: Context, delta: Int, showUi: Boolean = true) {
        val maxSteps = getMaxVolumeSteps(context)
        val current = readCurrentSystemVolume(context)
        val target = (current + delta).coerceIn(0, maxSteps)
        applyVolumeToHardware(context, target, maxSteps, showUi)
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
        if (SettingsStore.isMuted) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
            sendFytVolumeBroadcast(context, 0, isMute = true)
        } else {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
            val restore = SettingsStore.currentDisplayVolume.coerceAtLeast(1)
            applyVolumeToHardware(context, restore, getMaxVolumeSteps(context), showUi = true)
        }
        SettingsStore.save(context)
    }

    fun showStandardVolumeSlider(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
    }

    private fun applyVolumeToHardware(context: Context, targetStep: Int, maxSteps: Int, showUi: Boolean) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val androidMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val flags = if (showUi) AudioManager.FLAG_SHOW_UI else 0

        lastAppliedVol = targetStep
        SettingsStore.currentDisplayVolume = targetStep
        SettingsStore.maxVolumeSteps = maxSteps

        // 1. Стандартный Android API (пересчитываем в 0..15, если ГУ на 36 шагов)
        val androidTarget = if (maxSteps > androidMax) {
            ((targetStep.toFloat() / maxSteps) * androidMax).roundToInt().coerceIn(0, androidMax)
        } else {
            targetStep.coerceIn(0, androidMax)
        }
        runCatching {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, androidTarget, flags)
        }

        // 2. Прямые интенты и системные ключи для Teyes / FYT / DUDU / Topway
        if (isTeyesOrFytHeadUnit() || SettingsStore.audioControlMethod != AudioControlMethod.STANDARD_ANDROID) {
            sendFytVolumeBroadcast(context, targetStep, isMute = (targetStep == 0))
            runCatching {
                Settings.System.putInt(context.contentResolver, "persist.fyt.volume", targetStep)
            }
        }

        // 3. Root-резерв (если включён режим ROOT или стандартный метод не сдвинул громкость)
        val su = getSuBinaryPath()
        if (su != null && SettingsStore.audioControlMethod.name.contains("ROOT", ignoreCase = true)) {
            runRootCommand(su, "media volume --show --stream 3 --set $androidTarget")
        }
    }

    private fun sendFytVolumeBroadcast(context: Context, volume: Int, isMute: Boolean) {
        val intents = listOf(
            Intent("com.fyt.systemui.action.SET_VOLUME").apply {
                putExtra("volume", volume)
                putExtra("mute", isMute)
            },
            Intent("com.syu.ms.action.SET_VOLUME").apply {
                putExtra("vol", volume)
                putExtra("mute", if (isMute) 1 else 0)
            },
            Intent("com.dudu.action.SET_VOLUME").apply {
                putExtra("volume", volume)
            }
        )
        intents.forEach { intent ->
            runCatching { context.sendBroadcast(intent) }
        }
    }

    fun onExternalVolumeChanged(context: Context, intent: Intent? = null) {
        if (isCalibratingNow) return
        val maxSteps = getMaxVolumeSteps(context)

        // Пробуем вытащить точное значение прямо из Broadcast-интента ГУ
        val intentVol = intent?.let {
            listOf(
                it.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1),
                it.getIntExtra("volume", -1),
                it.getIntExtra("vol", -1),
                it.getIntExtra("cur_vol", -1),
                it.getIntExtra("value", -1)
            ).firstOrNull { v -> v >= 0 }
        }

        val resolved = if (intentVol != null && intentVol in 0..maxSteps) {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val androidMax = (am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
            if (intent.action == "android.media.VOLUME_CHANGED_ACTION" && maxSteps > androidMax && intentVol <= androidMax) {
                ((intentVol.toFloat() / androidMax) * maxSteps).roundToInt().coerceIn(0, maxSteps)
            } else {
                intentVol
            }
        } else {
            readCurrentSystemVolume(context)
        }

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
     * Исправленная асинхронная авто-калибровка (+1 / -1 с ожиданием отклика MCU 250 мс)
     */
    fun runAutoCalibrationProbe(context: Context, onFinished: (Boolean, String) -> Unit) {
        if (isCalibratingNow) return
        isCalibratingNow = true

        val maxSteps = getMaxVolumeSteps(context)
        SettingsStore.maxVolumeSteps = maxSteps
        val startVol = readCurrentSystemVolume(context).coerceIn(1, (maxSteps - 1).coerceAtLeast(1))
        val testUpVol = (startVol + 1).coerceAtMost(maxSteps)

        calibrationStatusText = AppStrings.tr(
            "Шаг 1/3: проверка шкалы (0..$maxSteps), старт=$startVol...",
            "Step 1/3: checking scale (0..$maxSteps), start=$startVol..."
        )
        AppLog.i("AUDIO-CAL", "Старт авто-калибровки: шкала 0..$maxSteps, старт=$startVol, Teyes/FYT=${isTeyesOrFytHeadUnit()}, Root=${getSuBinaryPath() != null}")

        // Шаг 1: поднимаем на +1
        applyVolumeToHardware(context, testUpVol, maxSteps, showUi = true)

        mainHandler.postDelayed({
            val afterUp = readCurrentSystemVolume(context)
            calibrationStatusText = AppStrings.tr(
                "Шаг 2/3: отклик MCU после +1 -> $afterUp (ожидалось $testUpVol)...",
                "Step 2/3: MCU response after +1 -> $afterUp (expected $testUpVol)..."
            )

            // Шаг 2: возвращаем на -1 (исходную громкость)
            applyVolumeToHardware(context, startVol, maxSteps, showUi = false)

            mainHandler.postDelayed({
                val afterDown = readCurrentSystemVolume(context)
                val channelName = when {
                    isTeyesOrFytHeadUnit() -> "Teyes / FYT / DUDU MCU"
                    getSuBinaryPath() != null -> "Android + Root SU"
                    else -> "Android STREAM_MUSIC"
                }

                SettingsStore.learnedVolumeSource = channelName
                SettingsStore.currentDisplayVolume = afterDown
                SettingsStore.baseVolume = (afterDown - SettingsStore.currentVolumeBoost).coerceIn(0, maxSteps)
                SettingsStore.save(context)

                val summary = AppStrings.tr(
                    "Калибровка завершена: $channelName (0..$maxSteps), тест $startVol→$afterUp→$afterDown",
                    "Calibration done: $channelName (0..$maxSteps), probe $startVol→$afterUp→$afterDown"
                )
                calibrationStatusText = summary
                isCalibratingNow = false
                AppLog.i("AUDIO-CAL", summary)
                onFinished(true, summary)
            }, 280L)
        }, 280L)
    }

    fun resetLearnedAudioSync(context: Context) {
        SettingsStore.learnedVolumeSource = ""
        calibrationStatusText = ""
        SettingsStore.save(context)
    }

    fun getAudioMethodShortLabel(method: AudioControlMethod): String = method.name.replace("_", " ")

    fun getAudioMethodFullLabel(method: AudioControlMethod): String = method.name.replace("_", " ")

    private fun getSystemProperty(key: String): String {
        return runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            val get = clazz.getMethod("get", String::class.java, String::class.java)
            (get.invoke(null, key, "") as? String)?.trim().orEmpty()
        }.getOrDefault("")
    }

    private fun runRootCommand(suPath: String, cmd: String) {
        runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf(suPath, "-c", cmd))
            proc.waitFor()
        }
    }
}
