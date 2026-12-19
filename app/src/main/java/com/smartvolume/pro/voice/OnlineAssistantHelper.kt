package com.smartvolume.pro.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.Html
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.pro.ProDriveFeaturesManager
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt

class OnlineAssistantHelper(
    private val context: Context,
    private val onBeforeSpeak: () -> Unit = {},
    private val onAfterSpeak: () -> Unit = {},
    private val onSpeechDone: () -> Unit = {},
    private val onFollowUpWindow: (Long) -> Unit = {}
) {
    private val appCtx = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    @Volatile
    private var pendingFollowUpDelayMs: Long = 0L

    @Volatile
    private var pendingClarificationCallback: ((Long) -> Unit)? = null

    private val safetyReleaseRunnable = Runnable {
        VoiceSessionBridge.setSpeaking(false)
        VoiceSessionBridge.setBusy(false)
        onAfterSpeak()
        onSpeechDone()
    }

    init {
        val listener = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = tts?.setLanguage(Locale("ru", "RU"))
                ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
                if (!ttsReady) {
                    val fallbackRes = tts?.setLanguage(Locale.getDefault())
                    ttsReady = fallbackRes != TextToSpeech.LANG_MISSING_DATA && fallbackRes != TextToSpeech.LANG_NOT_SUPPORTED
                }
                tts?.setSpeechRate(1.04f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        VoiceSessionBridge.setSpeaking(true)
                        onBeforeSpeak()
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.removeCallbacks(safetyReleaseRunnable)
                        VoiceSessionBridge.setSpeaking(false)
                        VoiceSessionBridge.setBusy(false)

                        val clarCb = pendingClarificationCallback
                        pendingClarificationCallback = null
                        if (clarCb != null) {
                            mainHandler.post { clarCb(0L) }
                            return
                        }

                        val followUpDelay = pendingFollowUpDelayMs
                        pendingFollowUpDelayMs = 0L
                        onAfterSpeak()
                        onSpeechDone()
                        if (followUpDelay > 0L) {
                            onFollowUpWindow(0L)
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.removeCallbacks(safetyReleaseRunnable)
                        VoiceSessionBridge.setSpeaking(false)
                        VoiceSessionBridge.setBusy(false)
                        pendingFollowUpDelayMs = 0L
                        pendingClarificationCallback = null
                        onAfterSpeak()
                        onSpeechDone()
                    }
                })
            }
        }
        tts = runCatching {
            TextToSpeech(appCtx, listener, "com.google.android.tts")
        }.getOrElse {
            TextToSpeech(appCtx, listener)
        }
    }

    fun shutdown() {
        mainHandler.removeCallbacks(safetyReleaseRunnable)
        pendingClarificationCallback = null
        pendingFollowUpDelayMs = 0L
        VoiceSessionBridge.setSpeaking(false)
        VoiceSessionBridge.setBusy(false)
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        ttsReady = false
    }

    fun speakClarificationPrompt(questionText: String, onPromptSpoken: (Long) -> Unit) {
        VoiceSessionBridge.setBusy(true)
        onBeforeSpeak()
        pendingClarificationCallback = onPromptSpoken
        speakReply(questionText, openFollowUpAfter = false)
    }

    fun askQuestion(rawQuery: String) {
        val query = rawQuery.trim()
        if (query.isBlank()) return

        VoiceSessionBridge.setBusy(true)
        onBeforeSpeak()

        SettingsStore.voiceEngineStatus = AppStrings.tr(
            "Думаю над ответом...",
            "Thinking..."
        )
        AppLog.i("VOICE-AI", "Запрос ассистенту: «$query»")

        Thread {
            try {
                val answer = resolveAnswer(query)
                val isFollowUpPrompt = answer.endsWith("?")
                mainHandler.post {
                    SettingsStore.lastVoiceHeardText = "${SettingsStore.voiceWakeWord} → $query"
                    SettingsStore.voiceEngineStatus = AppStrings.tr(
                        "Отвечаю...",
                        "Speaking..."
                    )
                    speakReply(answer, openFollowUpAfter = isFollowUpPrompt)
                }
            } catch (t: Throwable) {
                AppLog.w("VOICE-AI", "Ошибка поиска ответа: ${t.message}")
                mainHandler.post {
                    speakReply(
                        AppStrings.tr(
                            "Не удалось получить ответ. Проверьте интернет.",
                            "Could not get an answer. Check internet connection."
                        ),
                        openFollowUpAfter = false
                    )
                }
            }
        }.start()
    }

    private fun resolveAnswer(query: String): String {
        val lower = query.lowercase(Locale.ROOT).replace('ё', 'е').trim()

        // 1. Локальные бортовые датчики, время и дата (работают даже без интернета)
        if (lower.contains("сколько времени") || lower.contains("который час") ||
            lower == "время" || lower.contains("текущее время")
        ) {
            val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            return AppStrings.tr("Сейчас $timeStr.", "It is $timeStr now.")
        }

        if (lower.contains("какое сегодня число") || lower.contains("какая сегодня дата") ||
            lower.contains("какой сегодня день")
        ) {
            val dateStr = SimpleDateFormat("d MMMM, EEEE", Locale("ru", "RU")).format(Date())
            return AppStrings.tr("Сегодня $dateStr.", "Today is $dateStr.")
        }

        if (lower.contains("какая скорость") || lower.contains("моя скорость") ||
            lower.contains("с какой скоростью")
        ) {
            val spd = SettingsStore.currentSpeedKmh
            return AppStrings.tr(
                "Текущая скорость $spd километров в час.",
                "Current speed is $spd kilometers per hour."
            )
        }

        if (lower.contains("температура за бортом") || lower.contains("температура на улице")) {
            val canT = SettingsStore.canOutsideTempC
            if (canT != null) {
                return AppStrings.tr(
                    "По датчику автомобиля на улице ${canT.roundToInt()} градусов.",
                    "Vehicle sensor reports ${canT.roundToInt()} degrees outside."
                )
            }
        }

        // 2. Встроенный голосовой калькулятор (работает офлайн и онлайн)
        evaluateMathQuery(lower)?.let { return it }

        val hasNet = isInternetAvailable(appCtx) || ProDriveFeaturesManager.isNetworkAvailable(appCtx)
        if (!hasNet) {
            return AppStrings.tr(
                "Нет подключения к интернету. Включите точку доступа для онлайн-ответов.",
                "No internet connection. Enable Wi-Fi hotspot for online answers."
            )
        }

        // 3. Погода (в текущей локации или в указанном городе + поддержка "завтра")
        if (lower.contains("погод") || lower.contains("прогноз") || lower.contains("градус") ||
            lower.contains("дождь") || lower.contains("снег") || lower.contains("холодно") || lower.contains("тепло")
        ) {
            fetchWeatherAnswer(lower)?.let { return it }
        }

        // 4. Курсы валют и криптовалют (ЦБ РФ + CoinGecko)
        if (lower.contains("курс") || lower.contains("доллар") || lower.contains("евро") ||
            lower.contains("юан") || lower.contains("биткоин") || lower.contains("bitcoin")
        ) {
            fetchCurrencyAnswer(lower)?.let { return it }
        }

        // 5. Энциклопедия: точный заголовок + полнотекстовый поиск по фрагментам (RU + EN)
        fetchWikipediaAnswer(query)?.let { return it }

        // 6. Fallback через DuckDuckGo Instant Answer
        fetchDuckDuckGoAnswer(query)?.let { return it }

        return AppStrings.tr(
            "Точного ответа не нашлось. Попробуйте сформулировать вопрос иначе.",
            "No exact answer found. Please try rephrasing your question."
        )
    }

    private fun evaluateMathQuery(lower: String): String? {
        return runCatching {
            val sqrtMatch = Regex("корень\\s+(?:из\\s+)?(\\d+(?:[.,]\\d+)?)").find(lower)
            if (sqrtMatch != null) {
                val n = sqrtMatch.groupValues[1].replace(',', '.').toDouble()
                if (n >= 0) {
                    val res = sqrt(n)
                    val formatted = if (res % 1.0 == 0.0) res.toLong().toString() else String.format(Locale("ru"), "%.2f", res)
                    return@runCatching "Квадратный корень из ${sqrtMatch.groupValues[1]} равен $formatted."
                }
            }

            val pctMatch = Regex("(\\d+(?:[.,]\\d+)?)\\s*(?:%|процент\\w*)\\s+от\\s+(\\d+(?:[.,]\\d+)?)").find(lower)
            if (pctMatch != null) {
                val pct = pctMatch.groupValues[1].replace(',', '.').toDouble()
                val base = pctMatch.groupValues[2].replace(',', '.').toDouble()
                val res = (base * pct) / 100.0
                val formatted = if (res % 1.0 == 0.0) res.toLong().toString() else String.format(Locale("ru"), "%.2f", res)
                return@runCatching "${pctMatch.groupValues[1]} процентов от ${pctMatch.groupValues[2]} — это $formatted."
            }

            val opMatch = Regex("(\\d+(?:[.,]\\d+)?)\\s*(плюс|\\+|минус|-|умножить на|умножить|х|x|\\*|разделить на|поделить на|делить на|/)\\s*(\\d+(?:[.,]\\d+)?)").find(lower)
            if (opMatch != null) {
                val a = opMatch.groupValues[1].replace(',', '.').toDouble()
                val op = opMatch.groupValues[2].trim()
                val b = opMatch.groupValues[3].replace(',', '.').toDouble()
                val res = when {
                    op == "+" || op == "плюс" -> a + b
                    op == "-" || op == "минус" -> a - b
                    op == "*" || op == "х" || op == "x" || op.startsWith("умнож") -> a * b
                    op == "/" || op.contains("дел") -> {
                        if (b == 0.0) return@runCatching "На ноль делить нельзя."
                        a / b
                    }
                    else -> return@runCatching null
                }
                val formatted = if (res % 1.0 == 0.0) res.toLong().toString() else String.format(Locale("ru"), "%.2f", res)
                return@runCatching "Будет $formatted."
            }
            null
        }.getOrNull()
    }

    private fun extractWeatherCity(lower: String): String? {
        val stopWords = setOf(
            "сегодня", "завтра", "послезавтра", "сейчас", "утром", "днем", "вечером", "ночью",
            "на", "выходные", "неделю", "улице", "за", "бортом", "какая", "будет", "ли", "там"
        )
        val patterns = listOf(
            Regex("(?:погода|прогноз|температура)\\s+(?:в|во)\\s+([а-яa-z\\-\\s]{2,28})"),
            Regex("(?:в|во)\\s+([а-яa-z\\-\\s]{2,28})\\s+(?:погода|прогноз|дождь|снег|тепло|холодно)")
        )
        for (regex in patterns) {
            val match = regex.find(lower) ?: continue
            val rawCity = match.groupValues[1]
                .split(" ")
                .takeWhile { it !in stopWords }
                .joinToString(" ")
                .trim()
            if (rawCity.length >= 2 && rawCity !in stopWords) {
                return normalizeRussianCityName(rawCity)
            }
        }
        return null
    }

    private fun normalizeRussianCityName(city: String): String {
        val c = city.trim()
        val exceptions = mapOf(
            "москве" to "Москва",
            "питере" to "Санкт-Петербург",
            "санкт петербурге" to "Санкт-Петербург",
            "санкт-петербурге" to "Санкт-Петербург",
            "нижнем новгороде" to "Нижний Новгород",
            "ростове на дону" to "Ростов-на-Дону",
            "набережных челнах" to "Набережные Челны",
            "минске" to "Минск",
            "киеве" to "Киев",
            "алматы" to "Алматы",
            "астане" to "Астана",
            "казани" to "Казань",
            "перми" to "Пермь",
            "твери" to "Тверь",
            "рязани" to "Рязань",
            "тюмени" to "Тюмень",
            "астрахани" to "Астрахань",
            "сочи" to "Сочи"
        )
        exceptions[c]?.let { return it }

        return when {
            c.endsWith("ске") -> c.dropLast(1)
            c.endsWith("цке") -> c.dropLast(1)
            c.endsWith("кове") -> c.dropLast(1)
            c.endsWith("городе") -> c.dropLast(1)
            c.endsWith("граде") -> c.dropLast(1)
            c.endsWith("бурге") -> c.dropLast(1)
            c.endsWith("поле") -> c.dropLast(1)
            c.endsWith("ове") || c.endsWith("еве") -> c.dropLast(1)
            c.endsWith("ине") || c.endsWith("ыне") -> c.dropLast(1)
            c.endsWith("ре") || c.endsWith("не") || c.endsWith("ле") || c.endsWith("ме") -> c.dropLast(1)
            c.endsWith("е") && c.length > 4 -> c.dropLast(1) + "а"
            c.endsWith("и") && c.length > 4 -> c.dropLast(1) + "ь"
            else -> c
        }
    }

    private fun fetchWeatherAnswer(lower: String): String? {
        return runCatching {
            val cityQuery = extractWeatherCity(lower)
            var lat = SettingsStore.lastLatitude
            var lon = SettingsStore.lastLongitude
            var resolvedPlace = ""

            if (cityQuery != null) {
                val encoded = URLEncoder.encode(cityQuery, "UTF-8")
                val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=ru&format=json"
                val geoBody = httpGet(geoUrl)
                val results = JSONObject(geoBody).optJSONArray("results")
                if (results != null && results.length() > 0) {
                    val first = results.getJSONObject(0)
                    lat = first.getDouble("latitude")
                    lon = first.getDouble("longitude")
                    resolvedPlace = first.optString("name", cityQuery)
                }
            }

            if (lat == null || lon == null) {
                return@runCatching AppStrings.tr(
                    "Не удалось определить координаты. Уточните город, например: погода в Москве.",
                    "Location unknown. Please specify a city."
                )
            }

            val isTomorrow = lower.contains("завтра")
            val url = String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m&daily=weather_code,temperature_2m_max,temperature_2m_min&wind_speed_unit=kmh&timezone=auto&forecast_days=3",
                lat,
                lon
            )
            val root = JSONObject(httpGet(url))
            val placePrefix = if (resolvedPlace.isNotBlank()) "В городе $resolvedPlace " else ""

            if (isTomorrow) {
                val daily = root.getJSONObject("daily")
                val maxT = daily.getJSONArray("temperature_2m_max").getDouble(1).roundToInt()
                val minT = daily.getJSONArray("temperature_2m_min").getDouble(1).roundToInt()
                val code = daily.getJSONArray("weather_code").getInt(1)
                val cond = weatherCodeToRussian(code)
                "${placePrefix}завтра ожидается $cond, днём до ${formatTemp(maxT)}, ночью около ${formatTemp(minT)}."
            } else {
                val cur = root.getJSONObject("current")
                val temp = cur.getDouble("temperature_2m").roundToInt()
                val feels = cur.getDouble("apparent_temperature").roundToInt()
                val wind = cur.getDouble("wind_speed_10m").roundToInt()
                val cond = weatherCodeToRussian(cur.getInt("weather_code"))
                "${placePrefix}сейчас $cond, ${formatTemp(temp)}, ощущается как ${formatTemp(feels)}, ветер $wind километров в час."
            }
        }.getOrNull()
    }

    private fun formatTemp(t: Int): String {
        val absT = kotlin.math.abs(t)
        val word = when {
            absT % 100 in 11..14 -> "градусов"
            absT % 10 == 1 -> "градус"
            absT % 10 in 2..4 -> "градуса"
            else -> "градусов"
        }
        val sign = when {
            t > 0 -> "плюс "
            t < 0 -> "минус "
            else -> ""
        }
        return "$sign$absT $word"
    }

    private fun weatherCodeToRussian(code: Int): String = when (code) {
        0 -> "ясно"
        1, 2 -> "переменная облачность"
        3 -> "пасмурно"
        45, 48 -> "туман"
        51, 53, 55, 56, 57 -> "морось"
        61, 63, 65, 80, 81, 82 -> "дождь"
        66, 67 -> "ледяной дождь"
        71, 73, 75, 77, 85, 86 -> "снег"
        95, 96, 99 -> "гроза"
        else -> "облачно"
    }

    private fun fetchCurrencyAnswer(lower: String): String? {
        return runCatching {
            if (lower.contains("биткоин") || lower.contains("bitcoin")) {
                val btcJson = JSONObject(
                    httpGet("https://api.coingecko.com/api/v3/simple/price?ids=bitcoin&vs_currencies=usd,rub")
                )
                val btc = btcJson.getJSONObject("bitcoin")
                val usd = btc.getInt("usd")
                val rub = btc.getLong("rub")
                return@runCatching "Курс биткоина сейчас $usd долларов, или около $rub рублей."
            }

            val cbr = JSONObject(httpGet("https://www.cbr-xml-daily.ru/daily_json.js"))
            val valute = cbr.getJSONObject("Valute")
            val usd = valute.getJSONObject("USD").getDouble("Value")
            val eur = valute.getJSONObject("EUR").getDouble("Value")
            val cny = valute.getJSONObject("CNY").getDouble("Value")

            when {
                lower.contains("евро") -> String.format(Locale("ru"), "Официальный курс евро: %.2f рублей.", eur)
                lower.contains("юан") -> String.format(Locale("ru"), "Официальный курс юаня: %.2f рублей.", cny)
                lower.contains("доллар") -> String.format(Locale("ru"), "Официальный курс доллара: %.2f рублей.", usd)
                else -> String.format(
                    Locale("ru"),
                    "Курс Центробанка: доллар %.2f рублей, евро %.2f рублей.",
                    usd,
                    eur
                )
            }
        }.getOrNull()
    }

    private fun fetchWikipediaAnswer(rawQuery: String): String? {
        return runCatching {
            val cleanedTopic = rawQuery.lowercase(Locale.ROOT)
                .replace(
                    Regex("^(что такое|кто такой|кто такая|кто такие|расскажи про|расскажи о|расскажи|объясни|что значит|почему|зачем|как работает|чем отличается|найди|погугли|подскажи|скажи|ответь)\\s+"),
                    ""
                )
                .replace("?", "")
                .trim()
            if (cleanedTopic.length < 2) return@runCatching null

            val encoded = URLEncoder.encode(cleanedTopic, "UTF-8")

            // Попытка 1: Поиск по заголовкам русской Википедии
            val searchUrl = "https://ru.wikipedia.org/w/api.php?action=opensearch&search=$encoded&limit=3&namespace=0&format=json"
            val arr = JSONArray(httpGet(searchUrl))
            val titles = arr.optJSONArray(1)
            if (titles != null && titles.length() > 0) {
                val bestTitle = titles.getString(0)
                val titleEncoded = URLEncoder.encode(bestTitle.replace(" ", "_"), "UTF-8")
                val summaryJson = JSONObject(httpGet("https://ru.wikipedia.org/api/rest_v1/page/summary/$titleEncoded"))
                val extract = summaryJson.optString("extract", "").trim()
                if (extract.isNotBlank() && summaryJson.optString("type") != "disambiguation") {
                    return@runCatching shortenForSpeech(extract, maxSentences = 2, maxChars = 250)
                }
            }

            // Попытка 2: Полнотекстовый поиск внутри статей Википедии (находит ответы на произвольные вопросы)
            val fullSearchUrl = "https://ru.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&srlimit=2&utf8=&format=json"
            val fullJson = JSONObject(httpGet(fullSearchUrl))
            val hits = fullJson.optJSONObject("query")?.optJSONArray("search")
            if (hits != null && hits.length() > 0) {
                val firstHit = hits.getJSONObject(0)
                val hitTitle = firstHit.optString("title", "")
                if (hitTitle.isNotBlank()) {
                    val titleEncoded = URLEncoder.encode(hitTitle.replace(" ", "_"), "UTF-8")
                    val summaryJson = JSONObject(httpGet("https://ru.wikipedia.org/api/rest_v1/page/summary/$titleEncoded"))
                    val extract = summaryJson.optString("extract", "").trim()
                    if (extract.isNotBlank() && summaryJson.optString("type") != "disambiguation") {
                        return@runCatching shortenForSpeech(extract, maxSentences = 2, maxChars = 250)
                    }
                }
                val rawSnippet = firstHit.optString("snippet", "")
                val cleanSnippet = stripHtml(rawSnippet)
                if (cleanSnippet.length >= 25) {
                    return@runCatching shortenForSpeech(cleanSnippet, maxSentences = 2, maxChars = 240)
                }
            }

            null
        }.getOrNull()
    }

    private fun stripHtml(html: String): String {
        val plain = Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString()
        return plain.replace(Regex("\\s+"), " ").trim()
    }

    private fun fetchDuckDuckGoAnswer(query: String): String? {
        return runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val json = JSONObject(
                httpGet("https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1")
            )
            val text = json.optString("AbstractText", "").ifBlank {
                json.optString("Answer", "")
            }.trim()
            if (text.isBlank()) return@runCatching null
            shortenForSpeech(text, maxSentences = 2, maxChars = 240)
        }.getOrNull()
    }

    private fun shortenForSpeech(raw: String, maxSentences: Int, maxChars: Int): String {
        val noParens = raw.replace(Regex("\\([^)]*\\)"), "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
        val sentences = noParens.split(Regex("(?<=[.!?])\\s+"))
            .filter { it.isNotBlank() }
            .take(maxSentences)
            .joinToString(" ")
        return if (sentences.length <= maxChars) {
            sentences
        } else {
            sentences.take(maxChars).substringBeforeLast(" ") + "."
        }
    }

    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5500
            readTimeout = 5500
            requestMethod = "GET"
            setRequestProperty("User-Agent", "SmartVolumePro-VoiceAssistant/3.0")
        }
        return try {
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                ""
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun speakReply(text: String, openFollowUpAfter: Boolean) {
        val clean = text.trim()
        if (clean.isBlank()) {
            VoiceSessionBridge.setSpeaking(false)
            VoiceSessionBridge.setBusy(false)
            pendingClarificationCallback = null
            onAfterSpeak()
            onSpeechDone()
            return
        }

        val estimatedDurationMs = (clean.length * 70L).coerceIn(1_500L, 14_000L)
        pendingFollowUpDelayMs = if (openFollowUpAfter) estimatedDurationMs else 0L

        if (ttsReady && tts != null) {
            onBeforeSpeak()
            VoiceSessionBridge.setSpeaking(true)
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "ai_${System.currentTimeMillis()}")
            mainHandler.removeCallbacks(safetyReleaseRunnable)
            mainHandler.postDelayed(safetyReleaseRunnable, (estimatedDurationMs + 2_500L).coerceIn(4_500L, 16_000L))
        } else {
            onBeforeSpeak()
            ProDriveFeaturesManager.speakText(appCtx, clean, forceSpeak = true)
            val clarCb = pendingClarificationCallback
            pendingClarificationCallback = null
            mainHandler.postDelayed({
                VoiceSessionBridge.setSpeaking(false)
                VoiceSessionBridge.setBusy(false)
                if (clarCb != null) {
                    clarCb(0L)
                } else {
                    onAfterSpeak()
                    onSpeechDone()
                    if (openFollowUpAfter) {
                        onFollowUpWindow(0L)
                    }
                }
            }, estimatedDurationMs)
        }
    }
}
