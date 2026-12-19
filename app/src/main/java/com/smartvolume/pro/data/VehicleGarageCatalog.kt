package com.smartvolume.pro.data

import android.content.Context
import org.json.JSONObject

enum class VehicleModelPreset {
    BASE_GENERIC,
    CITY_LINE,
    SPORT_TOURING,
    AERO_GT,
    EXEC_AERO,
    CROSS_LINE,
    OFFROAD_PRO,
    VAN_MATRIX,
    HEAVY_RIG
}

data class VehicleModelEntry(
    val id: String,
    val nameRu: String,
    val nameEn: String,
    val allowedBodies: List<VehicleBodyType>,
    val preset: VehicleModelPreset
) {
    fun displayName(): String = if (AppStrings.isRu()) nameRu else nameEn
}

data class VehicleBrandEntry(
    val id: String,
    val nameRu: String,
    val nameEn: String,
    val models: List<VehicleModelEntry>
) {
    fun displayName(): String = if (AppStrings.isRu()) nameRu else nameEn
}

data class EffectiveVehicleRenderSpec(
    val bodyType: VehicleBodyType,
    val preset: VehicleModelPreset,
    val hasModelEnhancements: Boolean,
    val displayTitle: String,
    val modelSignature: String
)

object VehicleGarageCatalog {

    private const val ASSET_FILE = "vehicle_catalog.json"

    @Volatile
    private var cachedBrands: List<VehicleBrandEntry>? = null

    fun ensureLoaded(context: Context): List<VehicleBrandEntry> {
        cachedBrands?.let { return it }
        val parsed = runCatching {
            val raw = context.assets.open(ASSET_FILE).bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseCatalogJson(raw)
        }.getOrNull()?.takeIf { it.isNotEmpty() }

        val resolved = parsed ?: parseCatalogJson(FALLBACK_JSON)
        cachedBrands = resolved
        return resolved
    }

    fun getBrands(context: Context? = null): List<VehicleBrandEntry> {
        cachedBrands?.let { return it }
        if (context != null) return ensureLoaded(context)
        val fallback = parseCatalogJson(FALLBACK_JSON)
        cachedBrands = fallback
        return fallback
    }

    fun findBrand(brandId: String, context: Context? = null): VehicleBrandEntry? {
        if (brandId.isBlank()) return null
        return getBrands(context).firstOrNull { it.id == brandId }
    }

    fun findModel(brandId: String, modelId: String, context: Context? = null): VehicleModelEntry? {
        if (brandId.isBlank() || modelId.isBlank()) return null
        return findBrand(brandId, context)?.models?.firstOrNull { it.id == modelId }
    }

    fun getAllowedBodiesForSelection(
        brandId: String,
        modelId: String,
        isCustomRare: Boolean,
        context: Context? = null
    ): List<VehicleBodyType> {
        if (isCustomRare) return VehicleBodyType.entries
        val model = findModel(brandId, modelId, context)
        return model?.allowedBodies?.takeIf { it.isNotEmpty() } ?: VehicleBodyType.entries
    }

    /**
     * Гарантирует валидность сохранённой связки Марка -> Модель -> Кузов.
     */
    fun normalizeStoredSelection(context: Context? = null) {
        if (SettingsStore.vehicleIsCustomRare) {
            return
        }
        val brands = getBrands(context)
        if (brands.isEmpty()) return

        if (SettingsStore.vehicleBrandId.isBlank() && SettingsStore.vehicleModelId.isBlank()) {
            return
        }

        val brand = brands.firstOrNull { it.id == SettingsStore.vehicleBrandId }
        if (brand == null) {
            SettingsStore.vehicleBrandId = ""
            SettingsStore.vehicleModelId = ""
            return
        }

        val model = brand.models.firstOrNull { it.id == SettingsStore.vehicleModelId }
            ?: brand.models.firstOrNull()

        if (model == null) {
            SettingsStore.vehicleModelId = ""
            return
        }

        SettingsStore.vehicleModelId = model.id
        if (SettingsStore.vehicleBodyType !in model.allowedBodies) {
            SettingsStore.vehicleBodyType = model.allowedBodies.first()
        }
    }

    /**
     * Возвращает итоговую конфигурацию для 2D/3D-рендера.
     * Если PRO не активен — сохраняет выбранные марку/модель в настройках,
     * но откатывает визуализацию на базовый кузов VehicleBodyType без модельного обвеса.
     */
    fun resolveEffectiveRenderSpec(isPro: Boolean = SettingsStore.isProActive): EffectiveVehicleRenderSpec {
        val baseBody = SettingsStore.vehicleBodyType
        val baseBodyName = AppStrings.vehicleBodyName(baseBody)

        if (!isPro) {
            return EffectiveVehicleRenderSpec(
                bodyType = baseBody,
                preset = VehicleModelPreset.BASE_GENERIC,
                hasModelEnhancements = false,
                displayTitle = baseBodyName,
                modelSignature = "BASE_${baseBody.name}"
            )
        }

        if (SettingsStore.vehicleIsCustomRare) {
            val rareName = SettingsStore.vehicleCustomLabel.trim()
            val title = if (rareName.isNotEmpty()) "$rareName • $baseBodyName" else baseBodyName
            return EffectiveVehicleRenderSpec(
                bodyType = baseBody,
                preset = VehicleModelPreset.BASE_GENERIC,
                hasModelEnhancements = false,
                displayTitle = title,
                modelSignature = "RARE_${baseBody.name}"
            )
        }

        val brand = findBrand(SettingsStore.vehicleBrandId)
        val model = findModel(SettingsStore.vehicleBrandId, SettingsStore.vehicleModelId)
        if (brand != null && model != null) {
            val safeBody = if (baseBody in model.allowedBodies) baseBody else model.allowedBodies.first()
            val safeBodyName = AppStrings.vehicleBodyName(safeBody)
            return EffectiveVehicleRenderSpec(
                bodyType = safeBody,
                preset = model.preset,
                hasModelEnhancements = true,
                displayTitle = "${brand.displayName()} ${model.displayName()} ($safeBodyName)",
                modelSignature = "PRO_${brand.id}_${model.id}_${safeBody.name}"
            )
        }

        return EffectiveVehicleRenderSpec(
            bodyType = baseBody,
            preset = VehicleModelPreset.BASE_GENERIC,
            hasModelEnhancements = false,
            displayTitle = baseBodyName,
            modelSignature = "BASE_${baseBody.name}"
        )
    }

    private fun parseCatalogJson(rawJson: String): List<VehicleBrandEntry> {
        val root = JSONObject(rawJson)
        val brandsArr = root.optJSONArray("brands") ?: return emptyList()
        val result = ArrayList<VehicleBrandEntry>(brandsArr.length())

        for (i in 0 until brandsArr.length()) {
            val bObj = brandsArr.optJSONObject(i) ?: continue
            val bId = bObj.optString("id").trim()
            val bRu = bObj.optString("nameRu").trim()
            val bEn = bObj.optString("nameEn").trim().ifEmpty { bRu }
            if (bId.isEmpty() || bRu.isEmpty()) continue

            val modelsArr = bObj.optJSONArray("models") ?: continue
            val models = ArrayList<VehicleModelEntry>(modelsArr.length())
            for (j in 0 until modelsArr.length()) {
                val mObj = modelsArr.optJSONObject(j) ?: continue
                val mId = mObj.optString("id").trim()
                val mRu = mObj.optString("nameRu").trim()
                val mEn = mObj.optString("nameEn").trim().ifEmpty { mRu }
                if (mId.isEmpty() || mRu.isEmpty()) continue

                val bodiesArr = mObj.optJSONArray("allowedBodies") ?: continue
                val bodies = ArrayList<VehicleBodyType>(bodiesArr.length())
                for (k in 0 until bodiesArr.length()) {
                    val bodyName = bodiesArr.optString(k).trim()
                    val parsedBody = runCatching { VehicleBodyType.valueOf(bodyName) }.getOrNull()
                    if (parsedBody != null && parsedBody !in bodies) {
                        bodies.add(parsedBody)
                    }
                }
                if (bodies.isEmpty()) continue

                val presetRaw = mObj.optString("preset", VehicleModelPreset.BASE_GENERIC.name)
                val preset = runCatching { VehicleModelPreset.valueOf(presetRaw) }
                    .getOrDefault(VehicleModelPreset.BASE_GENERIC)

                models.add(
                    VehicleModelEntry(
                        id = mId,
                        nameRu = mRu,
                        nameEn = mEn,
                        allowedBodies = bodies,
                        preset = preset
                    )
                )
            }
            if (models.isNotEmpty()) {
                result.add(
                    VehicleBrandEntry(
                        id = bId,
                        nameRu = bRu,
                        nameEn = bEn,
                        models = models
                    )
                )
            }
        }
        return result
    }

    private const val FALLBACK_JSON = """
    {
      "version": 1,
      "brands": [
        {
          "id": "chevrolet",
          "nameRu": "Chevrolet",
          "nameEn": "Chevrolet",
          "models": [
            { "id": "cruze", "nameRu": "Cruze", "nameEn": "Cruze", "allowedBodies": ["SEDAN", "HATCHBACK_5D", "WAGON"], "preset": "SPORT_TOURING" }
          ]
        },
        {
          "id": "lada",
          "nameRu": "LADA (ВАЗ)",
          "nameEn": "LADA",
          "models": [
            { "id": "vesta", "nameRu": "Vesta", "nameEn": "Vesta", "allowedBodies": ["SEDAN", "WAGON", "CROSSOVER"], "preset": "CROSS_LINE" }
          ]
        },
        {
          "id": "toyota",
          "nameRu": "Toyota",
          "nameEn": "Toyota",
          "models": [
            { "id": "camry", "nameRu": "Camry", "nameEn": "Camry", "allowedBodies": ["SEDAN"], "preset": "EXEC_AERO" },
            { "id": "rav4", "nameRu": "RAV4", "nameEn": "RAV4", "allowedBodies": ["CROSSOVER"], "preset": "CROSS_LINE" }
          ]
        }
      ]
    }
    """
}
