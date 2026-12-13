package com.smartvolume.pro.voice

import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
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

    @Volatile
    private var tts: TextToSpeech? = null

    @Volatile
    private var isTtsReady = false

    @Volatile
    private var isTtsInitializing = false

    @Volatile
    private var pendingSpeechAfterInit: String? = null

    private val speechSafetyTimeoutRunnable = Runnable {
        if (VoiceSessionBridge.isSpeaking) {
            AppLog.w("TTS", "Таймаут завершения речи TTS, возвращаю микрофон и звук")
            VoiceSessionBridge.setAssistantSpeaking(false)
            MediaControlManager.resumeAfterAssistant(appCtx)
        }
    }

    init {
        initTts()
    }

    private fun initTts() {
        if (isTtsInitializing) return
        isTtsInitializing = true
        try {
            runCatching { tts?.shutdown() }
            tts = TextToSpeech(appCtx) { status ->
                isTtsInitializing = false
                if (status == TextToSpeech.SUCCESS) {
                    isTtsReady = true
                    applyTtsLocale()
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            VoiceSessionBridge.setAssistantSpeaking(true)
                        }

                        override fun onDone(utteranceId: String?) {
                            mainHandler.removeCallbacks(speechSafetyTimeoutRunnable)
                            VoiceSessionBridge.setAssistantSpeaking(false)
                            mainHandler.post {
                                MediaControlManager.resumeAfterAssistant(appCtx)
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            mainHandler.removeCallbacks(speechSafetyTimeoutRunnable)
                            VoiceSessionBridge.setAssistantSpeaking(false)
                            mainHandler.post {
                                MediaControlManager.resumeAfterAssistant(appCtx)
                            }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            mainHandler.removeCallbacks(speechSafetyTimeoutRunnable)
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
            isTtsInitializing = false
            AppLog.e("TTS", "Ошибка создания TextToSpeech: ${e.message}")
        }
    }

    private fun applyTtsLocale() {
        val engine = tts ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            engine.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
        }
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
            VoiceSessionBridge.setAssistantSpeaking(false)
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

        if (!isInternetAvailable(appCtx)) {
            AppLog.w("ASSISTANT", "Нет активного интернет-подключения")
            speak(
                AppStrings.tr(
                    "Нет подключения к интернету для поиска ответа.",
                    "No internet connection available for search."
                )
            )
            return
        }

        // 2. Курсы валют (доллар, евро, юань, общий курс)
        if (isCurrencyQuery(lower)) {
            SettingsStore.voiceEngineStatus = AppStrings.tr("Проверяю курс валют...", "Checking exchange rates...")
            networkExecutor.execute {
                val reply = fetchCurrencyRatesAnswer(lower)
                mainHandler.post { speak(reply) }
            }
            return
        }

        // 3. Погода (по GPS, сетевой локации или по названию города в фразе)
        if (isWeatherQuery(lower)) {
            SettingsStore.voiceEngineStatus = AppStrings.tr("Запрашиваю погоду...", "Checking weather...")
            networkExecutor.execute {
                val reply = fetchWeatherAnswer(lower)
                mainHandler.post { speak(reply) }
            }
            return
        }

        // 4. Достопримечательности рядом или в указанном городе
        if (isAttractionsQuery(lower)) {
            SettingsStore.voiceEngineStatus = AppStrings.tr("Ищу достопримечательности...", "Searching landmarks...")
            networkExecutor.execute {
                val reply = fetchAttractionsAnswer(lower)
                mainHandler.post { speak(reply) }
            }
            return
        }

        // 5. Фактологический поиск в интернете (Википедия + DuckDuckGo)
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
            VoiceSessionBridge.setAssistantSpeaking(false)
            MediaControlManager.resumeAfterAssistant(appCtx)
            return
        }

        AppLog.i("ASSISTANT", "Ответ ассистента: $clean")
        SettingsStore.voiceEngineStatus = clean

        if (!isTtsReady || tts == null) {
            pendingSpeechAfterInit = clean
            initTts()
            mainHandler.postDelayed({
                if (!isTtsReady) {
                    AppLog.w("TTS", "Таймаут инициализации TTS, снимаю приглушение")
                    VoiceSessionBridge.setAssistantSpeaking(false)
                    MediaControlManager.resumeAfterAssistant(appCtx)
                }
            }, 3000L)
            return
        }

        try {
            applyTtsLocale()
            VoiceSessionBridge.setAssistantSpeaking(true)

            // Гарантируем слышимую громкость STREAM_MUSIC на время ответа ассистента
            val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null && !SettingsStore.isMuted) {
                val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val minAudible = (max * 0.35f).roundToInt().coerceAtLeast(3)
                if (cur < minAudible && max >= minAudible) {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, minAudible, 0)
                }
            }

            val utteranceId = UUID.randomUUID().toString()
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
            }
            val result = tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            if (result != TextToSpeech.SUCCESS) {
                AppLog.w("TTS", "tts.speak вернул ошибку: $result")
                VoiceSessionBridge.setAssistantSpeaking(false)
                MediaControlManager.resumeAfterAssistant(appCtx)
            } else {
                mainHandler.removeCallbacks(speechSafetyTimeoutRunnable)
                val safetyDelayMs = (clean.length * 85L + 3000L).coerceIn(5000L, 18000L)
                mainHandler.postDelayed(speechSafetyTimeoutRunnable, safetyDelayMs)
            }
        } catch (e: Exception) {
            AppLog.e("TTS", "Ошибка озвучки ответа: ${e.message}")
            VoiceSessionBridge.setAssistantSpeaking(false)
            MediaControlManager.resumeAfterAssistant(appCtx)
        }
    }

    fun stopSpeaking() {
        mainHandler.removeCallbacks(speechSafetyTimeoutRunnable)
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

    @SuppressLint("MissingPermission")
    private fun resolveBestAvailableCoords(): Pair<Double, Double>? {
        val lat = SettingsStore.lastLatitude ?: SettingsStore.parkedLat
        val lon = SettingsStore.lastLongitude ?: SettingsStore.parkedLon
        if (lat != null && lon != null) return lat to lon

        return runCatching {
            val lm = appCtx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val loc = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            ).firstNotNullOfOrNull { provider ->
                runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
            }
            if (loc != null) {
                SettingsStore.lastLatitude = loc.latitude
                SettingsStore.lastLongitude = loc.longitude
                loc.latitude to loc.longitude
            } else {
                null
            }
        }.getOrNull()
    }

    // =========================================================
    // 1. Локальные быстрые ответы
    // =========================================================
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

    // =========================================================
    // 2. Курсы валют (ЦБ РФ + Open ER-API fallback)
    // =========================================================
    private fun isCurrencyQuery(lower: String): Boolean {
        val keywords = listOf(
            "курс", "доллар", "евро", "юан", "фунт", "валют",
            "exchange rate", "dollar", "euro", "currency", "usd", "eur", "cny"
        )
        return keywords.any { lower.contains(it) }
    }

    private fun fetchCurrencyRatesAnswer(lower: String): String {
        val isRu = SettingsStore.resolveVoiceLocaleTag().lowercase(Locale.ROOT).startsWith("ru")

        try {
            val raw = httpGet("https://www.cbr-xml-daily.ru/daily_json.js", timeoutMs = 8000)
            if (!raw.isNullOrBlank()) {
                val root = JSONObject(raw)
                val valute = root.getJSONObject("Valute")
                val usd = valute.optJSONObject("USD")?.optDouble("Value", Double.NaN) ?: Double.NaN
                val eur = valute.optJSONObject("EUR")?.optDouble("Value", Double.NaN) ?: Double.NaN
                val cny = valute.optJSONObject("CNY")?.optDouble("Value", Double.NaN) ?: Double.NaN
                val gbp = valute.optJSONObject("GBP")?.optDouble("Value", Double.NaN) ?: Double.NaN

                if (!usd.isNaN() && !eur.isNaN()) {
                    val usdStr = formatRateForSpeech(usd, isRu)
                    val eurStr = formatRateForSpeech(eur, isRu)
                    val cnyStr = if (!cny.isNaN()) formatRateForSpeech(cny, isRu) else ""
                    val gbpStr = if (!gbp.isNaN()) formatRateForSpeech(gbp, isRu) else ""

                    return if (isRu) {
                        when {
                            lower.contains("юан") || lower.contains("cny") ->
                                "Официальный курс юаня ЦБ РФ составляет $cnyStr рублей."
                            lower.contains("фунт") || lower.contains("gbp") ->
                                "Официальный курс фунта стерлингов ЦБ РФ составляет $gbpStr рублей."
                            lower.contains("доллар") || lower.contains("usd") ->
                                "Курс доллара США по ЦБ РФ составляет $usdStr рублей."
                            lower.contains("евро") || lower.contains("eur") ->
                                "Курс евро по ЦБ РФ составляет $eurStr рублей."
                            else ->
                                "По курсу ЦБ РФ доллар стоит $usdStr рублей, евро — $eurStr рублей."
                        }
                    } else {
                        "Central Bank rates: 1 US dollar is $usdStr rubles, 1 euro is $eurStr rubles."
                    }
                }
            }
        } catch (e: Exception) {
            AppLog.w("CURRENCY", "CBR API fallback: ${e.message}")
        }

        try {
            val raw = httpGet("https://open.er-api.com/v6/latest/USD", timeoutMs = 8000)
            if (!raw.isNullOrBlank()) {
                val rates = JSONObject(raw).getJSONObject("rates")
                val rubPerUsd = rates.optDouble("RUB", Double.NaN)
                val eurPerUsd = rates.optDouble("EUR", Double.NaN)
                if (!rubPerUsd.isNaN() && !eurPerUsd.isNaN() && eurPerUsd > 0.0) {
                    val rubPerEur = rubPerUsd / eurPerUsd
                    val usdStr = formatRateForSpeech(rubPerUsd, isRu)
                    val eurStr = formatRateForSpeech(rubPerEur, isRu)
                    return if (isRu) {
                        "Текущий биржевой курс: доллар $usdStr рублей, евро $eurStr рублей."
                    } else {
                        "Current exchange rate: 1 dollar is $usdStr rubles, 1 euro is $eurStr rubles."
                    }
                }
            }
        } catch (e: Exception) {
            AppLog.w("CURRENCY", "ER-API error: ${e.message}")
        }

        return fallbackNetworkError(isRu)
    }

    private fun formatRateForSpeech(value: Double, isRu: Boolean): String {
        val rounded = (value * 100.0).roundToInt() / 100.0
        return if (isRu) {
            String.format(Locale("ru", "RU"), "%.2f", rounded)
        } else {
            String.format(Locale.US, "%.2f", rounded)
        }
    }

    // =========================================================
    // 3. Погода (по городу из запроса ИЛИ по координатам GPS/сети)
    // =========================================================
    private fun isWeatherQuery(lower: String): Boolean {
        val keywords = listOf(
            "погод", "температур", "градус", "прогноз", "дожд", "снег", "ветер", "холодно", "тепло",
            "weather", "temperature", "forecast", "rain", "snow"
        )
        return keywords.any { lower.contains(it) }
    }

    private fun fetchWeatherAnswer(lower: String): String {
        val isRu = SettingsStore.resolveVoiceLocaleTag().lowercase(Locale.ROOT).startsWith("ru")

        val requestedCity = extractPlaceNameAfterPreposition(lower)
        var targetLat: Double? = null
        var targetLon: Double? = null
        var resolvedPlaceLabel: String? = null

        if (!requestedCity.isNullOrBlank()) {
            val geo = geocodeCity(requestedCity, isRu)
            if (geo != null) {
                targetLat = geo.first
                targetLon = geo.second
                resolvedPlaceLabel = geo.third
            }
        }

        if (targetLat == null || targetLon == null) {
            val coords = resolveBestAvailableCoords()
            targetLat = coords?.first
            targetLon = coords?.second
        }

        if (targetLat == null || targetLon == null) {
            return if (isRu) {
                "Координаты GPS ещё не определены. Назовите город, например: погода в Москве."
            } else {
                "GPS coordinates are not ready yet. Please specify a city, for example: weather in London."
            }
        }

        return try {
            val url = String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m&wind_speed_unit=ms&timezone=auto",
                targetLat,
                targetLon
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
                val prefix = if (!resolvedPlaceLabel.isNullOrBlank()) {
                    "В городе $resolvedPlaceLabel сейчас"
                } else {
                    "Сейчас на улице"
                }
                "$prefix $tempWord, ощущается как $feelsWord, $desc, ветер $wind метров в секунду."
            } else {
                val prefix = if (!resolvedPlaceLabel.isNullOrBlank()) {
                    "In $resolvedPlaceLabel it is"
                } else {
                    "Outside it is"
                }
                "$prefix $tempInt degrees, feels like $feelsInt, $desc, wind $wind meters per second."
            }
        } catch (e: Exception) {
            AppLog.w("WEATHER", "Ошибка получения погоды: ${e.message}")
            fallbackNetworkError(isRu)
        }
    }

    private fun geocodeCity(cityQuery: String, isRu: Boolean): Triple<Double, Double, String>? {
        return try {
            val lang = if (isRu) "ru" else "en"
            val encoded = URLEncoder.encode(cityQuery, "UTF-8")
            val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=$lang&format=json"
            val resp = httpGet(url, timeoutMs = 6000) ?: return null
            val results = JSONObject(resp).optJSONArray("results") ?: return null
            val first = results.optJSONObject(0) ?: return null
            val lat = first.optDouble("latitude", Double.NaN)
            val lon = first.optDouble("longitude", Double.NaN)
            val name = first.optString("name", cityQuery)
            if (lat.isNaN() || lon.isNaN()) null else Triple(lat, lon, name)
        } catch (_: Exception) {
            null
        }
    }

    // =========================================================
    // 4. Достопримечательности рядом или в городе
    // =========================================================
    private fun isAttractionsQuery(lower: String): Boolean {
        val keywords = listOf(
            "достопримечательност", "что посмотреть", "куда сходить", "интересные места",
            "памятник", "музеи", "attractions", "landmarks", "sightseeing", "places to visit"
        )
        return keywords.any { lower.contains(it) }
    }

    private fun fetchAttractionsAnswer(lower: String): String {
        val isRu = SettingsStore.resolveVoiceLocaleTag().lowercase(Locale.ROOT).startsWith("ru")
        val wikiLang = if (isRu) "ru" else "en"

        val requestedCity = extractPlaceNameAfterPreposition(lower)
        var targetLat: Double? = null
        var targetLon: Double? = null
        var placeTitle: String? = null

        if (!requestedCity.isNullOrBlank()) {
            val geo = geocodeCity(requestedCity, isRu)
            if (geo != null) {
                targetLat = geo.first
                targetLon = geo.second
                placeTitle = geo.third
            }
        }

        if (targetLat == null || targetLon == null) {
            val coords = resolveBestAvailableCoords()
            targetLat = coords?.first
            targetLon = coords?.second
        }

        if (targetLat != null && targetLon != null) {
            try {
                val geoUrl = String.format(
                    Locale.US,
                    "https://%s.wikipedia.org/w/api.php?action=query&list=geosearch&gscoord=%.5f|%.5f&gsradius=10000&gslimit=6&format=json",
                    wikiLang,
                    targetLat,
                    targetLon
                )
                val resp = httpGet(geoUrl, timeoutMs = 7000)
                if (!resp.isNullOrBlank()) {
                    val items = JSONObject(resp)
                        .optJSONObject("query")
                        ?.optJSONArray("geosearch")
                    if (items != null && items.length() > 0) {
                        val names = mutableListOf<String>()
                        for (i in 0 until items.length()) {
                            val title = items.optJSONObject(i)?.optString("title", "")?.trim().orEmpty()
                            if (title.isNotBlank() && !title.startsWith("Список")) {
                                names.add(title)
                            }
                            if (names.size >= 4) break
                        }
                        if (names.isNotEmpty()) {
                            val joined = names.joinToString(", ")
                            return if (isRu) {
                                if (!placeTitle.isNullOrBlank()) {
                                    "В городе $placeTitle можно посмотреть: $joined."
                                } else {
                                    "Поблизости от вас находятся: $joined."
                                }
                            } else {
                                if (!placeTitle.isNullOrBlank()) {
                                    "Notable places in $placeTitle include: $joined."
                                } else {
                                    "Notable places near your location include: $joined."
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                AppLog.w("SEARCH", "Wiki GeoSearch fallback: ${e.message}")
            }
        }

        if (!requestedCity.isNullOrBlank()) {
            val searchPhrase = if (isRu) "Достопримечательности $requestedCity" else "Landmarks in $requestedCity"
            return fetchFactualWebAnswer(searchPhrase)
        }

        return if (isRu) {
            "Координаты GPS ещё не определены. Назовите город, например: достопримечательности Суздаля."
        } else {
            "GPS coordinates are not ready yet. Please name a city, for example: landmarks in Paris."
        }
    }

    // =========================================================
    // 5. Общие вопросы и энциклопедическая справка
    // =========================================================
    private fun fetchFactualWebAnswer(query: String): String {
        val isRu = SettingsStore.resolveVoiceLocaleTag().lowercase(Locale.ROOT).startsWith("ru")
        val cleanedTopic = cleanQuestionPrefix(query, isRu)
        val wikiLang = if (isRu) "ru" else "en"

        try {
            val encoded = URLEncoder.encode(cleanedTopic, "UTF-8")
            val searchUrl = "https://$wikiLang.wikipedia.org/w/api.php?action=opensearch&search=$encoded&limit=1&namespace=0&format=json"
            val searchResp = httpGet(searchUrl, timeoutMs = 7000)
            if (!searchResp.isNullOrBlank()) {
                val arr = JSONArray(searchResp)
                val titles = arr.optJSONArray(1)
                val bestTitle = titles?.optString(0)?.takeIf { it.isNotBlank() }
                if (bestTitle != null) {
                    val summary = fetchWikiSummaryByTitle(bestTitle, wikiLang)
                    if (!summary.isNullOrBlank()) {
                        return trimForSpeech(summary)
                    }
                }
            }
        } catch (e: Exception) {
            AppLog.w("SEARCH", "Wikipedia opensearch fallback: ${e.message}")
        }

        try {
            val encoded = URLEncoder.encode(cleanedTopic, "UTF-8")
            val fullSearchUrl = "https://$wikiLang.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&srlimit=1&format=json"
            val fullResp = httpGet(fullSearchUrl, timeoutMs = 7000)
            if (!fullResp.isNullOrBlank()) {
                val searchArr = JSONObject(fullResp)
                    .optJSONObject("query")
                    ?.optJSONArray("search")
                val bestTitle = searchArr?.optJSONObject(0)?.optString("title")?.takeIf { it.isNotBlank() }
                if (bestTitle != null) {
                    val summary = fetchWikiSummaryByTitle(bestTitle, wikiLang)
                    if (!summary.isNullOrBlank()) {
                        return trimForSpeech(summary)
                    }
                }
            }
        } catch (e: Exception) {
            AppLog.w("SEARCH", "Wikipedia fullsearch fallback: ${e.message}")
        }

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

    private fun fetchWikiSummaryByTitle(title: String, wikiLang: String): String? {
        val titleSlug = URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
        val summaryUrl = "https://$wikiLang.wikipedia.org/api/rest_v1/page/summary/$titleSlug"
        val summaryResp = httpGet(summaryUrl, timeoutMs = 7000) ?: return null
        val summaryJson = JSONObject(summaryResp)
        return summaryJson.optString("extract", "").trim().takeIf { it.isNotBlank() }
    }

    private fun extractPlaceNameAfterPreposition(lower: String): String? {
        val cleaned = lower
            .replace(Regex("\\b(сегодня|сейчас|завтра|на улице|в городе|рядом|рядом со мной|вокруг)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        val regex = Regex("(?:\\bв\\b|\\bво\\b|\\bin\\b)\\s+([а-яa-z0-9\\s-]{3,})")
        val match = regex.find(cleaned) ?: return null
        val rawPlace = match.groupValues[1].trim()
        if (rawPlace.isBlank()) return null

        val words = rawPlace.split(" ").filter { it.isNotBlank() }
        val normalizedWords = words.map { w ->
            if (w.length > 4 && (w.endsWith("е") || w.endsWith("и") || w.endsWith("у") || w.endsWith("ю"))) {
                w.dropLast(1)
            } else {
                w
            }
        }
        return normalizedWords.joinToString(" ").trim()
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
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "SmartDriveSuite/2.0 (Android)")
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                AppLog.w("HTTP", "HTTP ${conn.responseCode} для $urlStr")
                null
            }
        } catch (e: Exception) {
            AppLog.w("HTTP", "Сетевая ошибка ($urlStr): ${e.message}")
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
