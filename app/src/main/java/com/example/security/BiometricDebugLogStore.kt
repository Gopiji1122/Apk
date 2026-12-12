package com.example.security

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lightweight, 100% offline SharedPreferences ring buffer storing the last 15
 * lock-screen accessibility events for on-device biometric diagnostics.
 */
object BiometricDebugLogStore {

    private const val PREFS_NAME = "guard_wtmp_biometric_debug_log"
    private const val KEY_ENTRIES = "entries_serialized"
    private const val ENTRY_DELIMITER = "\u001E"
    private const val MAX_ENTRIES = 15

    private val lock = Any()
    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logsFlow: StateFlow<List<String>> = _logs.asStateFlow()

    fun refresh(context: Context) {
        synchronized(lock) {
            _logs.value = readEntriesLocked(context)
        }
    }

    fun appendEvent(
        context: Context,
        packageName: String,
        eventType: String,
        extractedText: String
    ) {
        val timestamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        val sanitizedText = extractedText
            .replace("\n", " ")
            .replace("\r", " ")
            .replace(ENTRY_DELIMITER, " ")
            .trim()
            .take(180)
            .ifEmpty { "<empty>" }

        val line = "$timestamp | $packageName | $eventType | $sanitizedText"

        synchronized(lock) {
            val current = readEntriesLocked(context).toMutableList()
            // Avoid flooding the 15-item ring buffer with back-to-back identical lines
            if (current.firstOrNull()?.substringAfter(" | ") == line.substringAfter(" | ")) {
                current[0] = line
            } else {
                current.add(0, line)
            }
            val trimmed = current.take(MAX_ENTRIES)
            writeEntriesLocked(context, trimmed)
            _logs.value = trimmed
        }
    }

    fun clear(context: Context) {
        synchronized(lock) {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_ENTRIES)
                .apply()
            _logs.value = emptyList()
        }
    }

    private fun readEntriesLocked(context: Context): List<String> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ENTRIES, null)
            .orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split(ENTRY_DELIMITER).filter { it.isNotBlank() }.take(MAX_ENTRIES)
    }

    private fun writeEntriesLocked(context: Context, entries: List<String>) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ENTRIES, entries.joinToString(ENTRY_DELIMITER))
            .apply()
    }
}
