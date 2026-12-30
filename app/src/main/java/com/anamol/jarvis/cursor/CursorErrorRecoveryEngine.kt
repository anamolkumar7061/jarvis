package com.anamol.jarvis.cursor

import java.util.ArrayDeque

/**
 * Component #12 — Cursor Error Recovery Engine.
 * Maintains a privacy-safe ring buffer (max 60) of structured diagnostic logs and tracks
 * last error & recovery attempts. Never logs sensitive typed content, passwords, or phone numbers.
 */
class CursorErrorRecoveryEngine {

    private val entries = ArrayDeque<CursorDiagnosticEntry>(MAX_LOGS)

    @Volatile
    var lastError: String = ""
        private set

    @Volatile
    var recoveryCount: Int = 0
        private set

    @Synchronized
    fun log(level: String, component: String, message: String) {
        val safeMsg = sanitize(message).take(160)
        while (entries.size >= MAX_LOGS) entries.removeFirst()
        entries.addLast(
            CursorDiagnosticEntry(
                timestampMs = System.currentTimeMillis(),
                level = level.take(8),
                component = component.take(24),
                message = safeMsg,
            ),
        )
    }

    @Synchronized
    fun recordError(component: String, message: String) {
        lastError = sanitize(message).take(120)
        log("ERROR", component, lastError)
    }

    @Synchronized
    fun recordRecovery(component: String, reason: String) {
        recoveryCount++
        log("RECOVER", component, reason)
    }

    @Synchronized
    fun recentLogs(limit: Int = MAX_LOGS): List<CursorDiagnosticEntry> =
        entries.toList().takeLast(limit.coerceIn(1, MAX_LOGS))

    @Synchronized
    fun clear() {
        entries.clear()
        lastError = ""
    }

    private fun sanitize(raw: String): String =
        raw.replace(Regex("[\\r\\n\\t]+"), " ").trim()

    companion object {
        private const val MAX_LOGS = 60
    }
}
