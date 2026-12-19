package com.smartvolume.pro.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File

object BackupManager {

    fun exportToJson(context: Context): String {
        SettingsStore.load(context)
        val root = JSONObject().apply {
            put("app", "SmartVolume Pro")
            put("version", 3)
            put("exportedAt", System.currentTimeMillis())

            put("isEnabled", SettingsStore.isEnabled)
            put("isOverlayVisible", SettingsStore.isOverlayVisible)
            put("overlayLocked", SettingsStore.overlayLocked)
            put("overlayOrientation", SettingsStore.overlayOrientation.name)
            put("overlayAlpha", SettingsStore.overlayAlpha.toDouble())
            put("overlayScale", SettingsStore.overlayScale.toDouble())
            put("overlayButtonSpacingDp", SettingsStore.overlayButtonSpacingDp)
            put("overlayX", SettingsStore.overlayX)
            put("overlayY", SettingsStore.overlayY)
            put("audioControlMethod", SettingsStore.audioControlMethod.name)

            put("safeStartVolume", SettingsStore.safeStartVolume)
            put("isSafeStartActive", SettingsStore.isSafeStartActive)
            put("maxVolumeSteps", SettingsStore.maxVolumeSteps)
            put("baseVolume", SettingsStore.baseVolume)

            put("speedThreshold1", SettingsStore.speedThreshold1)
            put("speedBoost1", SettingsStore.speedBoost1)
            put("speedThreshold2", SettingsStore.speedThreshold2)
            put("speedBoost2", SettingsStore.speedBoost2)
            put("speedThreshold3", SettingsStore.speedThreshold3)
            put("speedBoost3", SettingsStore.speedBoost3)

            put("voiceAssistantEnabled", SettingsStore.voiceAssistantEnabled)
            put("voiceWakeWord", SettingsStore.voiceWakeWord)
            put("voiceWakeWordRequired", SettingsStore.voiceWakeWordRequired)
            put("voiceTtsFeedback", SettingsStore.voiceTtsFeedback)

            put("messengerTtsEnabled", SettingsStore.messengerTtsEnabled)
            put("messengerTtsReadText", SettingsStore.messengerTtsReadText)

            put("parkingGuardEnabled", SettingsStore.parkingGuardEnabled)
            put("dashcamGuardEnabled", SettingsStore.dashcamGuardEnabled)
            put("valetPinCode", SettingsStore.valetPinCode)

            put("appLanguage", SettingsStore.appLanguage)
            put("themeScheduleMode", SettingsStore.themeScheduleMode.name)
            put("manualDarkTheme", SettingsStore.manualDarkTheme)
            put("screenOrientationMode", SettingsStore.screenOrientationMode.name)
            put("autoStartOnBoot", SettingsStore.autoStartOnBoot)
            put("showTrackTicker", SettingsStore.showTrackTicker)
            put("keepScreenOnDriving", SettingsStore.keepScreenOnDriving)
            put("showShadeNotification", SettingsStore.showShadeNotification)
            put("lockScreenGesturesEnabled", SettingsStore.lockScreenGesturesEnabled)
        }
        return root.toString(2)
    }

    fun writeBackupToUri(context: Context, uri: Uri): Boolean {
        return try {
            val json = exportToJson(context)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            AppLog.i("BACKUP", "Резервная копия настроек успешно сохранена")
            true
        } catch (e: Exception) {
            AppLog.e("BACKUP", "Ошибка сохранения резервной копии: ${e.message}")
            false
        }
    }

    fun exportAndShareBackup(context: Context, preferTelegram: Boolean = true): Boolean {
        return try {
            val json = exportToJson(context)
            val exportsDir = File(context.cacheDir, "backups").apply { mkdirs() }
            val outFile = File(exportsDir, "smart_drive_backup.json")
            outFile.writeText(json, Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                if (preferTelegram) {
                    setPackage("org.telegram.messenger")
                }
            }

            try {
                context.startActivity(shareIntent)
            } catch (_: Exception) {
                val chooser = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(Intent.createChooser(chooser, "Backup").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            AppLog.i("BACKUP", "Экспорт резервной копии подготовлен: ${outFile.name}")
            true
        } catch (e: Exception) {
            AppLog.e("BACKUP", "Ошибка экспорта резервной копии: ${e.message}")
            false
        }
    }

    fun importFromUri(context: Context, uri: Uri): Boolean {
        return try {
            val raw = context.contentResolver.openInputStream(uri)?.use { input ->
                input.readBytes().toString(Charsets.UTF_8)
            } ?: return false

            val obj = JSONObject(raw)
            SettingsStore.isEnabled = obj.optBoolean("isEnabled", SettingsStore.isEnabled)
            SettingsStore.isOverlayVisible = obj.optBoolean("isOverlayVisible", SettingsStore.isOverlayVisible)
            SettingsStore.overlayLocked = obj.optBoolean("overlayLocked", SettingsStore.overlayLocked)
            runCatching {
                SettingsStore.overlayOrientation = OverlayOrientation.valueOf(
                    obj.optString("overlayOrientation", SettingsStore.overlayOrientation.name)
                )
            }
            SettingsStore.overlayAlpha = obj.optDouble("overlayAlpha", SettingsStore.overlayAlpha.toDouble()).toFloat().coerceIn(0.25f, 1.0f)
            SettingsStore.overlayScale = obj.optDouble("overlayScale", SettingsStore.overlayScale.toDouble()).toFloat().coerceIn(0.6f, 2.5f)
            SettingsStore.overlayButtonSpacingDp = obj.optInt("overlayButtonSpacingDp", SettingsStore.overlayButtonSpacingDp).coerceIn(0, 24)
            SettingsStore.overlayX = obj.optInt("overlayX", SettingsStore.overlayX)
            SettingsStore.overlayY = obj.optInt("overlayY", SettingsStore.overlayY)
            runCatching {
                SettingsStore.audioControlMethod = AudioControlMethod.valueOf(
                    obj.optString("audioControlMethod", SettingsStore.audioControlMethod.name)
                )
            }

            SettingsStore.safeStartVolume = obj.optInt("safeStartVolume", SettingsStore.safeStartVolume).coerceIn(1, 36)
            SettingsStore.isSafeStartActive = obj.optBoolean("isSafeStartActive", SettingsStore.isSafeStartActive)
            SettingsStore.maxVolumeSteps = obj.optInt("maxVolumeSteps", SettingsStore.maxVolumeSteps).coerceIn(15, 40)
            SettingsStore.baseVolume = obj.optInt("baseVolume", SettingsStore.baseVolume).coerceIn(0, 40)

            SettingsStore.speedThreshold1 = obj.optInt("speedThreshold1", SettingsStore.speedThreshold1).coerceIn(20, 180)
            SettingsStore.speedBoost1 = obj.optInt("speedBoost1", SettingsStore.speedBoost1).coerceIn(0, 12)
            SettingsStore.speedThreshold2 = obj.optInt("speedThreshold2", SettingsStore.speedThreshold2).coerceIn(25, 200)
            SettingsStore.speedBoost2 = obj.optInt("speedBoost2", SettingsStore.speedBoost2).coerceIn(0, 12)
            SettingsStore.speedThreshold3 = obj.optInt("speedThreshold3", SettingsStore.speedThreshold3).coerceIn(30, 220)
            SettingsStore.speedBoost3 = obj.optInt("speedBoost3", SettingsStore.speedBoost3).coerceIn(0, 12)

            SettingsStore.voiceAssistantEnabled = obj.optBoolean("voiceAssistantEnabled", SettingsStore.voiceAssistantEnabled)
            SettingsStore.voiceWakeWord = obj.optString("voiceWakeWord", SettingsStore.voiceWakeWord).trim().lowercase().ifBlank { "марчик" }
            SettingsStore.voiceWakeWordRequired = obj.optBoolean("voiceWakeWordRequired", SettingsStore.voiceWakeWordRequired)
            SettingsStore.voiceTtsFeedback = obj.optBoolean("voiceTtsFeedback", SettingsStore.voiceTtsFeedback)

            SettingsStore.messengerTtsEnabled = obj.optBoolean("messengerTtsEnabled", SettingsStore.messengerTtsEnabled)
            SettingsStore.messengerTtsReadText = obj.optBoolean("messengerTtsReadText", SettingsStore.messengerTtsReadText)

            SettingsStore.parkingGuardEnabled = obj.optBoolean("parkingGuardEnabled", SettingsStore.parkingGuardEnabled)
            SettingsStore.dashcamGuardEnabled = obj.optBoolean("dashcamGuardEnabled", SettingsStore.dashcamGuardEnabled)
            SettingsStore.valetPinCode = obj.optString("valetPinCode", SettingsStore.valetPinCode).takeIf { it.length in 4..6 } ?: "0000"

            SettingsStore.appLanguage = obj.optString("appLanguage", SettingsStore.appLanguage).takeIf { it == "ru" || it == "en" } ?: "ru"
            runCatching {
                SettingsStore.themeScheduleMode = ThemeScheduleMode.valueOf(
                    obj.optString("themeScheduleMode", SettingsStore.themeScheduleMode.name)
                )
            }
            SettingsStore.manualDarkTheme = obj.optBoolean("manualDarkTheme", SettingsStore.manualDarkTheme)
            runCatching {
                SettingsStore.screenOrientationMode = ScreenOrientationMode.valueOf(
                    obj.optString("screenOrientationMode", SettingsStore.screenOrientationMode.name)
                )
            }
            SettingsStore.autoStartOnBoot = obj.optBoolean("autoStartOnBoot", SettingsStore.autoStartOnBoot)
            SettingsStore.showTrackTicker = obj.optBoolean("showTrackTicker", SettingsStore.showTrackTicker)
            SettingsStore.keepScreenOnDriving = obj.optBoolean("keepScreenOnDriving", SettingsStore.keepScreenOnDriving)
            SettingsStore.showShadeNotification = obj.optBoolean("showShadeNotification", SettingsStore.showShadeNotification)
            SettingsStore.lockScreenGesturesEnabled = obj.optBoolean("lockScreenGesturesEnabled", SettingsStore.lockScreenGesturesEnabled)

            SettingsStore.resolveIsNight(context)
            SettingsStore.save(context)
            AppLog.i("BACKUP", "Резервная копия настроек успешно восстановлена")
            true
        } catch (e: Exception) {
            AppLog.e("BACKUP", "Ошибка импорта резервной копии: ${e.message}")
            false
        }
    }

    fun importBackupFromUri(context: Context, uri: Uri): Boolean = importFromUri(context, uri)
}
