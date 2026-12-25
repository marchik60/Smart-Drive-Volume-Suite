package com.smartvolume.pro.data

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AppLog {
    private const val MAX_ENTRIES = 3000
    private const val MAX_LOG_FILE_BYTES = 4_000_000L
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())

    val entries = mutableStateListOf<String>()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var logFile: File? = null

    @Volatile
    private var initialSnapshotTaken: Boolean = false

    fun init(context: Context) {
        val ctx = context.applicationContext ?: context
        appContext = ctx
        ensureFileReady(ctx)
        if (!initialSnapshotTaken) {
            initialSnapshotTaken = true
            captureFullSystemDiagnostic("INIT")
        }
    }

    fun d(tag: String, message: String) {
        Log.d("SmartDrive/$tag", message)
        append("DBG", tag, message, includeCaller = true)
    }

    fun i(tag: String, message: String) {
        Log.i("SmartDrive/$tag", message)
        append("INFO", tag, message, includeCaller = shouldIncludeCaller(tag))
    }

    fun w(tag: String, message: String) {
        Log.w("SmartDrive/$tag", message)
        append("WARN", tag, message, includeCaller = true)
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        Log.e("SmartDrive/$tag", message, throwable)
        val suffix = throwable?.let {
            val stack = Log.getStackTraceString(it).lineSequence().take(4).joinToString(" <- ")
            " | ${it.javaClass.simpleName}: ${it.message} [$stack]"
        }.orEmpty()
        append("ERR", tag, "$message$suffix", includeCaller = true)
    }

    fun trace(tag: String, message: String) {
        Log.v("SmartDrive/$tag", message)
        append("TRACE", tag, message, includeCaller = true)
    }

    /**
     * Снимает полный дамп состояния аудио, настроек ГУ (FYT/SYU/DUDU/Teyes),
     * системных свойств и окружения. Можно вызывать из любого места или при старте лога.
     */
    fun captureFullSystemDiagnostic(reason: String = "MANUAL") {
        val ctx = resolveContext()
        append("DUMP", "SYS", "================ ПОЛНЫЙ СРЕЗ СИСТЕМЫ ($reason) ================", includeCaller = false)
        append(
            "DUMP",
            "DEV",
            "BRAND=${Build.BRAND}; MANU=${Build.MANUFACTURER}; MODEL=${Build.MODEL}; " +
                "DEVICE=${Build.DEVICE}; BOARD=${Build.BOARD}; HARDWARE=${Build.HARDWARE}; " +
                "DISPLAY=${Build.DISPLAY}; SDK=${Build.VERSION.SDK_INT}",
            includeCaller = false
        )

        if (ctx != null) {
            // 1. Все потоки AudioManager (0..15)
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                val streamsInfo = (0..15).mapNotNull { streamId ->
                    runCatching {
                        val cur = am.getStreamVolume(streamId)
                        val max = am.getStreamMaxVolume(streamId)
                        val min = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            runCatching { am.getStreamMinVolume(streamId) }.getOrDefault(0)
                        } else 0
                        val muted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            runCatching { am.isStreamMute(streamId) }.getOrDefault(false)
                        } else false
                        "S$streamId=$cur/$max(min=$min,mute=$muted)"
                    }.getOrNull()
                }.joinToString("; ")
                append("DUMP", "AUDIO", "Mode=${am.mode}, MusicActive=${am.isMusicActive}, Speaker=${am.isSpeakerphoneOn}, BT_Sco=${am.isBluetoothScoOn} | $streamsInfo", includeCaller = false)
            }

            // 2. Все ключи громкости и MCU в Settings.System / Global / Secure
            val interestingWords = listOf("vol", "sound", "audio", "mcu", "fyt", "syu", "dudu", "car", "navi", "media", "bt", "stream", "amp", "dsp")
            val sysDump = dumpSettingsNamespace(ctx, "System", interestingWords)
            val globalDump = dumpSettingsNamespace(ctx, "Global", interestingWords)
            val secureDump = dumpSettingsNamespace(ctx, "Secure", interestingWords)

            append("DUMP", "SET-SYS", sysDump.ifEmpty { "совпадений нет" }, includeCaller = false)
            append("DUMP", "SET-GLB", globalDump.ifEmpty { "совпадений нет" }, includeCaller = false)
            append("DUMP", "SET-SEC", secureDump.ifEmpty { "совпадений нет" }, includeCaller = false)
        } else {
            append("WARN", "DUMP", "Context ещё не получен для чтения Settings/AudioManager", includeCaller = false)
        }

        // 3. Системные свойства getprop (FYT / SYU / DUDU / MCU / Car)
        val propsDump = dumpSystemProps(listOf("fyt", "syu", "dudu", "mcu", "vol", "car", "teyes", "uis", "sprd"))
        append("DUMP", "PROPS", propsDump.ifEmpty { "свойства не найдены" }, includeCaller = false)
        append("DUMP", "SYS", "================ КОНЕЦ СРЕЗА СИСТЕМЫ ================", includeCaller = false)
    }

    private fun dumpSettingsNamespace(ctx: Context, namespace: String, keywords: List<String>): String {
        return runCatching {
            val uri = when (namespace) {
                "System" -> Settings.System.CONTENT_URI
                "Global" -> Settings.Global.CONTENT_URI
                else -> Settings.Secure.CONTENT_URI
            }
            val found = mutableListOf<String>()
            ctx.contentResolver.query(uri, arrayOf("name", "value"), null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex("name")
                val valIdx = cursor.getColumnIndex("value")
                while (cursor.moveToNext()) {
                    val k = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val v = if (valIdx >= 0) cursor.getString(valIdx).orEmpty() else ""
                    val low = k.lowercase(Locale.ROOT)
                    if (keywords.any { low.contains(it) }) {
                        found.add("$k=$v")
                    }
                }
            }
            found.sorted().joinToString("; ")
        }.getOrElse { "err:${it.message}" }
    }

    private fun dumpSystemProps(keywords: List<String>): String {
        return runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf("getprop"))
            val matched = mutableListOf<String>()
            BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val l = line!!.trim()
                    val low = l.lowercase(Locale.ROOT)
                    if (keywords.any { low.contains(it) }) {
                        matched.add(l)
                    }
                }
            }
            proc.waitFor()
            matched.take(80).joinToString("; ")
        }.getOrElse { "getprop_err:${it.message}" }
    }

    private fun shouldIncludeCaller(tag: String): Boolean {
        return tag in setOf("VOL", "SCAN", "PRO-LIMIT", "BT", "SERVICE", "PROJ", "OVERLAY")
    }

    private fun findCallerLocation(): String {
        val trace = Thread.currentThread().stackTrace
        for (el in trace) {
            val cls = el.className
            if (cls.startsWith("com.smartvolume.pro") && !cls.endsWith("AppLog")) {
                val file = el.fileName ?: cls.substringAfterLast('.')
                return "$file:${el.lineNumber}"
            }
        }
        return ""
    }

    private fun append(level: String, tag: String, message: String, includeCaller: Boolean) {
        val ctx = resolveContext()
        if (ctx != null && !initialSnapshotTaken && tag != "DUMP") {
            initialSnapshotTaken = true
            Thread {
                runCatching { captureFullSystemDiagnostic("AUTO_FIRST_LOG") }
            }.start()
        }

        val stamp = synchronized(timeFormat) { timeFormat.format(Date()) }
        val threadName = Thread.currentThread().name.take(14)
        val caller = if (includeCaller) {
            findCallerLocation().takeIf { it.isNotEmpty() }?.let { " @$it" }.orEmpty()
        } else {
            ""
        }
        val line = "[$stamp] [$level/$tag] ($threadName$caller) $message"

        synchronized(entries) {
            if (entries.size >= MAX_ENTRIES) {
                entries.removeAt(0)
            }
            entries.add(line)
        }
        writeToFile(line)
    }

    private fun writeToFile(line: String) {
        val ctx = resolveContext() ?: return
        val file = logFile ?: ensureFileReady(ctx) ?: return
        runCatching {
            if (file.exists() && file.length() > MAX_LOG_FILE_BYTES) {
                val tail = file.readLines().takeLast(800).joinToString("\n")
                file.writeText(tail + "\n")
            }
            file.appendText(line + "\n")
        }
    }

    private fun ensureFileReady(ctx: Context): File? {
        return runCatching {
            val baseDir = ctx.getExternalFilesDir(null) ?: ctx.filesDir
            val dir = File(baseDir, "logs").apply { mkdirs() }
            File(dir, "smartdrive_full.log").also { logFile = it }
        }.getOrNull()
    }

    @SuppressLint("PrivateApi")
    private fun resolveContext(): Context? {
        appContext?.let { return it }
        val detected = runCatching {
            val atClass = Class.forName("android.app.ActivityThread")
            val method = atClass.getMethod("currentApplication")
            (method.invoke(null) as? Application)?.applicationContext
        }.getOrNull()
        if (detected != null) {
            appContext = detected
            ensureFileReady(detected)
        }
        return detected
    }

    fun clear() {
        synchronized(entries) {
            entries.clear()
        }
        runCatching { logFile?.writeText("") }
        captureFullSystemDiagnostic("AFTER_CLEAR")
    }

    fun exportText(): String {
        synchronized(entries) {
            return entries.joinToString("\n")
        }
    }
}
