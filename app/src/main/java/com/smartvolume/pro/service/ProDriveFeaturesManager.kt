package com.smartvolume.pro.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.session.MediaSessionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.smartvolume.pro.audio.MediaControlManager
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.DriverGeoNote
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.voice.VoiceSessionBridge
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

object ProDriveFeaturesManager {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()

    private var appContextRef: Context? = null

    fun attachContext(context: Context) {
        appContextRef = context.applicationContext
    }

    fun onDowngradedToFree() {
        releaseAudioEffects()
        stopInspectorRecording()
        SettingsStore.valetModeEnabled = false
        SettingsStore.currentTrackMarqueeText = ""
    }

    // --- 1. Адаптивный бас и тонкомпенсация (Dynamic Loudness / EQ) ---
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var equalizer: Equalizer? = null
    private var audioFxAttempted = false
    private var lastAppliedBoostMb = -1

    fun updateDynamicBass(speedKmh: Float) {
        if (!SettingsStore.isDynamicBassActive) {
            if (lastAppliedBoostMb > 0) {
                applyBassGainMb(0)
                lastAppliedBoostMb = 0
            }
            return
        }

        val targetGainMb = when {
            speedKmh >= 105f -> 400
            speedKmh >= 80f -> 250
            speedKmh >= 55f -> 120
            else -> 0
        }

        if (targetGainMb != lastAppliedBoostMb) {
            applyBassGainMb(targetGainMb)
            lastAppliedBoostMb = targetGainMb
        }
    }

    private fun applyBassGainMb(gainMb: Int) {
        if (!audioFxAttempted) {
            audioFxAttempted = true
            runCatching {
                equalizer = Equalizer(0, 0).apply { enabled = true }
            }.onFailure {
                runCatching {
                    loudnessEnhancer = LoudnessEnhancer(0).apply { enabled = true }
                }.onFailure { err ->
                    AppLog.w("PRO_EQ", "Аппаратный эквалайзер не поддерживается на этом ГУ: ${err.message}")
                }
            }
        }

        runCatching {
            equalizer?.let { eq ->
                val bands = eq.numberOfBands.toInt()
                for (b in 0 until bands) {
                    val centerFreqHz = eq.getCenterFreq(b.toShort()) / 1000
                    if (centerFreqHz in 40..150) {
                        val range = eq.bandLevelRange
                        val level = gainMb.coerceIn(range[0].toInt(), range[1].toInt()).toShort()
                        eq.setBandLevel(b.toShort(), level)
                    }
                }
                return
            }
            loudnessEnhancer?.setTargetGain(gainMb)
        }
    }

    fun releaseAudioEffects() {
        runCatching { equalizer?.release() }
        runCatching { loudnessEnhancer?.release() }
        equalizer = null
        loudnessEnhancer = null
        audioFxAttempted = false
        lastAppliedBoostMb = -1
    }

    // --- 2. Приглушение музыки под антирадары (Стрелка, HudSpeed, Mapcam) ---
    private var radarDucked = false
    private var savedRadarVolume = -1
    private val restoreRadarRunnable = Runnable {
        restoreAfterRadarAlert()
    }

    fun onRadarNotificationDetected(context: Context, packageName: String) {
        if (!SettingsStore.isRadarDuckingActive) return
        val radarPackages = listOf(
            "strelka", "hudspeed", "mapcam", "camdetector", "antiradar", "contra.cam"
        )
        if (radarPackages.none { packageName.contains(it, ignoreCase = true) }) return

        val appCtx = context.applicationContext
        val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        mainHandler.removeCallbacks(restoreRadarRunnable)

        if (!radarDucked) {
            val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (current > 2) {
                savedRadarVolume = current
                val ducked = (current * 0.5f).roundToInt().coerceAtLeast(1)
                runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, ducked, 0) }
                radarDucked = true
                AppLog.i("RADAR", "Приглушение звука под радар-детектор ($packageName)")
            }
        }
        mainHandler.postDelayed(restoreRadarRunnable, 3200L)
    }

    private fun restoreAfterRadarAlert() {
        val ctx = appContextRef ?: return
        if (radarDucked && savedRadarVolume >= 0) {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, savedRadarVolume, 0) }
        }
        radarDucked = false
        savedRadarVolume = -1
    }

    // --- 3. Бегущая строка текущего трека из MediaSession ---
    fun queryCurrentTrackMarquee(context: Context): String {
        if (!SettingsStore.isOverlayTrackMarqueeActive) return ""
        return runCatching {
            val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val controllers = msm.getActiveSessions(
                ComponentName(context, "com.smartvolume.pro.service.MediaNotificationListener")
            )
            val active = controllers.firstOrNull() ?: return ""
            val meta = active.metadata ?: return ""
            val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty().trim()
            val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty().trim()
            when {
                title.isNotBlank() && artist.isNotBlank() -> "♪ $artist — $title"
                title.isNotBlank() -> "♪ $title"
                else -> ""
            }
        }.getOrDefault("")
    }

    // --- 4. Голосовой «Лимитатор» (защита от штрафов +20 км/ч) ---
    private var lastLimiterAlertMs = 0L

    fun checkSpeedLimiter(speedKmh: Float) {
        if (!SettingsStore.isSpeedLimiterActive) return
        val limit = SettingsStore.speedLimitKmh
        if (limit <= 0) return

        val warnThreshold = limit + 18f
        val now = System.currentTimeMillis()
        if (speedKmh >= warnThreshold && (now - lastLimiterAlertMs) > 12_000L) {
            lastLimiterAlertMs = now
            playAlertTone(ToneGenerator.TONE_PROP_BEEP2, 350)
            AppLog.w("LIMITER", "Внимание! Скорость ${speedKmh.roundToInt()} км/ч (порог $limit + 20)")
        }
    }

    // --- 5. Контроль усталости на ночной трассе («Антисон») ---
    private var continuousHighwayDriveMs = 0L
    private var lastAntiSleepTickMs = 0L
    private var lastAntiSleepAlertMs = 0L

    fun updateAntiSleepMonitor(speedKmh: Float, isNight: Boolean) {
        val now = System.currentTimeMillis()
        if (!SettingsStore.isAntiSleepActive || !isNight) {
            continuousHighwayDriveMs = 0L
            lastAntiSleepTickMs = now
            return
        }

        val dt = if (lastAntiSleepTickMs > 0L) (now - lastAntiSleepTickMs).coerceIn(0L, 5_000L) else 0L
        lastAntiSleepTickMs = now

        if (speedKmh >= 70f) {
            continuousHighwayDriveMs += dt
            val twoHoursMs = 2L * 60L * 60L * 1000L
            if (continuousHighwayDriveMs >= twoHoursMs && (now - lastAntiSleepAlertMs) > 15 * 60_000L) {
                lastAntiSleepAlertMs = now
                playAlertTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 900)
                AppLog.w("ANTISLEEP", "Вы за рулём ночью более 2 часов без остановки! Сделайте паузу.")
            }
        } else if (speedKmh < 3f && dt > 0L) {
            continuousHighwayDriveMs = (continuousHighwayDriveMs - dt * 20).coerceAtLeast(0L)
        }
    }

    // --- 6. Режим «Автомойка / Сервис» (Valet Guard) ---
    private var valetAlertSent = false

    fun toggleValetMode(context: Context, enable: Boolean) {
        if (enable && !SettingsStore.isProActive) return
        SettingsStore.valetModeEnabled = enable
        valetAlertSent = false
        if (enable) {
            SettingsStore.valetAnchorLat = SettingsStore.lastLatitude
            SettingsStore.valetAnchorLon = SettingsStore.lastLongitude
            AppLog.w("VALET", "Режим «Автомойка / Сервис» ВКЛЮЧЁН (лимит громкости = 5, геозона 300 м)")
        } else {
            SettingsStore.valetAnchorLat = null
            SettingsStore.valetAnchorLon = null
            AppLog.i("VALET", "Режим «Автомойка / Сервис» ВЫКЛЮЧЕН")
        }
        SettingsStore.save(context)
    }

    fun checkValetGeofence(context: Context) {
        if (!SettingsStore.isValetModeActive || valetAlertSent) return
        val startLat = SettingsStore.valetAnchorLat ?: return
        val startLon = SettingsStore.valetAnchorLon ?: return
        val curLat = SettingsStore.lastLatitude ?: return
        val curLon = SettingsStore.lastLongitude ?: return

        val results = FloatArray(1)
        Location.distanceBetween(startLat, startLon, curLat, curLon, results)
        if (results[0] > 300f) {
            valetAlertSent = true
            val dist = results[0].roundToInt()
            AppLog.e("VALET", "ТРЕВОГА VALET GUARD: автомобиль отъехал на $dist м от точки сдачи!")
            sendValetAlertNotification(context, dist)
        }
    }

    private fun sendValetAlertNotification(context: Context, distanceMeters: Int) {
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val chId = "valet_guard_alerts"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                nm.createNotificationChannel(
                    NotificationChannel(chId, "Valet Guard Alerts", NotificationManager.IMPORTANCE_HIGH)
                )
            }
            val notif = NotificationCompat.Builder(context, chId)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("Valet Guard: выезд из зоны!")
                .setContentText("Автомобиль переместился на $distanceMeters м от точки сдачи.")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
            nm.notify(2099, notif)
        }
    }

    // --- 7. «Чёрный ящик» скорости и торможения (кольцевой буфер 15 мин) ---
    data class TelemetryPoint(
        val timeMs: Long,
        val speedKmh: Float,
        val lat: Double?,
        val lon: Double?,
        val decelKmhPerSec: Float
    )

    private val blackBoxLock = Any()
    private val blackBoxBuffer = ArrayDeque<TelemetryPoint>(2100)
    private var prevSampleSpeed = 0f
    private var prevSampleTimeMs = 0L
    private var lastAutoIncidentMs = 0L

    fun recordTelemetrySample(context: Context, speedKmh: Float) {
        if (!SettingsStore.isBlackBoxActive) return
        val now = System.currentTimeMillis()
        val dtSec = if (prevSampleTimeMs > 0L) ((now - prevSampleTimeMs) / 1000f).coerceAtLeast(0.1f) else 0.5f
        val decel = if (prevSampleTimeMs > 0L) (prevSampleSpeed - speedKmh) / dtSec else 0f

        prevSampleSpeed = speedKmh
        prevSampleTimeMs = now

        synchronized(blackBoxLock) {
            val cutoff = now - 15L * 60L * 1000L
            while (blackBoxBuffer.isNotEmpty() && blackBoxBuffer.first().timeMs < cutoff) {
                blackBoxBuffer.removeFirst()
            }
            blackBoxBuffer.addLast(
                TelemetryPoint(
                    timeMs = now,
                    speedKmh = speedKmh,
                    lat = SettingsStore.lastLatitude,
                    lon = SettingsStore.lastLongitude,
                    decelKmhPerSec = decel
                )
            )
        }

        if (speedKmh > 15f && decel >= 16f && (now - lastAutoIncidentMs) > 60_000L) {
            lastAutoIncidentMs = now
            exportBlackBoxIncident(
                context,
                reason = "Экстренное торможение (${decel.roundToInt()} км/ч/с)",
                shareImmediately = false
            )
        }
    }

    fun exportBlackBoxIncident(
        context: Context,
        reason: String = "Ручная фиксация",
        shareImmediately: Boolean = true
    ) {
        if (!SettingsStore.isBlackBoxActive) return
        val snapshot: List<TelemetryPoint> = synchronized(blackBoxLock) {
            blackBoxBuffer.toList()
        }
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        val fileFmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        val report = buildString {
            appendLine("=== SMART DRIVE SUITE: ЧЁРНЫЙ ЯЩИК ===")
            appendLine("Причина: $reason")
            appendLine("Время фиксации: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())}")
            appendLine("Точек в буфере (до 15 мин): ${snapshot.size}")
            val maxSpd = snapshot.maxOfOrNull { it.speedKmh } ?: 0f
            appendLine("Максимальная скорость на отрезке: ${maxSpd.roundToInt()} км/ч")
            appendLine("----------------------------------------")
            snapshot.takeLast(120).forEach { pt ->
                val coords = if (pt.lat != null && pt.lon != null) {
                    String.format(Locale.US, "%.5f,%.5f", pt.lat, pt.lon)
                } else {
                    "no-gps"
                }
                appendLine("${fmt.format(Date(pt.timeMs))} | ${pt.speedKmh.roundToInt()} км/ч | $coords")
            }
        }

        runCatching {
            val dir = File(context.filesDir, "blackbox_reports").apply { mkdirs() }
            val outFile = File(dir, "Incident_${fileFmt.format(Date())}.txt")
            outFile.writeText(report, Charsets.UTF_8)
            AppLog.i("BLACKBOX", "Записан трек инцидента (${snapshot.size} точек): ${outFile.name}")

            if (shareImmediately) {
                val uri = runCatching {
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
                }.getOrNull()
                val intent = Intent(Intent.ACTION_SEND).apply {
                    if (uri != null) {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    } else {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, report)
                    }
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(
                    Intent.createChooser(intent, "Отправить отчёт Чёрного ящика")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    // --- 8. Скрытый диктофон «Разговор с инспектором» ---
    private var mediaRecorder: MediaRecorder? = null

    fun startInspectorRecording(context: Context): Boolean {
        if (!SettingsStore.isInspectorRecorderActive) return false
        if (SettingsStore.isInspectorRecordingNow) return true
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            AppLog.w("RECORDER", "Нет разрешения на микрофон для записи")
            return false
        }

        return try {
            VoiceSessionBridge.setBusy(true)

            val dir = File(context.filesDir, "inspector_records").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val latStr = SettingsStore.lastLatitude?.let { String.format(Locale.US, "_%.4f", it) }.orEmpty()
            val lonStr = SettingsStore.lastLongitude?.let { String.format(Locale.US, "_%.4f", it) }.orEmpty()
            val outFile = File(dir, "REC_${stamp}${latStr}${lonStr}.m4a")

            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            rec.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(96000)
                setAudioSamplingRate(44100)
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = rec
            SettingsStore.isInspectorRecordingNow = true
            SettingsStore.lastInspectorRecordPath = outFile.absolutePath
            AppLog.i("RECORDER", "Скрытая запись начата: ${outFile.name}")
            true
        } catch (t: Throwable) {
            VoiceSessionBridge.setBusy(false)
            SettingsStore.isInspectorRecordingNow = false
            AppLog.e("RECORDER", "Не удалось запустить запись", t)
            false
        }
    }

    fun stopInspectorRecording() {
        if (!SettingsStore.isInspectorRecordingNow && mediaRecorder == null) return
        runCatching {
            mediaRecorder?.stop()
            mediaRecorder?.release()
        }
        mediaRecorder = null
        SettingsStore.isInspectorRecordingNow = false
        VoiceSessionBridge.setBusy(false)
        AppLog.i("RECORDER", "Запись остановлена и сохранена")
    }

    // --- 9. Голосовой запуск навигатора по личным «якорям» ---
    fun launchNavigationToAnchor(context: Context, queryName: String): Boolean {
        if (!SettingsStore.isProActive) return false
        val normalized = queryName.lowercase(Locale.ROOT).trim()

        if (normalized.contains("заправк") || normalized.contains("азс") || normalized.contains("fuel")) {
            val uri = Uri.parse("geo:0,0?q=${Uri.encode("АЗС")}")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching {
                context.startActivity(intent)
                AppLog.i("NAV", "Запуск поиска ближайшей АЗС в навигаторе")
                true
            }.getOrDefault(false)
        }

        val anchor = SettingsStore.navAnchors.firstOrNull {
            normalized.contains(it.name.lowercase(Locale.ROOT))
        } ?: return false

        val yandexUri = Uri.parse("yandexnavi://build_route_on_map?lat_to=${anchor.lat}&lon_to=${anchor.lon}")
        val yandexIntent = Intent(Intent.ACTION_VIEW, yandexUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(yandexIntent) }.isSuccess) {
            AppLog.i("NAV", "Маршрут «${anchor.name}» открыт в Яндекс Навигаторе")
            return true
        }

        val geoUri = Uri.parse("geo:${anchor.lat},${anchor.lon}?q=${anchor.lat},${anchor.lon}(${Uri.encode(anchor.name)})")
        val geoIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(geoIntent)
            AppLog.i("NAV", "Маршрут «${anchor.name}» открыт в навигаторе")
            true
        }.getOrDefault(false)
    }

    // --- 10. Голосовые гео-заметки водителя ---
    fun saveGeoNote(context: Context, noteText: String) {
        if (!SettingsStore.isProActive || noteText.isBlank()) return
        val stamp = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date())
        val note = DriverGeoNote(
            text = noteText.trim(),
            timestamp = stamp,
            lat = SettingsStore.lastLatitude,
            lon = SettingsStore.lastLongitude
        )
        SettingsStore.geoNotes.add(0, note)
        if (SettingsStore.geoNotes.size > 50) {
            SettingsStore.geoNotes.removeAt(SettingsStore.geoNotes.lastIndex)
        }
        SettingsStore.save(context)
        AppLog.i("NOTES", "Сохранена гео-заметка: «${note.text}»")
    }

    fun shareNotesToTelegram(context: Context) {
        if (SettingsStore.geoNotes.isEmpty()) return
        val text = buildString {
            appendLine("📍 Гео-заметки Smart Drive Suite:")
            SettingsStore.geoNotes.forEach { n ->
                val link = if (n.lat != null && n.lon != null) {
                    " https://maps.google.com/?q=${n.lat},${n.lon}"
                } else {
                    ""
                }
                appendLine("• [${n.timestamp}] ${n.text}$link")
            }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(
            Intent.createChooser(intent, "Отправить заметки")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    // --- 11. «Карусель плееров» (Радио ↔ Музыка) ---
    private var radioActiveState = false

    fun switchPlayerCarousel(context: Context, targetRadio: Boolean? = null) {
        if (!SettingsStore.isPlayerCarouselActive) return
        val goRadio = targetRadio ?: !radioActiveState
        radioActiveState = goRadio

        if (goRadio) {
            MediaControlManager.pause(context)
            runCatching {
                context.sendBroadcast(Intent("com.syu.ms.action.RADIO_ON"))
                val radioLaunch = context.packageManager.getLaunchIntentForPackage("com.syu.radio")
                    ?: context.packageManager.getLaunchIntentForPackage("com.tw.radio")
                if (radioLaunch != null) {
                    radioLaunch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(radioLaunch)
                }
            }
            AppLog.i("CAROUSEL", "Переключение источника: FM-Радио")
        } else {
            runCatching {
                context.sendBroadcast(Intent("com.syu.ms.action.RADIO_OFF"))
            }
            MediaControlManager.play(context)
            AppLog.i("CAROUSEL", "Переключение источника: Android-плеер")
        }
    }

    // --- 12. Авто-доктор магнитолы (Watchdog после сна) ---
    private var lastWatchdogCheckMs = SystemClock.elapsedRealtime()

    fun checkHeadUnitWakeup(context: Context, onRestartGps: () -> Unit) {
        if (!SettingsStore.isHeadUnitWatchdogActive) return
        val nowElapsed = SystemClock.elapsedRealtime()
        val gap = nowElapsed - lastWatchdogCheckMs
        lastWatchdogCheckMs = nowElapsed

        if (gap > 15_000L && HardwareInfo.isHeadUnit()) {
            AppLog.i("WATCHDOG", "Выход магнитолы из сна (${gap / 1000} сек) — проверка датчиков и плеера")
            onRestartGps()
            if (!MediaControlManager.isAnyMusicPlaying(context)) {
                mainHandler.postDelayed({ MediaControlManager.play(context) }, 1200L)
            }
        }
    }

    // --- 13. Погодный контроль давления в шинах и гололёда ---
    private var lastWeatherCheckMs = 0L
    private var previousOutdoorTempC: Double? = null

    fun checkWeatherAndIceRisk(lat: Double?, lon: Double?) {
        if (!SettingsStore.isWeatherIceAlertActive || lat == null || lon == null) return
        val now = System.currentTimeMillis()
        if ((now - lastWeatherCheckMs) < 3L * 60L * 60L * 1000L) return
        lastWeatherCheckMs = now

        ioExecutor.execute {
            runCatching {
                val url = URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current_weather=true")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 6000
                    readTimeout = 6000
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                val temp = JSONObject(body)
                    .optJSONObject("current_weather")
                    ?.optDouble("temperature", Double.NaN) ?: Double.NaN
                if (!temp.isNaN()) {
                    val prev = previousOutdoorTempC
                    previousOutdoorTempC = temp
                    val sharpDrop = prev != null && (prev - temp) >= 10.0
                    if (temp <= 2.0 || sharpDrop) {
                        SettingsStore.weatherWarningText = AppStrings.tr(
                            "Погода ${temp.roundToInt()}°C: риск гололёда, проверьте давление в шинах",
                            "Weather ${temp.roundToInt()}°C: ice risk, check tire pressure"
                        )
                        AppLog.w("WEATHER", SettingsStore.weatherWarningText)
                    } else {
                        SettingsStore.weatherWarningText = "${temp.roundToInt()}°C"
                    }
                }
            }
        }
    }

    private fun playAlertTone(toneType: Int, durationMs: Int) {
        runCatching {
            val tg = ToneGenerator(AudioManager.STREAM_ALARM, 85)
            tg.startTone(toneType, durationMs)
            mainHandler.postDelayed({ runCatching { tg.release() } }, durationMs + 150L)
        }
    }
}
