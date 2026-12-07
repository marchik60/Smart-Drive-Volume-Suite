package com.smartvolume.pro.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.session.MediaSessionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.speech.tts.TextToSpeech
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.smartvolume.pro.audio.MediaControlManager
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppLanguage
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.SettingsStore
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import org.json.JSONObject

object ProDriveFeaturesManager {

    private val ioExecutor = Executors.newCachedThreadPool()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var ttsEngine: TextToSpeech? = null

    @Volatile
    private var ttsReady: Boolean = false

    @Volatile
    private var ttsInitLatch: CountDownLatch? = null

    private var bassBoost: BassBoost? = null
    private var equalizer: Equalizer? = null
    private var lastBassStrength: Short = -1

    private var lastSpeedLimitAlertMs = 0L
    private var lastRadarDuckMs = 0L
    private var lastWeatherCheckMs = 0L
    private var lastWatchdogCheckMs = 0L

    private var continuousNightDriveMs = 0L
    private var lastAntiSleepTickMs = 0L
    private var lastAntiSleepAlertMs = 0L

    private var valetAnchorLat: Double? = null
    private var valetAnchorLon: Double? = null
    private var lastValetAlertMs = 0L

    private data class TelemetryPoint(
        val timestampMs: Long,
        val speedKmh: Float,
        val lat: Double?,
        val lon: Double?
    )

    private val telemetryBuffer = ArrayDeque<TelemetryPoint>()
    private var lastTelemetrySampleMs = 0L
    private var lastTelemetrySpeed = 0f
    private var lastAutoIncidentMs = 0L

    private var mediaRecorder: MediaRecorder? = null
    private var currentRecordingFile: File? = null

    private val radarPackages = setOf(
        "com.ivolk.StrelkaGPS",
        "com.ivolk.strelka",
        "ru.hudspeed",
        "info.mapcam.droid",
        "com.camdriver",
        "com.radarbot.free",
        "com.waze"
    )

    fun attachContext(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        ensureTtsInitialized(appCtx)
    }

    private fun ensureTtsInitialized(context: Context) {
        if (ttsEngine != null && ttsReady) return
        synchronized(this) {
            if (ttsEngine != null && ttsReady) return
            val latch = CountDownLatch(1)
            ttsInitLatch = latch
            try {
                ttsEngine?.shutdown()
            } catch (_: Throwable) { }

            try {
                ttsEngine = TextToSpeech(context.applicationContext) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        val engine = ttsEngine
                        if (engine != null) {
                            val targetLocale = if (isRussianPreferred()) Locale("ru", "RU") else Locale.US
                            val res = engine.setLanguage(targetLocale)
                            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                                val fallbackRes = engine.setLanguage(Locale.getDefault())
                                AppLog.w("TTS", "Основной язык TTS недоступен ($res), резервный статус: $fallbackRes")
                            }
                            engine.setSpeechRate(1.03f)
                            engine.setPitch(1.0f)
                        }
                        ttsReady = true
                        AppLog.i("TTS", "Голосовой синтезатор готов к работе")
                    } else {
                        ttsReady = false
                        AppLog.e("TTS", "Ошибка инициализации TTS: status=$status")
                    }
                    latch.countDown()
                }
            } catch (t: Throwable) {
                ttsReady = false
                latch.countDown()
                AppLog.e("TTS", "Не удалось создать TextToSpeech: ${t.message}")
            }
        }
    }

    private fun isRussianPreferred(): Boolean {
        return when (SettingsStore.appLanguage) {
            AppLanguage.RU -> true
            AppLanguage.EN -> false
            AppLanguage.AUTO -> Locale.getDefault().language.equals("ru", ignoreCase = true)
        }
    }

    fun speakText(context: Context, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return

        val appCtx = context.applicationContext
        appContext = appCtx
        SettingsStore.lastVoiceHeard = clean
        AppLog.i("VOICE", "Ответ: $clean")

        ioExecutor.execute {
            try {
                ensureTtsInitialized(appCtx)
                if (!ttsReady) {
                    ttsInitLatch?.await(2800L, TimeUnit.MILLISECONDS)
                }
                val engine = ttsEngine
                if (engine == null || !ttsReady) {
                    AppLog.w("TTS", "Озвучка пропущена: движок TTS не готов на устройстве")
                    return@execute
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    engine.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    val params = Bundle().apply {
                        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
                    }
                    val code = engine.speak(clean, TextToSpeech.QUEUE_FLUSH, params, "sds_utterance_${System.currentTimeMillis()}")
                    if (code != TextToSpeech.SUCCESS) {
                        AppLog.w("TTS", "engine.speak вернул код ошибки: $code")
                    }
                } else {
                    @Suppress("DEPRECATION")
                    engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null)
                }
            } catch (t: Throwable) {
                AppLog.e("TTS", "Сбой озвучивания: ${t.message}")
            }
        }
    }

    // Алиасы для совместимости с вызовами из OfflineVoiceEngine
    fun processOnlineVoiceQuery(context: Context, rawQuery: String) = handleOnlineVoiceQuery(context, rawQuery)
    fun answerOnlineQuery(context: Context, rawQuery: String) = handleOnlineVoiceQuery(context, rawQuery)

    fun handleOnlineVoiceQuery(context: Context, rawQuery: String) {
        val query = rawQuery.trim()
        if (query.isEmpty()) return
        val appCtx = context.applicationContext
        appContext = appCtx

        ioExecutor.execute {
            try {
                val lower = query.lowercase(Locale.getDefault())
                val answer = when {
                    isWeatherQuery(lower) -> buildWeatherReply(appCtx, query)
                    isTimeOrDateQuery(lower) -> buildTimeDateReply(lower)
                    else -> buildGeneralKnowledgeReply(query)
                }
                speakText(appCtx, answer)
            } catch (t: Throwable) {
                AppLog.e("VOICE", "Ошибка обработки онлайн-запроса: ${t.message}")
                val errMsg = if (isRussianPreferred()) {
                    "Не удалось получить ответ из сети. Проверьте подключение к интернету."
                } else {
                    "Could not fetch an online answer. Please check your internet connection."
                }
                speakText(appCtx, errMsg)
            }
        }
    }

    private fun isWeatherQuery(lower: String): Boolean {
        val keywords = listOf(
            "погод", "температур", "градус", "дожд", "снег", "гололед", "гололёд",
            "прогноз", "на улице", "ветер", "холодно", "тепло", "жарко",
            "weather", "temperature", "forecast", "rain", "snow"
        )
        return keywords.any { lower.contains(it) }
    }

    private fun isTimeOrDateQuery(lower: Boolean): Boolean = false

    private fun isTimeOrDateQuery(lower: String): Boolean {
        return lower.contains("сколько врем") ||
            lower.contains("который час") ||
            lower.contains("какое число") ||
            lower.contains("какой сегодня день") ||
            lower.contains("what time") ||
            lower.contains("what date")
    }

    private fun buildTimeDateReply(lower: String): String {
        val now = Date()
        return if (isRussianPreferred()) {
            if (lower.contains("число") || lower.contains("день")) {
                val fmt = SimpleDateFormat("d MMMM, EEEE", Locale("ru", "RU"))
                "Сегодня ${fmt.format(now)}."
            } else {
                val fmt = SimpleDateFormat("HH:mm", Locale("ru", "RU"))
                "Сейчас ${fmt.format(now)}."
            }
        } else {
            val fmt = SimpleDateFormat("HH:mm, EEEE, MMM d", Locale.US)
            "It is ${fmt.format(now)}."
        }
    }

    private fun extractCityFromWeatherQuery(query: String): String? {
        val patterns = listOf(
            Regex("""(?:погода|прогноз|температура)\s+(?:в|во|по)\s+([а-яА-ЯёЁa-zA-Z\-]{3,}(?:\s+[а-яА-ЯёЁa-zA-Z\-]{3,})?)""", RegexOption.IGNORE_CASE),
            Regex("""(?:weather|forecast)\s+(?:in|for)\s+([a-zA-Z\-]{3,}(?:\s+[a-zA-Z\-]{3,})?)""", RegexOption.IGNORE_CASE)
        )
        for (regex in patterns) {
            val match = regex.find(query) ?: continue
            val candidate = match.groupValues.getOrNull(1)?.trim().orEmpty()
            val stopWords = setOf("сегодня", "завтра", "сейчас", "улице", "городе", "today", "tomorrow", "now")
            if (candidate.isNotBlank() && candidate.lowercase(Locale.getDefault()) !in stopWords) {
                return candidate
            }
        }
        return null
    }

    private data class ResolvedGeo(
        val lat: Double,
        val lon: Double,
        val placeLabel: String
    )

    @SuppressLint("MissingPermission")
    private fun resolveLocationForWeather(context: Context, explicitCity: String?): ResolvedGeo? {
        // 1. Если пользователь назвал город ("погода в Ногинске") — геокодируем через Open-Meteo
        if (!explicitCity.isNullOrBlank()) {
            geocodeCityOpenMeteo(explicitCity)?.let { return it }
        }

        // 2. Текущие координаты из SettingsStore
        val savedLat = SettingsStore.lastLatitude
        val savedLon = SettingsStore.lastLongitude
        if (savedLat != null && savedLon != null && (abs(savedLat) > 0.01 || abs(savedLon) > 0.01)) {
            return ResolvedGeo(savedLat, savedLon, explicitCity ?: "")
        }

        // 3. Последняя известная точка из LocationManager (GPS / Network / Passive)
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (hasFine || hasCoarse) {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            if (lm != null) {
                val providers = listOf(
                    LocationManager.GPS_PROVIDER,
                    LocationManager.NETWORK_PROVIDER,
                    LocationManager.PASSIVE_PROVIDER
                )
                var bestLoc: Location? = null
                for (p in providers) {
                    val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
                    if (bestLoc == null || loc.time > bestLoc.time) {
                        bestLoc = loc
                    }
                }
                if (bestLoc != null) {
                    SettingsStore.lastLatitude = bestLoc.latitude
                    SettingsStore.lastLongitude = bestLoc.longitude
                    return ResolvedGeo(bestLoc.latitude, bestLoc.longitude, "")
                }
            }
        }

        // 4. Резервное определение города и координат по IP (выручает в помещении до фикса GPS)
        return resolveLocationByIp()
    }

    private fun geocodeCityOpenMeteo(cityName: String): ResolvedGeo? {
        return try {
            val encoded = URLEncoder.encode(cityName, "UTF-8")
            val lang = if (isRussianPreferred()) "ru" else "en"
            val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=$lang&format=json"
            val raw = httpGetString(url) ?: return null
            val json = JSONObject(raw)
            val results = json.optJSONArray("results") ?: return null
            if (results.length() == 0) return null
            val first = results.getJSONObject(0)
            val lat = first.getDouble("latitude")
            val lon = first.getDouble("longitude")
            val resolvedName = first.optString("name", cityName)
            ResolvedGeo(lat, lon, resolvedName)
        } catch (t: Throwable) {
            AppLog.w("WEATHER", "Геокодирование города '$cityName' не удалось: ${t.message}")
            null
        }
    }

    private fun resolveLocationByIp(): ResolvedGeo? {
        // Попытка 1: ipwho.is (HTTPS, поддержка русского языка)
        try {
            val raw = httpGetString("https://ipwho.is/?lang=ru")
            if (!raw.isNullOrBlank()) {
                val obj = JSONObject(raw)
                if (obj.optBoolean("success", false)) {
                    val lat = obj.optDouble("latitude", Double.NaN)
                    val lon = obj.optDouble("longitude", Double.NaN)
                    val city = obj.optString("city", "")
                    if (!lat.isNaN() && !lon.isNaN()) {
                        SettingsStore.lastLatitude = lat
                        SettingsStore.lastLongitude = lon
                        AppLog.i("WEATHER", "Координаты определены по IP: $city ($lat, $lon)")
                        return ResolvedGeo(lat, lon, city)
                    }
                }
            }
        } catch (_: Throwable) { }

        // Попытка 2: ip-api.com
        try {
            val raw = httpGetString("http://ip-api.com/json/?lang=ru")
            if (!raw.isNullOrBlank()) {
                val obj = JSONObject(raw)
                if (obj.optString("status") == "success") {
                    val lat = obj.optDouble("lat", Double.NaN)
                    val lon = obj.optDouble("lon", Double.NaN)
                    val city = obj.optString("city", "")
                    if (!lat.isNaN() && !lon.isNaN()) {
                        SettingsStore.lastLatitude = lat
                        SettingsStore.lastLongitude = lon
                        AppLog.i("WEATHER", "Координаты определены по IP (резерв): $city ($lat, $lon)")
                        return ResolvedGeo(lat, lon, city)
                    }
                }
            }
        } catch (_: Throwable) { }

        return null
    }

    private fun buildWeatherReply(context: Context, query: String): String {
        val explicitCity = extractCityFromWeatherQuery(query)
        val geo = resolveLocationForWeather(context, explicitCity)
        if (geo == null) {
            AppLog.w("WEATHER", "Не удалось определить координаты ни по GPS, ни по IP")
            return if (isRussianPreferred()) {
                "Не удалось определить ваше местоположение. Проверьте включённый GPS или интернет."
            } else {
                "Could not determine your location. Please check GPS or internet connection."
            }
        }

        // Основной источник: Open-Meteo
        fetchOpenMeteoWeather(geo)?.let { return it }

        // Резервный источник: wttr.in
        fetchWttrWeather(geo)?.let { return it }

        AppLog.e("WEATHER", "Оба погодных сервиса (Open-Meteo и wttr.in) не ответили")
        return if (isRussianPreferred()) {
            "Сервис погоды временно недоступен. Проверьте подключение к интернету."
        } else {
            "Weather service is temporarily unavailable. Please check your internet connection."
        }
    }

    private fun fetchOpenMeteoWeather(geo: ResolvedGeo): String? {
        return try {
            val url = String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m&wind_speed_unit=ms&timezone=auto",
                geo.lat,
                geo.lon
            )
            val raw = httpGetString(url) ?: return null
            val root = JSONObject(raw)
            val current = root.getJSONObject("current")
            val temp = current.getDouble("temperature_2m").roundToInt()
            val feelsLike = current.optDouble("apparent_temperature", temp.toDouble()).roundToInt()
            val windMs = current.optDouble("wind_speed_10m", 0.0).roundToInt()
            val code = current.optInt("weather_code", 0)

            updateIceAlertFromTemp(temp.toDouble())

            val desc = describeWmoWeatherCode(code)
            val placePrefix = if (geo.placeLabel.isNotBlank()) {
                if (isRussianPreferred()) "В городе ${geo.placeLabel} сейчас " else "In ${geo.placeLabel} it is currently "
            } else {
                if (isRussianPreferred()) "Сейчас за бортом " else "Currently outside it is "
            }

            if (isRussianPreferred()) {
                val tempWord = formatCelsiusRu(temp)
                val feelsWord = formatCelsiusRu(feelsLike)
                val iceNote = if (temp in -3..2) " Возможен гололёд, будьте осторожны." else ""
                "$placePrefix$desc, $tempWord, ощущается как $feelsWord, ветер $windMs метров в секунду.$iceNote"
            } else {
                "$placePrefix$desc, $temp degrees Celsius, feels like $feelsLike, wind $windMs meters per second."
            }
        } catch (t: Throwable) {
            AppLog.w("WEATHER", "Ошибка Open-Meteo: ${t.message}")
            null
        }
    }

    private fun fetchWttrWeather(geo: ResolvedGeo): String? {
        return try {
            val lang = if (isRussianPreferred()) "ru" else "en"
            val url = String.format(Locale.US, "https://wttr.in/%.4f,%.4f?format=j1&lang=%s", geo.lat, geo.lon, lang)
            val raw = httpGetString(url) ?: return null
            val root = JSONObject(raw)
            val currentArr = root.getJSONArray("current_condition")
            val cur = currentArr.getJSONObject(0)
            val temp = cur.getString("temp_C").toIntOrNull() ?: return null
            val feels = cur.optString("FeelsLikeC", temp.toString()).toIntOrNull() ?: temp
            val windKmh = cur.optString("windspeedKmph", "0").toDoubleOrNull() ?: 0.0
            val windMs = (windKmh / 3.6).roundToInt()

            val descKey = if (isRussianPreferred()) "lang_ru" else "weatherDesc"
            val desc = cur.optJSONArray(descKey)
                ?.optJSONObject(0)
                ?.optString("value")
                ?.trim()
                .orEmpty()
                .ifBlank { if (isRussianPreferred()) "переменная облачность" else "partly cloudy" }

            updateIceAlertFromTemp(temp.toDouble())

            if (isRussianPreferred()) {
                "Сейчас $desc, ${formatCelsiusRu(temp)}, ощущается как ${formatCelsiusRu(feels)}, ветер $windMs метров в секунду."
            } else {
                "Currently $desc, $temp degrees Celsius, feels like $feels, wind $windMs meters per second."
            }
        } catch (t: Throwable) {
            AppLog.w("WEATHER", "Ошибка резервного wttr.in: ${t.message}")
            null
        }
    }

    private fun formatCelsiusRu(temp: Int): String {
        val sign = when {
            temp > 0 -> "плюс "
            temp < 0 -> "минус "
            else -> ""
        }
        val absVal = abs(temp)
        val mod100 = absVal % 100
        val mod10 = absVal % 10
        val unit = when {
            mod100 in 11..14 -> "градусов"
            mod10 == 1 -> "градус"
            mod10 in 2..4 -> "градуса"
            else -> "градусов"
        }
        return "$sign$absVal $unit"
    }

    private fun describeWmoWeatherCode(code: Int): String {
        return if (isRussianPreferred()) {
            when (code) {
                0 -> "ясно"
                1, 2 -> "малооблачно"
                3 -> "пасмурно"
                45, 48 -> "туман"
                51, 53, 55 -> "морось"
                56, 57 -> "ледяная морось"
                61, 63, 65 -> "дождь"
                66, 67 -> "ледяной дождь"
                71, 73, 75, 77 -> "снег"
                80, 81, 82 -> "ливень"
                85, 86 -> "снегопад"
                95, 96, 99 -> "гроза"
                else -> "облачно"
            }
        } else {
            when (code) {
                0 -> "clear sky"
                1, 2 -> "partly cloudy"
                3 -> "overcast"
                45, 48 -> "foggy"
                51, 53, 55, 61, 63, 65 -> "rainy"
                71, 73, 75, 77, 85, 86 -> "snowy"
                95, 96, 99 -> "thunderstorm"
                else -> "cloudy"
            }
        }
    }

    private fun buildGeneralKnowledgeReply(query: String): String {
        val cleanedTopic = query
            .replace(Regex("""^(что такое|кто такой|кто такая|расскажи про|найди|скажи|подскажи|what is|who is|tell me about)\s+""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { query }

        val lang = if (isRussianPreferred()) "ru" else "en"
        try {
            val encoded = URLEncoder.encode(cleanedTopic, "UTF-8")
            val searchUrl = "https://$lang.wikipedia.org/w/api.php?action=opensearch&search=$encoded&limit=1&namespace=0&format=json"
            val searchRaw = httpGetString(searchUrl)
            if (!searchRaw.isNullOrBlank()) {
                val arr = org.json.JSONArray(searchRaw)
                val titles = arr.optJSONArray(1)
                val title = titles?.optString(0).orEmpty()
                if (title.isNotBlank()) {
                    val titleEncoded = URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
                    val summaryUrl = "https://$lang.wikipedia.org/api/rest_v1/page/summary/$titleEncoded"
                    val summaryRaw = httpGetString(summaryUrl)
                    if (!summaryRaw.isNullOrBlank()) {
                        val summaryJson = JSONObject(summaryRaw)
                        val extract = summaryJson.optString("extract", "").trim()
                        if (extract.isNotBlank()) {
                            val shortAnswer = extract.split(Regex("""(?<=[.!?])\s+"""))
                                .take(2)
                                .joinToString(" ")
                                .take(260)
                            return shortAnswer
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            AppLog.w("VOICE", "Ошибка поиска ответа в Wikipedia: ${t.message}")
        }

        return if (isRussianPreferred()) {
            "По запросу «$cleanedTopic» краткой справки не найдено."
        } else {
            "No summary found for \"$cleanedTopic\"."
        }
    }

    private fun httpGetString(urlString: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(urlString)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6500
                readTimeout = 6500
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "SmartDriveSuite/2.0 (Android)")
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            if (code in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                AppLog.w("NET", "HTTP $code для $urlString")
                null
            }
        } catch (t: Throwable) {
            AppLog.w("NET", "Сетевая ошибка ($urlString): ${t.message}")
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    // =========================================================================
    // ПОГОДНЫЙ КОНТРОЛЬ ГОЛОЛЁДА И ШИН
    // =========================================================================
    fun checkWeatherAndIceRisk(lat: Double?, lon: Double?) {
        if (!SettingsStore.isProActive || !SettingsStore.weatherIceAlertEnabled) {
            SettingsStore.isWeatherIceAlertActive = false
            return
        }
        if (lat == null || lon == null) return

        val now = System.currentTimeMillis()
        if (now - lastWeatherCheckMs < 20 * 60_000L) return
        lastWeatherCheckMs = now

        ioExecutor.execute {
            try {
                val url = String.format(
                    Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m&timezone=auto",
                    lat,
                    lon
                )
                val raw = httpGetString(url) ?: return@execute
                val temp = JSONObject(raw).getJSONObject("current").getDouble("temperature_2m")
                updateIceAlertFromTemp(temp)
            } catch (_: Throwable) { }
        }
    }

    private fun updateIceAlertFromTemp(tempCelsius: Double) {
        if (!SettingsStore.isProActive || !SettingsStore.weatherIceAlertEnabled) {
            SettingsStore.isWeatherIceAlertActive = false
            return
        }
        val rounded = tempCelsius.roundToInt()
        if (tempCelsius <= 2.0) {
            SettingsStore.isWeatherIceAlertActive = true
            SettingsStore.weatherWarningText = AppStrings.tr(
                "За бортом ${if (rounded > 0) "+$rounded" else "$rounded"} °C — риск гололёда и падения давления в шинах",
                "Outside ${if (rounded > 0) "+$rounded" else "$rounded"} °C — ice & tire pressure drop risk"
            )
        } else {
            SettingsStore.isWeatherIceAlertActive = false
            SettingsStore.weatherWarningText = ""
        }
    }

    // =========================================================================
    // ПРИГЛУШЕНИЕ МУЗЫКИ ПОД АНТИРАДАРЫ
    // =========================================================================
    fun onRadarNotificationDetected(context: Context, packageName: String) {
        if (!SettingsStore.isProActive || !SettingsStore.radarDuckingEnabled) return
        val pkgLower = packageName.lowercase(Locale.US)
        val isRadarApp = radarPackages.any { it.equals(packageName, ignoreCase = true) } ||
            pkgLower.contains("strelka") ||
            pkgLower.contains("hudspeed") ||
            pkgLower.contains("mapcam") ||
            pkgLower.contains("radar")
        if (!isRadarApp) return

        val now = System.currentTimeMillis()
        if (now - lastRadarDuckMs < 5000L) return
        lastRadarDuckMs = now

        AppLog.i("AUDIO", "Оповещение антирадара ($packageName): приглушение музыки на 3 сек")
        val appCtx = context.applicationContext
        ioExecutor.execute {
            try {
                VolumeController.stepVolume(appCtx, -3, showUi = false)
                Thread.sleep(3000L)
                VolumeController.stepVolume(appCtx, 3, showUi = false)
            } catch (_: Throwable) { }
        }
    }

    // =========================================================================
    // АДАПТИВНЫЙ БАС (DYNAMIC LOUDNESS / EQ)
    // =========================================================================
    fun updateDynamicBass(speedKmh: Float) {
        if (!SettingsStore.isProActive || !SettingsStore.dynamicBassEnabled) {
            if (lastBassStrength > 0) {
                releaseAudioEffects()
            }
            return
        }

        val targetStrength: Short = when {
            speedKmh >= 110f -> 650
            speedKmh >= 85f -> 420
            speedKmh >= 60f -> 220
            else -> 0
        }
        if (targetStrength == lastBassStrength) return
        lastBassStrength = targetStrength

        try {
            if (bassBoost == null) {
                bassBoost = BassBoost(0, 0).apply { enabled = true }
            }
            if (bassBoost?.strengthSupported == true) {
                bassBoost?.setStrength(targetStrength)
            }
            if (equalizer == null) {
                equalizer = Equalizer(0, 0).apply { enabled = true }
            }
            val eq = equalizer
            if (eq != null && eq.numberOfBands > 0) {
                val range = eq.bandLevelRange
                val maxBoostMb = (range[1].toInt() * (targetStrength / 1000f)).toInt().toShort()
                eq.setBandLevel(0.toShort(), maxBoostMb)
            }
        } catch (_: Throwable) { }
    }

    fun releaseAudioEffects() {
        lastBassStrength = -1
        runCatching { bassBoost?.release() }
        runCatching { equalizer?.release() }
        bassBoost = null
        equalizer = null
    }

    // =========================================================================
    // ЛИМИТАТОР СКОРОСТИ (+20 КМ/Ч)
    // =========================================================================
    fun checkSpeedLimiter(speedKmh: Float) {
        if (!SettingsStore.isProActive || !SettingsStore.speedLimiterEnabled) return
        val threshold = SettingsStore.speedLimitKmh + 18f
        if (speedKmh >= threshold) {
            val now = System.currentTimeMillis()
            if (now - lastSpeedLimitAlertMs > 12_000L) {
                lastSpeedLimitAlertMs = now
                playBeepTone(ToneGenerator.TONE_PROP_BEEP2, 220)
                AppLog.w("LIMIT", "Превышение порога лимитаторa: ${speedKmh.roundToInt()} км/ч (лимит ${SettingsStore.speedLimitKmh})")
            }
        }
    }

    // =========================================================================
    // КОНТРОЛЬ УСТАЛОСТИ («АНТИСОН»)
    // =========================================================================
    fun updateAntiSleepMonitor(speedKmh: Float, isNight: Boolean) {
        if (!SettingsStore.isProActive || !SettingsStore.antiSleepEnabled) {
            continuousNightDriveMs = 0L
            lastAntiSleepTickMs = 0L
            return
        }

        val now = System.currentTimeMillis()
        if (lastAntiSleepTickMs == 0L) {
            lastAntiSleepTickMs = now
            return
        }
        val dt = (now - lastAntiSleepTickMs).coerceIn(0L, 5000L)
        lastAntiSleepTickMs = now

        if (isNight && speedKmh > 70f) {
            continuousNightDriveMs += dt
            if (continuousNightDriveMs >= 2 * 3600_000L && (now - lastAntiSleepAlertMs) > 10 * 60_000L) {
                lastAntiSleepAlertMs = now
                playBeepTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 450)
                appContext?.let { ctx ->
                    speakText(
                        ctx,
                        AppStrings.tr(
                            "Внимание! Вы за рулём ночью более двух часов без остановки. Рекомендуется отдохнуть.",
                            "Attention! You have been driving at night for over two hours. Please take a break."
                        )
                    )
                }
            }
        } else if (speedKmh < 3f) {
            continuousNightDriveMs = (continuousNightDriveMs - dt * 4).coerceAtLeast(0L)
        }
    }

    // =========================================================================
    // РЕЖИМ «АВТОМОЙКА / СЕРВИС» (VALET GUARD)
    // =========================================================================
    fun toggleValetMode(context: Context, enable: Boolean) {
        SettingsStore.valetModeEnabled = enable
        if (enable) {
            valetAnchorLat = SettingsStore.lastLatitude
            valetAnchorLon = SettingsStore.lastLongitude
            AppLog.i("VALET", "Режим Valet Guard АКТИВИРОВАН (потолок громкости = 5)")
        } else {
            valetAnchorLat = null
            valetAnchorLon = null
            AppLog.i("VALET", "Режим Valet Guard ОТКЛЮЧЁН")
        }
        SettingsStore.save(context)
    }

    fun checkValetGeofence(context: Context) {
        if (!SettingsStore.isValetModeActive) return
        val aLat = valetAnchorLat ?: return
        val aLon = valetAnchorLon ?: return
        val cLat = SettingsStore.lastLatitude ?: return
        val cLon = SettingsStore.lastLongitude ?: return

        val results = FloatArray(1)
        Location.distanceBetween(aLat, aLon, cLat, cLon, results)
        if (results[0] > 300f) {
            val now = System.currentTimeMillis()
            if (now - lastValetAlertMs > 20_000L) {
                lastValetAlertMs = now
                playBeepTone(ToneGenerator.TONE_SUP_ERROR, 500)
                AppLog.e("VALET", "ТРЕВОГА Valet Guard! Автомобиль перемещён на ${results[0].roundToInt()} м от точки сдачи!")
            }
        }
    }

    // =========================================================================
    // «ЧЁРНЫЙ ЯЩИК» СКОРОСТИ (БУФЕР 15 МИНУТ)
    // =========================================================================
    fun recordTelemetrySample(context: Context, speedKmh: Float) {
        if (!SettingsStore.isProActive || !SettingsStore.blackBoxEnabled) return
        val now = System.currentTimeMillis()
        if (now - lastTelemetrySampleMs < 1000L) return

        val dtSec = if (lastTelemetrySampleMs == 0L) 1f else ((now - lastTelemetrySampleMs) / 1000f).coerceAtLeast(0.5f)
        val decelKmhPerSec = (lastTelemetrySpeed - speedKmh) / dtSec

        lastTelemetrySampleMs = now
        lastTelemetrySpeed = speedKmh

        synchronized(telemetryBuffer) {
            telemetryBuffer.addLast(
                TelemetryPoint(
                    timestampMs = now,
                    speedKmh = speedKmh,
                    lat = SettingsStore.lastLatitude,
                    lon = SettingsStore.lastLongitude
                )
            )
            val cutoff = now - 15 * 60_000L
            while (telemetryBuffer.isNotEmpty() && telemetryBuffer.first().timestampMs < cutoff) {
                telemetryBuffer.removeFirst()
            }
        }

        // Авто-фиксация резкого экстренного торможения (> 24 км/ч за секунду)
        if (decelKmhPerSec > 24f && (now - lastAutoIncidentMs) > 60_000L) {
            lastAutoIncidentMs = now
            AppLog.w("BLACKBOX", "Обнаружено резкое торможение (-${decelKmhPerSec.roundToInt()} км/ч/с)! Сохраняю трек.")
            exportBlackBoxIncident(context)
        }
    }

    fun exportBlackBoxIncident(context: Context) {
        ioExecutor.execute {
            try {
                val snapshot = synchronized(telemetryBuffer) { telemetryBuffer.toList() }
                val dir = File(context.cacheDir, "blackbox").apply { mkdirs() }
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val file = File(dir, "incident_$stamp.csv")
                val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

                file.bufferedWriter(Charsets.UTF_8).use { out ->
                    out.appendLine("Time,Speed_kmh,Latitude,Longitude")
                    for (pt in snapshot) {
                        out.appendLine(
                            "${timeFmt.format(Date(pt.timestampMs))},${String.format(Locale.US, "%.1f", pt.speedKmh)},${pt.lat ?: ""},${pt.lon ?: ""}"
                        )
                    }
                }

                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "Smart Drive Suite BlackBox $stamp")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(Intent.createChooser(shareIntent, "BlackBox Export").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
                AppLog.i("BLACKBOX", "Трек Чёрного ящика выгружен (${snapshot.size} точек)")
            } catch (t: Throwable) {
                AppLog.e("BLACKBOX", "Ошибка выгрузки Чёрного ящика: ${t.message}")
            }
        }
    }

    // =========================================================================
    // СКРЫТЫЙ ДИКТОФОН «РАЗГОВОР С ИНСПЕКТОРОМ»
    // =========================================================================
    fun startInspectorRecording(context: Context) {
        if (SettingsStore.isInspectorRecordingNow) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            AppLog.w("REC", "Нет разрешения на микрофон для диктофона")
            return
        }
        try {
            val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
            val recDir = File(baseDir, "InspectorRecords").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outFile = File(recDir, "record_$stamp.m4a")

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(96_000)
                setAudioSamplingRate(44_100)
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
            currentRecordingFile = outFile
            SettingsStore.isInspectorRecordingNow = true
            AppLog.i("REC", "Скрытая запись диктофона начата: ${outFile.name}")
        } catch (t: Throwable) {
            SettingsStore.isInspectorRecordingNow = false
            AppLog.e("REC", "Ошибка запуска диктофона: ${t.message}")
        }
    }

    fun stopInspectorRecording() {
        if (!SettingsStore.isInspectorRecordingNow && mediaRecorder == null) return
        try {
            mediaRecorder?.stop()
        } catch (_: Throwable) { }
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
        SettingsStore.isInspectorRecordingNow = false
        AppLog.i("REC", "Запись диктофона остановлена и сохранена: ${currentRecordingFile?.name ?: "OK"}")
    }

    // =========================================================================
    // БЕГУЩАЯ СТРОКА ТЕКУЩЕГО ТРЕКА В ОВЕРЛЕЕ
    // =========================================================================
    fun queryCurrentTrackMarquee(context: Context): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return ""
        return try {
            val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return ""
            val component = ComponentName(context, MediaNotificationListener::class.java)
            val controllers = msm.getActiveSessions(component)
            val active = controllers.firstOrNull { ctrl ->
                val meta = ctrl.metadata
                meta != null && (
                    !meta.getString(android.media.MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank() ||
                        !meta.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST).isNullOrBlank()
                    )
            } ?: return ""

            val meta = active.metadata ?: return ""
            val artist = meta.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST).orEmpty().trim()
            val title = meta.getString(android.media.MediaMetadata.METADATA_KEY_TITLE).orEmpty().trim()
            listOf(artist, title).filter { it.isNotBlank() }.joinToString(" — ")
        } catch (_: Throwable) {
            ""
        }
    }

    // =========================================================================
    // ГОЛОСОВЫЕ «ЯКОРЯ» НАВИГАТОРА И ГЕО-ЗАМЕТКИ
    // =========================================================================
    fun launchNavigationToAnchor(context: Context, anchorQuery: String): Boolean {
        val clean = anchorQuery.trim().lowercase(Locale.getDefault())
        val match = SettingsStore.navAnchors.firstOrNull {
            it.name.lowercase(Locale.getDefault()).contains(clean) ||
                clean.contains(it.name.lowercase(Locale.getDefault()))
        } ?: return false

        return try {
            val uri = Uri.parse("geo:${match.lat},${match.lon}?q=${match.lat},${match.lon}(${Uri.encode(match.name)})")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            AppLog.i("NAV", "Маршрут построен к якорю: ${match.name}")
            true
        } catch (t: Throwable) {
            AppLog.e("NAV", "Не удалось открыть навигатор: ${t.message}")
            false
        }
    }

    fun addGeoNote(context: Context, noteText: String) {
        val text = noteText.trim()
        if (text.isEmpty()) return
        val stamp = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date())
        val coords = if (SettingsStore.lastLatitude != null && SettingsStore.lastLongitude != null) {
            String.format(Locale.US, " (%.5f, %.5f)", SettingsStore.lastLatitude, SettingsStore.lastLongitude)
        } else {
            ""
        }
        val entry = "[$stamp] $text$coords"
        @Suppress("UNCHECKED_CAST")
        runCatching {
            (SettingsStore.geoNotes as MutableList<String>).add(entry)
        }
        SettingsStore.save(context)
        AppLog.i("NOTE", "Гео-заметка сохранена: $entry")
    }

    fun shareNotesToTelegram(context: Context) {
        if (SettingsStore.geoNotes.isEmpty()) return
        val body = SettingsStore.geoNotes.joinToString("\n") { it.toString() }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Smart Drive Suite — Гео-заметки:\n\n$body")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            val tgIntent = Intent(intent).apply { setPackage("org.telegram.messenger") }
            context.startActivity(tgIntent)
        }.onFailure {
            runCatching {
                context.startActivity(Intent.createChooser(intent, "Share Geo-Notes").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
        }
    }

    // =========================================================================
    // WATCHDOG МАГНИТОЛЫ ПОСЛЕ СНА И КАРУСЕЛЬ РАДИО / МУЗЫКИ
    // =========================================================================
    fun checkHeadUnitWakeup(context: Context, onRestartGps: () -> Unit) {
        if (!SettingsStore.isProActive || !SettingsStore.headUnitWatchdogEnabled || !HardwareInfo.isHeadUnit()) return
        val now = System.currentTimeMillis()
        if (lastWatchdogCheckMs != 0L && (now - lastWatchdogCheckMs) > 25_000L) {
            AppLog.i("WATCHDOG", "Обнаружен выход магнитолы из сна: перезапуск GPS и проверка медиа")
            onRestartGps()
        }
        lastWatchdogCheckMs = now
    }

    fun switchRadioMusicCarousel(context: Context, preferRadio: Boolean? = null) {
        try {
            if (preferRadio == true) {
                MediaControlManager.pause(context)
                val radioPackages = listOf("com.syu.radio", "com.tw.radio", "com.ts.mainui", "com.microntek.radio")
                for (pkg in radioPackages) {
                    val launch = context.packageManager.getLaunchIntentForPackage(pkg)
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(launch)
                        AppLog.i("MEDIA", "Карусель: переключено на штатное радио ($pkg)")
                        return
                    }
                }
            } else {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY))
                MediaControlManager.play(context)
                AppLog.i("MEDIA", "Карусель: запущено воспроизведение музыки")
            }
        } catch (t: Throwable) {
            AppLog.w("MEDIA", "Ошибка карусели радио/музыки: ${t.message}")
        }
    }

    private fun playBeepTone(toneType: Int, durationMs: Int) {
        ioExecutor.execute {
            try {
                val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85)
                tg.startTone(toneType, durationMs)
                Thread.sleep(durationMs.toLong() + 80L)
                tg.release()
            } catch (_: Throwable) { }
        }
    }
}
