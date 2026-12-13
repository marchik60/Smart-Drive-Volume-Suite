package com.smartvolume.pro.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

class OnlineAssistantHelper(private val context: Context) {

    private val appCtx = context.applicationContext
    private val audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var tts: TextToSpeech? = null

    @Volatile
    private var ttsReady = false

    @Volatile
    private var ttsLangCode = ""

    @Volatile
    private var pendingSpeechText: String? = null

    @Volatile
    private var pendingClarificationPrefix: String? = null

    @Volatile
    private var savedAlarmStreamVol: Int = -1

    private val speechStream = AudioManager.STREAM_ALARM

    private val speechTimeoutRunnable = Runnable {
        AppLog.w("ONLINE", "Таймаут озвучивания ответа — принудительно возвращаю управление")
        restoreSpeechStreamVolume()
        VoiceSessionBridge.setSpeaking(false)
        VoiceSessionBridge.setBusy(false)
    }

    init {
        initTts()
    }

    private fun initTts() {
        try {
            tts = TextToSpeech(appCtx) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true
                    configureTtsLanguage()
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            VoiceSessionBridge.setSpeaking(true)
                        }

                        override fun onDone(utteranceId: String?) {
                            mainHandler.removeCallbacks(speechTimeoutRunnable)
                            restoreSpeechStreamVolume()
                            VoiceSessionBridge.setSpeaking(false)
                            VoiceSessionBridge.setBusy(false)

                            val clarPrefix = pendingClarificationPrefix
                            pendingClarificationPrefix = null
                            if (!clarPrefix.isNullOrBlank()) {
                                VoiceSessionBridge.openClarificationWindow(clarPrefix, 450L)
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            mainHandler.removeCallbacks(speechTimeoutRunnable)
                            restoreSpeechStreamVolume()
                            VoiceSessionBridge.setSpeaking(false)
                            VoiceSessionBridge.setBusy(false)
                        }
                    })

                    val queued = pendingSpeechText
                    pendingSpeechText = null
                    if (!queued.isNullOrBlank()) {
                        speak(queued)
                    }
                } else {
                    ttsReady = false
                    AppLog.w("ONLINE", "Ошибка инициализации TTS: $status")
                }
            }
        } catch (t: Throwable) {
            AppLog.w("ONLINE", "Не удалось запустить TTS: ${t.message}")
        }
    }

    private fun configureTtsLanguage() {
        val engine = tts ?: return
        val tag = SettingsStore.resolveVoiceLocaleTag()
        if (ttsLangCode == tag) return

        val locale = if (tag.startsWith("ru", ignoreCase = true)) {
            Locale("ru", "RU")
        } else {
            Locale.US
        }
        val res = engine.setLanguage(locale)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            AppLog.w("ONLINE", "Язык озвучивания $tag не поддерживается TTS")
        } else {
            ttsLangCode = tag
            engine.setSpeechRate(1.02f)
            engine.setPitch(1.0f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                engine.setAudioAttributes(attrs)
            }
        }
    }

    fun handleQuery(rawQuery: String) {
        val query = rawQuery.trim()
        if (query.isBlank()) return

        if (!SettingsStore.onlineAssistantEnabled && !SettingsStore.isProActive) {
            AppLog.w("ONLINE", "Онлайн-помощник отключён (isProActive=${SettingsStore.isProActive}, enabled=${SettingsStore.onlineAssistantEnabled})")
            VoiceSessionBridge.setBusy(false)
            return
        }

        VoiceSessionBridge.setBusy(true)
        SettingsStore.voiceEngineStatus = AppStrings.tr(
            "Ищу ответ в интернете...",
            "Searching online..."
        )

        executor.execute {
            try {
                val answer = resolveAnswer(query)
                val finalAnswer = answer.ifBlank {
                    AppStrings.tr(
                        "Извините, по этому запросу не удалось найти точный ответ.",
                        "Sorry, I couldn't find an exact answer for that query."
                    )
                }

                SettingsStore.lastVoiceHeardText = "${SettingsStore.voiceWakeWord}: $query → $finalAnswer"
                AppLog.i("ONLINE", "Ответ на «$query»: $finalAnswer")

                if (SettingsStore.voiceTtsFeedback) {
                    speak(finalAnswer)
                } else {
                    VoiceSessionBridge.setBusy(false)
                }
            } catch (t: Throwable) {
                AppLog.e("ONLINE", "Ошибка онлайн-поиска: ${t.message}")
                val errText = AppStrings.tr(
                    "Нет связи с интернетом для поиска ответа.",
                    "No internet connection to search for an answer."
                )
                if (SettingsStore.voiceTtsFeedback) {
                    speak(errText)
                } else {
                    VoiceSessionBridge.setBusy(false)
                }
            } finally {
                SettingsStore.voiceEngineStatus = AppStrings.tr(
                    "Микрофон активен — жду «${SettingsStore.voiceWakeWord}»",
                    "Mic active — waiting for \"${SettingsStore.voiceWakeWord}\""
                )
            }
        }
    }

    fun speakClarification(question: String, contextPrefix: String) {
        pendingClarificationPrefix = contextPrefix
        VoiceSessionBridge.setBusy(true)
        speak(question)
    }

    private fun prepareSpeechStreamVolume() {
        try {
            val curAlarm = audioManager.getStreamVolume(speechStream)
            val targetAlarm = VoiceSessionBridge.arbiter?.getPreferredAssistantSpeechVolume(speechStream)
                ?: curAlarm.coerceAtLeast(3)
            if (curAlarm != targetAlarm) {
                savedAlarmStreamVol = curAlarm
                audioManager.setStreamVolume(speechStream, targetAlarm, 0)
            } else {
                savedAlarmStreamVol = -1
            }
        } catch (t: Throwable) {
            AppLog.w("ONLINE", "Не удалось выставить громкость речи ассистента: ${t.message}")
        }
    }

    private fun restoreSpeechStreamVolume() {
        val prev = savedAlarmStreamVol
        savedAlarmStreamVol = -1
        if (prev >= 0) {
            runCatching {
                audioManager.setStreamVolume(speechStream, prev, 0)
            }
        }
    }

    private fun speak(text: String) {
        val cleanForSpeech = sanitizeForSpeech(text)
        if (cleanForSpeech.isBlank()) {
            VoiceSessionBridge.setSpeaking(false)
            VoiceSessionBridge.setBusy(false)
            return
        }

        mainHandler.post {
            val engine = tts
            if (engine == null || !ttsReady) {
                pendingSpeechText = cleanForSpeech
                initTts()
                mainHandler.postDelayed({
                    if (pendingSpeechText != null) {
                        pendingSpeechText = null
                        VoiceSessionBridge.setSpeaking(false)
                        VoiceSessionBridge.setBusy(false)
                    }
                }, 4_000L)
                return@post
            }

            configureTtsLanguage()
            prepareSpeechStreamVolume()
            VoiceSessionBridge.setSpeaking(true)

            val estimatedMs = (cleanForSpeech.length * 85L + 3_500L).coerceIn(5_000L, 28_000L)
            mainHandler.removeCallbacks(speechTimeoutRunnable)
            mainHandler.postDelayed(speechTimeoutRunnable, estimatedMs)

            val params = Bundle().apply {
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, speechStream)
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            }
            val utteranceId = "smartdrive_ans_${System.currentTimeMillis()}"
            val res = engine.speak(cleanForSpeech, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            if (res == TextToSpeech.ERROR) {
                mainHandler.removeCallbacks(speechTimeoutRunnable)
                restoreSpeechStreamVolume()
                VoiceSessionBridge.setSpeaking(false)
                VoiceSessionBridge.setBusy(false)
                AppLog.w("ONLINE", "TTS вернул ошибку при запуске речи")
            }
        }
    }

    fun stopSpeaking() {
        mainHandler.removeCallbacks(speechTimeoutRunnable)
        pendingSpeechText = null
        pendingClarificationPrefix = null
        runCatching { tts?.stop() }
        restoreSpeechStreamVolume()
        VoiceSessionBridge.setSpeaking(false)
        VoiceSessionBridge.setBusy(false)
    }

    fun shutdown() {
        stopSpeaking()
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
        runCatching { executor.shutdownNow() }
    }

    private fun resolveAnswer(query: String): String {
        val low = query.lowercase(Locale.ROOT)
        val isRu = SettingsStore.resolveVoiceLocaleTag().startsWith("ru", ignoreCase = true)

        if (containsAny(low, "погод", "температур", "дожд", "снег", "прогноз", "weather", "forecast", "temperature")) {
            fetchWeatherAnswer(query, isRu)?.let { return it }
        }

        if (containsAny(low, "курс", "доллар", "евро", "юан", "валют", "биткоин", "bitcoin", "dollar", "euro", "exchange rate")) {
            fetchCurrencyAnswer(low, isRu)?.let { return it }
        }

        fetchWikipediaSummary(query, isRu)?.let { return it }
        fetchDuckDuckGoInstant(query, isRu)?.let { return it }

        if (!isRu) {
            fetchWikipediaSummary(query, true)?.let { return it }
        }

        return ""
    }

    private fun fetchWeatherAnswer(query: String, isRu: Boolean): String? {
        val city = extractCityFromWeatherQuery(query)
        var lat = SettingsStore.lastLatitude
        var lon = SettingsStore.lastLongitude
        var resolvedPlace = ""

        if (city.isNotBlank()) {
            val geo = geocodeCity(city, isRu)
            if (geo != null) {
                lat = geo.first
                lon = geo.second
                resolvedPlace = geo.third
            }
        }

        if (lat == null || lon == null || (abs(lat) < 0.001 && abs(lon) < 0.001)) {
            if (city.isBlank()) {
                return if (isRu) {
                    "Не удалось определить текущие координаты. Назовите город, например: погода в Москве."
                } else {
                    "Current GPS location is unavailable. Please specify a city, for example: weather in London."
                }
            }
            return null
        }

        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m&wind_speed_unit=ms&timezone=auto"
        val body = httpGet(url) ?: return null
        val json = JSONObject(body)
        val current = json.optJSONObject("current") ?: return null

        val temp = current.optDouble("temperature_2m", Double.NaN)
        val feels = current.optDouble("apparent_temperature", Double.NaN)
        val wind = current.optDouble("wind_speed_10m", Double.NaN)
        val code = current.optInt("weather_code", -1)
        if (temp.isNaN()) return null

        val tempInt = temp.roundToInt()
        val feelsInt = if (!feels.isNaN()) feels.roundToInt() else tempInt
        val windInt = if (!wind.isNaN()) wind.roundToInt() else 0
        val desc = decodeWeatherCode(code, isRu)

        val placeLabel = when {
            resolvedPlace.isNotBlank() -> if (isRu) "в городе $resolvedPlace" else "in $resolvedPlace"
            city.isNotBlank() -> if (isRu) "в городе $city" else "in $city"
            else -> if (isRu) "по текущему местоположению" else "at your current location"
        }

        return if (isRu) {
            "Сейчас $placeLabel $desc, температура ${formatSignedTemp(tempInt)} градусов, ощущается как ${formatSignedTemp(feelsInt)}, ветер $windInt метров в секунду."
        } else {
            "Currently $placeLabel it is $desc, temperature $tempInt degrees Celsius, feels like $feelsInt, wind $windInt meters per second."
        }
    }

    private fun extractCityFromWeatherQuery(query: String): String {
        val cleaned = query
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-zа-яё0-9\\s-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        val regexRu = Regex("(?:погода|прогноз|температура)\\s+(?:в|во|на)\\s+([а-яёa-z\\s-]{2,35})")
        regexRu.find(cleaned)?.groupValues?.getOrNull(1)?.let { candidate ->
            val trimmed = candidate
                .replace(Regex("\\b(сегодня|сейчас|завтра|на завтра|утром|вечером)\\b"), "")
                .trim()
            if (trimmed.length >= 2) return trimmed
        }

        val regexEn = Regex("(?:weather|forecast|temperature)\\s+(?:in|for|at)\\s+([a-z\\s-]{2,35})")
        regexEn.find(cleaned)?.groupValues?.getOrNull(1)?.let { candidate ->
            val trimmed = candidate
                .replace(Regex("\\b(today|now|tomorrow)\\b"), "")
                .trim()
            if (trimmed.length >= 2) return trimmed
        }

        return ""
    }

    private fun geocodeCity(city: String, isRu: Boolean): Triple<Double, Double, String>? {
        val encoded = URLEncoder.encode(city, "UTF-8")
        val lang = if (isRu) "ru" else "en"
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=$lang&format=json"
        val body = httpGet(url) ?: return null
        val results = JSONObject(body).optJSONArray("results") ?: return null
        if (results.length() == 0) return null
        val first = results.getJSONObject(0)
        val lat = first.optDouble("latitude", Double.NaN)
        val lon = first.optDouble("longitude", Double.NaN)
        val name = first.optString("name", city)
        if (lat.isNaN() || lon.isNaN()) return null
        return Triple(lat, lon, name)
    }

    private fun fetchCurrencyAnswer(lowQuery: String, isRu: Boolean): String? {
        val body = httpGet("https://www.cbr-xml-daily.ru/daily_json.js") ?: return null
        val valute = JSONObject(body).optJSONObject("Valute") ?: return null

        val usd = valute.optJSONObject("USD")?.optDouble("Value", Double.NaN) ?: Double.NaN
        val eur = valute.optJSONObject("EUR")?.optDouble("Value", Double.NaN) ?: Double.NaN
        val cny = valute.optJSONObject("CNY")?.optDouble("Value", Double.NaN) ?: Double.NaN

        if (usd.isNaN() && eur.isNaN()) return null

        return when {
            lowQuery.contains("евро") || lowQuery.contains("euro") -> {
                if (eur.isNaN()) return null
                val fmt = String.format(Locale.US, "%.2f", eur)
                if (isRu) "Официальный курс евро составляет $fmt рубля." else "The official Euro rate is $fmt Russian rubles."
            }
            lowQuery.contains("юан") || lowQuery.contains("yuan") -> {
                if (cny.isNaN()) return null
                val fmt = String.format(Locale.US, "%.2f", cny)
                if (isRu) "Официальный курс китайского юаня составляет $fmt рубля." else "The official Chinese Yuan rate is $fmt Russian rubles."
            }
            else -> {
                val usdFmt = String.format(Locale.US, "%.2f", usd)
                val eurFmt = if (!eur.isNaN()) String.format(Locale.US, "%.2f", eur) else ""
                if (isRu) {
                    if (eurFmt.isNotEmpty()) {
                        "Курс доллара США — $usdFmt рубля, курс евро — $eurFmt рубля."
                    } else {
                        "Официальный курс доллара США — $usdFmt рубля."
                    }
                } else {
                    "The US Dollar rate is $usdFmt rubles, and the Euro rate is $eurFmt rubles."
                }
            }
        }
    }

    private fun fetchWikipediaSummary(query: String, isRu: Boolean): String? {
        val lang = if (isRu) "ru" else "en"
        val cleanTopic = stripQuestionPrefix(query)
        if (cleanTopic.length < 2) return null

        val encodedSearch = URLEncoder.encode(cleanTopic, "UTF-8")
        val searchUrl = "https://$lang.wikipedia.org/w/api.php?action=opensearch&search=$encodedSearch&limit=1&namespace=0&format=json"
        val searchBody = httpGet(searchUrl) ?: return null
        val arr = JSONArray(searchBody)
        val titles = arr.optJSONArray(1) ?: return null
        if (titles.length() == 0) return null

        val bestTitle = titles.optString(0, "").trim()
        if (bestTitle.isBlank()) return null

        val encodedTitle = URLEncoder.encode(bestTitle.replace(' ', '_'), "UTF-8")
        val summaryUrl = "https://$lang.wikipedia.org/api/rest_v1/page/summary/$encodedTitle"
        val summaryBody = httpGet(summaryUrl) ?: return null
        val extract = JSONObject(summaryBody).optString("extract", "").trim()
        if (extract.isBlank()) return null

        return shortenToTwoSentences(extract, maxChars = 280)
    }

    private fun fetchDuckDuckGoInstant(query: String, isRu: Boolean): String? {
        val cleanTopic = stripQuestionPrefix(query)
        val encoded = URLEncoder.encode(cleanTopic, "UTF-8")
        val kl = if (isRu) "ru-ru" else "us-en"
        val url = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1&kl=$kl"
        val body = httpGet(url) ?: return null
        val json = JSONObject(body)

        val abstractText = json.optString("AbstractText", "").trim()
        if (abstractText.isNotBlank()) {
            return shortenToTwoSentences(abstractText, maxChars = 280)
        }

        val answer = json.optString("Answer", "").trim()
        if (answer.isNotBlank()) {
            return shortenToTwoSentences(answer, maxChars = 240)
        }

        return null
    }

    private fun stripQuestionPrefix(query: String): String {
        return query
            .lowercase(Locale.ROOT)
            .replace(
                Regex("^(скажи|подскажи|расскажи|что такое|кто такой|кто такая|где находится|сколько|когда|почему|зачем|что за|найди|поищи|what is|who is|where is|tell me about|search for)\\s+"),
                ""
            )
            .trim()
    }

    private fun shortenToTwoSentences(text: String, maxChars: Int): String {
        val noParens = text.replace(Regex("\\s*\\([^)]*\\)"), "")
        val normalized = noParens.replace(Regex("\\s+"), " ").trim()
        val sentences = normalized.split(Regex("(?<=[.!?])\\s+"))
        val sb = StringBuilder()
        for (s in sentences) {
            if (s.isBlank()) continue
            if (sb.isNotEmpty() && sb.length + s.length + 1 > maxChars) break
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(s)
            if (sb.length >= 110) break
        }
        val res = sb.toString().trim()
        return if (res.isNotBlank()) res else normalized.take(maxChars).trimEnd() + "..."
    }

    private fun sanitizeForSpeech(text: String): String {
        return text
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("[*_#`~\\[\\]<>]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun formatSignedTemp(t: Int): String {
        return when {
            t > 0 -> "плюс $t"
            t < 0 -> "минус ${abs(t)}"
            else -> "ноль"
        }
    }

    private fun decodeWeatherCode(code: Int, isRu: Boolean): String {
        return if (isRu) {
            when (code) {
                0 -> "ясно"
                1, 2 -> "малооблачно"
                3 -> "пасмурно"
                45, 48 -> "туман"
                51, 53, 55 -> "морось"
                61, 63, 65 -> "дождь"
                66, 67 -> "ледяной дождь"
                71, 73, 75, 77 -> "снег"
                80, 81, 82 -> "ливень"
                85, 86 -> "снегопад"
                95, 96, 99 -> "гроза"
                else -> "переменная облачность"
            }
        } else {
            when (code) {
                0 -> "clear sky"
                1, 2 -> "partly cloudy"
                3 -> "overcast"
                45, 48 -> "foggy"
                51, 53, 55 -> "drizzle"
                61, 63, 65 -> "rain"
                71, 73, 75, 77 -> "snow"
                80, 81, 82 -> "rain showers"
                95, 96, 99 -> "thunderstorm"
                else -> "variable clouds"
            }
        }
    }

    private fun httpGet(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            var currentUrl = urlStr
            var redirects = 0
            while (redirects < 4) {
                val c = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 10_000
                    instanceFollowRedirects = true
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "SmartDriveAssistant/2.0 (Android)")
                }
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location")
                    c.disconnect()
                    if (loc.isNullOrBlank()) return null
                    currentUrl = loc
                    redirects++
                } else {
                    conn = c
                    break
                }
            }

            val activeConn = conn ?: return null
            val code = activeConn.responseCode
            if (code !in 200..299) {
                AppLog.w("ONLINE", "HTTP $code для $urlStr")
                return null
            }

            BufferedReader(InputStreamReader(activeConn.inputStream, Charsets.UTF_8)).use { reader ->
                reader.readText()
            }
        } catch (t: Throwable) {
            AppLog.w("ONLINE", "Сбой запроса $urlStr: ${t.message}")
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun containsAny(text: String, vararg keys: String): Boolean {
        return keys.any { text.contains(it) }
    }
}
