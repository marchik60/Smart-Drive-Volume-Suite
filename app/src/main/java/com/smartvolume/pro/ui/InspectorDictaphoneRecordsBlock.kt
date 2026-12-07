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
import androidx.compose.material3.MaterialTheme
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
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.service.ProDriveFeaturesManager

@Composable
fun InspectorDictaphoneRecordsBlock(
    isFeatureEnabled: Boolean,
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
        mutableStateOf<ProDriveFeaturesManager.InspectorRecordItem?>(null)
    }

    // Останавливаем воспроизведение при закрытии окна настроек
    DisposableEffect(Unit) {
        onDispose {
            ProDriveFeaturesManager.stopInspectorPlayback()
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFF6F7F9))
            .border(1.dp, Color(0xFFE2E6EC), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Последние записи",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF374151)
        )

        if (recentRecords.isEmpty()) {
            Text(
                text = "Записей пока нет",
                fontSize = 13.sp,
                color = Color(0xFF6B7280),
                modifier = Modifier.padding(vertical = 4.dp)
            )
        } else {
            recentRecords.forEach { item ->
                val isPlayingThis = playingPath == item.file.absolutePath
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White)
                        .border(1.dp, Color(0xFFE5E7EB), RoundedCornerShape(10.dp))
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Имя записи — дата и время
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.displayDateTime,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF111827)
                        )
                        Text(
                            text = "${item.sizeKb} КБ",
                            fontSize = 11.sp,
                            color = Color(0xFF6B7280)
                        )
                    }

                    // Справа: Воспроизвести / Пауза
                    IconButton(
                        onClick = {
                            ProDriveFeaturesManager.togglePlayInspectorRecording(context, item.file)
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlayingThis) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlayingThis) "Пауза" else "Воспроизвести",
                            tint = if (isPlayingThis) Color(0xFF0D9488) else Color(0xFF1F2937)
                        )
                    }

                    // Правее: Удаление записи (с подтверждением)
                    IconButton(
                        onClick = { recordToDelete = item },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Удалить запись",
                            tint = Color(0xFFDC2626)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        // Кнопка открытия папки с записями
        OutlinedButton(
            onClick = { ProDriveFeaturesManager.openInspectorRecordsFolder(context) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = Color.White,
                contentColor = Color(0xFF111827)
            )
        ) {
            Icon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = Color(0xFF0D9488)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Открыть папку с записями",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }

    // Окно подтверждения удаления записи
    recordToDelete?.let { pendingItem ->
        AlertDialog(
            onDismissRequest = { recordToDelete = null },
            title = {
                Text(
                    text = "Удалить запись?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Вы действительно хотите удалить запись от ${pendingItem.displayDateTime}? Восстановить её будет невозможно."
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
                        text = "Удалить",
                        color = Color(0xFFDC2626),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { recordToDelete = null }) {
                    Text(text = "Отмена")
                }
            }
        )
    }
}
