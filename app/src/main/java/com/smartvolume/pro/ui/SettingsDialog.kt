package com.smartvolume.pro.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.BackupManager
import com.smartvolume.pro.data.ScreenOrientationMode
import com.smartvolume.pro.data.SettingsStore

private data class SettingsNavSection(
    val index: Int,
    val title: String,
    val icon: ImageVector,
    val isProHighlight: Boolean = false
)

@Composable
fun SettingsModalDialog(
    context: Context,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    hasOverlayPermission: Boolean,
    hasMediaNotificationAccess: Boolean,
    hasWriteSettingsPermission: Boolean,
    hasBtConnectPermission: Boolean,
    hasMicPermission: Boolean,
    hasAccessibilityService: Boolean,
    onRequestAllPermissions: () -> Unit,
    onOrientationUpdated: (ScreenOrientationMode) -> Unit,
    onThemeUpdated: () -> Unit,
    onDismiss: () -> Unit,
    isNight: Boolean,
    cardBg: Color,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color,
    accentAmber: Color
) {
    var dialogUiRevision by remember { mutableIntStateOf(0) }
    var isProState by remember { mutableStateOf(SettingsStore.isProActive) }
    val isPro = isProState && dialogUiRevision >= 0
    var freeNoticeMessage by remember { mutableStateOf("") }

    val style = remember(
        isNight, cardBg, cardBorder, textPrimary, textSecondary, accentBlue, accentGreen, accentAmber
    ) {
        SettingsTabStyle(
            isNight = isNight,
            cardBg = cardBg,
            cardBorder = cardBorder,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            accentBlue = accentBlue,
            accentGreen = accentGreen,
            accentAmber = accentAmber
        )
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val ok = BackupManager.importBackupFromUri(context, uri)
            freeNoticeMessage = if (ok) {
                isProState = SettingsStore.isProActive
                SettingsStore.resolveIsNight(context)
                onOrientationUpdated(SettingsStore.screenOrientationMode)
                onThemeUpdated()
                AppStrings.tr("Профиль настроек успешно загружен из файла!", "Settings backup imported successfully!")
            } else {
                AppStrings.tr("Ошибка чтения файла настроек.", "Failed to read backup file.")
            }
            dialogUiRevision++
        }
    }

    fun requireProOrWarn(action: () -> Unit) {
        if (isProState || SettingsStore.isProActive) {
            freeNoticeMessage = ""
            action()
            dialogUiRevision++
        } else {
            freeNoticeMessage = AppStrings.tr(
                "У Вас FREE версия. Эта функция доступна в PRO — активируйте её во вкладке PRO / ID.",
                "You have the FREE version. This feature requires PRO — activate it in the PRO / ID tab."
            )
            dialogUiRevision++
        }
    }

    val navSections = listOf(
        SettingsNavSection(0, AppStrings.tr("Звук и Кривая", "Audio & Curve"), Icons.Default.GraphicEq),
        SettingsNavSection(1, AppStrings.tr("Голос и ИИ", "Voice & AI"), Icons.Default.Mic),
        SettingsNavSection(2, AppStrings.tr("Окно / Виджет", "Overlay Bar"), Icons.Default.PictureInPictureAlt),
        SettingsNavSection(3, AppStrings.tr("Авто и Wi-Fi", "Car & Wi-Fi"), Icons.Default.DirectionsCar),
        SettingsNavSection(4, AppStrings.tr("Безопасность", "Safety Guard"), Icons.Default.Security),
        SettingsNavSection(5, AppStrings.tr("Система", "System"), Icons.Default.Settings),
        SettingsNavSection(6, "PRO / ID", Icons.Default.Star, isProHighlight = true),
        SettingsNavSection(7, AppStrings.tr("Журнал", "Event Log"), Icons.Default.Terminal)
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            shape = RoundedCornerShape(24.dp),
            color = if (isNight) Color(0xFF070D1A) else cardBg,
            border = BorderStroke(1.2.dp, cardBorder)
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isSidebarLayout = maxWidth >= 640.dp

                if (isSidebarLayout) {
                    // Двухпанельный автомобильный Control Center
                    Row(modifier = Modifier.fillMaxSize()) {
                        // Левая навигационная панель
                        Column(
                            modifier = Modifier
                                .width(205.dp)
                                .fillMaxHeight()
                                .background(
                                    if (isNight) Color(0xFF0B1324) else Color(0xFFF1F5F9)
                                )
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = AppStrings.tr("ЦЕНТР УПРАВЛЕНИЯ", "CONTROL CENTER"),
                                    color = textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.8.sp
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isPro) accentAmber.copy(alpha = 0.22f) else cardBorder
                                ) {
                                    Text(
                                        text = if (isPro) "PRO" else "FREE",
                                        color = if (isPro) accentAmber else textSecondary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                navSections.forEach { section ->
                                    val active = selectedTab == section.index
                                    val activeTint = if (section.isProHighlight) accentAmber else accentBlue
                                    val itemBg = when {
                                        active && section.isProHighlight -> accentAmber.copy(alpha = 0.22f)
                                        active -> accentBlue.copy(alpha = 0.20f)
                                        else -> Color.Transparent
                                    }
                                    val itemBorder = when {
                                        active -> activeTint.copy(alpha = 0.65f)
                                        else -> Color.Transparent
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(itemBg)
                                            .clickable {
                                                freeNoticeMessage = ""
                                                onSelectTab(section.index)
                                            }
                                            .padding(horizontal = 10.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(18.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(if (active) activeTint else Color.Transparent)
                                        )
                                        Icon(
                                            imageVector = section.icon,
                                            contentDescription = null,
                                            tint = when {
                                                active -> activeTint
                                                section.isProHighlight -> accentAmber
                                                else -> textSecondary
                                            },
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = section.title,
                                            color = when {
                                                active -> textPrimary
                                                section.isProHighlight -> accentAmber
                                                else -> textSecondary
                                            },
                                            fontSize = 13.sp,
                                            fontWeight = if (active || section.isProHighlight) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (itemBorder != Color.Transparent) {
                                        Spacer(Modifier.height(0.dp))
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    SettingsStore.save(context)
                                    onDismiss()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = accentGreen)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = AppStrings.tr("Применить", "Done"),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }

                        // Вертикальный разделитель
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(cardBorder)
                        )

                        // Правая рабочая область раздела
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                val currentSection = navSections.getOrNull(selectedTab) ?: navSections.first()
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = currentSection.icon,
                                        contentDescription = null,
                                        tint = if (currentSection.isProHighlight) accentAmber else accentBlue,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Text(
                                        text = currentSection.title,
                                        color = textPrimary,
                                        fontSize = 19.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = cardBorder.copy(alpha = 0.45f),
                                    modifier = Modifier.clickable { onDismiss() }
                                ) {
                                    Box(
                                        modifier = Modifier.padding(7.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Close",
                                            tint = textPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            if (freeNoticeMessage.isNotBlank()) {
                                Spacer(Modifier.height(10.dp))
                                FreeNoticeBanner(
                                    message = freeNoticeMessage,
                                    isPro = isPro,
                                    selectedTab = selectedTab,
                                    textPrimary = textPrimary,
                                    accentAmber = accentAmber,
                                    onGoPro = {
                                        freeNoticeMessage = ""
                                        onSelectTab(6)
                                    }
                                )
                            }

                            Spacer(Modifier.height(12.dp))

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                RenderActiveSettingsTabContent(
                                    selectedTab = selectedTab,
                                    context = context,
                                    isPro = isPro,
                                    style = style,
                                    hasOverlayPermission = hasOverlayPermission,
                                    hasMediaNotificationAccess = hasMediaNotificationAccess,
                                    hasWriteSettingsPermission = hasWriteSettingsPermission,
                                    hasBtConnectPermission = hasBtConnectPermission,
                                    hasMicPermission = hasMicPermission,
                                    hasAccessibilityService = hasAccessibilityService,
                                    onRequestAllPermissions = onRequestAllPermissions,
                                    requireProOrWarn = ::requireProOrWarn,
                                    onNotice = { freeNoticeMessage = it },
                                    onLaunchImportBackup = {
                                        importBackupLauncher.launch(arrayOf("application/json", "*/*"))
                                    },
                                    onOrientationUpdated = onOrientationUpdated,
                                    onThemeUpdated = onThemeUpdated,
                                    onProStateChanged = { next ->
                                        isProState = next
                                        dialogUiRevision++
                                    },
                                    onUiChanged = { dialogUiRevision++ }
                                )
                            }
                        }
                    }
                } else {
                    // Компактная компоновка для узких портретных экранов
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = AppStrings.tr("Управление", "Control Center"),
                                    color = textPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = if (isPro) accentAmber.copy(alpha = 0.22f) else cardBorder
                                ) {
                                    Text(
                                        text = if (isPro) "PRO" else "FREE",
                                        color = if (isPro) accentAmber else textSecondary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = cardBorder.copy(alpha = 0.45f),
                                modifier = Modifier.clickable { onDismiss() }
                            ) {
                                Box(modifier = Modifier.padding(6.dp)) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Close",
                                        tint = textPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            navSections.forEach { section ->
                                val active = selectedTab == section.index
                                val tint = if (section.isProHighlight) accentAmber else accentBlue
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (active) tint else cardBorder.copy(alpha = 0.35f),
                                    border = BorderStroke(1.dp, if (active) tint else cardBorder),
                                    modifier = Modifier.clickable {
                                        freeNoticeMessage = ""
                                        onSelectTab(section.index)
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = section.icon,
                                            contentDescription = null,
                                            tint = when {
                                                active && section.isProHighlight -> Color.Black
                                                active -> Color.White
                                                section.isProHighlight -> accentAmber
                                                else -> textSecondary
                                            },
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = section.title,
                                            color = when {
                                                active && section.isProHighlight -> Color.Black
                                                active -> Color.White
                                                section.isProHighlight -> accentAmber
                                                else -> textPrimary
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        if (freeNoticeMessage.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            FreeNoticeBanner(
                                message = freeNoticeMessage,
                                isPro = isPro,
                                selectedTab = selectedTab,
                                textPrimary = textPrimary,
                                accentAmber = accentAmber,
                                onGoPro = {
                                    freeNoticeMessage = ""
                                    onSelectTab(6)
                                }
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            RenderActiveSettingsTabContent(
                                selectedTab = selectedTab,
                                context = context,
                                isPro = isPro,
                                style = style,
                                hasOverlayPermission = hasOverlayPermission,
                                hasMediaNotificationAccess = hasMediaNotificationAccess,
                                hasWriteSettingsPermission = hasWriteSettingsPermission,
                                hasBtConnectPermission = hasBtConnectPermission,
                                hasMicPermission = hasMicPermission,
                                hasAccessibilityService = hasAccessibilityService,
                                onRequestAllPermissions = onRequestAllPermissions,
                                requireProOrWarn = ::requireProOrWarn,
                                onNotice = { freeNoticeMessage = it },
                                onLaunchImportBackup = {
                                    importBackupLauncher.launch(arrayOf("application/json", "*/*"))
                                },
                                onOrientationUpdated = onOrientationUpdated,
                                onThemeUpdated = onThemeUpdated,
                                onProStateChanged = { next ->
                                    isProState = next
                                    dialogUiRevision++
                                },
                                onUiChanged = { dialogUiRevision++ }
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        Button(
                            onClick = {
                                SettingsStore.save(context)
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = accentGreen)
                        ) {
                            Text(
                                text = AppStrings.tr("Готово", "Done"),
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FreeNoticeBanner(
    message: String,
    isPro: Boolean,
    selectedTab: Int,
    textPrimary: Color,
    accentAmber: Color,
    onGoPro: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = accentAmber.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, accentAmber.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = message,
                color = textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            )
            if (!isPro && selectedTab != 6) {
                OutlinedButton(
                    onClick = onGoPro,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "PRO / ID",
                        color = accentAmber,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun RenderActiveSettingsTabContent(
    selectedTab: Int,
    context: Context,
    isPro: Boolean,
    style: SettingsTabStyle,
    hasOverlayPermission: Boolean,
    hasMediaNotificationAccess: Boolean,
    hasWriteSettingsPermission: Boolean,
    hasBtConnectPermission: Boolean,
    hasMicPermission: Boolean,
    hasAccessibilityService: Boolean,
    onRequestAllPermissions: () -> Unit,
    requireProOrWarn: (() -> Unit) -> Unit,
    onNotice: (String) -> Unit,
    onLaunchImportBackup: () -> Unit,
    onOrientationUpdated: (ScreenOrientationMode) -> Unit,
    onThemeUpdated: () -> Unit,
    onProStateChanged: (Boolean) -> Unit,
    onUiChanged: () -> Unit
) {
    when (selectedTab) {
        0 -> AudioSettingsTab(
            context = context,
            isPro = isPro,
            style = style,
            requireProOrWarn = requireProOrWarn,
            onThemeUpdated = onThemeUpdated,
            onUiChanged = onUiChanged
        )

        1 -> VoiceSettingsTab(
            context = context,
            isPro = isPro,
            hasMicPermission = hasMicPermission,
            hasMediaNotificationAccess = hasMediaNotificationAccess,
            style = style,
            onRequestAllPermissions = onRequestAllPermissions,
            requireProOrWarn = requireProOrWarn,
            onNotice = onNotice,
            onUiChanged = onUiChanged
        )

        2 -> OverlaySettingsTab(
            context = context,
            isPro = isPro,
            hasOverlayPermission = hasOverlayPermission,
            style = style,
            requireProOrWarn = requireProOrWarn,
            onUiChanged = onUiChanged
        )

        3 -> CarWifiSettingsTab(
            context = context,
            isPro = isPro,
            hasBtConnectPermission = hasBtConnectPermission,
            hasAccessibilityService = hasAccessibilityService,
            style = style,
            requireProOrWarn = requireProOrWarn,
            onUiChanged = onUiChanged
        )

        4 -> SafetySettingsTab(
            context = context,
            isPro = isPro,
            style = style,
            requireProOrWarn = requireProOrWarn,
            onNotice = onNotice,
            onUiChanged = onUiChanged
        )

        5 -> SystemBackupSettingsTab(
            context = context,
            hasWriteSettingsPermission = hasWriteSettingsPermission,
            style = style,
            onRequestAllPermissions = onRequestAllPermissions,
            onLaunchImportBackup = onLaunchImportBackup,
            onOrientationUpdated = onOrientationUpdated,
            onThemeUpdated = onThemeUpdated,
            onUiChanged = onUiChanged
        )

        6 -> ProLicenseSettingsTab(
            context = context,
            isPro = isPro,
            style = style,
            onProStateChanged = onProStateChanged,
            onThemeUpdated = onThemeUpdated
        )

        7 -> EventLogSettingsTab(style = style)
    }
}
