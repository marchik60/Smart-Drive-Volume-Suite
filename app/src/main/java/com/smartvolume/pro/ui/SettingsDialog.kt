package com.smartvolume.pro.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.BackupManager
import com.smartvolume.pro.data.ScreenOrientationMode
import com.smartvolume.pro.data.SettingsStore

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

    val chipColors = style.chipColors()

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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            shape = RoundedCornerShape(20.dp),
            color = cardBg,
            border = BorderStroke(1.dp, cardBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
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
                            text = AppStrings.tr("Настройки", "Settings"),
                            color = textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isPro) accentAmber.copy(alpha = 0.22f) else cardBorder
                        ) {
                            Text(
                                text = if (isPro) "PRO" else "FREE",
                                color = if (isPro) accentAmber else textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = textPrimary
                        )
                    }
                }

                val tabs = listOf(
                    AppStrings.tr("Звук", "Audio"),
                    AppStrings.tr("Голос", "Voice"),
                    AppStrings.tr("Окно", "Overlay"),
                    AppStrings.tr("Авто и Wi-Fi", "Car & Wi-Fi"),
                    AppStrings.tr("Безопасность", "Safety"),
                    AppStrings.tr("Система", "System"),
                    "PRO / ID",
                    AppStrings.tr("Лог", "Log")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tabs.forEachIndexed { idx, title ->
                        val isProTab = idx == 6
                        FilterChip(
                            selected = selectedTab == idx,
                            onClick = {
                                freeNoticeMessage = ""
                                onSelectTab(idx)
                            },
                            colors = chipColors,
                            label = {
                                Text(
                                    text = title,
                                    fontSize = 12.sp,
                                    fontWeight = if (isProTab) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    color = when {
                                        selectedTab == idx -> Color.White
                                        isProTab -> accentAmber
                                        else -> textPrimary
                                    }
                                )
                            }
                        )
                    }
                }

                if (freeNoticeMessage.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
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
                                text = freeNoticeMessage,
                                color = textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            )
                            if (!isPro && selectedTab != 6) {
                                OutlinedButton(
                                    onClick = {
                                        freeNoticeMessage = ""
                                        onSelectTab(6)
                                    },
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

                Spacer(Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (selectedTab) {
                        0 -> AudioSettingsTab(
                            context = context,
                            isPro = isPro,
                            style = style,
                            requireProOrWarn = ::requireProOrWarn,
                            onThemeUpdated = onThemeUpdated,
                            onUiChanged = { dialogUiRevision++ }
                        )

                        1 -> VoiceSettingsTab(
                            context = context,
                            isPro = isPro,
                            hasMicPermission = hasMicPermission,
                            hasMediaNotificationAccess = hasMediaNotificationAccess,
                            style = style,
                            onRequestAllPermissions = onRequestAllPermissions,
                            requireProOrWarn = ::requireProOrWarn,
                            onNotice = { freeNoticeMessage = it },
                            onUiChanged = { dialogUiRevision++ }
                        )

                        2 -> OverlaySettingsTab(
                            context = context,
                            isPro = isPro,
                            hasOverlayPermission = hasOverlayPermission,
                            style = style,
                            requireProOrWarn = ::requireProOrWarn,
                            onUiChanged = { dialogUiRevision++ }
                        )

                        3 -> CarWifiSettingsTab(
                            context = context,
                            isPro = isPro,
                            hasBtConnectPermission = hasBtConnectPermission,
                            hasAccessibilityService = hasAccessibilityService,
                            style = style,
                            requireProOrWarn = ::requireProOrWarn,
                            onUiChanged = { dialogUiRevision++ }
                        )

                        4 -> SafetySettingsTab(
                            context = context,
                            isPro = isPro,
                            style = style,
                            requireProOrWarn = ::requireProOrWarn,
                            onNotice = { freeNoticeMessage = it },
                            onUiChanged = { dialogUiRevision++ }
                        )

                        5 -> SystemBackupSettingsTab(
                            context = context,
                            hasWriteSettingsPermission = hasWriteSettingsPermission,
                            style = style,
                            onRequestAllPermissions = onRequestAllPermissions,
                            onLaunchImportBackup = {
                                importBackupLauncher.launch(arrayOf("application/json", "*/*"))
                            },
                            onOrientationUpdated = onOrientationUpdated,
                            onThemeUpdated = onThemeUpdated,
                            onUiChanged = { dialogUiRevision++ }
                        )

                        6 -> ProLicenseSettingsTab(
                            context = context,
                            isPro = isPro,
                            style = style,
                            onProStateChanged = { next ->
                                isProState = next
                                dialogUiRevision++
                            },
                            onThemeUpdated = onThemeUpdated
                        )

                        7 -> EventLogSettingsTab(style = style)
                    }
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
