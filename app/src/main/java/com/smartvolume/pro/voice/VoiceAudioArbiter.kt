package com.smartvolume.pro.voice

import android.content.Context
import com.smartvolume.pro.audio.MediaControlManager
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.CarFinderHelper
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

    @Volatile
    private var isActive = false

    @Volatile
    private var activeCommandWindowUntil = 0L

    @Volatile
    private var lastExecutedFingerprint = ""

    @Volatile
    private var lastExecutedAtMs = 0L

    fun start() {
        isActive = true
        activeCommandWindowUntil = 0L
    }

    fun stop() {
        isActive = false
        activeCommandWindowUntil = 0L
    }

    fun setPaused(paused: Boolean) {
        onPauseVosk(paused)
    }

    fun onVoskHypothesis(rawText: String, isFinal: Boolean) {
        if (!isActive || !SettingsStore.voiceAssistantEnabled) return

        val cleaned = normalizePhrase(rawText)
        if (cleaned.isBlank()) return

        if (!isFinal) return

        val now = System.currentTimeMillis()
        val wakeWord = normalizePhrase(SettingsStore.wakeWord).ifBlank { "марчик" }
        val wakeMatch = matchWakeWordPrefix(cleaned, wakeWord)

        val commandText: String? = when {
            wakeMatch.matched -> {
                if (wakeMatch.remainingCommand.isBlank()) {
                    activeCommandWindowUntil = now + 6_000L
                    SettingsStore.lastVoiceHeard = SettingsStore.wakeWord
                    SettingsStore.voiceEngineStatus = AppStrings.tr(
                        "Слушаю команду (6 сек)...",
                        "Listening for command (6s)..."
                    )
                    AppLog.i("VOICE", "Активация по имени («$cleaned») — жду команду 6 сек")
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
                AppLog.i("VOICE", "Пропущено (нет имени «$wakeWord»): $cleaned")
                null
            }
        }

        if (commandText.isNullOrBlank()) return

        if (commandText == lastExecutedFingerprint && (now - lastExecutedAtMs) < 1_500L) {
            return
        }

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
                "выключи музыку", "pause", "stop"
            ) -> {
                MediaControlManager.pause(appCtx)
                AppLog.i("VOICE", "Выполнено: Пауза")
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
            if (isWakeWordMatch(candidateCompact, wakeCompact, wakeSkeleton)) {
                val rest = tokens.drop(count).joinToString(" ").trim()
                return WakeMatch(true, rest)
            }
        }
        return WakeMatch(false, phrase)
    }

    private fun isWakeWordMatch(candidate: String, wake: String, wakeSkeleton: String): Boolean {
        if (candidate == wake) return true
        if (abs(candidate.length - wake.length) > 2) return false

        val candSkeleton = phoneticSkeleton(candidate)
        if (candSkeleton.length >= 3 && candSkeleton == wakeSkeleton) {
            return true
        }

        val maxDist = if (wake.length >= 6) 2 else 1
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
                'д', 'т' -> sb.append('т')
                'з', 'с', 'ц' -> sb.append('с')
                'ж', 'ш', 'щ', 'ч' -> sb.append('ш')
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
