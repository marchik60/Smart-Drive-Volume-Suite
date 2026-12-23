package com.smartvolume.pro.data

import java.util.Locale

enum class AppLanguage {
    AUTO,
    RU,
    EN
}

object AppStrings {

    private fun resolveLanguageEnum(): AppLanguage {
        return when (SettingsStore.appLanguage.trim().lowercase(Locale.ROOT)) {
            "en" -> AppLanguage.EN
            "ru" -> AppLanguage.RU
            "auto" -> AppLanguage.AUTO
            else -> AppLanguage.RU
        }
    }

    fun isEnglish(): Boolean {
        return when (resolveLanguageEnum()) {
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

    fun splashStyleName(style: SplashVisualStyle): String {
        return when (style) {
            SplashVisualStyle.AUTO -> tr("Авто (по версии Android)", "Auto (by Android version)")
            SplashVisualStyle.NEON -> tr("Неон (Кибер-голограмма)", "Neon (Cyber Hologram)")
            SplashVisualStyle.GOOGLE_3D -> tr("Google 3D (Реалистичная)", "Google 3D (Realistic)")
        }
    }

    fun vehicleBodyName(type: VehicleBodyType): String {
        return when (type) {
            VehicleBodyType.MOTORCYCLE -> tr("Мотоцикл", "Motorcycle")
            VehicleBodyType.SEDAN -> tr("Седан", "Sedan")
            VehicleBodyType.COUPE -> tr("Купе", "Coupe")
            VehicleBodyType.HATCHBACK_5D -> tr("Хэтчбек", "Hatchback")
            VehicleBodyType.HATCHBACK_3D -> tr("Хэтчбек 3дв.", "Hatchback 3-Door")
            VehicleBodyType.WAGON -> tr("Универсал", "Station Wagon")
            VehicleBodyType.CROSSOVER -> tr("Кроссовер", "Crossover")
            VehicleBodyType.SUV -> tr("Внедорожник", "SUV / 4x4")
            VehicleBodyType.PICKUP -> tr("Пикап", "Pickup")
            VehicleBodyType.MINIVAN -> tr("Минивэн", "Minivan")
            VehicleBodyType.CAMPER -> tr("Кемпер", "Camper / RV")
            VehicleBodyType.TRACTOR_TRUCK -> tr("Тягач", "Semi-Tractor")
            VehicleBodyType.CARGO_TRUCK -> tr("Грузовик", "Cargo Truck")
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
