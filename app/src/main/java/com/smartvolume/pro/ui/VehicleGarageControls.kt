package com.smartvolume.pro.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.smartvolume.pro.data.AppStrings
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
    if (splashVisible || SettingsStore.vehicleSetupCompleted) return

    val isPro = SettingsStore.isProActive
    val isHeadUnit = remember { HardwareInfo.isHeadUnit() }

    val cardBg = if (isNight) Color(0xFF0D1526) else Color(0xFFFFFFFF)
    val cardBorder = if (isNight) Color(0xFF1D2C46) else Color(0xFFD8E1EB)
    val textPrimary = if (isNight) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textSecondary = if (isNight) Color(0xFF94A3B8) else Color(0xFF475569)
    val accentBlue = if (isNight) Color(0xFF38BDF8) else Color(0xFF2563EB)
    val accentGreen = if (isNight) Color(0xFF34D399) else Color(0xFF059669)
    val accentAmber = if (isNight) Color(0xFFFBBF24) else Color(0xFFD97706)

    LaunchedEffect(Unit) {
        VehicleGarageCatalog.ensureLoaded(context)
    }

    Dialog(
        onDismissRequest = {
            SettingsStore.vehicleSetupCompleted = true
            SettingsStore.vehicleNeedsAssemblyAnimation = true
            SettingsStore.save(context)
            onCompleted()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = cardBg,
            border = BorderStroke(1.dp, cardBorder),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 680.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accentBlue.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, accentBlue.copy(alpha = 0.45f))
                    ) {
                        Box(modifier = Modifier.padding(9.dp)) {
                            Icon(
                                imageVector = Icons.Default.DirectionsCar,
                                contentDescription = null,
                                tint = accentBlue,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isHeadUnit) {
                                AppStrings.tr("Настройка вашего автомобиля", "Configure Your Car")
                            } else {
                                AppStrings.tr("Выберите тип кузова", "Select Vehicle Body Style")
                            },
                            color = textPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (isHeadUnit) {
                                AppStrings.tr(
                                    "1. Марка → 2. Модель → 3. Кузов (для 3D-сборки на заставке)",
                                    "1. Brand → 2. Model → 3. Body style (for 3D splash assembly)"
                                )
                            } else {
                                AppStrings.tr(
                                    "Марку и модель можно уточнить позже в настройках",
                                    "Make & model can be specified later in settings"
                                )
                            },
                            color = textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                if (isHeadUnit) {
                    VehicleStepByStepWizard(
                        context = context,
                        isPro = isPro,
                        isNight = isNight,
                        cardBorder = cardBorder,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accentBlue = accentBlue,
                        accentGreen = accentGreen,
                        accentAmber = accentAmber,
                        onSelectionChanged = {}
                    )
                } else {
                    PhoneSimpleBodySelector(
                        context = context,
                        isPro = isPro,
                        isNight = isNight,
                        cardBorder = cardBorder,
                        textPrimary = textPrimary,
                        accentBlue = accentBlue,
                        accentGreen = accentGreen,
                        accentAmber = accentAmber
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            SettingsStore.vehicleSetupCompleted = true
                            SettingsStore.vehicleNeedsAssemblyAnimation = true
                            SettingsStore.save(context)
                            onCompleted()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = AppStrings.tr("Пропустить", "Skip"),
                            color = textSecondary,
                            fontSize = 13.sp
                        )
                    }

                    Button(
                        onClick = {
                            SettingsStore.vehicleSetupCompleted = true
                            SettingsStore.vehicleNeedsAssemblyAnimation = true
                            SettingsStore.save(context)
                            onCompleted()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accentBlue),
                        modifier = Modifier.weight(1.4f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = AppStrings.tr("Сохранить и начать", "Save & Continue"),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneSimpleBodySelector(
    context: Context,
    isPro: Boolean,
    isNight: Boolean,
    cardBorder: Color,
    textPrimary: Color,
    accentBlue: Color,
    accentGreen: Color,
    accentAmber: Color
) {
    var selectedBody by remember(SettingsStore.vehicleBodyType) {
        mutableStateOf(SettingsStore.vehicleBodyType)
    }
    var proHint by remember { mutableStateOf("") }

    val availableBodies = if (isPro) VehicleBodyType.entries else VehicleGarageCatalog.freeGeneralBodies
    val chipColors = FilterChipDefaults.filterChipColors(
        containerColor = if (isNight) Color(0xFF132038) else Color(0xFFE2E8F0),
        labelColor = textPrimary,
        selectedContainerColor = accentBlue,
        selectedLabelColor = Color.White
    )

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = cardBorder.copy(alpha = 0.22f),
        border = BorderStroke(1.dp, accentBlue.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = AppStrings.tr("Тип кузова", "Body Style"),
                    color = textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = VehicleGarageCatalog.bodyDisplayName(selectedBody),
                    color = accentGreen,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                availableBodies.forEach { body ->
                    val selected = selectedBody == body
                    FilterChip(
                        selected = selected,
                        onClick = {
                            proHint = ""
                            selectedBody = body
                            SettingsStore.vehicleIsCustomRare = false
                            SettingsStore.vehicleBrandId = ""
                            SettingsStore.vehicleModelId = ""
                            SettingsStore.vehicleBodyType = body
                            SettingsStore.vehicleNeedsAssemblyAnimation = true
                            SettingsStore.save(context)
                        },
                        colors = chipColors,
                        label = {
                            Text(
                                text = VehicleGarageCatalog.bodyDisplayName(body),
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    )
                }
            }

            if (!isPro) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.clickable {
                        proHint = AppStrings.tr(
                            "В PRO доступны все 13 кузовов (Купе, 3-дв. хэтчбек, Пикап, Минивэн, Автодом, Тягач, Грузовик и Мотоцикл).",
                            "PRO unlocks all 13 body styles (Coupe, 3D Hatch, Pickup, Minivan, Camper, Tractor Truck, Cargo Truck & Motorcycle)."
                        )
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = accentAmber,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = AppStrings.tr("Ещё 8 типов кузова — в PRO", "8 more body styles in PRO"),
                        color = accentAmber,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (proHint.isNotBlank()) {
                Text(
                    text = proHint,
                    color = textPrimary,
                    fontSize = 11.sp
                )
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
    var localTick by remember { mutableIntStateOf(0) }
    var expandedWizard by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        VehicleGarageCatalog.ensureLoaded(context)
    }

    val currentSummary = remember(
        localTick,
        SettingsStore.vehicleBrandId,
        SettingsStore.vehicleModelId,
        SettingsStore.vehicleBodyType,
        SettingsStore.vehicleIsCustomRare,
        SettingsStore.vehicleCustomLabel,
        SettingsStore.appLanguage
    ) {
        VehicleGarageCatalog.formatSelectedVehicleSummary(context)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = style.cardBorder.copy(alpha = 0.25f),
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
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = AppStrings.tr("Мой транспорт (3D-голограмма)", "My Vehicle (3D Hologram)"),
                            color = style.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = currentSummary,
                            color = style.accentBlue,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                OutlinedButton(
                    onClick = { expandedWizard = !expandedWizard }
                ) {
                    Text(
                        text = if (expandedWizard) {
                            AppStrings.tr("Свернуть", "Collapse")
                        } else {
                            AppStrings.tr("Изменить", "Change")
                        },
                        color = style.accentBlue,
                        fontSize = 12.sp
                    )
                }
            }

            if (expandedWizard) {
                VehicleStepByStepWizard(
                    context = context,
                    isPro = isPro,
                    isNight = style.isNight,
                    cardBorder = style.cardBorder,
                    textPrimary = style.textPrimary,
                    textSecondary = style.textSecondary,
                    accentBlue = style.accentBlue,
                    accentGreen = style.accentGreen,
                    accentAmber = style.accentAmber,
                    onSelectionChanged = {
                        localTick++
                        onUiChanged()
                    }
                )
            }
        }
    }
}

@Composable
private fun VehicleStepByStepWizard(
    context: Context,
    isPro: Boolean,
    isNight: Boolean,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color,
    accentAmber: Color,
    onSelectionChanged: () -> Unit
) {
    VehicleGarageCatalog.ensureLoaded(context)
    val allBrands = VehicleGarageCatalog.getBrands(context)

    var selectedBrandId by remember(SettingsStore.vehicleBrandId) {
        mutableStateOf(SettingsStore.vehicleBrandId)
    }
    var selectedModelId by remember(SettingsStore.vehicleModelId) {
        mutableStateOf(SettingsStore.vehicleModelId)
    }
    var selectedBody by remember(SettingsStore.vehicleBodyType) {
        mutableStateOf(SettingsStore.vehicleBodyType)
    }
    var isCustomRare by remember(SettingsStore.vehicleIsCustomRare) {
        mutableStateOf(SettingsStore.vehicleIsCustomRare)
    }
    var customLabelInput by remember(SettingsStore.vehicleCustomLabel) {
        mutableStateOf(SettingsStore.vehicleCustomLabel)
    }

    var brandSearchQuery by remember { mutableStateOf("") }
    var modelSearchQuery by remember { mutableStateOf("") }
    var proHintText by remember { mutableStateOf("") }

    val chipColors = FilterChipDefaults.filterChipColors(
        containerColor = if (isNight) Color(0xFF132038) else Color(0xFFE2E8F0),
        labelColor = textPrimary,
        selectedContainerColor = accentBlue,
        selectedLabelColor = Color.White
    )

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = textPrimary,
        unfocusedTextColor = textPrimary,
        focusedBorderColor = accentBlue,
        unfocusedBorderColor = cardBorder,
        focusedLabelColor = accentBlue,
        unfocusedLabelColor = textSecondary,
        cursorColor = accentBlue
    )

    val filteredBrands = remember(allBrands, brandSearchQuery) {
        val q = brandSearchQuery.trim().lowercase()
        if (q.isEmpty()) {
            allBrands
        } else {
            allBrands.filter { it.name.lowercase().contains(q) || it.id.lowercase().contains(q) }
        }
    }

    val currentBrand = remember(allBrands, selectedBrandId, isCustomRare) {
        if (isCustomRare) null else allBrands.find { it.id == selectedBrandId }
    }

    val availableModels = remember(currentBrand, modelSearchQuery) {
        val list = currentBrand?.models ?: emptyList()
        val q = modelSearchQuery.trim().lowercase()
        if (q.isEmpty()) {
            list
        } else {
            list.filter { it.name.lowercase().contains(q) || it.id.lowercase().contains(q) }
        }
    }

    val currentModel = remember(currentBrand, selectedModelId) {
        currentBrand?.models?.find { it.id == selectedModelId }
    }

    val allowedBodies: List<VehicleBodyType> = remember(isCustomRare, currentModel, isPro) {
        when {
            isCustomRare -> {
                if (isPro) VehicleBodyType.entries else VehicleGarageCatalog.freeGeneralBodies
            }
            currentModel != null && currentModel.allowedBodies.isNotEmpty() -> {
                currentModel.allowedBodies
            }
            else -> {
                if (isPro) VehicleBodyType.entries else VehicleGarageCatalog.freeGeneralBodies
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ШАГ 1: ВЫБОР МАРКИ (по алфавиту)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = cardBorder.copy(alpha = 0.22f),
            border = BorderStroke(
                width = 1.dp,
                color = if (currentBrand == null && !isCustomRare) accentBlue else cardBorder
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = AppStrings.tr("Шаг 1. Выберите марку", "Step 1. Select Brand"),
                        color = textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (currentBrand != null) {
                        Text(
                            text = currentBrand.name,
                            color = accentGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    } else if (isCustomRare) {
                        Text(
                            text = AppStrings.tr("Другая марка", "Other Brand"),
                            color = accentAmber,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                OutlinedTextField(
                    value = brandSearchQuery,
                    onValueChange = { brandSearchQuery = it },
                    placeholder = {
                        Text(
                            text = AppStrings.tr(
                                "Поиск марки (Audi, BMW, Chevrolet, Kia, LADA...)",
                                "Search brand (Audi, BMW, Chevrolet, Kia, Toyota...)"
                            ),
                            fontSize = 12.sp
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        if (brandSearchQuery.isNotEmpty()) {
                            IconButton(onClick = { brandSearchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = null,
                                    tint = textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    },
                    colors = textFieldColors,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    filteredBrands.forEach { brand ->
                        val selected = !isCustomRare && selectedBrandId == brand.id
                        FilterChip(
                            selected = selected,
                            onClick = {
                                proHintText = ""
                                isCustomRare = false
                                selectedBrandId = brand.id
                                modelSearchQuery = ""

                                val firstModel = brand.models.firstOrNull()
                                selectedModelId = firstModel?.id ?: ""
                                val firstBody = firstModel?.allowedBodies?.firstOrNull() ?: VehicleBodyType.SEDAN
                                selectedBody = firstBody

                                SettingsStore.vehicleIsCustomRare = false
                                SettingsStore.vehicleBrandId = brand.id
                                SettingsStore.vehicleModelId = selectedModelId
                                SettingsStore.vehicleBodyType = firstBody
                                SettingsStore.vehicleNeedsAssemblyAnimation = true
                                SettingsStore.save(context)
                                onSelectionChanged()
                            },
                            colors = chipColors,
                            label = {
                                Text(
                                    text = brand.name,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        )
                    }

                    FilterChip(
                        selected = isCustomRare,
                        onClick = {
                            proHintText = ""
                            isCustomRare = true
                            selectedBrandId = ""
                            selectedModelId = ""
                            if (!isPro && selectedBody !in VehicleGarageCatalog.freeGeneralBodies) {
                                selectedBody = VehicleBodyType.SEDAN
                            }
                            SettingsStore.vehicleIsCustomRare = true
                            SettingsStore.vehicleBrandId = ""
                            SettingsStore.vehicleModelId = ""
                            SettingsStore.vehicleBodyType = selectedBody
                            SettingsStore.vehicleNeedsAssemblyAnimation = true
                            SettingsStore.save(context)
                            onSelectionChanged()
                        },
                        colors = chipColors,
                        label = {
                            Text(
                                text = AppStrings.tr("Другая марка...", "Other brand..."),
                                fontSize = 12.sp,
                                fontWeight = if (isCustomRare) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    )
                }
            }
        }

        // ШАГ 2: ВЫБОР МОДЕЛИ (по алфавиту)
        if (isCustomRare) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = cardBorder.copy(alpha = 0.22f),
                border = BorderStroke(1.dp, accentAmber.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = AppStrings.tr("Шаг 2. Название вашего авто", "Step 2. Your Vehicle Name"),
                            color = textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (!isPro) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = accentAmber,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = customLabelInput,
                        onValueChange = { raw ->
                            if (!isPro) {
                                proHintText = AppStrings.tr(
                                    "Ввод названия редкого авто и все 13 кузовов доступны в PRO. В FREE доступны 5 базовых кузовов ниже.",
                                    "Custom rare vehicle title & all 13 body styles are PRO features. 5 basic body styles are free below."
                                )
                            } else {
                                customLabelInput = raw
                                SettingsStore.vehicleCustomLabel = raw
                                SettingsStore.vehicleNeedsAssemblyAnimation = true
                                SettingsStore.save(context)
                                onSelectionChanged()
                            }
                        },
                        enabled = isPro,
                        label = {
                            Text(
                                text = if (isPro) {
                                    AppStrings.tr(
                                        "Введите марку и модель (необязательно)",
                                        "Enter make & model (optional)"
                                    )
                                } else {
                                    AppStrings.tr(
                                        "Произвольное название (PRO) • Ниже выберите кузов",
                                        "Custom name (PRO) • Select body below"
                                    )
                                },
                                fontSize = 12.sp
                            )
                        },
                        colors = textFieldColors,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else if (currentBrand != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = cardBorder.copy(alpha = 0.22f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (currentModel == null) accentBlue else cardBorder
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = AppStrings.tr(
                                "Шаг 2. Модель ${currentBrand.name}",
                                "Step 2. ${currentBrand.name} Model"
                            ),
                            color = textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (currentModel != null) {
                            Text(
                                text = currentModel.name,
                                color = accentGreen,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    if (currentBrand.models.size > 6) {
                        OutlinedTextField(
                            value = modelSearchQuery,
                            onValueChange = { modelSearchQuery = it },
                            placeholder = {
                                Text(
                                    text = AppStrings.tr(
                                        "Фильтр моделей ${currentBrand.name}...",
                                        "Filter ${currentBrand.name} models..."
                                    ),
                                    fontSize = 12.sp
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            trailingIcon = {
                                if (modelSearchQuery.isNotEmpty()) {
                                    IconButton(onClick = { modelSearchQuery = "" }) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = null,
                                            tint = textSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            },
                            colors = textFieldColors,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        availableModels.forEach { model ->
                            val selected = selectedModelId == model.id
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    proHintText = ""
                                    selectedModelId = model.id
                                    val modelBodies = model.allowedBodies
                                    val nextBody = if (selectedBody in modelBodies) {
                                        selectedBody
                                    } else {
                                        modelBodies.firstOrNull() ?: VehicleBodyType.SEDAN
                                    }
                                    selectedBody = nextBody

                                    SettingsStore.vehicleModelId = model.id
                                    SettingsStore.vehicleBodyType = nextBody
                                    SettingsStore.vehicleNeedsAssemblyAnimation = true
                                    SettingsStore.save(context)
                                    onSelectionChanged()
                                },
                                colors = chipColors,
                                label = {
                                    Text(
                                        text = model.name,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        // ШАГ 3: ВЫБОР КУЗОВА
        if (allowedBodies.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = cardBorder.copy(alpha = 0.22f),
                border = BorderStroke(1.dp, accentBlue.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = AppStrings.tr("Шаг 3. Выберите кузов", "Step 3. Select Body Style"),
                            color = textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = VehicleGarageCatalog.bodyDisplayName(selectedBody),
                            color = accentGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        allowedBodies.forEach { body ->
                            val selected = selectedBody == body
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    proHintText = ""
                                    selectedBody = body
                                    SettingsStore.vehicleBodyType = body
                                    SettingsStore.vehicleNeedsAssemblyAnimation = true
                                    SettingsStore.save(context)
                                    onSelectionChanged()
                                },
                                colors = chipColors,
                                label = {
                                    Text(
                                        text = VehicleGarageCatalog.bodyDisplayName(body),
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            )
                        }
                    }

                    if ((isCustomRare || currentBrand == null) && !isPro) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.clickable {
                                proHintText = AppStrings.tr(
                                    "В PRO открываются все 13 типов кузова: Купе, 3-дв. хэтчбек, Пикап, Минивэн, Автодом, Тягач, Грузовик и Мотоцикл.",
                                    "PRO unlocks all 13 body styles: Coupe, 3D Hatchback, Pickup, Minivan, Camper, Tractor Truck, Cargo Truck & Motorcycle."
                                )
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = accentAmber,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = AppStrings.tr(
                                    "Ещё 8 редких кузовов (Купе, Пикап, Автодом, Тягач, Мото...) — в PRO",
                                    "8 more rare body styles (Coupe, Pickup, Camper, Truck, Moto...) in PRO"
                                ),
                                color = accentAmber,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        if (proHintText.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = accentAmber.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, accentAmber.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = proHintText,
                    color = textPrimary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
    }
}
