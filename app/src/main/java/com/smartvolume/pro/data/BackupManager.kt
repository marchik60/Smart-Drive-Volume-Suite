package com.smartvolume.pro.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BackupManager {

    fun buildBackupJson(): String {
        val root = JSONObject()
        root.put("app", "SmartDriveSuite")
        root.put("version", "2.0")
        root.put("exportedAt", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))

        val audio = JSONObject().apply {
            put("isEnabled", SettingsStore.isEnabled)
            put("baseVolume", SettingsStore.baseVolume)
            put("activePreset", SettingsStore.activePreset.name)
            put("speedStep1", SettingsStore.speedStep1)
            put("boostStep1", SettingsStore.boostStep1)
            put("speedStep2", SettingsStore.speedStep2)
            put("boostStep2", SettingsStore.boostStep2)
            put("speedStep3", SettingsStore.speedStep3)
            put("boostStep3", SettingsStore.boostStep3)
            put("smoothingSeconds", SettingsStore.smoothingSeconds)
            put("speedCalibrationPercent", SettingsStore.speedCalibrationPercent)
            put("speedSourceMode", SettingsStore.speedSourceMode.name)
            put("safeStartEnabled", SettingsStore.safeStartEnabled)
            put("safeStartVolume", SettingsStore.safeStartVolume)
            put("trafficLightMuteEnabled", SettingsStore.trafficLightMuteEnabled)
            put("dynamicBassEnabled", SettingsStore.dynamicBassEnabled)
            put("radarDuckingEnabled", SettingsStore.radarDuckingEnabled)
        }
        root.put("audio", audio)

        val voice = JSONObject().apply {
            put("voiceAssistantEnabled", SettingsStore.voiceAssistantEnabled)
            put("voiceLanguage", SettingsStore.voiceLanguage.name)
            put("wakeWord", SettingsStore.wakeWord)
            put("onlineAssistantEnabled", SettingsStore.onlineAssistantEnabled)
            put("playerCarouselEnabled", SettingsStore.playerCarouselEnabled)
        }
        root.put("voice", voice)

        val overlay = JSONObject().apply {
            put("overlayEnabled", SettingsStore.overlayEnabled)
            put("overlayOrientation", SettingsStore.overlayOrientation.name)
            put("overlayScale", SettingsStore.overlayScale.toDouble())
            put("overlayAlpha", SettingsStore.overlayAlpha.toDouble())
            put("overlaySwipesEnabled", SettingsStore.overlaySwipesEnabled)
            put("overlayPinned", SettingsStore.overlayPinned)
            put("overlaySnapAnchor", SettingsStore.overlaySnapAnchor?.name ?: "")
            put("overlayX", SettingsStore.overlayX)
            put("overlayY", SettingsStore.overlayY)
            put("overlayTrackMarqueeEnabled", SettingsStore.overlayTrackMarqueeEnabled)
        }
        root.put("overlay", overlay)

        val car = JSONObject().apply {
            put("autoParkingSaveEnabled", SettingsStore.autoParkingSaveEnabled)
            put("autoHotspotOnBt", SettingsStore.autoHotspotOnBt)
            put("autoHotspotOnSpeed20", SettingsStore.autoHotspotOnSpeed20)
            put("splitAudioRoutingEnabled", SettingsStore.splitAudioRoutingEnabled)
            put("carBluetoothName", SettingsStore.carBluetoothName)
            put("targetCarBtAddress", SettingsStore.targetCarBtAddress)
            put("headUnitWatchdogEnabled", SettingsStore.headUnitWatchdogEnabled)
        }
        root.put("car", car)

        val safety = JSONObject().apply {
            put("speedLimiterEnabled", SettingsStore.speedLimiterEnabled)
            put("speedLimitKmh", SettingsStore.speedLimitKmh)
            put("blackBoxEnabled", SettingsStore.blackBoxEnabled)
            put("antiSleepEnabled", SettingsStore.antiSleepEnabled)
            put("weatherIceAlertEnabled", SettingsStore.weatherIceAlertEnabled)
            put("valetPinCode", SettingsStore.valetPinCode)
        }
        root.put("safety", safety)

        val system = JSONObject().apply {
            put("appLanguage", SettingsStore.appLanguage.name)
            put("themeScheduleMode", SettingsStore.themeScheduleMode.name)
            put("manualDarkTheme", SettingsStore.manualDarkTheme)
            put("screenOrientationMode", SettingsStore.screenOrientationMode.name)
            put("autoStartOnBoot", SettingsStore.autoStartOnBoot)
        }
        root.put("system", system)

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
        root.put("navAnchors", anchorsArr)

        return root.toString(2)
    }

    fun exportAndShareBackup(context: Context, preferTelegram: Boolean = false) {
        try {
            val json = buildBackupJson()
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val file = File(exportDir, "SmartDriveSuite_Backup_$stamp.json")
            file.writeText(json, Charsets.UTF_8)

            val uri: Uri? = runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }.getOrNull()

            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                if (uri != null) {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } else {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, json)
                }
                putExtra(Intent.EXTRA_SUBJECT, "Smart Drive Suite v2.0 Backup")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            if (preferTelegram) {
                val tgPackages = listOf(
                    "org.telegram.messenger",
                    "org.telegram.messenger.web",
                    "org.thunderdog.challegram"
                )
                val installedTg = tgPackages.firstOrNull { pkg ->
                    runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
                }
                if (installedTg != null) {
                    sendIntent.setPackage(installedTg)
                    context.startActivity(sendIntent)
                    AppLog.i("BACKUP", "Резервная копия отправлена в Telegram (${file.name})")
                    return
                }
            }

            val chooser = Intent.createChooser(
                sendIntent,
                AppStrings.tr("Сохранить / отправить профиль настроек", "Share Settings Backup")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            AppLog.i("BACKUP", "Экспортирован профиль настроек: ${file.name}")
        } catch (t: Throwable) {
            AppLog.e("BACKUP", "Ошибка экспорта настроек", t)
        }
    }

    fun importBackupFromUri(context: Context, uri: Uri): Boolean {
        return try {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            }.orEmpty()
            importBackupJson(context, raw)
        } catch (t: Throwable) {
            AppLog.e("BACKUP", "Не удалось прочитать файл настроек", t)
            false
        }
    }

    fun importBackupJson(context: Context, jsonStr: String): Boolean {
        return try {
            if (jsonStr.isBlank()) return false
            val root = JSONObject(jsonStr)
            if (root.optString("app") != "SmartDriveSuite") return false

            root.optJSONObject("audio")?.let { a ->
                SettingsStore.isEnabled = a.optBoolean("isEnabled", SettingsStore.isEnabled)
                SettingsStore.baseVolume = a.optInt("baseVolume", SettingsStore.baseVolume)
                runCatching { SettingsStore.activePreset = PresetMode.valueOf(a.optString("activePreset")) }
                SettingsStore.speedStep1 = a.optInt("speedStep1", SettingsStore.speedStep1)
                SettingsStore.boostStep1 = a.optInt("boostStep1", SettingsStore.boostStep1)
                SettingsStore.speedStep2 = a.optInt("speedStep2", SettingsStore.speedStep2)
                SettingsStore.boostStep2 = a.optInt("boostStep2", SettingsStore.boostStep2)
                SettingsStore.speedStep3 = a.optInt("speedStep3", SettingsStore.speedStep3)
                SettingsStore.boostStep3 = a.optInt("boostStep3", SettingsStore.boostStep3)
                SettingsStore.smoothingSeconds = a.optInt("smoothingSeconds", SettingsStore.smoothingSeconds)
                SettingsStore.speedCalibrationPercent = a.optInt("speedCalibrationPercent", SettingsStore.speedCalibrationPercent)
                runCatching { SettingsStore.speedSourceMode = SpeedSourceMode.valueOf(a.optString("speedSourceMode")) }
                SettingsStore.safeStartEnabled = a.optBoolean("safeStartEnabled", SettingsStore.safeStartEnabled)
                SettingsStore.safeStartVolume = a.optInt("safeStartVolume", SettingsStore.safeStartVolume)
                SettingsStore.trafficLightMuteEnabled = a.optBoolean("trafficLightMuteEnabled", SettingsStore.trafficLightMuteEnabled)
                SettingsStore.dynamicBassEnabled = a.optBoolean("dynamicBassEnabled", SettingsStore.dynamicBassEnabled)
                SettingsStore.radarDuckingEnabled = a.optBoolean("radarDuckingEnabled", SettingsStore.radarDuckingEnabled)
            }

            root.optJSONObject("voice")?.let { v ->
                SettingsStore.voiceAssistantEnabled = v.optBoolean("voiceAssistantEnabled", SettingsStore.voiceAssistantEnabled)
                runCatching { SettingsStore.voiceLanguage = VoiceLanguage.valueOf(v.optString("voiceLanguage")) }
                SettingsStore.wakeWord = v.optString("wakeWord", SettingsStore.wakeWord).ifBlank { "марчик" }
                SettingsStore.onlineAssistantEnabled = v.optBoolean("onlineAssistantEnabled", SettingsStore.onlineAssistantEnabled)
                SettingsStore.playerCarouselEnabled = v.optBoolean("playerCarouselEnabled", SettingsStore.playerCarouselEnabled)
            }

            root.optJSONObject("overlay")?.let { o ->
                SettingsStore.overlayEnabled = o.optBoolean("overlayEnabled", SettingsStore.overlayEnabled)
                runCatching { SettingsStore.overlayOrientation = OverlayOrientation.valueOf(o.optString("overlayOrientation")) }
                SettingsStore.overlayScale = o.optDouble("overlayScale", SettingsStore.overlayScale.toDouble()).toFloat()
                SettingsStore.overlayAlpha = o.optDouble("overlayAlpha", SettingsStore.overlayAlpha.toDouble()).toFloat()
                SettingsStore.overlaySwipesEnabled = o.optBoolean("overlaySwipesEnabled", SettingsStore.overlaySwipesEnabled)
                SettingsStore.overlayPinned = o.optBoolean("overlayPinned", SettingsStore.overlayPinned)
                val anchorStr = o.optString("overlaySnapAnchor", "")
                SettingsStore.overlaySnapAnchor = if (anchorStr.isBlank()) null else runCatching { SnapAnchor.valueOf(anchorStr) }.getOrNull()
                SettingsStore.overlayX = o.optInt("overlayX", SettingsStore.overlayX)
                SettingsStore.overlayY = o.optInt("overlayY", SettingsStore.overlayY)
                SettingsStore.overlayTrackMarqueeEnabled = o.optBoolean("overlayTrackMarqueeEnabled", SettingsStore.overlayTrackMarqueeEnabled)
            }

            root.optJSONObject("car")?.let { c ->
                SettingsStore.autoParkingSaveEnabled = c.optBoolean("autoParkingSaveEnabled", SettingsStore.autoParkingSaveEnabled)
                SettingsStore.autoHotspotOnBt = c.optBoolean("autoHotspotOnBt", SettingsStore.autoHotspotOnBt)
                SettingsStore.autoHotspotOnSpeed20 = c.optBoolean("autoHotspotOnSpeed20", SettingsStore.autoHotspotOnSpeed20)
                SettingsStore.splitAudioRoutingEnabled = c.optBoolean("splitAudioRoutingEnabled", SettingsStore.splitAudioRoutingEnabled)
                SettingsStore.carBluetoothName = c.optString("carBluetoothName", SettingsStore.carBluetoothName)
                SettingsStore.targetCarBtAddress = c.optString("targetCarBtAddress", SettingsStore.targetCarBtAddress)
                SettingsStore.headUnitWatchdogEnabled = c.optBoolean("headUnitWatchdogEnabled", SettingsStore.headUnitWatchdogEnabled)
            }

            root.optJSONObject("safety")?.let { s ->
                SettingsStore.speedLimiterEnabled = s.optBoolean("speedLimiterEnabled", SettingsStore.speedLimiterEnabled)
                SettingsStore.speedLimitKmh = s.optInt("speedLimitKmh", SettingsStore.speedLimitKmh)
                SettingsStore.blackBoxEnabled = s.optBoolean("blackBoxEnabled", SettingsStore.blackBoxEnabled)
                SettingsStore.antiSleepEnabled = s.optBoolean("antiSleepEnabled", SettingsStore.antiSleepEnabled)
                SettingsStore.weatherIceAlertEnabled = s.optBoolean("weatherIceAlertEnabled", SettingsStore.weatherIceAlertEnabled)
                SettingsStore.valetPinCode = s.optString("valetPinCode", SettingsStore.valetPinCode).ifBlank { "1234" }
            }

            root.optJSONObject("system")?.let { sys ->
                runCatching { SettingsStore.appLanguage = AppLanguage.valueOf(sys.optString("appLanguage")) }
                runCatching { SettingsStore.themeScheduleMode = ThemeScheduleMode.valueOf(sys.optString("themeScheduleMode")) }
                SettingsStore.manualDarkTheme = sys.optBoolean("manualDarkTheme", SettingsStore.manualDarkTheme)
                runCatching { SettingsStore.screenOrientationMode = ScreenOrientationMode.valueOf(sys.optString("screenOrientationMode")) }
                SettingsStore.autoStartOnBoot = sys.optBoolean("autoStartOnBoot", SettingsStore.autoStartOnBoot)
            }

            root.optJSONArray("navAnchors")?.let { arr ->
                SettingsStore.navAnchors.clear()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val name = item.optString("name").trim()
                    val lat = item.optDouble("lat", Double.NaN)
                    val lon = item.optDouble("lon", Double.NaN)
                    if (name.isNotBlank() && !lat.isNaN() && !lon.isNaN()) {
                        SettingsStore.navAnchors.add(NavAnchorPoint(name, lat, lon))
                    }
                }
            }

            SettingsStore.save(context)
            AppLog.i("BACKUP", "Профиль настроек успешно восстановлен из файла")
            true
        } catch (t: Throwable) {
            AppLog.e("BACKUP", "Ошибка импорта JSON профиля", t)
            false
        }
    }
}
