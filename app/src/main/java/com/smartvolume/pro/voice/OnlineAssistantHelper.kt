package com.smartvolume.pro.voice

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.smartvolume.pro.audio.MediaControlManager
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class OnlineAssistantHelper(private val context: Context) {

    private val appCtx = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val networkExecutor = Executors.newSingleThreadExecutor()

    private var tts: TextToSpeech? = null

    @Volatile
    private var isTtsReady = false

    @Volatile
    private var pendingSpeechAfterInit: String? = null

    init {
        initTts()
    }

    private fun initTts() {
        try {
            tts = TextToSpeech(appCtx) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    isTtsReady = true
                    applyTtsLocale()
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            VoiceSessionBridge.setAssistantSpeaking(true)
                        }

                        override fun onDone(utteranceId: String?) {
                            VoiceSessionBridge.setAssistantSpeaking(false)
                            mainHandler.post {
                                MediaControlManager.resumeAfterAssistant(appCtx)
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            VoiceSessionBridge.setAssistantSpeaking(false)
                            mainHandler.post {
                                MediaControlManager.resumeAfterAssistant(appCtx)
                            }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            VoiceSessionBridge.setAssistantSpeaking(false)
                            mainHandler.post {
                                MediaControlManager.resumeAfterAssistant(appCtx)
                            }
                        }
                    })

                    pendingSpeechAfterInit?.let { queued ->
                        pendingSpeechAfterInit = null
                        speak(queued)
                    }
                } else {
                    isTtsReady = false
                    AppLog.w("TTS", "Не удалось инициализировать синтезатор речи: status=$status")
                }
            }
        } catch (e: Exception) {
            AppLog.e("TTS", "Ошибка создания TextToSpeech: ${e.message}")
        }
    }

    private fun applyTtsLocale() {
        val engine = tts ?: return
        val tag = SettingsStore.resolveVoiceLocaleTag()
        val targetLocale = if (tag.lowercase(Locale.ROOT).startsWith("ru")) {
            Locale("ru", "RU")
        } else {
            Locale.US
        }
        val res = engine.setLanguage(targetLocale)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.getDefault())
        }
        engine.setSpeechRate(1.04f)
    }

    fun handleQuery(rawQuery: String) {
        val query = rawQuery.trim()
        if (query.isEmpty()) {
            MediaControlManager.resumeAfterAssistant(appCtx)
            return
        }

        val lower = query.lowercase(Locale.getDefault()).replace('ё', 'е')
        AppLog.i("ASSISTANT", "Запрос ассистенту: «$query»")

        // 1. Мгновенные локальные ответы (время, дата, скорость)
        buildLocalInstantAnswer(lower)?.let { instantReply ->
            speak(instantReply)
            return
        }

        // 2. Погода по GPS-координатам
        if (isWeatherQuery(lower)) {
            if (!isInternetAvailable(appCtx)) {
                speak(
                    AppStrings.tr(
                        "Нет подключения к интернету, чтобы проверить погоду.",
                        "No internet connection to check the weather."
                    )
                )
                return
            }

            SettingsStore.voiceEngineStatus = AppStrings.tr("Запрашиваю погоду...", "Checking weather...")
            networkExecutor.execute {
                val reply = fetchGpsWeatherAnswer(lower)
                mainHandler.post { speak(reply) }
            }
            return
        }

        // 3. Фактологический поиск в интернете (Википедия / справочник)
        if (!isInternetAvailable(appCtx)) {
            speak(
                AppStrings.tr(
                    "Сейчас нет интернета для поиска ответа.",
                    "No internet connection available for search."
                )
            )
            return
        }

        SettingsStore.voiceEngineStatus = AppStrings.tr("Ищу ответ в сети...", "Searching online...")
        networkExecutor.execute {
            val reply = fetchFactualWebAnswer(query)
            mainHandler.post { speak(reply) }
        }
    }

    fun ask(query: String) = handleQuery(query)

    fun processQuery(query: String) = handleQuery(query)

    fun speakClarification(question: String, contextPrefix: String = "") {
        val clean = question.trim()
        if (clean.isEmpty()) return
        val estimatedDurationMs = (clean.length * 65L).coerceIn(1400L, 5500L)
        speak(clean)
        VoiceSessionBridge.openClarificationWindow(contextPrefix, estimatedDurationMs)
    }

    fun speak(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            MediaControlManager.resumeAfterAssistant(appCtx)
            return
        }

        SettingsStore.voiceEngineStatus = clean

        if (!isTtsReady || tts == null) {
            pendingSpeechAfterInit = clean
            initTts()
            mainHandler.postDelayed({
                if (!isTtsReady) {
                    VoiceSessionBridge.setAssistantSpeaking(false)
                    MediaControlManager.resumeAfterAssistant(appCtx)
                }
            }, 2500L)
            return
        }

        try {
            applyTtsLocale()
            VoiceSessionBridge.setAssistantSpeaking(true)
            val utteranceId = UUID.randomUUID().toString()
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            }
            val result = tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            if (result != TextToSpeech.SUCCESS) {
                VoiceSessionBridge.setAssistantSpeaking(false)
                MediaControlManager.resumeAfterAssistant(appCtx)
            }
        } catch (e: Exception) {
            AppLog.e("TTS", "Ошибка озвучки ответа: ${e.message}")
            VoiceSessionBridge.setAssistantSpeaking(false)
            MediaControlManager.resumeAfterAssistant(appCtx)
        }
    }

    fun stopSpeaking() {
        try {
            tts?.stop()
        } catch (_: Exception) { }
        VoiceSessionBridge.setAssistantSpeaking(false)
    }

    fun shutdown() {
        stopSpeaking()
        mainHandler.removeCallbacksAndMessages(null)
        try {
            tts?.shutdown()
        } catch (_: Exception) { }
        tts = null
        isTtsReady = false
        try {
            networkExecutor.shutdownNow()
        } catch (_: Exception) { }
    }

    fun release() = shutdown()

    private fun buildLocalInstantAnswer(lower: String): String? {
        val isRu = SettingsStore.resolveVoiceLocaleTag().lowercase(Locale.ROOT).startsWith("ru")
        val now = Date()

        if (lower.contains("сколько врем") || lower.contains("который час") ||
            lower.contains("текущее время") || lower.contains("what time")
        ) {
            val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
            return if (isRu) "Сейчас $timeStr." else "It is $timeStr."
        }

        if (lower.contains("какое число") || lower.contains("какая дата") ||
            lower.contains("какой сегодня день") || lower.contains("what date") || lower.contains("what day")
        ) {
            return if (isRu) {
                val fmt = SimpleDateFormat("d MMMM, EEEE", Locale("ru", "RU"))
                "Сегодня ${fmt.format(now)}."
            } else {
                val fmt = SimpleDateFormat("EEEE, MMMM d", Locale.US)
                "Today is ${fmt.format(now)}."
            }
        }

        if (lower.contains("какая скорость") || lower.contains("текущая скорость") || lower.contains("current speed")) {
            val spd = SettingsStore.currentSpeedKmh
            return if (isRu) {
                "Текущая скорость $spd километров в час."
            } else {
                "Current speed is $spd kilometers per hour."
            }
        }

        return null
    }

    private fun isWeatherQuery(lower: String): Boolean {
        val keywords = listOf(
            "погод", "температур", "градус", "прогноз", "дожд", "снег", "ветер", "холодно", "тепло",
            "weather", "temperature", "forecast", "rain", "snow"
        )
        return keywords.any { lower.contains(it) }
    }

    private fun fetchGpsWeatherAnswer(lower: String): String {
        val isRu = SettingsStore.resolveVoiceLocaleTag().lowercase(Locale.ROOT).startsWith("ru")
        val lat = SettingsStore.lastLatitude ?: SettingsStore.parkedLat
        val lon = SettingsStore.lastLongitude ?: SettingsStore.parkedLon

        if (lat == null || lon == null) {
            return if (isRu) {
                "Координаты GPS ещё не определены, не могу узнать локальную погоду."
            } else {
                "GPS coordinates are not available yet to check local weather."
            }
        }

        return try {
            val url = String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m&wind_speed_unit=ms&timezone=auto",
                lat,
                lon
            )
            val rawJson = httpGet(url, timeoutMs = 8000) ?: return fallbackNetworkError(isRu)
            val root = JSONObject(rawJson)
            val current = root.getJSONObject("current")
            val temp = current.optDouble("temperature_2m", Double.NaN)
            val feels = current.optDouble("apparent_temperature", Double.NaN)
            val wind = current.optDouble("wind_speed_10m", 0.0).roundToInt()
            val code = current.optInt("weather_code", 0)

            if (temp.isNaN()) return fallbackNetworkError(isRu)

            val tempInt = temp.roundToInt()
            val feelsInt = if (feels.isNaN()) tempInt else feels.roundToInt()
            val desc = decodeWmoWeatherCode(code, isRu)

            if (isRu) {
                val tempWord = formatSignedTempRu(tempInt)
                val feelsWord = formatSignedTempRu(feelsInt)
                "По данным GPS сейчас $tempWord, ощущается как $feelsWord, $desc, ветер $wind метров в секунду."
            } else {
                "At your GPS location it is $tempInt degrees, feels like $feelsInt, $desc, wind $wind meters per second."
            }
        } catch (e: Exception) {
            AppLog.w("WEATHER", "Ошибка получения погоды: ${e.message}")
            fallbackNetworkError(isRu)
        }
    }

    private fun fetchFactualWebAnswer(query: String): String {
        val isRu = SettingsStore.resolveVoiceLocaleTag().lowercase(Locale.ROOT).startsWith("ru")
        val cleanedTopic = cleanQuestionPrefix(query, isRu)

        // 1. Поиск краткой справки в Wikipedia
        try {
            val wikiLang = if (isRu) "ru" else "en"
            val encoded = URLEncoder.encode(cleanedTopic, "UTF-8")
            val searchUrl = "https://$wikiLang.wikipedia.org/w/api.php?action=opensearch&search=$encoded&limit=1&namespace=0&format=json"
            val searchResp = httpGet(searchUrl, timeoutMs = 7000)
            if (!searchResp.isNullOrBlank()) {
                val arr = JSONArray(searchResp)
                val titles = arr.optJSONArray(1)
                val bestTitle = titles?.optString(0)?.takeIf { it.isNotBlank() }
                if (bestTitle != null) {
                    val titleSlug = URLEncoder.encode(bestTitle.replace(' ', '_'), "UTF-8")
                    val summaryUrl = "https://$wikiLang.wikipedia.org/api/rest_v1/page/summary/$titleSlug"
                    val summaryResp = httpGet(summaryUrl, timeoutMs = 7000)
                    if (!summaryResp.isNullOrBlank()) {
                        val summaryJson = JSONObject(summaryResp)
                        val extract = summaryJson.optString("extract", "").trim()
                        if (extract.isNotBlank()) {
                            return trimForSpeech(extract)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            AppLog.w("SEARCH", "Wikipedia lookup fallback: ${e.message}")
        }

        // 2. Резервный запрос в DuckDuckGo Instant Answer
        try {
            val encoded = URLEncoder.encode(cleanedTopic, "UTF-8")
            val ddgUrl = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
            val ddgResp = httpGet(ddgUrl, timeoutMs = 7000)
            if (!ddgResp.isNullOrBlank()) {
                val json = JSONObject(ddgResp)
                val abstractText = json.optString("AbstractText", "").trim()
                if (abstractText.isNotBlank()) {
                    return trimForSpeech(abstractText)
                }
            }
        } catch (e: Exception) {
            AppLog.w("SEARCH", "DDG lookup error: ${e.message}")
        }

        return if (isRu) {
            "Не удалось найти краткий ответ по запросу «$cleanedTopic»."
        } else {
            "I couldn't find a short answer for \"$cleanedTopic\"."
        }
    }

    private fun cleanQuestionPrefix(query: String, isRu: Boolean): String {
        var text = query.trim().trimEnd('?', '!', '.')
        val prefixes = if (isRu) {
            listOf(
                "что такое ", "кто такой ", "кто такая ", "кто такие ",
                "расскажи про ", "расскажи о ", "найди в интернете ",
                "найди ", "подскажи ", "сколько ", "почему ", "зачем ", "как "
            )
        } else {
            listOf("what is ", "who is ", "tell me about ", "search for ", "find ")
        }
        val lower = text.lowercase(Locale.getDefault())
        for (p in prefixes) {
            if (lower.startsWith(p) && text.length > p.length + 2) {
                text = text.substring(p.length).trim()
                break
            }
        }
        return text
    }

    private fun trimForSpeech(rawText: String): String {
        val noParens = rawText
            .replace(Regex("\\([^()]*\\)"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val sentences = noParens.split(Regex("(?<=[.!?])\\s+"))
        val taken = sentences.take(2).joinToString(" ").trim()
        return if (taken.length > 260) {
            taken.take(257).substringBeforeLast(' ') + "..."
        } else {
            taken
        }
    }

    private fun httpGet(urlStr: String, timeoutMs: Int): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("User-Agent", "SmartDriveSuite/2.0 (Android)")
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun formatSignedTempRu(t: Int): String {
        return when {
            t > 0 -> "плюс $t градусов"
            t < 0 -> "минус ${-t} градусов"
            else -> "ноль градусов"
        }
    }

    private fun decodeWmoWeatherCode(code: Int, isRu: Boolean): String {
        return if (isRu) {
            when (code) {
                0 -> "ясно"
                1, 2 -> "переменная облачность"
                3 -> "пасмурно"
                45, 48 -> "туман"
                51, 53, 55, 61, 63, 65, 80, 81, 82 -> "идёт дождь"
                71, 73, 75, 77, 85, 86 -> "идёт снег"
                95, 96, 99 -> "гроза"
                else -> "без существенных осадков"
            }
        } else {
            when (code) {
                0 -> "clear sky"
                1, 2 -> "partly cloudy"
                3 -> "overcast"
                45, 48 -> "foggy"
                51, 53, 55, 61, 63, 65, 80, 81, 82 -> "raining"
                71, 73, 75, 77, 85, 86 -> "snowing"
                95, 96, 99 -> "thunderstorm"
                else -> "dry conditions"
            }
        }
    }

    private fun fallbackNetworkError(isRu: Boolean): String {
        return if (isRu) {
            "Не удалось получить данные из сети. Попробуйте позже."
        } else {
            "Unable to fetch data right now. Please try again later."
        }
    }
}
