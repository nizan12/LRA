package com.laragon.android.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class LogCategory(val label: String) {
    SYSTEM("SYS"),
    HTTP("HTTP"),
    PHP("PHP"),
    SMTP("SMTP"),
    DATABASE("DB"),
    TERMINAL("TERM"),
    ERROR("ERR")
}

data class LogEntry(
    val id: Long,
    val timestamp: String,
    val category: LogCategory,
    val message: String
)

class LogManager(
    private val logsDirProvider: () -> File?,
    private val maxEntries: Int = 500
) {
    constructor(logsDir: File? = null, maxEntries: Int = 500) : this({ logsDir }, maxEntries)

    private val counter = AtomicLong(0L)
    private val lock = Any()
    private val entriesList = ArrayDeque<LogEntry>(maxEntries)
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun log(category: LogCategory, message: String) {
        val ts = synchronized(timeFormat) { timeFormat.format(Date()) }
        val entry = LogEntry(
            id = counter.incrementAndGet(),
            timestamp = ts,
            category = category,
            message = message
        )
        synchronized(lock) {
            if (entriesList.size >= maxEntries) {
                entriesList.removeFirst()
            }
            entriesList.addLast(entry)
            _entries.value = entriesList.toList()
        }
        appendToFile(entry)
    }

    private fun appendToFile(entry: LogEntry) {
        val dir = logsDirProvider() ?: return
        try {
            if (!dir.exists()) dir.mkdirs()
            val fileName = if (entry.category == LogCategory.HTTP) "access.log" else "laragon.log"
            val logFile = File(dir, fileName)
            logFile.appendText("[${entry.timestamp}] [${entry.category.label}] ${entry.message}\n")
        } catch (_: Exception) {
            // Ignore file I/O errors when logging
        }
    }

    fun clear() {
        synchronized(lock) {
            entriesList.clear()
            _entries.value = emptyList()
        }
    }

    fun exportText(): String {
        return entries.value.joinToString("\n") {
            "[${it.timestamp}] [${it.category.label}] ${it.message}"
        }
    }
}
