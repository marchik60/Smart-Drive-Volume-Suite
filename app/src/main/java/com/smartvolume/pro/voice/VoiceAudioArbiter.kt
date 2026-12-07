package com.smartvolume.pro.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.smartvolume.pro.audio.MediaControlManager
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.CarFinderHelper
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.network.HotspotController
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

class VoiceAudioArbiter(
    private val context: Context,
    private val onPauseVosk: (Boolean) -> Unit = {},
    private val onOnlineQuery: (String) -> Unit = {}
) {
    private val appCtx = context.applicationContext
    private val audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val duckLock = Any()

    @Volatile
    private var isActive = false

    @Volatile
    private var activeCommandWindowUntil = 0L

    @Volatile
    private var lastExecutedFingerprint = ""

    @Volatile
    private var lastExecutedAtMs = 0L

    @Volatile
    private var isDucked = false

    @Volatile
    private var savedMusicStreamVol = -1

    @Volatile
    private var savedBaseVol = -1

    @Volatile
    private var savedDisplayVol = -1

    private var duckFocusRequest: AudioFocusRequest? = null

    private val autoRestoreRunnable = Runnable {
        releaseVoiceDucking(restoreVolume = true)
        if (isActive && SettingsStore.voiceAssistantEnabled) {
            SettingsStore.voiceEngineStatus = AppStrings.tr(
                "Микрофон активен — жду «${SettingsStore.wakeWord}»",
                "Mic active — waiting for \"${SettingsStore.wakeWord}\""
            )
        }
    }

    fun start() {
        isActive = true
        activeCommandWindowUntil = 0L
    }

    fun stop() {
        isActive = false
        activeCommandWindowUntil = 0L
        releaseVoiceDucking(restoreVolume = true)
    }

    fun setPaused(paused: Boolean) {
        if (paused) {
            releaseVoiceDucking(restoreVolume = true)
        }
        onPauseVosk(paused)
    }

    fun onVoskHypothesis(rawText: String, isFinal: Boolean) {
        if (!isActive || !SettingsStore.voiceAssistantEnabled) return

        val cleaned = normalizePhrase(rawText)
        if (cleaned.isBlank()) return

        val now = System.currentTimeMillis()
        val wakeWord = normalizePhrase(SettingsStore.wakeWord).ifBlank { "марчик" }
        val wakeMatch = matchWakeWordPrefix(cleaned, wakeWord)

        // Мгновенная реакция на промежуточный результат (isFinal == false):
        // как только произнесено имя ассистента — моментально приглушаем музыку
        if (!isFinal) {
            if (wakeMatch.matched || now <= activeCommandWindowUntil) {
                engageVoiceDucking()
                if (wakeMatch.matched) {
                    activeCommandWindowUntil = now + 5_000L
                }
                SettingsStore.voiceEngineStatus = AppStrings.tr(
                    "Слушаю команду...",
                    "Listening for command..."
                )
            }
            return
        }

        // Обработка финальной склеенной фразы (isFinal == true)
        val commandText: String? = when {
            wakeMatch.matched -> {
                if (wakeMatch.remainingCommand.isBlank()) {
                    // Произнесено только имя — держим приглушение и ждём команду 5 сек
                    engageVoiceDucking()
                    activeCommandWindowUntil = now + 5_000L
                    SettingsStore.lastVoiceHeard = SettingsStore.wakeWord
                    SettingsStore.voiceEngineStatus = AppStrings.tr(
                        "Слушаю команду (5 сек)...",
                        "Listening for command (5s)..."
                    )
                    AppLog.i("VOICE", "Активация по имени («$cleaned») — жду команду 5 сек")
                    return
                } else {
                    activeCommandWindowUntil = 0L
                    wakeMatch.remainingCommand
                }
            }
            now <= activeCommandWindowUntil -> {
                activeCommandWindowUntil = 0L
                cleaned
            }
            else -> {
                releaseVoiceDucking(restoreVolume = true)
                AppLog.i("VOICE", "Пропущено (нет имени «$wakeWord»): $cleaned")
                null
            }
        }

        if (commandText.isNullOrBlank()) return

        if (commandText == lastExecutedFingerprint && (now - lastExecutedAtMs) < 1_500L) {
            releaseVoiceDucking(restoreVolume = true)
            return
        }

        // Сначала возвращаем исходную громкость, чтобы команды «громче»/«тише»
        // применялись к реальному уровню звука, а не к приглушённому
        releaseVoiceDucking(restoreVolume = true)

        SettingsStore.lastVoiceHeard = "${SettingsStore.wakeWord} → $commandText"
        SettingsStore.voiceEngineStatus = AppStrings.tr(
            "Микрофон активен — жду «${SettingsStore.wakeWord}»",
            "Mic active — waiting for \"${SettingsStore.wakeWord}\""
        )

        val handledOffline = executeOfflineCommand(commandText)
        lastExecutedFingerprint = commandText
        lastExecutedAtMs = now

        if (!handledOffline) {
            AppLog.i("VOICE", "Неизвестная команда, передаю в онлайн-поиск: $commandText")
            onOnlineQuery(commandText)
        }
    }

    private fun engageVoiceDucking() {
        synchronized(duckLock) {
            mainHandler.removeCallbacks(autoRestoreRunnable)
            mainHandler.postDelayed(autoRestoreRunnable, 5_000L)

            if (isDucked) return

            try {
                requestDuckAudioFocus()

                val curStream = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                if (curStream > 1) {
                    savedMusicStreamVol = curStream
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 1, 0)
                } else {
                    savedMusicStreamVol = -1
                }

                if (HardwareInfo.isHeadUnit()) {
                    val curDisplay = SettingsStore.currentDisplayVolume
                    if (curDisplay > 2) {
                        savedBaseVol = SettingsStore.baseVolume
                        savedDisplayVol = curDisplay
                        setMcuVolumeSafe(2)
                    } else {
                        savedDisplayVol = -1
                    }
                }

                isDucked = true
                AppLog.i("VOICE", "Музыка приглушена на время приёма команды")
            } catch (t: Throwable) {
                AppLog.w("VOICE", "Не удалось приглушить звук: ${t.message}")
            }
        }
    }

    private fun releaseVoiceDucking(restoreVolume: Boolean) {
        synchronized(duckLock) {
            mainHandler.removeCallbacks(autoRestoreRunnable)
            if (!isDucked) return

            try {
                abandonDuckAudioFocus()

                if (restoreVolume) {
                    if (savedMusicStreamVol >= 0) {
                        audioManager.setStreamVolume(
                            AudioManager.STREAM_MUSIC,
                            savedMusicStreamVol,
                            0
                        )
                    }
                    if (HardwareInfo.isHeadUnit() && savedDisplayVol >= 0) {
                        SettingsStore.baseVolume = savedBaseVol
                        setMcuVolumeSafe(savedDisplayVol)
                    }
                }
            } catch (t: Throwable) {
                AppLog.w("VOICE", "Ошибка восстановления громкости: ${t.message}")
            } finally {
                savedMusicStreamVol = -1
                savedDisplayVol = -1
                isDucked = false
            }
        }
    }

    private fun requestDuckAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener { }
                .build()
            duckFocusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                null,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
            )
        }
    }

    private fun abandonDuckAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            duckFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            duckFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(null)
        }
    }

    private fun setMcuVolumeSafe(targetVol: Int) {
        runCatching {
            val methods = VolumeController::class.java.methods
            val exact3 = methods.firstOrNull { it.name == "setExactVolume" && it.parameterCount == 3 }
            if (exact3 != null) {
                exact3.invoke(VolumeController, appCtx, targetVol, false)
                return
            }
            val exact2 = methods.firstOrNull { it.name == "setExactVolume" && it.parameterCount == 2 }
            if (exact2 != null) {
                exact2.invoke(VolumeController, appCtx, targetVol)
            }
        }
    }

    private fun executeOfflineCommand(cmd: String): Boolean {
        return when {
            containsAny(
                cmd,
                "включи музыку", "воспроизведи музыку", "воспроизвести музыку",
                "запусти музыку", "играй музыку", "включить музыку",
                "продолжи", "продолжить", "play", "resume", "start music"
            ) -> {
                MediaControlManager.play(appCtx)
                AppLog.i("VOICE", "Выполнено: Воспроизвести музыку")
                true
            }

            containsAny(
                cmd,
                "пауза", "поставь на паузу", "стоп", "останови", "остановить",
                "выключи музыку", "выключить музыку", "pause", "stop"
            ) || cmd == "сто" || cmd == "стол" || cmd == "стас" -> {
                MediaControlManager.pause(appCtx)
                AppLog.i("VOICE", "Выполнено: Пауза / Стоп")
                true
            }

            containsAny(
                cmd,
                "следующий", "дальше", "переключи трек", "следующая песня",
                "next", "skip"
            ) -> {
                MediaControlManager.nextTrack(appCtx)
                AppLog.i("VOICE", "Выполнено: Следующий трек")
                true
            }

            containsAny(
                cmd,
                "предыдущий", "назад", "верни трек", "предыдущая песня",
                "previous", "prev", "back"
            ) -> {
                MediaControlManager.previousTrack(appCtx)
                AppLog.i("VOICE", "Выполнено: Предыдущий трек")
                true
            }

            containsAny(
                cmd,
                "без звука", "выключи звук", "выключить звук", "убери звук",
                "заглуши", "тишина", "mute"
            ) -> {
                if (!SettingsStore.isMuted) {
                    VolumeController.toggleMute(appCtx)
                }
                AppLog.i("VOICE", "Выполнено: Без звука (Mute)")
                true
            }

            containsAny(
                cmd,
                "включи звук", "включить звук", "верни звук", "unmute"
            ) -> {
                if (SettingsStore.isMuted) {
                    VolumeController.toggleMute(appCtx)
                }
                AppLog.i("VOICE", "Выполнено: Включить звук (Unmute)")
                true
            }

            containsAny(
                cmd,
                "громче", "прибавь", "добавь звук", "увеличь громкость",
                "погромче", "volume up", "louder"
            ) -> {
                VolumeController.stepVolume(appCtx, 2, showUi = true)
                AppLog.i("VOICE", "Выполнено: Громче (+2)")
                true
            }

            containsAny(
                cmd,
                "тише", "убавь", "уменьши громкость", "потише",
                "сделай тише", "volume down", "quieter"
            ) -> {
                VolumeController.stepVolume(appCtx, -2, showUi = true)
                AppLog.i("VOICE", "Выполнено: Тише (-2)")
                true
            }

            containsAny(
                cmd,
                "найти автомобиль", "найди автомобиль", "где машина",
                "найти машину", "найди машину", "где автомобиль",
                "парковка", "find car", "find my car"
            ) -> {
                CarFinderHelper.findMyCar(appCtx)
                AppLog.i("VOICE", "Выполнено: Поиск автомобиля")
                true
            }

            containsAny(
                cmd,
                "точка доступа", "раздай интернет", "раздача интернета",
                "включи вай фай", "включи wi fi", "раздай вай фай",
                "hotspot", "tethering"
            ) -> {
                HotspotController.triggerHotspotToggle(appCtx)
                AppLog.i("VOICE", "Выполнено: Точка доступа Wi-Fi")
                true
            }

            else -> false
        }
    }

    private fun looksLikeKnownCommand(cmd: String): Boolean {
        if (cmd.isBlank()) return false
        return containsAny(
            cmd,
            "музык", "пауз", "стоп", "останов", "следующ", "предыдущ",
            "громч", "тиш", "звук", "автомобил", "машин", "точк", "интернет",
            "play", "pause", "stop", "next", "previous", "volume", "mute", "hotspot"
        ) || cmd == "сто" || cmd == "стол" || cmd == "стас"
    }

    private data class WakeMatch(
        val matched: Boolean,
        val remainingCommand: String
    )

    private fun matchWakeWordPrefix(phrase: String, wakeWord: String): WakeMatch {
        val tokens = phrase.split(" ").filter { it.isNotBlank() }
        if (tokens.isEmpty()) return WakeMatch(false, "")

        val wakeCompact = wakeWord.replace(" ", "")
        val wakeSkeleton = phoneticSkeleton(wakeCompact)
        val maxPrefixTokens = min(3, tokens.size)

        for (count in maxPrefixTokens downTo 1) {
            val candidateCompact = tokens.take(count).joinToString("")
            val rest = tokens.drop(count).joinToString(" ").trim()
            val hasKnownTrailingCommand = looksLikeKnownCommand(rest)

            if (isWakeWordMatch(candidateCompact, wakeCompact, wakeSkeleton, hasKnownTrailingCommand)) {
                return WakeMatch(true, rest)
            }
        }
        return WakeMatch(false, phrase)
    }

    private fun isWakeWordMatch(
        candidate: String,
        wake: String,
        wakeSkeleton: String,
        relaxedByCommand: Boolean
    ): Boolean {
        if (candidate == wake) return true
        val maxLenDiff = if (relaxedByCommand) 3 else 2
        if (abs(candidate.length - wake.length) > maxLenDiff) return false

        val candSkeleton = phoneticSkeleton(candidate)
        if (candSkeleton.length >= 3 && candSkeleton == wakeSkeleton) {
            return true
        }

        val maxDist = when {
            relaxedByCommand && wake.length >= 5 -> 3
            wake.length >= 6 -> 2
            else -> 1
        }
        return levenshtein(candidate, wake) <= maxDist
    }

    private fun phoneticSkeleton(word: String): String {
        val sb = StringBuilder()
        for (ch in word) {
            when (ch) {
                'а', 'о', 'у', 'ы', 'э', 'е', 'ё', 'и', 'ю', 'я', 'ь', 'ъ' -> Unit
                'х', 'к', 'г' -> sb.append('к')
                'б', 'п' -> sb.append('п')
                'в', 'ф' -> sb.append('ф')
                'д', 'т', 'ч' -> sb.append('т')
                'з', 'с', 'ц' -> sb.append('с')
                'ж', 'ш', 'щ' -> sb.append('ш')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)

        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost
                )
            }
            for (j in 0..b.length) {
                prev[j] = curr[j]
            }
        }
        return prev[b.length]
    }

    private fun containsAny(text: String, vararg patterns: String): Boolean {
        return patterns.any { text.contains(it) }
    }

    private fun normalizePhrase(text: String): String {
        return text
            .lowercase(Locale.ROOT)
            .replace('ё', 'е')
            .replace(Regex("[^a-zа-я0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}

object VoiceSessionBridge {
    @Volatile
    var arbiter: VoiceAudioArbiter? = null

    @Volatile
    private var speakingFlag: Boolean = false

    @Volatile
    private var busyFlag: Boolean = false

    val isSpeaking: Boolean
        get() = speakingFlag

    val isAssistantSpeaking: Boolean
        get() = speakingFlag

    val isBusy: Boolean
        get() = busyFlag

    fun setAssistantSpeaking(speaking: Boolean) {
        setSpeaking(speaking)
    }

    fun setSpeaking(speaking: Boolean) {
        speakingFlag = speaking
        arbiter?.setPaused(speaking || busyFlag)
    }

    fun setBusy(busy: Boolean) {
        busyFlag = busy
        arbiter?.setPaused(busyFlag || speakingFlag)
    }

    fun pauseListening() {
        arbiter?.setPaused(true)
    }

    fun resumeListening() {
        if (!speakingFlag && !busyFlag) {
            arbiter?.setPaused(false)
        }
    }
}
