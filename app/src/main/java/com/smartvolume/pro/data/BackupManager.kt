package com.smartvolume.pro.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.smartvolume.pro.projection.CarProjectionMode
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BackupManager {

    fun buildBackupJson(): String {
        val root = JSONObject().apply {
            put("app", "SmartDriveSuite")
            put("version", 3)
            put("exportedAt", System.currentTimeMillis())

            // Аудио и кривая громкости
            put("audioControlMethod", SettingsStore.audioControlMethod.name)
            put("maxVolumeSteps", SettingsStore.maxVolumeSteps)
            put("baseVolume", SettingsStore.baseVolume)
            put("safeStartEnabled", SettingsStore.safeStartEnabled)
            put("safeStartVolume", SettingsStore.safeStartVolume)
            put("activePreset", SettingsStore.activePreset.name)
            put("speedThreshold1", SettingsStore.speedThreshold1)
            put("speedBoost1", SettingsStore.speedBoost1)
            put("speedThreshold2", SettingsStore.speedThreshold2)
            put("speedBoost2", SettingsStore.speedBoost2)
            put("speedThreshold3", SettingsStore.speedThreshold3)
            put("speedBoost3", SettingsStore.speedBoost3)
            put("smoothingSeconds", SettingsStore.smoothingSeconds)
            put("speedCalibrationPercent", SettingsStore.speedCalibrationPercent)
            put("dynamicBassEnabled", SettingsStore.dynamicBassEnabled)
            put("radarDuckingEnabled", SettingsStore.radarDuckingEnabled)
            put("speedSourceMode", SettingsStore.speedSourceMode.name)

            // Оверлей
            put("overlayOrientation", SettingsStore.overlayOrientation.name)
            put("overlayAlpha", SettingsStore.overlayAlpha.toDouble())
            put("overlayScale", SettingsStore.overlayScale.toDouble())
            put("overlayButtonSpacingDp", SettingsStore.overlayButtonSpacingDp)
            put("overlayIconSizeDp", SettingsStore.overlayIconSizeDp)
            put("overlaySwipesEnabled", SettingsStore.overlaySwipesEnabled)
            put("showTrackTicker", SettingsStore.showTrackTicker)

            // Голос и ассистент «Марчик»
            put("voiceAssistantEnabled", SettingsStore.voiceAssistantEnabled)
            put("voiceWakeWord", SettingsStore.voiceWakeWord)
            put("voiceWakeWordRequired", SettingsStore.voiceWakeWordRequired)
            put("voiceTtsFeedback", SettingsStore.voiceTtsFeedback)
            put("voiceLanguage", SettingsStore.voiceLanguage.name)
            put("onlineAssistantEnabled", SettingsStore.onlineAssistantEnabled)
            put("playerCarouselEnabled", SettingsStore.playerCarouselEnabled)
            put("micGain", SettingsStore.micGain.toDouble())
            put("micNoiseSuppression", SettingsStore.micNoiseSuppression)
            put("micEchoCanceler", SettingsStore.micEchoCanceler)
            put("messengerTtsEnabled", SettingsStore.messengerTtsEnabled)
            put("messengerTtsReadText", SettingsStore.messengerTtsReadText)
            put("voiceNotificationsReadMode", SettingsStore.voiceNotificationsReadMode)
            put("voiceNotificationPackages", JSONArray(SettingsStore.voiceNotificationPackages.toList()))

            // Авто, кузов и Android Auto / CarPlay
            put("vehicleBodyType", SettingsStore.vehicleBodyType.name)
            put("vehicleBrandId", SettingsStore.vehicleBrandId)
            put("vehicleModelId", SettingsStore.vehicleModelId)
            put("vehicleIsCustomRare", SettingsStore.vehicleIsCustomRare)
            put("vehicleCustomLabel", SettingsStore.vehicleCustomLabel)
            put("vehicleSetupCompleted", SettingsStore.vehicleSetupCompleted)
            put("autoParkingSaveEnabled", SettingsStore.autoParkingSaveEnabled)
            put("carBluetoothName", SettingsStore.carBluetoothName)
            put("targetCarBtAddress", SettingsStore.targetCarBtAddress)
            put("autoHotspotOnBt", SettingsStore.autoHotspotOnBt)
            put("autoHotspotOnSpeed20", SettingsStore.autoHotspotOnSpeed20)
            put("splitAudioRoutingEnabled", SettingsStore.splitAudioRoutingEnabled)
            put("headUnitWatchdogEnabled", SettingsStore.headUnitWatchdogEnabled)
            put("autoConnectCarProjection", SettingsStore.autoConnectCarProjection)
            put("preferredProjectionMode", SettingsStore.preferredProjectionMode.name)
            put("lastHuIp", SettingsStore.lastHuIp)

            // Безопасность
            put("speedLimiterEnabled", SettingsStore.speedLimiterEnabled)
            put("speedLimitKmh", SettingsStore.speedLimitKmh)
            put("speedLimitOffsetKmh", SettingsStore.speedLimitOffsetKmh)
            put("valetPinCode", SettingsStore.valetPinCode)
            put("blackBoxEnabled", SettingsStore.blackBoxEnabled)
            put("antiSleepEnabled", SettingsStore.antiSleepEnabled)
            put("weatherIceAlertEnabled", SettingsStore.weatherIceAlertEnabled)

            // Тема и система
            put("appLanguage", SettingsStore.appLanguage)
            put("themeScheduleMode", SettingsStore.themeScheduleMode.name)
            put("manualDarkTheme", SettingsStore.manualDarkTheme)
            put("screenOrientationMode", SettingsStore.screenOrientationMode.name)
            put("autoStartOnBoot", SettingsStore.autoStartOnBoot)
            put("keepScreenOnDriving", SettingsStore.keepScreenOnDriving)
            put("showShadeNotification", SettingsStore.showShadeNotification)
            put("lockScreenGesturesEnabled", SettingsStore.lockScreenGesturesEnabled)

            // Якоря навигации
            val anchorsArr = JSONArray()
            SettingsStore.navAnchors.forEach { anchor ->
                anchorsArr.put(
                    JSONObject().apply {
                        put("name", anchor.name)
                        put("lat", anchor.lat)
                        put("lon", anchor.lon)
                    }
                )
            }
            put("navAnchors", anchorsArr)
        }
        return root.toString(2)
    }

    fun exportAndShareBackup(context: Context, preferTelegram: Boolean = true) {
        runCatching {
            val dir = File(context.cacheDir, "backups").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val outFile = File(dir, "SmartDrive_Profile_$stamp.json")
            outFile.writeText(buildBackupJson(), Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Smart Drive Suite — Профиль настроек")
                putExtra(
                    Intent.EXTRA_TEXT,
                    AppStrings.tr(
                        "Резервная копия настроек Smart Drive Suite (кривые звука, якоря, BT и ассистент).",
                        "Smart Drive Suite full settings backup."
                    )
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            if (preferTelegram) {
                val tgPkg = listOf("org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram")
                    .firstOrNull { pkg ->
                        runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
                    }
                if (tgPkg != null) {
                    val directTg = Intent(shareIntent).apply {
                        setPackage(tgPkg)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching {
                        context.startActivity(directTg)
                        AppLog.i("BACKUP", "Профиль отправлен в Telegram: ${outFile.name}")
                        return
                    }
                }
            }

            val chooser = Intent.createChooser(
                shareIntent,
                AppStrings.tr("Отправить профиль настроек", "Share Settings Profile")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            AppLog.i("BACKUP", "Профиль экспортирован: ${outFile.name}")
        }.onFailure { e ->
            AppLog.e("BACKUP", "Ошибка экспорта профиля", e)
            Toast.makeText(
                context,
                AppStrings.tr("Не удалось создать файл профиля.", "Failed to export profile."),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun importBackupFromUri(context: Context, uri: Uri): Boolean {
        return runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            } ?: return false

            val root = JSONObject(raw)
            if (root.optString("app") != "SmartDriveSuite") return false

            if (root.has("audioControlMethod")) {
                runCatching {
                    SettingsStore.audioControlMethod = AudioControlMethod.valueOf(root.getString("audioControlMethod"))
                }
            }
            if (root.has("maxVolumeSteps")) SettingsStore.maxVolumeSteps = root.getInt("maxVolumeSteps").coerceIn(15, 40)
            if (root.has("baseVolume")) SettingsStore.baseVolume = root.getInt("baseVolume").coerceIn(0, 40)
            if (root.has("safeStartEnabled")) SettingsStore.safeStartEnabled = root.getBoolean("safeStartEnabled")
            if (root.has("safeStartVolume")) SettingsStore.safeStartVolume = root.getInt("safeStartVolume").coerceIn(1, 36)
            if (root.has("activePreset")) {
                runCatching { SettingsStore.activePreset = PresetMode.valueOf(root.getString("activePreset")) }
            }
            if (root.has("speedThreshold1")) SettingsStore.speedThreshold1 = root.getInt("speedThreshold1").coerceIn(15, 180)
            if (root.has("speedBoost1")) SettingsStore.speedBoost1 = root.getInt("speedBoost1").coerceIn(0, 14)
            if (root.has("speedThreshold2")) SettingsStore.speedThreshold2 = root.getInt("speedThreshold2").coerceIn(25, 200)
            if (root.has("speedBoost2")) SettingsStore.speedBoost2 = root.getInt("speedBoost2").coerceIn(0, 15)
            if (root.has("speedThreshold3")) SettingsStore.speedThreshold3 = root.getInt("speedThreshold3").coerceIn(30, 220)
            if (root.has("speedBoost3")) SettingsStore.speedBoost3 = root.getInt("speedBoost3").coerceIn(0, 16)
            if (root.has("smoothingSeconds")) SettingsStore.smoothingSeconds = root.getInt("smoothingSeconds").coerceIn(1, 6)
            if (root.has("speedCalibrationPercent")) SettingsStore.speedCalibrationPercent = root.getInt("speedCalibrationPercent").coerceIn(-20, 20)
            if (root.has("dynamicBassEnabled")) SettingsStore.dynamicBassEnabled = root.getBoolean("dynamicBassEnabled")
            if (root.has("radarDuckingEnabled")) SettingsStore.radarDuckingEnabled = root.getBoolean("radarDuckingEnabled")
            if (root.has("speedSourceMode")) {
                runCatching { SettingsStore.speedSourceMode = SpeedSourceMode.valueOf(root.getString("speedSourceMode")) }
            }

            if (root.has("overlayOrientation")) {
                runCatching { SettingsStore.overlayOrientation = OverlayOrientation.valueOf(root.getString("overlayOrientation")) }
            }
            if (root.has("overlayAlpha")) SettingsStore.overlayAlpha = root.getDouble("overlayAlpha").toFloat().coerceIn(0.25f, 1.0f)
            if (root.has("overlayScale")) SettingsStore.overlayScale = root.getDouble("overlayScale").toFloat().coerceIn(0.6f, 2.5f)
            if (root.has("overlayButtonSpacingDp")) SettingsStore.overlayButtonSpacingDp = root.getInt("overlayButtonSpacingDp").coerceIn(0, 24)
            if (root.has("overlayIconSizeDp")) SettingsStore.overlayIconSizeDp = root.getInt("overlayIconSizeDp").coerceIn(22, 64)
            if (root.has("overlaySwipesEnabled")) SettingsStore.overlaySwipesEnabled = root.getBoolean("overlaySwipesEnabled")
            if (root.has("showTrackTicker")) SettingsStore.showTrackTicker = root.getBoolean("showTrackTicker")

            if (root.has("voiceAssistantEnabled")) SettingsStore.voiceAssistantEnabled = root.getBoolean("voiceAssistantEnabled")
            if (root.has("voiceWakeWord")) {
                val w = root.getString("voiceWakeWord").trim().lowercase()
                if (w.isNotBlank()) SettingsStore.voiceWakeWord = w
            }
            if (root.has("voiceWakeWordRequired")) SettingsStore.voiceWakeWordRequired = root.getBoolean("voiceWakeWordRequired")
            if (root.has("voiceTtsFeedback")) SettingsStore.voiceTtsFeedback = root.getBoolean("voiceTtsFeedback")
            if (root.has("voiceLanguage")) {
                runCatching { SettingsStore.voiceLanguage = VoiceLanguage.valueOf(root.getString("voiceLanguage")) }
            }
            if (root.has("onlineAssistantEnabled")) SettingsStore.onlineAssistantEnabled = root.getBoolean("onlineAssistantEnabled")
            if (root.has("playerCarouselEnabled")) SettingsStore.playerCarouselEnabled = root.getBoolean("playerCarouselEnabled")
            if (root.has("micGain")) SettingsStore.micGain = root.getDouble("micGain").toFloat().coerceIn(1.0f, 4.0f)
            if (root.has("micNoiseSuppression")) SettingsStore.micNoiseSuppression = root.getBoolean("micNoiseSuppression")
            if (root.has("micEchoCanceler")) SettingsStore.micEchoCanceler = root.getBoolean("micEchoCanceler")
            if (root.has("messengerTtsEnabled")) SettingsStore.messengerTtsEnabled = root.getBoolean("messengerTtsEnabled")
            if (root.has("messengerTtsReadText")) SettingsStore.messengerTtsReadText = root.getBoolean("messengerTtsReadText")
            if (root.has("voiceNotificationsReadMode")) SettingsStore.voiceNotificationsReadMode = root.getInt("voiceNotificationsReadMode")
            if (root.has("voiceNotificationPackages")) {
                val arr = root.getJSONArray("voiceNotificationPackages")
                val pkgs = mutableSetOf<String>()
                for (i in 0 until arr.length()) {
                    val p = arr.optString(i).trim()
                    if (p.isNotEmpty()) pkgs.add(p)
                }
                SettingsStore.voiceNotificationPackages = pkgs
            }

            if (root.has("vehicleBodyType")) {
                runCatching { SettingsStore.vehicleBodyType = VehicleBodyType.valueOf(root.getString("vehicleBodyType")) }
            }
            if (root.has("vehicleBrandId")) SettingsStore.vehicleBrandId = root.optString("vehicleBrandId", "")
            if (root.has("vehicleModelId")) SettingsStore.vehicleModelId = root.optString("vehicleModelId", "")
            if (root.has("vehicleIsCustomRare")) SettingsStore.vehicleIsCustomRare = root.optBoolean("vehicleIsCustomRare", false)
            if (root.has("vehicleCustomLabel")) SettingsStore.vehicleCustomLabel = root.optString("vehicleCustomLabel", "")
            if (root.has("vehicleSetupCompleted")) SettingsStore.vehicleSetupCompleted = root.optBoolean("vehicleSetupCompleted", false)
            SettingsStore.vehicleNeedsAssemblyAnimation = true
            VehicleGarageCatalog.ensureLoaded(context)
            VehicleGarageCatalog.normalizeStoredSelection(context)

            if (root.has("autoParkingSaveEnabled")) SettingsStore.autoParkingSaveEnabled = root.getBoolean("autoParkingSaveEnabled")
            if (root.has("carBluetoothName")) SettingsStore.carBluetoothName = root.getString("carBluetoothName")
            if (root.has("targetCarBtAddress")) SettingsStore.targetCarBtAddress = root.getString("targetCarBtAddress")
            if (root.has("autoHotspotOnBt")) SettingsStore.autoHotspotOnBt = root.getBoolean("autoHotspotOnBt")
            if (root.has("autoHotspotOnSpeed20")) SettingsStore.autoHotspotOnSpeed20 = root.getBoolean("autoHotspotOnSpeed20")
            if (root.has("splitAudioRoutingEnabled")) SettingsStore.splitAudioRoutingEnabled = root.getBoolean("splitAudioRoutingEnabled")
            if (root.has("headUnitWatchdogEnabled")) SettingsStore.headUnitWatchdogEnabled = root.getBoolean("headUnitWatchdogEnabled")
            if (root.has("autoConnectCarProjection")) SettingsStore.autoConnectCarProjection = root.getBoolean("autoConnectCarProjection")
            if (root.has("preferredProjectionMode")) {
                runCatching {
                    SettingsStore.preferredProjectionMode = CarProjectionMode.valueOf(root.getString("preferredProjectionMode"))
                }
            }
            if (root.has("lastHuIp")) SettingsStore.lastHuIp = root.getString("lastHuIp")

            if (root.has("speedLimiterEnabled")) SettingsStore.speedLimiterEnabled = root.getBoolean("speedLimiterEnabled")
            if (root.has("speedLimitKmh")) SettingsStore.speedLimitKmh = root.getInt("speedLimitKmh").coerceIn(20, 180)
            if (root.has("speedLimitOffsetKmh")) SettingsStore.speedLimitOffsetKmh = root.getInt("speedLimitOffsetKmh").coerceIn(0, 40)
            if (root.has("valetPinCode")) {
                val pin = root.getString("valetPinCode").filter(Char::isDigit).take(6)
                if (pin.length in 4..6) SettingsStore.valetPinCode = pin
            }
            if (root.has("blackBoxEnabled")) SettingsStore.blackBoxEnabled = root.getBoolean("blackBoxEnabled")
            if (root.has("antiSleepEnabled")) SettingsStore.antiSleepEnabled = root.getBoolean("antiSleepEnabled")
            if (root.has("weatherIceAlertEnabled")) SettingsStore.weatherIceAlertEnabled = root.getBoolean("weatherIceAlertEnabled")

            if (root.has("appLanguage")) {
                val lang = root.getString("appLanguage")
                if (lang == "ru" || lang == "en") SettingsStore.appLanguage = lang
            }
            if (root.has("themeScheduleMode")) {
                runCatching { SettingsStore.themeScheduleMode = ThemeScheduleMode.valueOf(root.getString("themeScheduleMode")) }
            }
            if (root.has("manualDarkTheme")) SettingsStore.manualDarkTheme = root.getBoolean("manualDarkTheme")
            if (root.has("screenOrientationMode")) {
                runCatching { SettingsStore.screenOrientationMode = ScreenOrientationMode.valueOf(root.getString("screenOrientationMode")) }
            }
            if (root.has("autoStartOnBoot")) SettingsStore.autoStartOnBoot = root.getBoolean("autoStartOnBoot")
            if (root.has("keepScreenOnDriving")) SettingsStore.keepScreenOnDriving = root.getBoolean("keepScreenOnDriving")
            if (root.has("showShadeNotification")) SettingsStore.showShadeNotification = root.getBoolean("showShadeNotification")
            if (root.has("lockScreenGesturesEnabled")) SettingsStore.lockScreenGesturesEnabled = root.getBoolean("lockScreenGesturesEnabled")

            if (root.has("navAnchors")) {
                val anchorsArr = root.getJSONArray("navAnchors")
                SettingsStore.navAnchors.clear()
                for (i in 0 until anchorsArr.length()) {
                    val obj = anchorsArr.optJSONObject(i) ?: continue
                    val name = obj.optString("name").trim()
                    val lat = obj.optDouble("lat", Double.NaN)
                    val lon = obj.optDouble("lon", Double.NaN)
                    if (name.isNotEmpty() && !lat.isNaN() && !lon.isNaN()) {
                        SettingsStore.navAnchors.add(NavAnchorPoint(name, lat, lon))
                    }
                }
            }

            SettingsStore.resolveIsNight(context)
            SettingsStore.save(context)
            AppLog.i("BACKUP", "Профиль настроек успешно импортирован из файла")
            true
        }.getOrElse { e ->
            AppLog.e("BACKUP", "Ошибка импорта профиля", e)
            false
        }
    }
}
