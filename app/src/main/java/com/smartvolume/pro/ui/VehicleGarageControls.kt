package com.smartvolume.pro.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.EffectiveVehicleRenderSpec
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.VehicleBodyType
import com.smartvolume.pro.data.VehicleGarageCatalog

@Composable
fun VehicleFirstRunSetupDialog(
    context: Context,
    splashVisible: Boolean,
    isNight: Boolean,
    onCompleted: () -> Unit
) {
    var shouldShow by remember { mutableStateOf(!SettingsStore.vehicleSetupCompleted) }
    if (!shouldShow || splashVisible) return

    val isHeadUnit = remember { HardwareInfo.isHeadUnit() }
    val brands = remember(context) { VehicleGarageCatalog.ensureLoaded(context) }

    var selectedBrandId by remember {
        mutableStateOf(SettingsStore.vehicleBrandId.ifEmpty { brands.firstOrNull()?.id.orEmpty() })
    }
    var selectedModelId by remember {
        val defaultModel = VehicleGarageCatalog.findBrand(selectedBrandId, context)?.models?.firstOrNull()?.id.orEmpty()
        mutableStateOf(SettingsStore.vehicleModelId.ifEmpty { defaultModel })
    }
    var isCustomRare by remember { mutableStateOf(SettingsStore.vehicleIsCustomRare) }
    var customLabel by remember { mutableStateOf(SettingsStore.vehicleCustomLabel) }
    var selectedBody by remember { mutableStateOf(SettingsStore.vehicleBodyType) }

    val allowedBodies = remember(selectedBrandId, selectedModelId, isCustomRare, isHeadUnit) {
        if (!isHeadUnit) {
            VehicleBodyType.entries
        } else {
            VehicleGarageCatalog.getAllowedBodiesForSelection(
                brandId = selectedBrandId,
                modelId = selectedModelId,
                isCustomRare = isCustomRare,
                context = context
            )
        }
    }

    LaunchedEffect(allowedBodies) {
        if (selectedBody !in allowedBodies && allowedBodies.isNotEmpty()) {
            selectedBody = allowedBodies.first()
        }
    }

    val cardBg = if (isNight) Color(0xFF0A1324) else Color(0xFFF8FAFC)
    val borderCol = if (isNight) Color(0xFF1E3A5F) else Color(0xFFCBD5E1)
    val textPrimary = if (isNight) Color(0xFFF1F5F9) else Color(0xFF0F172A)
    val textSecondary = if (isNight) Color(0xFF94A3B8) else Color(0xFF475569)
    val accentBlue = Color(0xFF38BDF8)

    Dialog(
        onDismissRequest = { /* требуем подтверждения выбора при первом запуске */ },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = cardBg,
            border = BorderStroke(1.2.dp, borderCol),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .padding(vertical = 12.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DirectionsCar,
                        contentDescription = null,
                        tint = accentBlue,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = if (isHeadUnit) {
                                AppStrings.tr("Настройка автомобиля для заставки", "Configure Vehicle for Cockpit")
                            } else {
                                AppStrings.tr("Выберите тип кузова", "Select Vehicle Body Type")
                            },
                            color = textPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = if (isHeadUnit) {
                                AppStrings.tr(
                                    "Выберите марку, модель и доступный кузов для 3D-голограммы",
                                    "Select brand, model & valid body for 3D hologram"
                                )
                            } else {
                                AppStrings.tr(
                                    "Быстрый выбор силуэта для экрана запуска",
                                    "Quick silhouette selection for splash screen"
                                )
                            },
                            color = textSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                }

                // Превью кузова
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xFF040A17), Color(0xFF0B1C38))
                            )
                        )
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val vW = (size.width * 0.58f).coerceIn(160f, 300f)
                        val vH = vW * 0.36f
                        val vLeft = (size.width - vW) * 0.44f
                        val vTop = (size.height - vH) * 0.56f
                        drawLine(
                            color = Color(0xFF38BDF8).copy(alpha = 0.45f),
                            start = Offset(0f, vTop + vH),
                            end = Offset(size.width, vTop + vH),
                            strokeWidth = 2f
                        )
                        val previewSpec = EffectiveVehicleRenderSpec(
                            bodyType = selectedBody,
                            preset = VehicleGarageCatalog.findModel(selectedBrandId, selectedModelId, context)?.preset
                                ?: com.smartvolume.pro.data.VehicleModelPreset.BASE_GENERIC,
                            hasModelEnhancements = isHeadUnit && !isCustomRare && SettingsStore.isProActive,
                            displayTitle = "",
                            modelSignature = ""
                        )
                        DrawDetailedVehicle(
                            bodyType = selectedBody,
                            left = vLeft,
                            top = vTop,
                            width = vW,
                            height = vH,
                            wheelRotation = 25f,
                            canvasWidth = size.width,
                            renderSpec = previewSpec
                        )
                    }
                }

                // Для автомагнитолы — полный каскад Марка -> Модель -> Допустимые кузова или Редкое авто
                if (isHeadUnit) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = !isCustomRare,
                            onClick = { isCustomRare = false },
                            label = {
                                Text(
                                    AppStrings.tr("Каталог марок", "Brand Catalog"),
                                    fontSize = 12.sp
                                )
                            }
                        )
                        FilterChip(
                            selected = isCustomRare,
                            onClick = { isCustomRare = true },
                            label = {
                                Text(
                                    AppStrings.tr("Редкое авто", "Rare / Custom Car"),
                                    fontSize = 12.sp
                                )
                            }
                        )
                    }

                    if (isCustomRare) {
                        OutlinedTextField(
                            value = customLabel,
                            onValueChange = { customLabel = it.take(36) },
                            singleLine = true,
                            label = {
                                Text(
                                    AppStrings.tr("Название авто (необязательно)", "Vehicle Name (optional)"),
                                    fontSize = 12.sp
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(
                            text = AppStrings.tr("1. Марка:", "1. Brand:"),
                            color = textSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            brands.forEach { brand ->
                                FilterChip(
                                    selected = selectedBrandId == brand.id,
                                    onClick = {
                                        selectedBrandId = brand.id
                                        val firstModel = brand.models.firstOrNull()
                                        selectedModelId = firstModel?.id.orEmpty()
                                        if (firstModel != null && selectedBody !in firstModel.allowedBodies) {
                                            selectedBody = firstModel.allowedBodies.first()
                                        }
                                    },
                                    label = { Text(brand.displayName(), fontSize = 12.sp) }
                                )
                            }
                        }

                        val currentBrand = VehicleGarageCatalog.findBrand(selectedBrandId, context)
                        if (currentBrand != null) {
                            Text(
                                text = AppStrings.tr("2. Модель:", "2. Model:"),
                                color = textSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                currentBrand.models.forEach { model ->
                                    FilterChip(
                                        selected = selectedModelId == model.id,
                                        onClick = {
                                            selectedModelId = model.id
                                            if (selectedBody !in model.allowedBodies) {
                                                selectedBody = model.allowedBodies.first()
                                            }
                                        },
                                        label = { Text(model.displayName(), fontSize = 12.sp) }
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = if (isHeadUnit && !isCustomRare) {
                        AppStrings.tr("3. Доступный тип кузова для модели:", "3. Available Body Type for Model:")
                    } else {
                        AppStrings.tr("Тип кузова:", "Body Type:")
                    },
                    color = textSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    allowedBodies.forEach { body ->
                        FilterChip(
                            selected = selectedBody == body,
                            onClick = { selectedBody = body },
                            label = { Text(AppStrings.vehicleBodyName(body), fontSize = 12.sp) }
                        )
                    }
                }

                Button(
                    onClick = {
                        if (isHeadUnit) {
                            SettingsStore.vehicleIsCustomRare = isCustomRare
                            SettingsStore.vehicleCustomLabel = customLabel.trim()
                            SettingsStore.vehicleBrandId = if (isCustomRare) "" else selectedBrandId
                            SettingsStore.vehicleModelId = if (isCustomRare) "" else selectedModelId
                        } else {
                            SettingsStore.vehicleIsCustomRare = false
                            SettingsStore.vehicleCustomLabel = ""
                            SettingsStore.vehicleBrandId = ""
                            SettingsStore.vehicleModelId = ""
                        }
                        SettingsStore.vehicleBodyType = selectedBody
                        SettingsStore.vehicleSetupCompleted = true
                        VehicleGarageCatalog.normalizeStoredSelection(context)
                        SettingsStore.save(context)
                        shouldShow = false
                        onCompleted()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accentBlue),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = AppStrings.tr("Сохранить и продолжить", "Save & Continue"),
                        color = Color(0xFF041022),
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

@Composable
fun VehicleGarageSelectorCard(
    context: Context,
    isPro: Boolean,
    style: SettingsTabStyle,
    onUiChanged: () -> Unit
) {
    val chipColors = style.chipColors()
    val textFieldColors = style.textFieldColors()
    val brands = remember(context) { VehicleGarageCatalog.ensureLoaded(context) }

    var tick by remember { mutableIntStateOf(0) }
    var selectedBrandId by remember { mutableStateOf(SettingsStore.vehicleBrandId) }
    var selectedModelId by remember { mutableStateOf(SettingsStore.vehicleModelId) }
    var isCustomRare by remember { mutableStateOf(SettingsStore.vehicleIsCustomRare) }
    var customLabel by remember { mutableStateOf(SettingsStore.vehicleCustomLabel) }
    var selectedBody by remember { mutableStateOf(SettingsStore.vehicleBodyType) }

    val allowedBodies = remember(selectedBrandId, selectedModelId, isCustomRare, tick) {
        if (selectedBrandId.isBlank() && !isCustomRare) {
            VehicleBodyType.entries
        } else {
            VehicleGarageCatalog.getAllowedBodiesForSelection(
                brandId = selectedBrandId,
                modelId = selectedModelId,
                isCustomRare = isCustomRare,
                context = context
            )
        }
    }

    val effectiveSpec = remember(selectedBrandId, selectedModelId, isCustomRare, customLabel, selectedBody, isPro, tick) {
        VehicleGarageCatalog.resolveEffectiveRenderSpec(isPro = isPro)
    }

    fun persistSelection() {
        SettingsStore.vehicleIsCustomRare = isCustomRare
        SettingsStore.vehicleCustomLabel = customLabel.trim()
        SettingsStore.vehicleBrandId = if (isCustomRare) "" else selectedBrandId
        SettingsStore.vehicleModelId = if (isCustomRare) "" else selectedModelId
        SettingsStore.vehicleBodyType = selectedBody
        SettingsStore.vehicleSetupCompleted = true
        VehicleGarageCatalog.normalizeStoredSelection(context)
        selectedBody = SettingsStore.vehicleBodyType
        SettingsStore.save(context)
        tick++
        onUiChanged()
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = style.cardBorder.copy(alpha = 0.22f),
        border = BorderStroke(1.dp, style.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.DirectionsCar,
                        contentDescription = null,
                        tint = style.accentBlue,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = AppStrings.tr("Транспорт и кузов в заставке", "Splash Vehicle & Body"),
                        color = style.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = style.accentBlue.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = effectiveSpec.displayTitle,
                        color = style.accentBlue,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            // Живое 2D-превью (нажатие переключает допустимый кузов)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF040A17), Color(0xFF0B1C38))
                        )
                    )
                    .clickable {
                        if (allowedBodies.isNotEmpty()) {
                            val idx = allowedBodies.indexOf(selectedBody).coerceAtLeast(0)
                            selectedBody = allowedBodies[(idx + 1) % allowedBodies.size]
                            persistSelection()
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val vW = (size.width * 0.62f).coerceIn(170f, 320f)
                    val vH = vW * 0.36f
                    val vLeft = (size.width - vW) * 0.42f
                    val vTop = (size.height - vH) * 0.56f
                    drawLine(
                        color = Color(0xFF38BDF8).copy(alpha = 0.45f),
                        start = Offset(0f, vTop + vH),
                        end = Offset(size.width, vTop + vH),
                        strokeWidth = 2f
                    )
                    DrawDetailedVehicle(
                        bodyType = effectiveSpec.bodyType,
                        left = vLeft,
                        top = vTop,
                        width = vW,
                        height = vH,
                        wheelRotation = 25f,
                        canvasWidth = size.width,
                        renderSpec = effectiveSpec
                    )
                }
            }

            // Режим выбора: Каталог марок / Редкое авто / Только кузов
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = !isCustomRare && selectedBrandId.isNotEmpty(),
                    onClick = {
                        isCustomRare = false
                        if (selectedBrandId.isEmpty()) {
                            val b = brands.firstOrNull()
                            selectedBrandId = b?.id.orEmpty()
                            selectedModelId = b?.models?.firstOrNull()?.id.orEmpty()
                        }
                        persistSelection()
                    },
                    colors = chipColors,
                    label = { Text(AppStrings.tr("Марка и модель", "Brand & Model"), fontSize = 11.sp) }
                )
                FilterChip(
                    selected = isCustomRare,
                    onClick = {
                        isCustomRare = true
                        persistSelection()
                    },
                    colors = chipColors,
                    label = { Text(AppStrings.tr("Редкое авто", "Rare Car"), fontSize = 11.sp) }
                )
                FilterChip(
                    selected = !isCustomRare && selectedBrandId.isEmpty(),
                    onClick = {
                        isCustomRare = false
                        selectedBrandId = ""
                        selectedModelId = ""
                        persistSelection()
                    },
                    colors = chipColors,
                    label = { Text(AppStrings.tr("Только кузов", "Body Only"), fontSize = 11.sp) }
                )
            }

            if (isCustomRare) {
                OutlinedTextField(
                    value = customLabel,
                    onValueChange = {
                        customLabel = it.take(36)
                        persistSelection()
                    },
                    label = {
                        Text(
                            AppStrings.tr("Название редкого автомобиля", "Rare Vehicle Name"),
                            fontSize = 12.sp
                        )
                    },
                    colors = textFieldColors,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (selectedBrandId.isNotEmpty()) {
                // Шаг 1: Марка
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    brands.forEach { brand ->
                        FilterChip(
                            selected = selectedBrandId == brand.id,
                            onClick = {
                                selectedBrandId = brand.id
                                val firstModel = brand.models.firstOrNull()
                                selectedModelId = firstModel?.id.orEmpty()
                                if (firstModel != null && selectedBody !in firstModel.allowedBodies) {
                                    selectedBody = firstModel.allowedBodies.first()
                                }
                                persistSelection()
                            },
                            colors = chipColors,
                            label = { Text(brand.displayName(), fontSize = 11.sp) }
                        )
                    }
                }

                // Шаг 2: Модель выбранной марки
                val currentBrand = VehicleGarageCatalog.findBrand(selectedBrandId, context)
                if (currentBrand != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        currentBrand.models.forEach { model ->
                            FilterChip(
                                selected = selectedModelId == model.id,
                                onClick = {
                                    selectedModelId = model.id
                                    if (selectedBody !in model.allowedBodies) {
                                        selectedBody = model.allowedBodies.first()
                                    }
                                    persistSelection()
                                },
                                colors = chipColors,
                                label = { Text(model.displayName(), fontSize = 11.sp) }
                            )
                        }
                    }
                }
            }

            // Шаг 3: Кузов (строго только разрешённые для модели или все 13 в режиме «Только кузов» / «Редкое авто»)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                allowedBodies.forEach { body ->
                    val isSelected = selectedBody == body
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) {
                            style.accentBlue.copy(alpha = 0.24f)
                        } else {
                            style.cardBorder.copy(alpha = 0.30f)
                        },
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) style.accentBlue else style.cardBorder
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                selectedBody = body
                                persistSelection()
                            }
                    ) {
                        Text(
                            text = AppStrings.vehicleBodyName(body),
                            color = if (isSelected) style.accentBlue else style.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        )
                    }
                }
            }

            // Информационная плашка при неактивном PRO (выбор марки/модели сохранён, рендер идёт по базовому кузову)
            if (!isPro && !isCustomRare && selectedBrandId.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = style.accentAmber,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = AppStrings.tr(
                            "Марка и модель сохранены. Без PRO в заставке отображается базовый силуэт кузова.",
                            "Brand & model saved. Without PRO, splash displays base body silhouette."
                        ),
                        color = style.accentAmber,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}
