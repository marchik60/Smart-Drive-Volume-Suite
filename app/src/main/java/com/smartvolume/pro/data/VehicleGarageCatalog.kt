package com.smartvolume.pro.data

import android.content.Context
import org.json.JSONObject
import java.text.Collator
import java.util.Locale

data class VehicleModelItem(
    val id: String,
    val name: String,
    val allowedBodies: List<VehicleBodyType>
)

data class VehicleBrandItem(
    val id: String,
    val name: String,
    val popular: Boolean,
    val models: List<VehicleModelItem>
)

enum class VehicleModelPreset {
    STANDARD,
    SPORT_TOURING,
    AERO_GT,
    CROSS_LINE,
    OFFROAD_PRO,
    EXEC_AERO,
    VAN_MATRIX,
    HEAVY_RIG
}

enum class BrandGrilleStyle {
    GENERIC_BARS,
    BMW_KIDNEY,
    AUDI_HEX,
    MERCEDES_STAR,
    KIA_TIGER,
    LADA_X_FACE,
    CHEVROLET_SPLIT,
    TOYOTA_TRAPEZOID,
    CHINESE_WIDE_LED,
    JEEP_SLOTS
}

data class EffectiveVehicleRenderSpec(
    val bodyType: VehicleBodyType,
    val brandId: String,
    val modelId: String,
    val displayTitle: String,
    val modelSignature: String,
    val preset: VehicleModelPreset,
    val hasModelEnhancements: Boolean,
    val lengthScale: Float,
    val roofHeightDelta: Float,
    val clearanceDelta: Float,
    val grilleStyle: BrandGrilleStyle,
    val hasWingSpoiler: Boolean,
    val hasRoofRails: Boolean,
    val hasRearSpareWheel: Boolean,
    val hasDualExhaust: Boolean,
    val hasFullWidthLightbar: Boolean
)

object VehicleGarageCatalog {

    val freeGeneralBodies: List<VehicleBodyType> = listOf(
        VehicleBodyType.SEDAN,
        VehicleBodyType.HATCHBACK_5D,
        VehicleBodyType.WAGON,
        VehicleBodyType.CROSSOVER,
        VehicleBodyType.SUV
    )

    @Volatile
    private var cachedBrands: List<VehicleBrandItem>? = null

    private val naturalCollator: Collator by lazy {
        Collator.getInstance(Locale("ru", "RU")).apply {
            strength = Collator.PRIMARY
        }
    }

    private val naturalNameComparator = Comparator<String> { a, b ->
        compareNatural(a.trim(), b.trim())
    }

    private fun compareNatural(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                var endA = i
                while (endA < a.length && a[endA].isDigit()) endA++
                var endB = j
                while (endB < b.length && b[endB].isDigit()) endB++

                val numA = a.substring(i, endA).toLongOrNull() ?: 0L
                val numB = b.substring(j, endB).toLongOrNull() ?: 0L
                if (numA != numB) return numA.compareTo(numB)

                i = endA
                j = endB
            } else {
                var endA = i
                while (endA < a.length && !a[endA].isDigit()) endA++
                var endB = j
                while (endB < b.length && !b[endB].isDigit()) endB++

                val chunkA = a.substring(i, endA)
                val chunkB = b.substring(j, endB)
                val cmp = naturalCollator.compare(chunkA, chunkB)
                if (cmp != 0) return cmp

                i = endA
                j = endB
            }
        }
        return a.length.compareTo(b.length)
    }

    fun ensureLoaded(context: Context): List<VehicleBrandItem> {
        cachedBrands?.let { return it }
        synchronized(this) {
            cachedBrands?.let { return it }
            val loaded = parseFromAssets(context)
            cachedBrands = loaded
            return loaded
        }
    }

    fun getBrands(context: Context): List<VehicleBrandItem> = ensureLoaded(context)

    fun findBrand(context: Context, brandId: String): VehicleBrandItem? {
        if (brandId.isBlank()) return null
        return ensureLoaded(context).firstOrNull { it.id == brandId }
    }

    fun findModel(context: Context, brandId: String, modelId: String): VehicleModelItem? {
        if (brandId.isBlank() || modelId.isBlank()) return null
        return findBrand(context, brandId)?.models?.firstOrNull { it.id == modelId }
    }

    fun normalizeStoredSelection(context: Context) {
        val isPro = SettingsStore.isProActive
        if (SettingsStore.vehicleIsCustomRare) {
            if (!isPro && SettingsStore.vehicleBodyType !in freeGeneralBodies) {
                SettingsStore.vehicleBodyType = VehicleBodyType.SEDAN
            }
            return
        }

        val brand = findBrand(context, SettingsStore.vehicleBrandId)
        if (brand == null) {
            SettingsStore.vehicleBrandId = ""
            SettingsStore.vehicleModelId = ""
            if (!isPro && SettingsStore.vehicleBodyType !in freeGeneralBodies) {
                SettingsStore.vehicleBodyType = VehicleBodyType.SEDAN
            }
            return
        }

        val model = brand.models.firstOrNull { it.id == SettingsStore.vehicleModelId }
            ?: brand.models.firstOrNull()
        if (model == null) {
            SettingsStore.vehicleModelId = ""
            return
        }

        SettingsStore.vehicleModelId = model.id
        if (model.allowedBodies.isNotEmpty() && SettingsStore.vehicleBodyType !in model.allowedBodies) {
            SettingsStore.vehicleBodyType = model.allowedBodies.first()
        }
    }

    fun formatSelectedVehicleSummary(context: Context): String {
        val bodyLabel = bodyDisplayName(SettingsStore.vehicleBodyType)
        if (SettingsStore.vehicleIsCustomRare) {
            val custom = SettingsStore.vehicleCustomLabel.trim()
            return if (custom.isNotEmpty() && SettingsStore.isProActive) {
                "$custom • $bodyLabel"
            } else {
                bodyLabel
            }
        }

        val brand = findBrand(context, SettingsStore.vehicleBrandId)
        val model = findModel(context, SettingsStore.vehicleBrandId, SettingsStore.vehicleModelId)
        return when {
            brand != null && model != null -> "${brand.name} ${model.name} • $bodyLabel"
            brand != null -> "${brand.name} • $bodyLabel"
            else -> bodyLabel
        }
    }

    fun resolveEffectiveRenderSpec(context: Context? = null, isPro: Boolean = SettingsStore.isProActive): EffectiveVehicleRenderSpec {
        val body = SettingsStore.vehicleBodyType
        val brandId = if (SettingsStore.vehicleIsCustomRare) "" else SettingsStore.vehicleBrandId.trim().lowercase()
        val modelId = if (SettingsStore.vehicleIsCustomRare) "" else SettingsStore.vehicleModelId.trim().lowercase()

        val displayTitle = if (context != null) {
            formatSelectedVehicleSummary(context)
        } else {
            val bodyLabel = bodyDisplayName(body)
            val cachedBrand = cachedBrands?.firstOrNull { it.id == brandId }
            val cachedModel = cachedBrand?.models?.firstOrNull { it.id == modelId }
            when {
                SettingsStore.vehicleIsCustomRare && SettingsStore.vehicleCustomLabel.isNotBlank() && isPro ->
                    "${SettingsStore.vehicleCustomLabel.trim()} • $bodyLabel"
                cachedBrand != null && cachedModel != null ->
                    "${cachedBrand.name} ${cachedModel.name} • $bodyLabel"
                cachedBrand != null ->
                    "${cachedBrand.name} • $bodyLabel"
                else -> bodyLabel
            }
        }

        val grille = when (brandId) {
            "bmw" -> BrandGrilleStyle.BMW_KIDNEY
            "audi" -> BrandGrilleStyle.AUDI_HEX
            "mercedes" -> BrandGrilleStyle.MERCEDES_STAR
            "kia", "hyundai", "genesis" -> BrandGrilleStyle.KIA_TIGER
            "lada" -> BrandGrilleStyle.LADA_X_FACE
            "chevrolet" -> BrandGrilleStyle.CHEVROLET_SPLIT
            "toyota", "lexus" -> BrandGrilleStyle.TOYOTA_TRAPEZOID
            "geely", "chery", "haval", "exeed", "omoda", "changan", "li_auto", "voyah", "zeekr", "byd", "gac" ->
                BrandGrilleStyle.CHINESE_WIDE_LED
            "jeep", "tank", "uaz", "land_rover" -> BrandGrilleStyle.JEEP_SLOTS
            else -> BrandGrilleStyle.GENERIC_BARS
        }

        val isLongExec = modelId in setOf(
            "camry", "k5", "optima", "sonata", "accord", "mazda6", "passat", "superb",
            "5_series", "7_series", "e_class", "s_class", "a6", "a8", "es", "gs", "ls",
            "lc_200_300", "tahoe", "suburban", "gls", "x7", "q7", "monjaro", "l9"
        )
        val isCompact = modelId in setOf(
            "polo", "rio", "solaris", "aveo", "spark", "picanto", "getz", "fabia", "matiz", "yaris", "swift", "jimny"
        )
        val isBoxyOffroad = modelId in setOf(
            "g_class", "tank300", "tank400", "niva_legend", "hunter", "patriot", "defender", "wrangler", "jimny", "lc_prado"
        )

        val lengthScale = when {
            isLongExec -> 1.07f
            isCompact -> 0.92f
            else -> 1.0f
        }
        val roofHeightDelta = when {
            isBoxyOffroad -> 0.08f
            modelId in setOf("stinger", "arteon", "cla", "a5", "a7", "camaro", "corvette", "mustang", "911", "panamera", "tugella", "univ") -> -0.05f
            else -> 0f
        }
        val clearanceDelta = when {
            isBoxyOffroad -> 0.06f
            modelId in setOf("camaro", "corvette", "mustang", "911", "stinger", "impreza") -> -0.04f
            else -> 0f
        }

        val hasWingSpoiler = modelId in setOf(
            "cruze", "camaro", "corvette", "mustang", "911", "impreza", "lancer", "civic",
            "octavia", "stinger", "univ", "tugella", "coolray", "f7", "x5", "x3", "priora"
        )
        val hasRoofRails = body in setOf(VehicleBodyType.WAGON, VehicleBodyType.CROSSOVER, VehicleBodyType.SUV) &&
            modelId !in setOf("x5", "tugella", "f7")
        val hasRearSpareWheel = modelId in setOf(
            "g_class", "tank300", "tank400", "niva_legend", "hunter", "patriot", "defender", "wrangler", "jimny", "lc_prado", "t2"
        )
        val hasDualExhaust = brandId in setOf("bmw", "audi", "mercedes", "porsche", "lexus", "infiniti", "genesis", "geely", "chery", "exeed", "changan") ||
            modelId in setOf("cruze", "camry", "k5", "octavia", "stinger", "camaro", "mustang")
        val hasFullWidthLightbar = brandId in setOf("geely", "chery", "haval", "exeed", "omoda", "li_auto", "voyah", "zeekr", "byd", "gac", "porsche") ||
            modelId in setOf("k5", "sonata", "elantra", "tucson", "sportage", "a7", "a8", "q7")

        val preset = when {
            body in setOf(VehicleBodyType.TRACTOR_TRUCK, VehicleBodyType.CARGO_TRUCK) -> VehicleModelPreset.HEAVY_RIG
            body in setOf(VehicleBodyType.MINIVAN, VehicleBodyType.CAMPER) -> VehicleModelPreset.VAN_MATRIX
            hasRearSpareWheel || body == VehicleBodyType.SUV || body == VehicleBodyType.PICKUP -> VehicleModelPreset.OFFROAD_PRO
            body == VehicleBodyType.CROSSOVER -> VehicleModelPreset.CROSS_LINE
            body == VehicleBodyType.COUPE || hasWingSpoiler -> VehicleModelPreset.SPORT_TOURING
            isLongExec -> VehicleModelPreset.EXEC_AERO
            else -> VehicleModelPreset.STANDARD
        }

        val hasEnhancements = brandId.isNotEmpty() || modelId.isNotEmpty() || (SettingsStore.vehicleIsCustomRare && isPro)
        val signature = "$body|$brandId|$modelId|${SettingsStore.vehicleIsCustomRare}|$isPro"

        return EffectiveVehicleRenderSpec(
            bodyType = body,
            brandId = brandId,
            modelId = modelId,
            displayTitle = displayTitle,
            modelSignature = signature,
            preset = preset,
            hasModelEnhancements = hasEnhancements,
            lengthScale = lengthScale,
            roofHeightDelta = roofHeightDelta,
            clearanceDelta = clearanceDelta,
            grilleStyle = grille,
            hasWingSpoiler = hasWingSpoiler,
            hasRoofRails = hasRoofRails,
            hasRearSpareWheel = hasRearSpareWheel,
            hasDualExhaust = hasDualExhaust,
            hasFullWidthLightbar = hasFullWidthLightbar
        )
    }

    fun bodyDisplayName(type: VehicleBodyType): String {
        return when (type) {
            VehicleBodyType.MOTORCYCLE -> AppStrings.tr("Мотоцикл", "Motorcycle")
            VehicleBodyType.SEDAN -> AppStrings.tr("Седан", "Sedan")
            VehicleBodyType.COUPE -> AppStrings.tr("Купе / Спорткар", "Coupe / Sport")
            VehicleBodyType.HATCHBACK_5D -> AppStrings.tr("Хэтчбек 5 дв. / Лифтбек", "5-Door Hatchback")
            VehicleBodyType.HATCHBACK_3D -> AppStrings.tr("Хэтчбек 3 дв.", "3-Door Hatchback")
            VehicleBodyType.WAGON -> AppStrings.tr("Универсал", "Station Wagon")
            VehicleBodyType.CROSSOVER -> AppStrings.tr("Кроссовер", "Crossover")
            VehicleBodyType.SUV -> AppStrings.tr("Внедорожник", "SUV")
            VehicleBodyType.PICKUP -> AppStrings.tr("Пикап", "Pickup Truck")
            VehicleBodyType.MINIVAN -> AppStrings.tr("Минивэн / Микроавтобус", "Minivan / Van")
            VehicleBodyType.CAMPER -> AppStrings.tr("Автодом / Кемпер", "Camper / RV")
            VehicleBodyType.TRACTOR_TRUCK -> AppStrings.tr("Седельный тягач (Фура)", "Semi-Tractor Truck")
            VehicleBodyType.CARGO_TRUCK -> AppStrings.tr("Грузовик / Фургон", "Cargo Box Truck")
        }
    }

    private fun parseFromAssets(context: Context): List<VehicleBrandItem> {
        return runCatching {
            val raw = context.assets.open("vehicle_catalog.json")
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            val root = JSONObject(raw)
            val brandsArr = root.getJSONArray("brands")
            val result = ArrayList<VehicleBrandItem>(brandsArr.length())

            for (i in 0 until brandsArr.length()) {
                val bObj = brandsArr.getJSONObject(i)
                val bId = bObj.getString("id")
                val bName = bObj.getString("name")
                val popular = bObj.optBoolean("popular", false)
                val modelsArr = bObj.getJSONArray("models")
                val models = ArrayList<VehicleModelItem>(modelsArr.length())

                for (j in 0 until modelsArr.length()) {
                    val mObj = modelsArr.getJSONObject(j)
                    val mId = mObj.getString("id")
                    val mName = mObj.getString("name")
                    val bodiesArr = mObj.getJSONArray("bodies")
                    val bodies = ArrayList<VehicleBodyType>(bodiesArr.length())
                    for (k in 0 until bodiesArr.length()) {
                        runCatching {
                            VehicleBodyType.valueOf(bodiesArr.getString(k))
                        }.getOrNull()?.let { bodies.add(it) }
                    }
                    if (bodies.isNotEmpty()) {
                        models.add(VehicleModelItem(id = mId, name = mName, allowedBodies = bodies))
                    }
                }

                if (models.isNotEmpty()) {
                    val sortedModels = models.sortedWith { m1, m2 ->
                        naturalNameComparator.compare(m1.name, m2.name)
                    }
                    result.add(
                        VehicleBrandItem(
                            id = bId,
                            name = bName,
                            popular = popular,
                            models = sortedModels
                        )
                    )
                }
            }

            result.sortedWith { b1, b2 ->
                naturalNameComparator.compare(b1.name, b2.name)
            }
        }.getOrElse { emptyList() }
    }
}
