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

        // Общая нормализация предложного падежа для городов на -ск / -град / -бург / -ово / -ево / -ино
        return when {
            rawCity.endsWith("ске") -> rawCity.dropLast(1) // Ногинске -> Ногинск
            rawCity.endsWith("граде") -> rawCity.dropLast(1) // Волгограде -> Волгоград
            rawCity.endsWith("бурге") -> rawCity.dropLast(1) // Екатеринбурге -> Екатеринбург
            rawCity.endsWith("ове") -> rawCity.dropLast(1) + "о" // Иванове -> Иваново
            rawCity.endsWith("еве") -> rawCity.dropLast(1) + "о" // Королеве -> Королево
            rawCity.endsWith("ине") -> rawCity.dropLast(1) + "о" // Пушкине -> Пушкино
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
