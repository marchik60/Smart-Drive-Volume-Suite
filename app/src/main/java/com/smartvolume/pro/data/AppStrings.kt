package com.smartvolume.pro.data

import java.util.Locale

object AppStrings {

    fun isEnglish(): Boolean {
        return when (SettingsStore.appLanguage) {
            AppLanguage.EN -> true
            AppLanguage.RU -> false
            AppLanguage.AUTO -> Locale.getDefault().language != "ru"
        }
    }

    fun tr(ru: String, en: String): String {
        return if (isEnglish()) en else ru
    }

    fun translateSpeedSource(source: String): String {
        return when (source) {
            "CAN" -> "CAN"
            "GPS" -> "GPS"
            "НЕТ CAN" -> tr("НЕТ CAN", "NO CAN")
            else -> tr("ПОИСК", "SEARCHING")
        }
    }

    fun presetName(mode: PresetMode): String {
        return when (mode) {
            PresetMode.QUIET -> tr("Тихий", "Quiet")
            PresetMode.CITY -> tr("Город", "City")
            PresetMode.HIGHWAY -> tr("Трасса", "Highway")
            PresetMode.CUSTOM -> tr("Свой", "Custom")
        }
    }

    fun getWakeWordVariants(rawWakeWord: String): List<String> {
        val cleaned = rawWakeWord.trim().lowercase(Locale.getDefault())
        if (cleaned.isEmpty()) return listOf("марчик", "marchik")
        val set = linkedSetOf(cleaned)
        if (cleaned == "марчик" || cleaned == "marchik") {
            set.add("марчик")
            set.add("мальчик")
            set.add("марчек")
            set.add("marchik")
        }
        return set.toList()
    }
}
