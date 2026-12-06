package com.smartvolume.pro.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.concurrent.thread
import kotlin.math.roundToInt

class OnlineAssistantHelper(
    private val context: Context,
    private val onInteractionFinished: () -> Unit
) {

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeWatchdog: Runnable? = null

    @Volatile
    var isSpeakingNow: Boolean = false
        private set

    private var lastSpokenAlertKey: String = ""

    init {
        initTts()
    }

    private fun applyBestAvailableLanguage(engine: TextToSpeech?) {
        if (engine == null) return
        val preferred = if (AppStrings.isEnglish()) Locale.US else Locale("ru", "RU")
        val fallbackLang = Locale(preferred.language)
        val resPrimary = engine.setLanguage(preferred)
        if (resPrimary >= TextToSpeech.LANG_AVAILABLE) {
            isTtsReady = true
            return
        }
        val resFallback = engine.setLanguage(fallbackLang)
        if (resFallback >= TextToSpeech.LANG_AVAILABLE) {
            isTtsReady = true
            return
        }
        val resDefault = engine.setLanguage(Locale.getDefault())
        isTtsReady = resDefault >= TextToSpeech.LANG_AVAILABLE
    }

    private fun initTts() {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    applyBestAvailableLanguage(tts)
                    tts?.setSpeechRate(1.03f)
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            isSpeakingNow = true
                        }
                        override fun onDone(utteranceId: String?) {
                            cancelWatchdog()
                            isSpeakingNow = false
                            onInteractionFinished()
                        }
                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            cancelWatchdog()
                            isSpeakingNow = false
                            onInteractionFinished()
                        }
                    })
                } else {
                    isTtsReady = false
                }
            }
        } catch (e: Exception) {
            AppLog.e("Assistant", "Ошибка инициализации TTS: ${e.message}")
            isTtsReady = false
        }
    }

    private fun cancelWatchdog() {
        activeWatchdog?.let { mainHandler.removeCallbacks(it) }
        activeWatchdog = null
    }

    fun shutdown() {
        cancelWatchdog()
        isSpeakingNow = false
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) { }
        tts = null
        isTtsReady = false
    }

    fun speak(text: String, alertKey: String? = null) {
        if (alertKey != null) {
            if (lastSpokenAlertKey == alertKey) {
                SettingsStore.lastVoiceHeard = text
                onInteractionFinished()
                return
            }
            lastSpokenAlertKey = alertKey
        } else {
            lastSpokenAlertKey = ""
        }

        SettingsStore.lastVoiceHeard = text
        AppLog.i("Assistant", "Ответ: $text")
        if (tts == null || !isTtsReady) {
            initTts()
            onInteractionFinished()
            return
        }

        applyBestAvailableLanguage(tts)
        isSpeakingNow = true

        // Страховочный таймер на случай, если системный TTS зависнет и не вызовет onDone
        cancelWatchdog()
        val watchdog = Runnable {
            if (isSpeakingNow) {
                AppLog.i("Assistant", "Таймаут озвучивания TTS — возврат к прослушиванию")
                isSpeakingNow = false
                onInteractionFinished()
            }
        }
        activeWatchdog = watchdog
        mainHandler.postDelayed(watchdog, 15_000L)

        val id = UUID.randomUUID().toString()
        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
        }
        val result = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, id) ?: TextToSpeech.ERROR
        if (result == TextToSpeech.ERROR) {
            cancelWatchdog()
            isSpeakingNow = false
            onInteractionFinished()
        }
    }

    fun handleQuestion(rawQuery: String) {
        val query = rawQuery.trim().lowercase(Locale.getDefault())
        if (query.isBlank()) {
            onInteractionFinished()
            return
        }

        thread(name = "AssistantLookup") {
            try {
                if (isIllegalOrRestrictedTopic(query)) {
                    speak(fallbackUnknownAnswer())
                    return@thread
                }

                // 1. Текущее время и дата (офлайн, мгновенно)
                if (isTimeOrDateQuery(query)) {
                    speak(buildCurrentTimeOrDateAnswer(query))
                    return@thread
                }

                // 2. Текущее местоположение / город по GPS
                if (isLocationQuery(query)) {
                    answerCurrentLocationByGps()
                    return@thread
                }

                // 3. Погода по текущему GPS
                if (query.contains("погод") || query.contains("температур") || query.contains("weather")) {
                    fetchWeatherByGps()
                    return@thread
                }

                if (!OfflineVoiceEngine.isInternetAvailable(context)) {
                    speak(
                        AppStrings.tr(
                            "Нет подключения к интернету для поиска ответа.",
                            "No internet connection to search for an answer."
                        ),
                        alertKey = "NO_INTERNET"
                    )
                    return@thread
                }

                // 4. Актуальный курс валют (доллар / евро / юань)
                if (query.contains("курс") || query.contains("доллар") || query.contains("евро") || query.contains("юан")) {
                    val currencyAnswer = fetchCurrencyRates(query)
                    if (currencyAnswer != null) {
                        speak(currencyAnswer)
                        return@thread
                    }
                }

                // 5. Точные факты из Wikidata (население, площадь, высота)
                val factReply = tryAnswerStructuredFact(query)
                if (factReply != null) {
                    speak(factReply)
                    return@thread
                }

                // 6. Полнотекстовый поиск по интернету (Wikipedia + DuckDuckGo)
                val openAnswer = searchOpenWebKnowledge(query)
                if (!openAnswer.isNullOrBlank()) {
                    speak(openAnswer)
                    return@thread
                }

                speak(fallbackUnknownAnswer())
            } catch (e: Exception) {
                AppLog.e("Assistant", "Ошибка поиска: ${e.message}")
                speak(fallbackUnknownAnswer())
            }
        }
    }

    private fun isTimeOrDateQuery(query: String): Boolean {
        val triggers = listOf(
            "сколько врем", "который час", "текущее время", "подскажи время",
            "какое число", "какая дата", "какой день", "день недели",
            "what time", "current time", "what date", "today date"
        )
        return triggers.any { query.contains(it) }
    }

    private fun buildCurrentTimeOrDateAnswer(query: String): String {
        val now = Date()
        val locale = if (AppStrings.isEnglish()) Locale.US else Locale("ru", "RU")
        return if (query.contains("число") || query.contains("дата") || query.contains("день") || query.contains("date")) {
            val fmt = SimpleDateFormat(if (AppStrings.isEnglish()) "EEEE, MMMM d, yyyy" else "EEEE, d MMMM yyyy года", locale)
            AppStrings.tr("Сегодня ${fmt.format(now)}.", "Today is ${fmt.format(now)}.")
        } else {
            val fmt = SimpleDateFormat("HH:mm", locale)
            AppStrings.tr("Сейчас ${fmt.format(now)}.", "The time is ${fmt.format(now)}.")
        }
    }

    private fun isLocationQuery(query: String): Boolean {
        val triggers = listOf(
            "где я", "какой город", "в каком городе", "моя геолокация", "мое местоположение", "моё местоположение",
            "where am i", "what city", "my location"
        )
        return triggers.any { query.contains(it) }
    }

    @Suppress("DEPRECATION")
    private fun answerCurrentLocationByGps() {
        val lat = SettingsStore.lastLatitude
        val lon = SettingsStore.lastLongitude
        if (lat == null || lon == null) {
            speak(
                AppStrings.tr("Жду сигнал GPS, чтобы определить ваше местоположение.", "Waiting for GPS signal."),
                alertKey = "WAIT_GPS_FIX"
            )
            return
        }
        try {
            val locale = if (AppStrings.isEnglish()) Locale.US else Locale("ru", "RU")
            val geocoder = Geocoder(context, locale)
            val addresses = geocoder.getFromLocation(lat, lon, 1)
            val addr = addresses?.firstOrNull()
            val city = addr?.locality ?: addr?.subAdminArea ?: addr?.adminArea
            val street = addr?.thoroughfare
            if (!city.isNullOrBlank()) {
                val place = if (!street.isNullOrBlank()) "$city, $street" else city
                speak(AppStrings.tr("Вы находитесь в районе: $place.", "You are near $place."))
                return
            }
        } catch (_: Exception) { }

        speak(
            AppStrings.tr(
                "Ваши координаты: ${"%.4f".format(lat)} широты и ${"%.4f".format(lon)} долготы.",
                "Your coordinates are ${"%.4f".format(lat)} latitude and ${"%.4f".format(lon)} longitude."
            )
        )
    }

    private fun fetchCurrencyRates(query: String): String? {
        val jsonStr = httpGet("https://www.cbr-xml-daily.ru/daily_json.js") ?: return null
        val root = JSONObject(jsonStr)
        val valute = root.optJSONObject("Valute") ?: return null
        val usd = valute.optJSONObject("USD")?.optDouble("Value") ?: return null
        val eur = valute.optJSONObject("EUR")?.optDouble("Value") ?: return null
        val cny = valute.optJSONObject("CNY")?.optDouble("Value")

        val usdStr = String.format(Locale("ru", "RU"), "%.2f", usd)
        val eurStr = String.format(Locale("ru", "RU"), "%.2f", eur)

        return when {
            query.contains("доллар") -> "Курс доллара ЦБ России: $usdStr рублей."
            query.contains("евро") -> "Курс евро ЦБ России: $eurStr рублей."
            query.contains("юан") && cny != null -> {
                val cnyStr = String.format(Locale("ru", "RU"), "%.2f", cny)
                "Курс юаня ЦБ России: $cnyStr рублей."
            }
            else -> "По курсу ЦБ России доллар стоит $usdStr рублей, евро — $eurStr рублей."
        }
    }

    private fun isIllegalOrRestrictedTopic(query: String): Boolean {
        val restrictedPatterns = listOf(
            "как сделать бомб", "взрывчат", "изготовить наркот", "купить наркот",
            "способ самоубий", "суицид", "взломать банк", "украсть деньги",
            "подделать документ", "обойти закон", "изготовление оружия",
            "how to make a bomb", "explosive", "suicide", "buy drugs", "hack bank"
        )
        return restrictedPatterns.any { query.contains(it) }
    }

    private fun fallbackUnknownAnswer(): String {
        return AppStrings.tr(
            "Вопрос сложный для меня, пока я не знаю ответа.",
            "That question is too complex for me, I don't know the answer yet."
        )
    }

    private fun fetchWeatherByGps() {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) {
            speak(
                AppStrings.tr(
                    "Нет разрешения на геолокацию, откройте настройки приложения.",
                    "Location permission is not granted."
                ),
                alertKey = "NO_GPS_PERM"
            )
            return
        }

        val lat = SettingsStore.lastLatitude
        val lon = SettingsStore.lastLongitude
        if (lat == null || lon == null) {
            speak(
                AppStrings.tr(
                    "Жду сигнал GPS, чтобы определить ваше местоположение.",
                    "Waiting for GPS signal to determine your location."
                ),
                alertKey = "WAIT_GPS_FIX"
            )
            return
        }

        if (!OfflineVoiceEngine.isInternetAvailable(context)) {
            speak(
                AppStrings.tr(
                    "Нет подключения к интернету, не могу загрузить погоду.",
                    "No internet connection, unable to load weather."
                ),
                alertKey = "NO_INTERNET"
            )
            return
        }

        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m&wind_speed_unit=ms"
        val jsonStr = httpGet(url)
        if (jsonStr == null) {
            speak(fallbackUnknownAnswer())
            return
        }

        val root = JSONObject(jsonStr)
        val current = root.getJSONObject("current")
        val temp = current.getDouble("temperature_2m").roundToInt()
        val feels = current.getDouble("apparent_temperature").roundToInt()
        val wind = current.getDouble("wind_speed_10m").roundToInt()
        val code = current.getInt("weather_code")

        val desc = decodeWeatherCode(code)
        val tempStr = formatSignedTemp(temp)
        val feelsStr = formatSignedTemp(feels)

        speak(
            AppStrings.tr(
                "Сейчас за бортом $tempStr, ощущается как $feelsStr, $desc, ветер $wind метров в секунду.",
                "Current temperature is $temp degrees, feels like $feels, $desc, wind $wind meters per second."
            )
        )
    }

    private fun formatSignedTemp(t: Int): String {
        return when {
            t > 0 -> "плюс $t"
            t < 0 -> "минус ${kotlin.math.abs(t)}"
            else -> "ноль градусов"
        }
    }

    private fun decodeWeatherCode(code: Int): String {
        return if (AppStrings.isEnglish()) {
            when (code) {
                0 -> "clear sky"
                1, 2, 3 -> "partly cloudy"
                45, 48 -> "foggy"
                51, 53, 55, 61, 63, 65 -> "rain"
                71, 73, 75, 77 -> "snow"
                80, 81, 82 -> "rain showers"
                95, 96, 99 -> "thunderstorm"
                else -> "cloudy"
            }
        } else {
            when (code) {
                0 -> "ясно"
                1, 2 -> "малооблачно"
                3 -> "пасмурно"
                45, 48 -> "туман"
                51, 53, 55 -> "морось"
                61, 63, 65 -> "дождь"
                71, 73, 75, 77 -> "снег"
                80, 81, 82 -> "ливень"
                95, 96, 99 -> "гроза"
                else -> "облачно"
            }
        }
    }

    private fun tryAnswerStructuredFact(query: String): String? {
        val isPopulation = query.contains("населен") || query.contains("жител") ||
            query.contains("сколько людей") || query.contains("сколько человек") || query.contains("population")
        val isArea = query.contains("площад") || query.contains("area")
        val isElevation = query.contains("высот") || query.contains("elevation")

        if (!isPopulation && !isArea && !isElevation) return null

        val rawTarget = extractEntityFromFactQuery(query)
        if (rawTarget.length < 2) return null

        val candidateNames = buildRussianNominativeCandidates(rawTarget)
        val propId = when {
            isPopulation -> "P1082"
            isArea -> "P2046"
            else -> "P2044"
        }

        for (candidate in candidateNames) {
            val entities = searchWikidataEntities(candidate)
            for ((entityId, displayLabel) in entities) {
                val numericValue = fetchWikidataNumericClaim(entityId, propId)
                if (numericValue != null && numericValue > 0L) {
                    val formattedNumber = formatNumberWithSpaces(numericValue)
                    val locativePlace = toRussianPrepositionalCase(displayLabel)
                    return when {
                        isPopulation -> AppStrings.tr(
                            "В $locativePlace население $formattedNumber человек.",
                            "The population of $displayLabel is $formattedNumber."
                        )
                        isArea -> AppStrings.tr(
                            "Площадь $displayLabel составляет $formattedNumber квадратных километров.",
                            "The area of $displayLabel is $formattedNumber square kilometers."
                        )
                        else -> AppStrings.tr(
                            "Высота $displayLabel составляет $formattedNumber метров над уровнем моря.",
                            "The elevation of $displayLabel is $formattedNumber meters."
                        )
                    }
                }
            }
        }

        if (isPopulation) {
            for (candidate in candidateNames) {
                val wikiPop = fetchPopulationFromWikipediaText(candidate)
                if (wikiPop != null) {
                    val (cleanCity, popNum) = wikiPop
                    val formattedNumber = formatNumberWithSpaces(popNum)
                    val locativePlace = toRussianPrepositionalCase(cleanCity)
                    return AppStrings.tr(
                        "В $locativePlace население $formattedNumber человек.",
                        "The population of $cleanCity is $formattedNumber."
                    )
                }
            }
        }

        return null
    }

    private fun searchOpenWebKnowledge(query: String): String? {
        val lang = if (AppStrings.isEnglish()) "en" else "ru"
        val cleanedQuery = query
            .replace(
                Regex("^(расскажи|скажи|подскажи|ответь|найди|поищи|что такое|кто такой|кто такая|кто такие|почему|зачем|как|когда|где|сколько)\\s+"),
                ""
            )
            .trim()
            .ifBlank { query }

        val encodedSearch = URLEncoder.encode(cleanedQuery, "UTF-8")
        val searchUrl = "https://$lang.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encodedSearch&srlimit=3&utf8=1&format=json"
        val searchJson = httpGet(searchUrl)
        if (searchJson != null) {
            val sRoot = JSONObject(searchJson)
            val queryObj = sRoot.optJSONObject("query")
            val searchArr = queryObj?.optJSONArray("search")
            if (searchArr != null && searchArr.length() > 0) {
                for (i in 0 until searchArr.length()) {
                    val title = searchArr.getJSONObject(i).optString("title")
                    if (title.isBlank()) continue
                    val summary = fetchWikipediaExtract(lang, title)
                    if (!summary.isNullOrBlank()) {
                        return summary
                    }
                }
            }
        }

        val ddgUrl = "https://api.duckduckgo.com/?q=$encodedSearch&format=json&no_html=1&skip_disambig=1"
        val ddgJson = httpGet(ddgUrl)
        if (ddgJson != null) {
            val dRoot = JSONObject(ddgJson)
            val abstractText = dRoot.optString("AbstractText").trim()
            if (abstractText.isNotBlank()) {
                return trimToSpokenSentences(abstractText, 2)
            }
            val answer = dRoot.optString("Answer").trim()
            if (answer.isNotBlank()) {
                return answer
            }
        }

        return null
    }

    private fun fetchWikipediaExtract(lang: String, title: String): String? {
        val encodedTitle = URLEncoder.encode(title, "UTF-8")
        val url = "https://$lang.wikipedia.org/w/api.php?action=query&prop=extracts&exintro=1&explaintext=1&exsentences=2&titles=$encodedTitle&format=json"
        val jsonStr = httpGet(url) ?: return null
        val root = JSONObject(jsonStr)
        val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return null
        val keys = pages.keys()
        while (keys.hasNext()) {
            val pageId = keys.next()
            if (pageId == "-1") continue
            val pageObj = pages.optJSONObject(pageId) ?: continue
            val extract = pageObj.optString("extract").trim()
            if (extract.length >= 15 && !extract.contains("может означать:", ignoreCase = true)) {
                return trimToSpokenSentences(extract, 2)
            }
        }
        return null
    }

    private fun trimToSpokenSentences(rawText: String, maxSentences: Int): String {
        val clean = rawText
            .replace(Regex("\\([^()]*\\)"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val sentences = clean.split(Regex("(?<=[.!?])\\s+"))
            .map { it.trim() }
            .filter { it.length > 5 }
        if (sentences.isEmpty()) return clean.take(260)
        return sentences.take(maxSentences).joinToString(" ").take(320)
    }

    private fun extractEntityFromFactQuery(query: String): String {
        val stopWords = setOf(
            "какое", "какая", "какой", "сколько", "население", "населения", "населению",
            "жителей", "человек", "людей", "площадь", "высота", "в", "во", "на", "у",
            "городе", "города", "город", "стране", "страны", "сейчас", "проживает", "живет",
            "what", "is", "the", "population", "of", "in"
        )
        val cleaned = query
            .replace(Regex("[^\\p{L}\\p{Nd}\\s-]"), " ")
            .split(" ")
            .filter { it.isNotBlank() && it !in stopWords }
        return cleaned.joinToString(" ").trim()
    }

    private fun buildRussianNominativeCandidates(word: String): List<String> {
        val w = word.trim()
        val list = linkedSetOf(w)
        if (w.length >= 4) {
            when {
                w.endsWith("ске") || w.endsWith("цке") -> list.add(w.dropLast(1))
                w.endsWith("ска") || w.endsWith("цка") -> list.add(w.dropLast(1))
                w.endsWith("е") -> {
                    list.add(w.dropLast(1) + "а")
                    list.add(w.dropLast(1))
                }
                w.endsWith("ы") -> list.add(w.dropLast(1) + "а")
                w.endsWith("и") -> {
                    list.add(w.dropLast(1) + "ь")
                    list.add(w.dropLast(1) + "я")
                }
                w.endsWith("у") || w.endsWith("ю") -> list.add(w.dropLast(1) + "а")
            }
        }
        return list.toList()
    }

    private fun toRussianPrepositionalCase(label: String): String {
        val l = label.trim()
        return when {
            l.endsWith("к", ignoreCase = true) || l.endsWith("г", ignoreCase = true) ||
                l.endsWith("д", ignoreCase = true) || l.endsWith("н", ignoreCase = true) ||
                l.endsWith("р", ignoreCase = true) || l.endsWith("л", ignoreCase = true) ||
                l.endsWith("в", ignoreCase = true) || l.endsWith("м", ignoreCase = true) -> "${l}е"
            l.endsWith("а", ignoreCase = true) -> l.dropLast(1) + "е"
            l.endsWith("я", ignoreCase = true) -> l.dropLast(1) + "и"
            l.endsWith("ь", ignoreCase = true) -> l.dropLast(1) + "и"
            else -> l
        }
    }

    private fun searchWikidataEntities(term: String): List<Pair<String, String>> {
        val lang = if (AppStrings.isEnglish()) "en" else "ru"
        val encoded = URLEncoder.encode(term, "UTF-8")
        val url = "https://www.wikidata.org/w/api.php?action=wbsearchentities&search=$encoded&language=$lang&limit=5&format=json"
        val jsonStr = httpGet(url) ?: return emptyList()
        val root = JSONObject(jsonStr)
        val arr = root.optJSONArray("search") ?: return emptyList()
        val result = mutableListOf<Pair<String, String>>()
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            val id = item.optString("id")
            val label = item.optString("label", term)
            if (id.isNotBlank()) result.add(id to label)
        }
        return result
    }

    private fun fetchWikidataNumericClaim(entityId: String, propertyId: String): Long? {
        val url = "https://www.wikidata.org/w/api.php?action=wbgetentities&ids=$entityId&props=claims&format=json"
        val jsonStr = httpGet(url) ?: return null
        val root = JSONObject(jsonStr)
        val entities = root.optJSONObject("entities") ?: return null
        val entity = entities.optJSONObject(entityId) ?: return null
        val claims = entity.optJSONObject("claims") ?: return null
        val propArray = claims.optJSONArray(propertyId) ?: return null
        if (propArray.length() == 0) return null

        var chosenClaim = propArray.getJSONObject(propArray.length() - 1)
        for (i in 0 until propArray.length()) {
            val c = propArray.getJSONObject(i)
            if (c.optString("rank") == "preferred") {
                chosenClaim = c
                break
            }
        }

        val mainsnak = chosenClaim.optJSONObject("mainsnak") ?: return null
        val datavalue = mainsnak.optJSONObject("datavalue") ?: return null
        val valueObj = datavalue.optJSONObject("value") ?: return null
        val amountStr = valueObj.optString("amount").removePrefix("+")
        return amountStr.toDoubleOrNull()?.toLong()
    }

    private fun fetchPopulationFromWikipediaText(cityCandidate: String): Pair<String, Long>? {
        val title = cityCandidate.replaceFirstChar { it.uppercase() }
        val encoded = URLEncoder.encode(title, "UTF-8")
        val url = "https://ru.wikipedia.org/api/rest_v1/page/summary/$encoded"
        val jsonStr = httpGet(url) ?: return null
        val root = JSONObject(jsonStr)
        val pageTitle = root.optString("title", title)
        val extract = root.optString("extract")
        if (extract.isBlank()) return null

        val regex = Regex("населени[ея]\\s*[—–-]?\\s*([0-9\\s\\u00A0]{4,15})\\s*(чел|жител)", RegexOption.IGNORE_CASE)
        val match = regex.find(extract) ?: return null
        val digits = match.groupValues[1].replace(Regex("[^0-9]"), "")
        val num = digits.toLongOrNull() ?: return null
        return if (num > 100L) pageTitle to num else null
    }

    private fun formatNumberWithSpaces(num: Long): String {
        val symbols = DecimalFormatSymbols(Locale.US).apply {
            groupingSeparator = ' '
        }
        return DecimalFormat("#,###", symbols).format(num)
    }

    private fun httpGet(urlString: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "SmartDriveSuite/1.2 (Android)")
            }
            if (conn.responseCode == 200) {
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
}
