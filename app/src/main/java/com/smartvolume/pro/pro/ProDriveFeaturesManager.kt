package com.smartvolume.pro.pro

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.core.content.FileProvider
import com.smartvolume.pro.audio.MediaControlManager
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.GeoNoteItem
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.service.MediaNotificationListener
import com.smartvolume.pro.service.SmartDriveService
import com.smartvolume.pro.voice.VoiceSessionBridge
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class InspectorRecordItem(
    val file: File,
    val displayDateTime: String,
    val sizeKb: Long
)

data class CarouselAppCandidate(
    val packageName: String,
    val label: String,
    val isRadio: Boolean
)

object ProDriveFeaturesManager {

    private var tts: TextToSpeech? = null
    private var ttsReady: Boolean = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ttsSafetyRunnable = Runnable {
        VoiceSessionBridge.setSpeaking(false)
    }

    private var audioRecorder: MediaRecorder? = null
    private var mediaPlayer: MediaPlayer? = null

    @Volatile
    private var lastAlertSignature: String = ""

    @Volatile
    private var lastAlertElapsedMs: Long = 0L

    @Volatile
    private var lastSpeedLimitAlertMs: Long = 0L

    @Volatile
    private var isSpeedLimitAlertActive: Boolean = false

    @Volatile
    private var duckedStepsApplied: Int = 0

    @Volatile
    private var duckRestoreToken: Int = 0

    @Volatile
    private var isWeatherFetching: Boolean = false

    @Volatile
    private var lastWeatherFetchMs: Long = 0L

    @Volatile
    private var onIncomingMessagePromptSpokenListener: ((Long) -> Unit)? = null

    fun setIncomingMessagePromptSpokenListener(listener: ((Long) -> Unit)?) {
        onIncomingMessagePromptSpokenListener = listener
    }

    fun initTts(context: Context) {
        if (tts != null) return
        val appCtx = context.applicationContext
        val onInit = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = tts?.setLanguage(Locale("ru", "RU"))
                ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
                if (!ttsReady) {
                    val fallbackRes = tts?.setLanguage(Locale.getDefault())
                    ttsReady = fallbackRes != TextToSpeech.LANG_MISSING_DATA && fallbackRes != TextToSpeech.LANG_NOT_SUPPORTED
                    AppLog.w("PRO", "Язык ru-RU не найден, использован системный язык TTS (ready=$ttsReady)")
                }
                tts?.setSpeechRate(1.04f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        VoiceSessionBridge.setSpeaking(true)
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.removeCallbacks(ttsSafetyRunnable)
                        VoiceSessionBridge.setSpeaking(false)
                        if (utteranceId?.startsWith("msg_") == true || utteranceId?.startsWith("alert_") == true) {
                            restoreVolumeAfterDuck(appCtx)
                        }
                        if (utteranceId?.startsWith("msg_dialog_") == true) {
                            onIncomingMessagePromptSpokenListener?.invoke(350L)
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.removeCallbacks(ttsSafetyRunnable)
                        VoiceSessionBridge.setSpeaking(false)
                        if (utteranceId?.startsWith("msg_") == true || utteranceId?.startsWith("alert_") == true) {
                            restoreVolumeAfterDuck(appCtx)
                        }
                    }
                })
                AppLog.i("PRO", "Голосовой движок TTS готов (ru=$ttsReady)")
            } else {
                AppLog.w("PRO", "Ошибка инициализации TTS: $status")
            }
        }
        tts = runCatching {
            TextToSpeech(appCtx, onInit, "com.google.android.tts")
        }.getOrElse {
            TextToSpeech(appCtx, onInit)
        }
    }

    fun shutdown() {
        stopInspectorRecording()
        stopInspectorPlayback()
        mainHandler.removeCallbacks(ttsSafetyRunnable)
        VoiceSessionBridge.setSpeaking(false)
        VoiceSessionBridge.setBusy(false)
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        ttsReady = false
    }

    fun speakText(
        context: Context,
        text: String,
        forceSpeak: Boolean = false,
        utteranceId: String = "sv_${System.currentTimeMillis()}"
    ) {
        if (!forceSpeak && !SettingsStore.voiceTtsFeedback) return
        if (tts == null) initTts(context)
        if (ttsReady) {
            VoiceSessionBridge.setSpeaking(true)
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            mainHandler.removeCallbacks(ttsSafetyRunnable)
            mainHandler.postDelayed(ttsSafetyRunnable, 9500L)
        }
    }

    fun speakNotificationSample(context: Context, sampleText: String) {
        duckVolumeForAnnouncement(context)
        speakText(
            context = context,
            text = sampleText,
            forceSpeak = true,
            utteranceId = "msg_sample_${System.currentTimeMillis()}"
        )
    }

    fun onMessengerNotificationDetected(
        context: Context,
        packageName: String,
        sender: String,
        messageText: String
    ) {
        if (!SettingsStore.isProActive || !SettingsStore.messengerTtsEnabled) return
        if (SettingsStore.isInspectorRecordingNow) return

        val allowed = SettingsStore.voiceNotificationPackages
        if (allowed.isNotEmpty() && !allowed.any { packageName.contains(it, ignoreCase = true) }) {
            return
        }

        val cleanSender = sanitizeSpeechText(sender, maxLen = 60)
        val cleanBody = sanitizeSpeechText(messageText, maxLen = 140)
        if (cleanSender.isBlank() && cleanBody.isBlank()) return

        val nowElapsed = SystemClock.elapsedRealtime()
        val signature = "$packageName|$cleanSender|$cleanBody"
        if (signature == lastAlertSignature && (nowElapsed - lastAlertElapsedMs) < 10_000L) {
            return
        }
        if ((nowElapsed - lastAlertElapsedMs) < 2_500L) {
            return
        }

        lastAlertSignature = signature
        lastAlertElapsedMs = nowElapsed
        SettingsStore.messengerTtsLastAlertMs = System.currentTimeMillis()

        val messengerName = resolveMessengerSpeechName(packageName)
        val readBody = SettingsStore.messengerTtsReadText || SettingsStore.voiceNotificationsReadMode == 0
        val canReply = MediaNotificationListener.lastMessengerSession?.canReplyDirectly == true

        val phrase = if (readBody && cleanBody.isNotBlank()) {
            val base = if (cleanSender.isNotBlank()) {
                AppStrings.tr(
                    "Новое сообщение в $messengerName от $cleanSender. Текст: $cleanBody",
                    "New message in $messengerName from $cleanSender. Text: $cleanBody"
                )
            } else {
                AppStrings.tr(
                    "Новое сообщение в $messengerName. Текст: $cleanBody",
                    "New message in $messengerName. Text: $cleanBody"
                )
            }
            if (canReply && SettingsStore.voiceAssistantEnabled) {
                base + AppStrings.tr(". Скажите «ответь», чтобы ответить.", ". Say \"reply\" to respond.")
            } else {
                base
            }
        } else {
            val base = if (cleanSender.isNotBlank()) {
                AppStrings.tr(
                    "Новое сообщение в $messengerName от $cleanSender",
                    "New message in $messengerName from $cleanSender"
                )
            } else {
                AppStrings.tr(
                    "Новое сообщение в $messengerName",
                    "New message in $messengerName"
                )
            }
            if (SettingsStore.voiceAssistantEnabled) {
                if (canReply) {
                    base + AppStrings.tr(". Скажите «прочитай» или «ответь».", ". Say \"read\" or \"reply\".")
                } else {
                    base + AppStrings.tr(". Скажите «прочитай».", ". Say \"read\".")
                }
            } else {
                base
            }
        }

        AppLog.i("PRO-MSG", "Озвучивание уведомления: $phrase")
        duckVolumeForAnnouncement(context)
        speakText(
            context = context,
            text = phrase,
            forceSpeak = true,
            utteranceId = "msg_dialog_${System.currentTimeMillis()}"
        )
    }

    fun readLastMessengerMessage(context: Context, askToReplyAfter: Boolean = true): Boolean {
        val session = MediaNotificationListener.lastMessengerSession
        if (session == null) {
            duckVolumeForAnnouncement(context)
            speakText(
                context = context,
                text = AppStrings.tr("Нет новых сообщений в мессенджерах.", "No recent messenger messages."),
                forceSpeak = true,
                utteranceId = "msg_empty_${System.currentTimeMillis()}"
            )
            return false
        }

        val messengerName = resolveMessengerSpeechName(session.packageName)
        val cleanSender = sanitizeSpeechText(session.sender, maxLen = 60)
        val cleanBody = sanitizeSpeechText(session.messageText, maxLen = 220)

        val phrase = buildString {
            if (cleanSender.isNotBlank()) {
                append(AppStrings.tr("Сообщение в $messengerName от $cleanSender: ", "Message in $messengerName from $cleanSender: "))
            } else {
                append(AppStrings.tr("Сообщение в $messengerName: ", "Message in $messengerName: "))
            }
            append(cleanBody.ifBlank { AppStrings.tr("медиафайл или вложение.", "media or attachment.") })
            if (askToReplyAfter && session.canReplyDirectly) {
                append(AppStrings.tr(" Ответить?", " Would you like to reply?"))
            }
        }

        duckVolumeForAnnouncement(context)
        speakText(
            context = context,
            text = phrase,
            forceSpeak = true,
            utteranceId = if (askToReplyAfter && session.canReplyDirectly) {
                "msg_dialog_${System.currentTimeMillis()}"
            } else {
                "msg_read_${System.currentTimeMillis()}"
            }
        )
        return true
    }

    private fun duckVolumeForAnnouncement(context: Context) {
        if (SettingsStore.isMuted) return
        if (duckedStepsApplied > 0) return
        val current = VolumeController.readCurrentSystemVolume(context)
        if (current <= 3) return
        val duckTarget = (current * 0.25f).roundToInt().coerceAtLeast(2)
        val drop = (current - duckTarget).coerceAtLeast(1)
        if (drop > 0) {
            duckedStepsApplied = drop
            VolumeController.stepVolume(context, -drop, showUi = false)
            val token = ++duckRestoreToken
            mainHandler.postDelayed({
                if (duckRestoreToken == token && duckedStepsApplied > 0) {
                    restoreVolumeAfterDuck(context)
                }
            }, 9500L)
        }
    }

    private fun restoreVolumeAfterDuck(context: Context) {
        val stepsToRestore = duckedStepsApplied
        duckedStepsApplied = 0
        if (stepsToRestore > 0 && !SettingsStore.isMuted) {
            VolumeController.stepVolume(context, stepsToRestore, showUi = false)
        }
    }

    private fun resolveMessengerSpeechName(packageName: String): String {
        val pkg = packageName.lowercase(Locale.US)
        return when {
            pkg.contains("telegram") || pkg.contains("challegram") || pkg.contains("ayugram") || pkg.contains("kgram") ->
                AppStrings.tr("Телеграм", "Telegram")
            pkg.contains("whatsapp") ->
                AppStrings.tr("Ватсап", "WhatsApp")
            pkg.contains("vkontakte") ->
                AppStrings.tr("ВКонтакте", "VK")
            pkg.contains("viber") ->
                AppStrings.tr("Вайбер", "Viber")
            pkg.contains("oneme") ->
                "MAX"
            pkg.contains("bluetooth") || pkg.contains("syu.bt") ->
                AppStrings.tr("телефоне по Блютуз", "Bluetooth phone")
            else ->
                AppStrings.tr("мессенджере", "messenger")
        }
    }

    private fun sanitizeSpeechText(raw: String, maxLen: Int): String {
        val noUrls = raw.replace(Regex("https?://\\S+"), AppStrings.tr("ссылка", "link"))
        val cleaned = noUrls
            .replace(Regex("[\\r\\n\\t]+"), " ")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
        return if (cleaned.length <= maxLen) cleaned else cleaned.take(maxLen).trimEnd() + "..."
    }

    fun resetSpeedLimiterAlertState() {
        isSpeedLimitAlertActive = false
        lastSpeedLimitAlertMs = 0L
    }

    fun onSpeedUpdated(context: Context, speedKmh: Int) {
        val now = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()

        // 1. Голосовой лимитатор скорости (срабатывает при достижении лимит + допустимый порог)
        if (SettingsStore.isProActive && SettingsStore.speedLimiterEnabled) {
            val baseLimit = SettingsStore.speedLimitKmh.coerceIn(20, 180)
            val offset = SettingsStore.speedLimitOffsetKmh.coerceIn(0, 40)
            val warnLimit = baseLimit + offset

            if (speedKmh >= warnLimit) {
                val shouldAnnounce = !isSpeedLimitAlertActive || (nowElapsed - lastSpeedLimitAlertMs) >= 15_000L
                if (shouldAnnounce && !VoiceSessionBridge.isSpeaking && !SettingsStore.isInspectorRecordingNow) {
                    isSpeedLimitAlertActive = true
                    lastSpeedLimitAlertMs = nowElapsed
                    AppLog.w(
                        "PRO-LIMIT",
                        "Превышение порога лимитатора: $speedKmh км/ч (порог $warnLimit = $baseLimit + $offset)"
                    )
                    duckVolumeForAnnouncement(context)
                    val alertPhrase = if (offset > 0) {
                        AppStrings.tr(
                            "Внимание! Превышение скорости: $speedKmh километров в час при лимите $baseLimit.",
                            "Attention! Speed limit exceeded: $speedKmh kilometers per hour, limit is $baseLimit."
                        )
                    } else {
                        AppStrings.tr(
                            "Внимание! Скорость $speedKmh километров в час. Сбавьте скорость.",
                            "Attention! Speed is $speedKmh kilometers per hour. Slow down."
                        )
                    }
                    speakText(
                        context = context,
                        text = alertPhrase,
                        forceSpeak = true,
                        utteranceId = "alert_speed_${System.currentTimeMillis()}"
                    )
                }
            } else if (speedKmh <= (warnLimit - 3).coerceAtLeast(0)) {
                isSpeedLimitAlertActive = false
            }
        } else {
            isSpeedLimitAlertActive = false
        }

        // 2. Детектор длительной парковки
        if (!SettingsStore.isProActive || !SettingsStore.parkingGuardEnabled) {
            SettingsStore.parkingGuardLastMoveMs = now
            SettingsStore.parkingGuardAlertSent = false
            return
        }

        if (speedKmh >= 4) {
            SettingsStore.parkingGuardLastMoveMs = now
            SettingsStore.parkingGuardAlertSent = false
            return
        }

        if (SettingsStore.parkingGuardLastMoveMs == 0L) {
            SettingsStore.parkingGuardLastMoveMs = now
            return
        }

        val idleMs = now - SettingsStore.parkingGuardLastMoveMs
        if (idleMs >= 45_000L && !SettingsStore.parkingGuardAlertSent) {
            SettingsStore.parkingGuardAlertSent = true
            AppLog.w("PRO-GUARD", "Обнаружена длительная стоянка (45+ сек) при включённом Детекторе парковки")
            duckVolumeForAnnouncement(context)
            speakText(
                context,
                AppStrings.tr(
                    "Внимание! Машина стоит на месте. Проверьте ручной тормоз и выключение фар.",
                    "Attention! Vehicle is stationary. Check handbrake and headlights."
                ),
                forceSpeak = true,
                utteranceId = "alert_park_${System.currentTimeMillis()}"
            )
        }
    }

    fun pollVoltmeter(@Suppress("UNUSED_PARAMETER") context: Context) {
        // Мониторинг вольтажа отключён в текущей версии интерфейса
    }

    fun triggerEmergencyDashcamRecord(context: Context, reason: String) {
        if (!SettingsStore.isProActive) {
            AppLog.w("PRO-CAM", "Попытка запуска Инспектора без активного PRO-статуса")
            return
        }
        AppLog.w("PRO-CAM", "Экстренный запуск фиксации инспектора: $reason")
        duckVolumeForAnnouncement(context)
        speakText(
            context,
            AppStrings.tr(
                "Включаю экстренную запись инспектора.",
                "Starting emergency inspector recording."
            ),
            forceSpeak = true,
            utteranceId = "alert_rec_${System.currentTimeMillis()}"
        )
        val intent = Intent(context, SmartDriveService::class.java).apply {
            action = SmartDriveService.ACTION_START_INSPECTOR_RECORD
            putExtra("reason", reason)
        }
        runCatching { context.startService(intent) }
    }

    // =========================================================================
    // ДИКТОФОН «РАЗГОВОР С ИНСПЕКТОРОМ» + УПРАВЛЕНИЕ ФАЙЛАМИ ЗАПИСЕЙ
    // =========================================================================

    private fun getRecordsDir(context: Context): File {
        val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)
            ?: File(context.filesDir, "music")
        return File(baseDir, "Records").apply { mkdirs() }
    }

    fun feedInspectorPcmChunk(pcmBytes: ByteArray, bytesRead: Int) {
        // Аудио пишется напрямую через MediaRecorder; метод оставлен для совместимости с PCM-потоком Vosk
    }

    fun startInspectorRecording(context: Context) {
        if (!SettingsStore.isProActive || SettingsStore.isInspectorRecordingNow) return

        VoiceSessionBridge.setBusy(true)

        runCatching {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outFile = File(getRecordsDir(context), "REC_$stamp.m4a")
            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioEncodingBitRate(128_000)
            rec.setAudioSamplingRate(44_100)
            rec.setOutputFile(outFile.absolutePath)
            rec.prepare()
            rec.start()
            audioRecorder = rec
            SettingsStore.isInspectorRecordingNow = true
            SettingsStore.lastInspectorVideoName = outFile.name
            SettingsStore.inspectorRecordsVersion++
            AppLog.i("PRO-REC", "Аудиозапись началась: ${outFile.name}")
        }.onFailure { e ->
            AppLog.e("PRO-REC", "Ошибка старта диктофона: ${e.message}")
            stopInspectorRecording()
        }
    }

    fun stopInspectorRecording() {
        runCatching {
            audioRecorder?.stop()
            audioRecorder?.reset()
            audioRecorder?.release()
        }
        audioRecorder = null
        if (SettingsStore.isInspectorRecordingNow) {
            SettingsStore.isInspectorRecordingNow = false
            SettingsStore.inspectorRecordsVersion++
            AppLog.i("PRO-REC", "Аудиозапись остановлена и сохранена")
        }
        VoiceSessionBridge.setBusy(false)
    }

    fun getLastInspectorRecordings(context: Context, limit: Int = 5): List<InspectorRecordItem> {
        val dir = getRecordsDir(context)
        val files = dir.listFiles { f ->
            f.isFile && (f.name.endsWith(".m4a", true) || f.name.endsWith(".mp4", true) || f.name.endsWith(".3gp", true))
        }?.sortedByDescending { it.lastModified() }?.take(limit) ?: return emptyList()

        val fmt = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault())
        return files.map { file ->
            InspectorRecordItem(
                file = file,
                displayDateTime = fmt.format(Date(file.lastModified())),
                sizeKb = (file.length() / 1024L).coerceAtLeast(1L)
            )
        }
    }

    fun togglePlayInspectorRecording(context: Context, file: File) {
        val currentPath = SettingsStore.playingInspectorRecordPath
        stopInspectorPlayback()
        if (currentPath == file.absolutePath) return

        runCatching {
            val mp = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                setOnCompletionListener {
                    stopInspectorPlayback()
                }
                start()
            }
            mediaPlayer = mp
            SettingsStore.playingInspectorRecordPath = file.absolutePath
            SettingsStore.inspectorRecordsVersion++
        }.onFailure {
            stopInspectorPlayback()
        }
    }

    fun stopInspectorPlayback() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        if (SettingsStore.playingInspectorRecordPath.isNotEmpty()) {
            SettingsStore.playingInspectorRecordPath = ""
            SettingsStore.inspectorRecordsVersion++
        }
    }

    fun shareInspectorRecording(context: Context, file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "audio/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, file.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            AppLog.w("PRO-REC", "Не удалось поделиться файлом: ${it.message}")
        }
    }

    fun deleteInspectorRecording(context: Context, file: File) {
        if (SettingsStore.playingInspectorRecordPath == file.absolutePath) {
            stopInspectorPlayback()
        }
        if (file.delete()) {
            SettingsStore.inspectorRecordsVersion++
            AppLog.i("PRO-REC", "Удалена запись: ${file.name}")
        }
    }

    fun openInspectorRecordsFolder(context: Context) {
        val latest = getLastInspectorRecordings(context, limit = 1).firstOrNull()
        if (latest != null) {
            shareInspectorRecording(context, latest.file)
        } else {
            val path = getRecordsDir(context).absolutePath
            AppLog.i("PRO-REC", "Папка записей пока пуста: $path")
            Toast.makeText(
                context,
                AppStrings.tr("Записей пока нет. Папка: $path", "No recordings yet. Folder: $path"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // =========================================================================
    // КАРУСЕЛЬ ПЛЕЕРОВ И РАДИО + ДОПОЛНИТЕЛЬНЫЕ PRO-ДЕЙСТВИЯ
    // =========================================================================

    fun getInstalledAudioAppsForCarousel(context: Context): List<CarouselAppCandidate> {
        val pm = context.packageManager
        val knownMedia = SettingsStore.favoriteMediaPackages + listOf(
            "ru.yandex.music",
            "com.spotify.music",
            "com.google.android.apps.youtube.music",
            "com.maxmpz.audioplayer",
            "com.aimp.player",
            "ru.vk.music",
            "com.vkontakte.android",
            "com.apple.android.music",
            "deezer.android.app",
            "com.zvuk.app",
            "ru.mts.music.android",
            "com.foobar2000.foobar2000",
            "com.jetappfactory.jetaudio",
            "com.neutroncode.mp"
        )
        val knownRadio = SettingsStore.favoriteRadioPackages + listOf(
            "com.syu.radio",
            "com.android.fmradio",
            "com.ts.main.radio",
            "com.qf.fmradio",
            "com.tw.radio",
            "com.microntek.radio",
            "com.my.radio",
            "com.navimods.radio",
            "com.pcradio",
            "tunein.player",
            "ru.fmplay.app"
        )

        val found = LinkedHashMap<String, CarouselAppCandidate>()

        (knownMedia.distinct() + knownRadio.distinct()).forEach { pkg ->
            if (pkg == context.packageName) return@forEach
            if (pm.getLaunchIntentForPackage(pkg) == null) return@forEach
            val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return@forEach
            val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkg)
            val isRadio = pkg in knownRadio || pkg.contains("radio", ignoreCase = true)
            found[pkg] = CarouselAppCandidate(pkg, label, isRadio)
        }

        val musicIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC)
        val resolved = runCatching { pm.queryIntentActivities(musicIntent, 0) }.getOrDefault(emptyList())
        resolved.forEach { info ->
            val pkg = info.activityInfo?.packageName ?: return@forEach
            if (pkg == context.packageName || found.containsKey(pkg)) return@forEach
            val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg)
            val isRadio = pkg.contains("radio", ignoreCase = true)
            found[pkg] = CarouselAppCandidate(pkg, label, isRadio)
        }

        return found.values.sortedWith(
            compareBy<CarouselAppCandidate> { it.isRadio }.thenBy { it.label.lowercase(Locale.getDefault()) }
        )
    }

    fun switchPlayerCarousel(context: Context, preferRadio: Boolean? = null) {
        val pm = context.packageManager
        val installedAll = getInstalledAudioAppsForCarousel(context)

        val userSelected = SettingsStore.playerCarouselPackages.filter { pm.getLaunchIntentForPackage(it) != null }
        val pool = if (userSelected.isNotEmpty()) {
            userSelected.map { pkg ->
                installedAll.firstOrNull { it.packageName == pkg }
                    ?: CarouselAppCandidate(
                        packageName = pkg,
                        label = runCatching {
                            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                        }.getOrDefault(pkg),
                        isRadio = pkg.contains("radio", ignoreCase = true)
                    )
            }
        } else {
            installedAll
        }

        if (pool.isEmpty()) {
            MediaControlManager.play(context)
            return
        }

        val filteredPool = when (preferRadio) {
            true -> pool.filter { it.isRadio }.ifEmpty { pool }
            false -> pool.filter { !it.isRadio }.ifEmpty { pool }
            null -> pool
        }

        val currentIdx = filteredPool.indexOfFirst { it.packageName == SettingsStore.playerCarouselLastPkg }
        val nextIdx = if (currentIdx >= 0) (currentIdx + 1) % filteredPool.size else 0
        val target = filteredPool[nextIdx]

        if (MediaControlManager.isAnyMusicPlaying(context)) {
            MediaControlManager.pause(context)
        }

        val launchIntent = pm.getLaunchIntentForPackage(target.packageName)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            runCatching {
                context.startActivity(launchIntent)
                SettingsStore.playerCarouselLastPkg = target.packageName
                AppLog.i("PRO-CAROUSEL", "Карусель: запущено «${target.label}» (${target.packageName})")
                if (!target.isRadio) {
                    mainHandler.postDelayed({
                        if (!MediaControlManager.isAnyMusicPlaying(context)) {
                            MediaControlManager.play(context)
                        }
                    }, 900L)
                }
            }.onFailure { e ->
                AppLog.w("PRO-CAROUSEL", "Не удалось открыть ${target.packageName}: ${e.message}")
            }
        }
    }

    fun launchNavigationToAnchor(context: Context, anchorName: String): Boolean {
        val anchor = SettingsStore.navAnchors.firstOrNull {
            it.name.equals(anchorName, ignoreCase = true) ||
                anchorName.contains(it.name, ignoreCase = true)
        } ?: return false
        val geoUri = Uri.parse("geo:${anchor.lat},${anchor.lon}?q=${anchor.lat},${anchor.lon}(${Uri.encode(anchor.name)})")
        return runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, geoUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    fun saveGeoNote(context: Context, noteText: String) {
        val clean = noteText.trim()
        if (clean.isBlank()) return
        SettingsStore.geoNotes.add(
            GeoNoteItem(
                text = clean,
                lat = SettingsStore.lastLatitude ?: 0.0,
                lon = SettingsStore.lastLongitude ?: 0.0
            )
        )
        SettingsStore.save(context)
        AppLog.i("PRO-NOTE", "Гео-заметка сохранена: $clean")
    }

    fun shareNotesToTelegram(context: Context) {
        if (SettingsStore.geoNotes.isEmpty()) return
        val body = SettingsStore.geoNotes.joinToString("\n") { note ->
            val coords = if (note.lat != 0.0 && note.lon != 0.0) " (${note.lat},${note.lon})" else ""
            "• ${note.text}$coords"
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, body)
            setPackage("org.telegram.messenger")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(Intent.createChooser(fallback, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    fun toggleValetMode(context: Context, enabled: Boolean) {
        SettingsStore.isValetModeActive = enabled
        if (enabled) {
            val cur = VolumeController.readCurrentSystemVolume(context)
            if (cur > 5) {
                VolumeController.stepVolume(context, 5 - cur, showUi = true)
            }
            AppLog.w("PRO-VALET", "Режим Valet Guard включён (потолок громкости = 5)")
        } else {
            AppLog.i("PRO-VALET", "Режим Valet Guard отключён по PIN-коду")
        }
        SettingsStore.save(context)
    }

    fun exportBlackBoxIncident(
        context: Context,
        reason: String = "Manual",
        shareImmediately: Boolean = true
    ) {
        runCatching {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir,
                "BlackBox"
            ).apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outFile = File(dir, "BlackBox_$stamp.csv")
            val timeStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val latStr = SettingsStore.lastLatitude?.toString() ?: "N/A"
            val lonStr = SettingsStore.lastLongitude?.toString() ?: "N/A"
            val tempStr = if (!SettingsStore.canOutsideTempC.isNaN()) {
                SettingsStore.canOutsideTempC.toString()
            } else if (SettingsStore.hasInternetWeather && !SettingsStore.weatherTempC.isNaN()) {
                SettingsStore.weatherTempC.toString()
            } else {
                "N/A"
            }

            val csvContent = buildString {
                appendLine("timestamp,reason,speed_kmh,speed_source,satellites,latitude,longitude,outside_temp_c,volume_level")
                appendLine("$timeStr,\"$reason\",${SettingsStore.currentSpeedKmh},${SettingsStore.activeSpeedSource},${SettingsStore.connectedSatellites},$latStr,$lonStr,$tempStr,${SettingsStore.currentDisplayVolume}")
            }
            outFile.writeText(csvContent, Charsets.UTF_8)
            AppLog.i("PRO-BLACKBOX", "Трек чёрного ящика сохранён: ${outFile.name}")

            duckVolumeForAnnouncement(context)
            speakText(
                context,
                AppStrings.tr("Трек чёрного ящика сохранён.", "Black box track exported."),
                forceSpeak = true,
                utteranceId = "alert_bb_${System.currentTimeMillis()}"
            )

            if (shareImmediately) {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(
                    Intent.createChooser(sendIntent, outFile.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }.onFailure { e ->
            AppLog.w("PRO-BLACKBOX", "Ошибка экспорта чёрного ящика: ${e.message}")
        }
    }

    // =========================================================================
    // ПОГОДА (ИНТЕРНЕТ) + ТЕМПЕРАТУРА CAN-ШИНЫ + РИСК ГОЛОЛЁДА
    // =========================================================================

    fun isNetworkAvailable(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun onCanTemperatureReceived(tempC: Float) {
        if (tempC in -60f..65f) {
            SettingsStore.canOutsideTempC = tempC
            SettingsStore.canTempUpdatedAtMs = System.currentTimeMillis()
            recomputeIceBannerState()
        }
    }

    private fun pollSystemCanTemperature(context: Context) {
        val candidateKeys = listOf(
            "persist.sys.can.temp",
            "sys.fyt.out_temp",
            "com.syu.canbus.temp",
            "dudu.canbus.outside_temp"
        )
        for (key in candidateKeys) {
            val raw = runCatching {
                Settings.System.getString(context.contentResolver, key)
            }.getOrNull() ?: continue
            val parsed = raw.replace(",", ".").replace("°C", "").trim().toFloatOrNull()
            if (parsed != null && parsed in -60f..65f) {
                onCanTemperatureReceived(parsed)
                return
            }
        }
    }

    private fun recomputeIceBannerState() {
        val internetTemp = if (
            SettingsStore.hasInternetConnection &&
            SettingsStore.hasInternetWeather &&
            !SettingsStore.weatherTempC.isNaN()
        ) {
            SettingsStore.weatherTempC
        } else {
            null
        }
        val canTemp = SettingsStore.canOutsideTempC.takeIf { !it.isNaN() }

        val effectiveTemp = internetTemp ?: canTemp

        if (effectiveTemp != null && effectiveTemp <= 2.0f) {
            SettingsStore.isWeatherIceAlertActive = true
            val formatted = String.format(Locale.US, "%+.1f°C", effectiveTemp)
            SettingsStore.weatherWarningText = AppStrings.tr(
                "Риск гололёда ($formatted) • Будьте осторожны на поворотах и мостах",
                "Black ice risk ($formatted) • Drive carefully on bridges and turns"
            )
        } else {
            SettingsStore.isWeatherIceAlertActive = false
            SettingsStore.weatherWarningText = ""
        }
    }

    fun checkWeatherAndIceRisk(context: Context, lat: Double?, lon: Double?) {
        val online = isNetworkAvailable(context)
        SettingsStore.hasInternetConnection = online
        pollSystemCanTemperature(context)

        if (!online) {
            recomputeIceBannerState()
            return
        }

        if (lat == null || lon == null) {
            recomputeIceBannerState()
            return
        }

        val now = System.currentTimeMillis()
        if (SettingsStore.hasInternetWeather && (now - lastWeatherFetchMs) < 10 * 60_000L) {
            recomputeIceBannerState()
            return
        }
        if (isWeatherFetching) return

        isWeatherFetching = true
        Thread {
            try {
                val urlStr = String.format(
                    Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,apparent_temperature,is_day,weather_code,wind_speed_10m&wind_speed_unit=kmh",
                    lat,
                    lon
                )
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 6000
                    readTimeout = 6000
                    requestMethod = "GET"
                }
                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    val current = json.getJSONObject("current")
                    val temp = current.getDouble("temperature_2m").toFloat()
                    val feels = current.optDouble("apparent_temperature", temp.toDouble()).toFloat()
                    val wind = current.optDouble("wind_speed_10m", 0.0).toFloat()
                    val code = current.optInt("weather_code", 0)
                    val isDay = current.optInt("is_day", 1) == 1

                    mainHandler.post {
                        SettingsStore.weatherTempC = temp
                        SettingsStore.weatherFeelsLikeC = feels
                        SettingsStore.weatherWindKmh = wind
                        SettingsStore.weatherCode = code
                        SettingsStore.weatherIsDay = isDay
                        SettingsStore.weatherConditionText = mapWeatherCodeToText(code)
                        SettingsStore.hasInternetWeather = true
                        SettingsStore.weatherUpdatedAtMs = System.currentTimeMillis()
                        lastWeatherFetchMs = SettingsStore.weatherUpdatedAtMs
                        recomputeIceBannerState()
                    }
                }
                conn.disconnect()
            } catch (e: Exception) {
                AppLog.w("PRO-WEATHER", "Ошибка загрузки погоды: ${e.message}")
            } finally {
                isWeatherFetching = false
            }
        }.start()
    }

    private fun mapWeatherCodeToText(code: Int): String = when (code) {
        0 -> AppStrings.tr("Ясно", "Clear sky")
        1, 2 -> AppStrings.tr("Переменная облачность", "Partly cloudy")
        3 -> AppStrings.tr("Пасмурно", "Overcast")
        45, 48 -> AppStrings.tr("Туман", "Fog")
        51, 53, 55, 56, 57 -> AppStrings.tr("Морось", "Drizzle")
        61, 63, 65, 80, 81, 82 -> AppStrings.tr("Дождь", "Rain")
        66, 67 -> AppStrings.tr("Ледяной дождь", "Freezing rain")
        71, 73, 75, 77, 85, 86 -> AppStrings.tr("Снег", "Snow")
        95, 96, 99 -> AppStrings.tr("Гроза", "Thunderstorm")
        else -> AppStrings.tr("Погода", "Weather")
    }
}
