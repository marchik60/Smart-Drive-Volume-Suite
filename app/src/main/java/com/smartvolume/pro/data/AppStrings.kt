package com.smartvolume.pro.data

import java.util.Locale

enum class AppLanguage(val title: String) {
    AUTO("Авто (система) / Auto"),
    RU("Русский"),
    EN("English")
}

object AppStrings {
    fun isEnglish(): Boolean {
        return when (SettingsStore.appLanguage) {
            AppLanguage.EN -> true
            AppLanguage.RU -> false
            AppLanguage.AUTO -> Locale.getDefault().language.lowercase() != "ru"
        }
    }

    fun tr(ru: String, en: String): String = if (isEnglish()) en else ru

    fun speedSourceLabel(raw: String, sats: Int): String {
        val en = isEnglish()
        return when (raw) {
            "GPS" -> if (sats > 0) (if (en) "GPS · $sats sat." else "GPS · $sats сп.") else "GPS"
            "CAN" -> "CAN"
            "НЕТ CAN" -> if (en) "NO CAN" else "НЕТ CAN"
            else -> if (en) "SEARCH" else "ПОИСК"
        }
    }

    fun presetTitle(raw: String): String {
        if (!isEnglish()) return raw
        return when (raw) {
            "Тихий" -> "Quiet"
            "Город" -> "City"
            "Трасса" -> "Highway"
            "Свой" -> "Custom"
            else -> raw
        }
    }

    fun orientationTitle(o: OverlayOrientation): String = when (o) {
        OverlayOrientation.VERTICAL -> tr("Вертикальная", "Vertical")
        OverlayOrientation.HORIZONTAL -> tr("Горизонтальная", "Horizontal")
    }

    fun anchorTitle(a: SnapAnchor): String = when (a) {
        SnapAnchor.LEFT -> tr("Влево", "Left")
        SnapAnchor.CENTER_V, SnapAnchor.CENTER_H -> tr("Центр", "Center")
        SnapAnchor.RIGHT -> tr("Вправо", "Right")
        SnapAnchor.TOP -> tr("Вверх", "Top")
        SnapAnchor.BOTTOM -> tr("Вниз", "Bottom")
    }

    fun speedModeTitle(m: SpeedSourceMode): String = when (m) {
        SpeedSourceMode.HYBRID -> tr("Гибрид (GPS + CAN)", "Hybrid (GPS + CAN)")
        SpeedSourceMode.GPS_ONLY -> tr("Только GPS", "GPS Only")
        SpeedSourceMode.CAN_ONLY -> tr("Только CAN (FYT/DUDU)", "CAN Only (FYT/DUDU)")
    }

    fun dayNightTitle(m: DayNightAutoMode): String = when (m) {
        DayNightAutoMode.MANUAL -> tr("Вручную", "Manual")
        DayNightAutoMode.SYSTEM -> tr("По фарам / Яркости / GPS", "By Headlights / Brightness / GPS")
        DayNightAutoMode.SCHEDULE -> tr("По времени (07:00 / 20:00)", "By Schedule (07:00 / 20:00)")
    }

    fun screenModeTitle(m: ScreenOverrideMode): String = when (m) {
        ScreenOverrideMode.AUTO -> tr("Авто (по системе)", "Auto (System)")
        ScreenOverrideMode.FORCE_LANDSCAPE -> tr("Принудительно Горизонтальный", "Force Landscape")
        ScreenOverrideMode.FORCE_PORTRAIT -> tr("Принудительно Вертикальный (Tesla)", "Force Portrait (Tesla)")
    }

    /**
     * Возвращает все фонетические варианты имени (кириллица + латиница),
     * чтобы имя "Cruz" / "Kruz" срабатывало в русской модели как "круз",
     * а "Марчик" срабатывало в английской как "marchik".
     */
    fun getWakeWordVariants(rawName: String): Set<String> {
        val base = rawName.trim().lowercase().ifEmpty { "марчик" }
        val result = linkedSetOf(base)

        val ruToEn = mapOf(
            'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d",
            'е' to "e", 'ё' to "yo", 'ж' to "zh", 'з' to "z", 'и' to "i",
            'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n",
            'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t",
            'у' to "u", 'ф' to "f", 'х' to "kh", 'ц' to "ts", 'ч' to "ch",
            'ш' to "sh", 'щ' to "shch", 'ъ' to "", 'ы' to "y", 'ь' to "",
            'э' to "e", 'ю' to "yu", 'я' to "ya"
        )
        val latBuilder = StringBuilder()
        for (ch in base) {
            latBuilder.append(ruToEn[ch] ?: ch)
        }
        val latinized = latBuilder.toString().trim()
        if (latinized.isNotEmpty()) result.add(latinized)

        val cyr = base
            .replace("shch", "щ")
            .replace("zh", "ж")
            .replace("kh", "х")
            .replace("ts", "ц")
            .replace("ch", "ч")
            .replace("sh", "ш")
            .replace("yu", "ю")
            .replace("ya", "я")
            .replace("yo", "ё")
            .replace("oo", "у")
            .replace("ee", "и")
            .replace("ck", "к")
            .replace("qu", "кв")
            .map { ch ->
                when (ch) {
                    'a' -> "а"; 'b' -> "б"; 'c' -> "к"; 'd' -> "д"; 'e' -> "е"
                    'f' -> "ф"; 'g' -> "г"; 'h' -> "х"; 'i' -> "и"; 'j' -> "дж"
                    'k' -> "к"; 'l' -> "л"; 'm' -> "м"; 'n' -> "н"; 'o' -> "о"
                    'p' -> "п"; 'q' -> "к"; 'r' -> "р"; 's' -> "с"; 't' -> "т"
                    'u' -> "у"; 'v' -> "в"; 'w' -> "в"; 'x' -> "кс"; 'y' -> "й"
                    'z' -> "з"
                    else -> ch.toString()
                }
            }.joinToString("")
        if (cyr.isNotEmpty()) result.add(cyr)

        if (base == "cruz" || base == "cruise") result.add("круз")
        if (base == "круз") {
            result.add("cruz")
            result.add("kruz")
        }
        return result
    }
}
