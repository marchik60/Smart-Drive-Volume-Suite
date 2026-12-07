package com.smartvolume.pro.data

import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AppLog {
    private const val MAX_ENTRIES = 300
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    val entries = mutableStateListOf<String>()

    fun i(tag: String, message: String) {
        Log.i("SmartDrive/$tag", message)
        append("INFO", tag, message)
    }

    fun w(tag: String, message: String) {
        Log.w("SmartDrive/$tag", message)
        append("WARN", tag, message)
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        Log.e("SmartDrive/$tag", message, throwable)
        val suffix = throwable?.message?.let { " ($it)" }.orEmpty()
        append("ERR", tag, "$message$suffix")
    }

    private fun append(level: String, tag: String, message: String) {
        val stamp = synchronized(timeFormat) { timeFormat.format(Date()) }
        val line = "[$stamp] [$level/$tag] $message"
        synchronized(entries) {
            if (entries.size >= MAX_ENTRIES) {
                entries.removeAt(0)
            }
            entries.add(line)
        }
    }

    fun clear() {
        synchronized(entries) {
            entries.clear()
        }
    }

    fun exportText(): String {
        synchronized(entries) {
            return entries.joinToString("\n")
        }
    }
}
