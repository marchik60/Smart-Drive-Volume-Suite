package com.smartvolume.pro.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class OnlineAssistantHelper(private val context: Context) {

    private val appCtx = context.applicationContext
    private val ioExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var tts: TextToSpeech? = null

    @Volatile
    private var ttsReady = false

    @Volatile
    private var pendingUtterance: Pair<String, String?>? = null

    init {
        initTts()
    }

    private fun initTts() {
        runCatching {
            tts = TextToSpeech(appCtx) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val lang = if (SettingsStore.resolveVoiceLocaleTag().startsWith("ru", true)) {
                        Locale("ru", "RU")
                    } else {
                        Locale.US
                    }
                    tts?.language = lang
                    tts?.setSpeechRate(1.03f)
                    ttsReady = true
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            VoiceSessionBridge.arbiter?.prepareSpeechVolume()
                            VoiceSessionBridge.setSpeaking(true)
                        }

                        override fun onDone(utteranceId: String?) {
                            VoiceSessionBridge.arbiter?.restoreDuckAfterSpeech()
                            VoiceSessionBridge.setSpeaking(false)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            VoiceSessionBridge.arbiter?.restoreDuckAfterSpeech()
                            VoiceSessionBridge.setSpeaking(false)
                        }
                    })

                    pendingUtterance?.let { (text, prefix) ->
                        pendingUtterance = null
                        speakInternal(text, prefix)
                    }
                }
            }
        }.onFailure {
            AppLog.w("VOICE-TTS", "Ошибка инициализации TTS: ${it.message}")
        }
    }

    fun handleQuery(query: String) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            VoiceSessionBridge.setBusy(false)
            return
        }

        if (!isInternetAvailable(appCtx)) {
            speakInternal(
                AppStrings.tr(
                    "Нет подключения к интернету для поиска ответа.",
                    "No internet connection to search for the answer."
                ),
                null
            )
            return
        }

        VoiceSessionBridge.setBusy(true)
        ioExecutor.execute {
            try {
                val isRu = SettingsStore.resolveVoiceLocaleTag().startsWith("ru", ignoreCase = true)
                val lower = cleanQuery.lowercase(Locale.ROOT)

                val answer = when {
                    containsAny(lower, "погод", "температур", "прогноз", "weather", "temperature", "forecast") -> {
                        fetchWeatherAnswer(lower, isRu)
                    }
                    containsAny(lower, "курс", "доллар", "евро", "юан", "валют", "exchange", "dollar", "euro") -> {
                        fetchCurrencyAnswer(lower, isRu)
                    }
                    else -> {
                        fetchWikipediaAnswer(cleanQuery, isRu)
                    }
                }

                VoiceSessionBridge.setBusy(false)
                speakInternal(answer, null)
            } catch (t: Throwable) {
                AppLog.w("ONLINE", "Ошибка онлайн-помощника: ${t.message}")
                VoiceSessionBridge.setBusy(false)
                speakInternal(
                    AppStrings.tr(
                        "Не удалось получить ответ от сервера.",
                        "Failed to get an answer from the server."
                    ),
                    null
                )
            }
        }
    }

    fun speakClarification(question: String, contextPrefix: String) {
        speakInternal(question, contextPrefix)
    }

    fun stopSpeaking() {
        pendingUtterance = null
        runCatching { tts?.stop() }
        VoiceSessionBridge.setSpeaking(false)
        VoiceSessionBridge.setBusy(false)
    }

    private fun speakInternal(text: String, clarificationPrefix: String?) {
        if (text.isBlank()) return
        AppLog.i("VOICE-ANS", "Ответ ассистента: $text")
        SettingsStore.lastVoiceHeardText = text

        val engine = tts
        if (engine == null || !ttsReady) {
            pendingUtterance = text to clarificationPrefix
            initTts()
            return
        }

        val lang = if (SettingsStore.resolveVoiceLocaleTag().startsWith("ru", true)) {
            Locale("ru", "RU")
        } else {
            Locale.US
        }
        runCatching { engine.language = lang }

        val utteranceId = UUID.randomUUID().toString()
        val params = Bundle()
        VoiceSessionBridge.arbiter?.prepareSpeechVolume()
        VoiceSessionBridge.setSpeaking(true)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)

        if (clarificationPrefix != null) {
            val estSpeechMs = (text.length * 68L).coerceIn(1_500L, 5_500L)
            VoiceSessionBridge.openClarificationWindow(clarificationPrefix, estSpeechMs)
        }
    }

    private fun fetchWeatherAnswer(query: String, isRu: Boolean): String {
        val city = extractCityFromWeatherQuery(query).ifBlank {
            if (isRu) "Москва" else "Moscow"
        }
        val geo = geocodeCity(city, isRu)
            ?: return if (isRu) {
                "Не удалось найти город $city для прогноза погоды."
            } else {
                "Could not find city $city for weather forecast."
            }

        val (lat, lon, resolvedName) = geo
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,apparent_temperature,wind_speed_10m,weather_code&wind_speed_unit=ms"
        val body = httpGet(url)
            ?: return if (isRu) "Сервис погоды временно недоступен." else "Weather service is temporarily unavailable."

        val current = JSONObject(body).optJSONObject("current")
            ?: return if (isRu) "Нет данных о текущей погоде." else "No current weather data available."

        val temp = current.optDouble("temperature_2m", Double.NaN)
        val feels = current.optDouble("apparent_temperature", Double.NaN)
        val wind = current.optDouble("wind_speed_10m", Double.NaN)
        val code = current.optInt("weather_code", 0)

        if (temp.isNaN()) {
            return if (isRu) "Не удалось прочитать температуру." else "Could not read temperature."
        }

        val tempInt = temp.roundToInt()
        val feelsInt = if (feels.isNaN()) tempInt else feels.roundToInt()
        val windInt = if (wind.isNaN()) 0 else wind.roundToInt()
        val desc = decodeWeatherCode(code, isRu)

        return if (isRu) {
            "Сейчас в городе $resolvedName $desc, температура ${formatSignedTemp(tempInt)} градусов, ощущается как ${formatSignedTemp(feelsInt)}, ветер $windInt метров в секунду."
        } else {
            "Currently in $resolvedName it is $desc, temperature $tempInt degrees, feels like $feelsInt, wind $windInt meters per second."
        }
    }

    private fun formatSignedTemp(t: Int): String = if (t > 0) "плюс $t" else "$t"

    private fun decodeWeatherCode(code: Int, isRu: Boolean): String {
        return if (isRu) {
            when (code) {
                0 -> "ясно"
                1, 2 -> "переменная облачность"
                3 -> "пасмурно"
                45, 48 -> "туман"
                51, 53, 55, 61, 63, 65, 80, 81, 82 -> "дождь"
                71, 73, 75, 77, 85, 86 -> "снег"
                95, 96, 99 -> "гроза"
                else -> "облачно"
            }
        } else {
            when (code) {
                0 -> "clear sky"
                1, 2 -> "partly cloudy"
                3 -> "overcast"
                45, 48 -> "foggy"
                51, 53, 55, 61, 63, 65, 80, 81, 82 -> "rainy"
                71, 73, 75, 77, 85, 86 -> "snowy"
                95, 96, 99 -> "thunderstorm"
                else -> "cloudy"
            }
        }
    }

    private fun fetchCurrencyAnswer(query: String, isRu: Boolean): String {
        val body = httpGet("https://www.cbr-xml-daily.ru/daily_json.js")
            ?: return if (isRu) "Не удалось загрузить курсы валют." else "Failed to load currency rates."
        val valute = JSONObject(body).optJSONObject("Valute")
            ?: return if (isRu) "Данные по валютам не найдены." else "Currency data not found."

        val usd = valute.optJSONObject("USD")?.optDouble("Value", Double.NaN) ?: Double.NaN
        val eur = valute.optJSONObject("EUR")?.optDouble("Value", Double.NaN) ?: Double.NaN
        val cny = valute.optJSONObject("CNY")?.optDouble("Value", Double.NaN) ?: Double.NaN

        return if (isRu) {
            when {
                query.contains("евро") && !eur.isNaN() ->
                    "Официальный курс евро: ${String.format(Locale("ru"), "%.2f", eur)} рублей."
                query.contains("юан") && !cny.isNaN() ->
                    "Официальный курс юаня: ${String.format(Locale("ru"), "%.2f", cny)} рублей."
                !usd.isNaN() && !eur.isNaN() ->
                    "Курс доллара: ${String.format(Locale("ru"), "%.2f", usd)} рублей, евро: ${String.format(Locale("ru"), "%.2f", eur)} рублей."
                else -> "Не удалось определить курс валюты."
            }
        } else {
            if (!usd.isNaN() && !eur.isNaN()) {
                "USD rate is ${String.format(Locale.US, "%.2f", usd)} rubles, EUR is ${String.format(Locale.US, "%.2f", eur)} rubles."
            } else {
                "Currency rate unavailable."
            }
        }
    }

    private fun fetchWikipediaAnswer(rawQuery: String, isRu: Boolean): String {
        val topic = stripQuestionPrefix(rawQuery).ifBlank { rawQuery }
        val lang = if (isRu) "ru" else "en"
        val encoded = URLEncoder.encode(topic, "UTF-8")

        val searchUrl = "https://$lang.wikipedia.org/w/api.php?action=opensearch&search=$encoded&limit=1&namespace=0&format=json"
        val searchBody = httpGet(searchUrl)
        val bestTitle = runCatching {
            val arr = org.json.JSONArray(searchBody ?: "[]")
            arr.optJSONArray(1)?.optString(0).orEmpty()
        }.getOrDefault("").ifBlank { topic }

        val titleEncoded = URLEncoder.encode(bestTitle.replace(' ', '_'), "UTF-8")
        val summaryUrl = "https://$lang.wikipedia.org/api/rest_v1/page/summary/$titleEncoded"
        val summaryBody = httpGet(summaryUrl)
            ?: return if (isRu) {
                "По запросу «$topic» точной справки не найдено."
            } else {
                "No summary found for \"$topic\"."
            }

        val extract = JSONObject(summaryBody).optString("extract", "").trim()
        if (extract.isBlank()) {
            return if (isRu) "Не удалось найти описание по теме «$topic»." else "No description found for \"$topic\"."
        }

        // Берём первые 2 предложения, чтобы ответ звучал лаконично в машине или душе
        val sentences = extract.split(Regex("(?<=[.!?])\\s+")).take(2).joinToString(" ")
        return sentences.take(340)
    }

    private fun extractCityFromWeatherQuery(query: String): String {
        val cleaned = query
            .lowercase(Locale.ROOT)
            .replace('ё', 'е')
            .replace(Regex("[^a-zа-я0-9\\s-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        val regexRu = Regex("(?:погода|прогноз|температура)\\s+(?:в|во|на)\\s+([а-яa-z\\s-]{2,35})")
        regexRu.find(cleaned)?.groupValues?.getOrNull(1)?.let { candidate ->
            val trimmed = candidate
                .replace(Regex("\\b(сегодня|сейчас|завтра|на завтра|утром|вечером|днем|ночью|на улице|городе)\\b"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (trimmed.length >= 2) return normalizeRussianCityCase(trimmed)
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

    private fun normalizeRussianCityCase(rawCity: String): String {
        val special = mapOf(
            "москве" to "москва",
            "питере" to "санкт-петербург",
            "санкт петербурге" to "санкт-петербург",
            "петербурге" to "санкт-петербург",
            "барановичах" to "барановичи",
            "сочи" to "сочи",
            "твери" to "тверь",
            "казани" to "казань",
            "перми" to "пермь",
            "рязани" to "рязань",
            "астрахани" to "астрахань",
            "тюмени" to "тюмень",
            "туле" to "тула",
            "уфе" to "уфа",
            "самаре" to "самара",
            "минске" to "минск",
            "гродно" to "гродно",
            "бресте" to "брест",
            "гомеле" to "гомель",
            "витебске" to "витебск",
            "могилеве" to "могилев",
            "ногинске" to "ногинск",
            "электростали" to "электросталь",
            "рыбинске" to "рыбинск",
            "ярославле" to "ярославль"
        )
        special[rawCity]?.let { return it }

        return when {
            rawCity.endsWith("ске") -> rawCity.dropLast(1)
            rawCity.endsWith("граде") -> rawCity.dropLast(1)
            rawCity.endsWith("бурге") -> rawCity.dropLast(1)
            rawCity.endsWith("ове") -> rawCity.dropLast(1) + "о"
            rawCity.endsWith("еве") -> rawCity.dropLast(1) + "о"
            rawCity.endsWith("ине") -> rawCity.dropLast(1) + "о"
            rawCity.endsWith("е") && rawCity.length >= 5 -> rawCity.dropLast(1)
            else -> rawCity
        }
    }

    private fun geocodeCity(city: String, isRu: Boolean): Triple<Double, Double, String>? {
        val encoded = URLEncoder.encode(city, "UTF-8")
        val lang = if (isRu) "ru" else "en"
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=3&language=$lang&format=json"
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

    private fun stripQuestionPrefix(query: String): String {
        return query
            .lowercase(Locale.ROOT)
            .replace(Regex("\\b(пожалуйста|быстро|срочно|мне|нам)\\b"), " ")
            .replace(
                Regex("^(скажи|подскажи|расскажи|ответь|объясни|что такое|кто такой|кто такая|где находится|сколько|когда|почему|зачем|что за|найди|поищи|what is|who is|where is|tell me about|search for)\\s+"),
                ""
            )
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun httpGet(urlStr: String): String? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 6_000
                setRequestProperty("User-Agent", "SmartDriveSuite/3.0")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                BufferedReader(InputStreamReader(conn.inputStream, StandardCharsets.UTF_8)).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun containsAny(text: String, vararg patterns: String): Boolean {
        return patterns.any { text.contains(it) }
    }
}
