package com.smartvolume.pro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.pro.InspectorRecordItem
import com.smartvolume.pro.pro.ProDriveFeaturesManager

@Composable
fun InspectorDictaphoneRecordsBlock(
    isFeatureEnabled: Boolean,
    isNight: Boolean = SettingsStore.isNightTheme,
    cardBorder: Color = if (isNight) Color(0xFF1E293B) else Color(0xFFE2E6EC),
    textPrimary: Color = if (isNight) Color(0xFFF8FAFC) else Color(0xFF111827),
    textSecondary: Color = if (isNight) Color(0xFF94A3B8) else Color(0xFF6B7280),
    accentBlue: Color = Color(0xFF38BDF8),
    modifier: Modifier = Modifier
) {
    if (!isFeatureEnabled) return

    val context = LocalContext.current
    val recordsVersion = SettingsStore.inspectorRecordsVersion
    val playingPath = SettingsStore.playingInspectorRecordPath

    val recentRecords = remember(recordsVersion) {
        ProDriveFeaturesManager.getLastInspectorRecordings(context, limit = 3)
    }

    var recordToDelete by remember {
        mutableStateOf<InspectorRecordItem?>(null)
    }

    DisposableEffect(Unit) {
        onDispose {
            ProDriveFeaturesManager.stopInspectorPlayback()
        }
    }

    val containerBg = if (isNight) Color(0xFF0F172A) else Color(0xFFF6F7F9)
    val itemBg = if (isNight) Color(0xFF1E293B) else Color.White

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(containerBg)
            .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = AppStrings.tr("Последние записи", "Recent recordings"),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = textPrimary
        )

        if (recentRecords.isEmpty()) {
            Text(
                text = AppStrings.tr("Записей пока нет", "No recordings yet"),
                fontSize = 13.sp,
                color = textSecondary,
                modifier = Modifier.padding(vertical = 4.dp)
            )
        } else {
            recentRecords.forEach { item ->
                val isPlayingThis = playingPath == item.file.absolutePath
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(itemBg)
                        .border(1.dp, cardBorder, RoundedCornerShape(10.dp))
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.displayDateTime,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = textPrimary
                        )
                        Text(
                            text = "${item.sizeKb} " + AppStrings.tr("КБ", "KB"),
                            fontSize = 11.sp,
                            color = textSecondary
                        )
                    }

                    IconButton(
                        onClick = {
                            ProDriveFeaturesManager.togglePlayInspectorRecording(context, item.file)
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlayingThis) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlayingThis) {
                                AppStrings.tr("Пауза", "Pause")
                            } else {
                                AppStrings.tr("Воспроизвести", "Play")
                            },
                            tint = if (isPlayingThis) Color(0xFF0D9488) else textPrimary
                        )
                    }

                    IconButton(
                        onClick = { recordToDelete = item },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = AppStrings.tr("Удалить запись", "Delete recording"),
                            tint = Color(0xFFEF4444)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        OutlinedButton(
            onClick = { ProDriveFeaturesManager.openInspectorRecordsFolder(context) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = itemBg,
                contentColor = textPrimary
            )
        ) {
            Icon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = accentBlue
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = AppStrings.tr("Открыть папку с записями", "Open recordings folder"),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }

    recordToDelete?.let { pendingItem ->
        AlertDialog(
            onDismissRequest = { recordToDelete = null },
            title = {
                Text(
                    text = AppStrings.tr("Удалить запись?", "Delete recording?"),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = AppStrings.tr(
                        "Вы действительно хотите удалить запись от ${pendingItem.displayDateTime}? Восстановить её будет невозможно.",
                        "Are you sure you want to delete the recording from ${pendingItem.displayDateTime}? This cannot be undone."
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        ProDriveFeaturesManager.deleteInspectorRecording(context, pendingItem.file)
                        recordToDelete = null
                    }
                ) {
                    Text(
                        text = AppStrings.tr("Удалить", "Delete"),
                        color = Color(0xFFEF4444),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { recordToDelete = null }) {
                    Text(text = AppStrings.tr("Отмена", "Cancel"))
                }
            }
        )
    }
}
