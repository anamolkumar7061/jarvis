package com.jarvis.assistant.security

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Bounded, secret-sanitized diagnostic log stored locally on-device.
 * API keys, bearer tokens, and authorization headers are scrubbed before persistence.
 */
object DiagnosticLog {
    private const val PREFS = "diagnostic_logs"
    private const val KEY = "events"
    private const val MAX_EVENTS = 150

    data class Entry(val timestamp: Long, val level: String, val tag: String, val message: String)

    private val secretPatterns = listOf(
        Regex("""(?i)(bearer\s+)[a-z0-9._\-+=/]+"""),
        Regex("""\bsk-[a-zA-Z0-9_\-]{10,}"""),
        Regex("""\bAIza[a-zA-Z0-9_\-]{15,}"""),
        Regex("""(?i)(api[_-]?key|token|secret|password)\s*[:=]\s*['"]?[^\s'",;]+"""),
    )

    fun sanitize(raw: String): String {
        var out = raw.take(320)
        secretPatterns.forEach { rx ->
            out = rx.replace(out) { m ->
                if (m.groupValues.size > 1 && m.groupValues[1].isNotEmpty()) "${m.groupValues[1]}[REDACTED]"
                else "[REDACTED]"
            }
        }
        return out
    }

    @Synchronized
    fun record(context: Context, level: String, tag: String, message: String) {
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val arr = JSONArray(prefs.getString(KEY, "[]"))
            val item = JSONObject()
                .put("ts", System.currentTimeMillis())
                .put("lvl", level.take(8))
                .put("tag", tag.take(28))
                .put("msg", sanitize(message))
            val next = JSONArray()
            next.put(item)
            val copyCount = minOf(arr.length(), MAX_EVENTS - 1)
            for (i in 0 until copyCount) next.put(arr.getJSONObject(i))
            prefs.edit().putString(KEY, next.toString()).apply()
        }
    }

    @Synchronized
    fun all(context: Context): List<Entry> = runCatching {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString(KEY, "[]"))
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(Entry(o.optLong("ts"), o.optString("lvl", "INFO"), o.optString("tag"), o.optString("msg")))
            }
        }
    }.getOrDefault(emptyList())

    @Synchronized
    fun clear(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}
