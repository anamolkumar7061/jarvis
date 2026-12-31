package com.jarvis.assistant.brain

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.jarvis.assistant.perf.ExecutionMode
import com.jarvis.assistant.perf.PerformanceEngine
import com.jarvis.assistant.router.FastCommand
import com.jarvis.assistant.router.FastCommandRouter
import com.jarvis.assistant.router.Lexicon
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

enum class RoutingPath(val id: String, val label: String) {
    LOCAL_FAST("local_fast", "Local Fast Path"),
    LOCAL_AI("local_ai", "Local AI Path"),
    CLOUD_AI("cloud_ai", "Cloud AI Path");

    companion object {
        fun fromId(id: String?): RoutingPath = entries.firstOrNull { it.id == id } ?: LOCAL_FAST
    }
}

data class LearnedCommand(
    val commandId: String,
    val normalizedCommand: String,
    val userLanguage: String,
    val executionCount: Int,
    val lastUsedMs: Long,
    val avgExecutionMs: Double,
    val successCount: Int,
    val failCount: Int,
    val associatedApp: String,
    val requiredPermissions: String,
    val executionMethod: String,
) {
    val successRatePct: Int
        get() {
            val total = successCount + failCount
            return if (total == 0) 0 else (successCount * 100) / total
        }
}

data class CommandHistoryEntry(
    val id: Long,
    val rawCommand: String,
    val normalizedCommand: String,
    val executionPath: RoutingPath,
    val durationMs: Long,
    val success: Boolean,
    val resultSummary: String,
    val timestampMs: Long,
    val userLanguage: String,
)

data class RouteDecision(
    val path: RoutingPath,
    val fastCommand: FastCommand?,
    val learned: LearnedCommand?,
    val reason: String,
)

/**
 * Local Command Intelligence Engine (v0.5.0).
 * Learns frequently used commands in SQLite, preloads top aliases into a bounded RAM cache,
 * resolves deterministic commands offline via [FastCommandRouter] + installed command pack
 * aliases, and decides between Local Fast Path, Local AI Path, and Cloud AI Path.
 */
class CommandBrain private constructor(context: Context) {

    private val app = context.applicationContext
    private val dbHelper = BrainDbHelper(app)

    /** Bounded RAM cache holding top frequent commands and pack aliases for fast lookup. */
    private val frequentCache = ConcurrentHashMap<String, LearnedCommand>()
    private val packAliases = ConcurrentHashMap<String, String>()

    @Volatile var preloadCount: Int = 0
        private set

    init {
        reloadPackAliases()
    }

    /** Preloads top [limit] frequent commands into memory without loading every app on device. */
    fun preloadFrequentCommands(limit: Int = 40): Int {
        val top = queryTopLearned(limit)
        frequentCache.clear()
        top.forEach { frequentCache[it.normalizedCommand] = it }
        preloadCount = frequentCache.size
        return preloadCount
    }

    /** Loads optional alias mappings from the currently installed offline command pack. */
    fun reloadPackAliases(packJson: String? = null) {
        packAliases.clear()
        val raw = packJson ?: CommandPackManager(app).readActivePackJson() ?: return
        runCatching {
            val obj = JSONObject(raw)
            val aliases = obj.optJSONObject("aliases") ?: return@runCatching
            val keys = aliases.keys()
            while (keys.hasNext()) {
                val k = Lexicon.clean(keys.next())
                val v = aliases.optString(k).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) packAliases[k] = v
            }
        }
    }

    /** Resolves an utterance against the 3-path hybrid architecture respecting [executionMode]. */
    fun route(
        rawCommand: String,
        executionMode: ExecutionMode = PerformanceEngine.getExecutionMode(app),
        localAiReady: Boolean = false,
        cloudOnline: Boolean = false,
    ): RouteDecision {
        val normalized = normalize(rawCommand)
        if (normalized.isEmpty()) {
            return RouteDecision(RoutingPath.LOCAL_FAST, null, null, "Empty command")
        }

        // 1. Check preloaded cache first (real cache hit/miss measurement).
        val cached = frequentCache[normalized]
        if (cached != null) PerformanceEngine.recordCacheHit() else PerformanceEngine.recordCacheMiss()

        // 2. Try direct FastCommandRouter, then offline command-pack alias expansion.
        val directFast = FastCommandRouter.parse(rawCommand)
            ?: packAliases[normalized]?.let { FastCommandRouter.parse(it) }

        if (directFast != null) {
            val methodLabel = cached?.let { "Cached fast path (${it.executionCount}x)" } ?: "Deterministic offline parser"
            return RouteDecision(RoutingPath.LOCAL_FAST, directFast, cached, methodLabel)
        }

        // 3. No deterministic local command matched — select AI path according to user mode.
        return when (executionMode) {
            ExecutionMode.LOCAL_FAST -> RouteDecision(
                RoutingPath.LOCAL_FAST, null, cached,
                "Local Fast Only mode — no offline pattern matched.",
            )
            ExecutionMode.LOCAL_AI -> RouteDecision(
                RoutingPath.LOCAL_AI, null, cached,
                if (localAiReady) "Local AI mode" else "Local AI mode (runtime not loaded yet)",
            )
            ExecutionMode.CLOUD_AI -> RouteDecision(
                if (cloudOnline) RoutingPath.CLOUD_AI else RoutingPath.LOCAL_AI,
                null, cached,
                if (cloudOnline) "Cloud AI mode" else "Cloud offline — falling back to Local AI",
            )
            ExecutionMode.HYBRID_AUTO -> when {
                cloudOnline -> RouteDecision(RoutingPath.CLOUD_AI, null, cached, "Hybrid Auto: complex command → Cloud AI")
                localAiReady -> RouteDecision(RoutingPath.LOCAL_AI, null, cached, "Hybrid Auto: offline → Local AI")
                else -> RouteDecision(RoutingPath.LOCAL_FAST, null, cached, "Hybrid Auto: no AI reachable")
            }
        }
    }

    /** Records an actual command execution into both the learned table and history log. */
    fun recordExecution(
        rawCommand: String,
        path: RoutingPath,
        durationMs: Long,
        success: Boolean,
        resultSummary: String = "",
        associatedApp: String = "",
        requiredPermissions: String = "",
        executionMethod: String = path.id,
        userLanguage: String = detectLanguage(rawCommand),
    ) {
        val clean = rawCommand.trim()
        val norm = normalize(clean)
        if (norm.isEmpty()) return
        val now = System.currentTimeMillis()
        val dur = durationMs.coerceAtLeast(0L)

        runCatching {
            val db = dbHelper.writableDatabase
            db.beginTransaction()
            try {
                // Upsert learned command stats.
                val existing = queryLearnedByNorm(db, norm)
                if (existing == null) {
                    val cv = ContentValues().apply {
                        put("command_id", "cmd_${now}_${norm.hashCode().toUInt()}")
                        put("normalized_command", norm)
                        put("user_language", userLanguage)
                        put("execution_count", 1)
                        put("last_used_ms", now)
                        put("avg_execution_ms", dur.toDouble())
                        put("success_count", if (success) 1 else 0)
                        put("fail_count", if (success) 0 else 1)
                        put("associated_app", associatedApp)
                        put("required_permissions", requiredPermissions)
                        put("execution_method", executionMethod)
                    }
                    db.insert(TABLE_LEARNED, null, cv)
                } else {
                    val newCount = existing.executionCount + 1
                    val newAvg = ((existing.avgExecutionMs * existing.executionCount) + dur) / newCount
                    val cv = ContentValues().apply {
                        put("user_language", userLanguage)
                        put("execution_count", newCount)
                        put("last_used_ms", now)
                        put("avg_execution_ms", newAvg)
                        put("success_count", existing.successCount + if (success) 1 else 0)
                        put("fail_count", existing.failCount + if (success) 0 else 1)
                        if (associatedApp.isNotBlank()) put("associated_app", associatedApp)
                        if (requiredPermissions.isNotBlank()) put("required_permissions", requiredPermissions)
                        put("execution_method", executionMethod)
                    }
                    db.update(TABLE_LEARNED, cv, "normalized_command = ?", arrayOf(norm))
                }

                // Append to history log (keep newest 500 entries).
                val hCv = ContentValues().apply {
                    put("raw_command", clean.take(280))
                    put("normalized_command", norm)
                    put("execution_path", path.id)
                    put("duration_ms", dur)
                    put("success", if (success) 1 else 0)
                    put("result_summary", resultSummary.take(280))
                    put("timestamp_ms", now)
                    put("user_language", userLanguage)
                }
                db.insert(TABLE_HISTORY, null, hCv)
                db.execSQL(
                    "DELETE FROM $TABLE_HISTORY WHERE id NOT IN (SELECT id FROM $TABLE_HISTORY ORDER BY timestamp_ms DESC LIMIT $MAX_HISTORY)",
                )
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            // Refresh RAM cache entry if already hot or newly promoted.
            queryLearnedByNorm(dbHelper.readableDatabase, norm)?.let {
                if (frequentCache.size < 40 || frequentCache.containsKey(norm) || it.executionCount >= 2) {
                    frequentCache[norm] = it
                    preloadCount = frequentCache.size
                }
            }
        }.onFailure { err ->
            PerformanceEngine.recordError("CommandBrain", err.message ?: "DB write failed")
        }
    }

    fun queryTopLearned(limit: Int = 50): List<LearnedCommand> = runCatching {
        val out = mutableListOf<LearnedCommand>()
        dbHelper.readableDatabase.rawQuery(
            "SELECT command_id, normalized_command, user_language, execution_count, last_used_ms, avg_execution_ms, " +
                "success_count, fail_count, associated_app, required_permissions, execution_method " +
                "FROM $TABLE_LEARNED ORDER BY execution_count DESC, last_used_ms DESC LIMIT ?",
            arrayOf(limit.coerceIn(1, 200).toString()),
        ).use { c ->
            while (c.moveToNext()) out += rowToLearned(c)
        }
        out
    }.getOrDefault(emptyList())

    fun queryHistory(query: String = "", pathFilter: RoutingPath? = null, limit: Int = 100): List<CommandHistoryEntry> = runCatching {
        val out = mutableListOf<CommandHistoryEntry>()
        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (query.isNotBlank()) {
            clauses += "(raw_command LIKE ? OR result_summary LIKE ?)"
            val like = "%${query.trim()}%"
            args += like
            args += like
        }
        if (pathFilter != null) {
            clauses += "execution_path = ?"
            args += pathFilter.id
        }
        val where = if (clauses.isEmpty()) "" else "WHERE ${clauses.joinToString(" AND ")}"
        args += limit.coerceIn(1, 500).toString()
        dbHelper.readableDatabase.rawQuery(
            "SELECT id, raw_command, normalized_command, execution_path, duration_ms, success, result_summary, timestamp_ms, user_language " +
                "FROM $TABLE_HISTORY $where ORDER BY timestamp_ms DESC LIMIT ?",
            args.toTypedArray(),
        ).use { c ->
            while (c.moveToNext()) {
                out += CommandHistoryEntry(
                    id = c.getLong(0),
                    rawCommand = c.getString(1),
                    normalizedCommand = c.getString(2),
                    executionPath = RoutingPath.fromId(c.getString(3)),
                    durationMs = c.getLong(4),
                    success = c.getInt(5) == 1,
                    resultSummary = c.getString(6),
                    timestampMs = c.getLong(7),
                    userLanguage = c.getString(8),
                )
            }
        }
        out
    }.getOrDefault(emptyList())

    fun deleteLearned(normalizedCommand: String) {
        val norm = normalize(normalizedCommand)
        frequentCache.remove(norm)
        preloadCount = frequentCache.size
        runCatching { dbHelper.writableDatabase.delete(TABLE_LEARNED, "normalized_command = ?", arrayOf(norm)) }
    }

    fun clearHistory() {
        runCatching { dbHelper.writableDatabase.delete(TABLE_HISTORY, null, null) }
    }

    fun clearAll() {
        frequentCache.clear()
        preloadCount = 0
        runCatching {
            val db = dbHelper.writableDatabase
            db.delete(TABLE_LEARNED, null, null)
            db.delete(TABLE_HISTORY, null, null)
        }
    }

    fun activeAliasCount(): Int = packAliases.size

    private fun queryLearnedByNorm(db: SQLiteDatabase, norm: String): LearnedCommand? {
        db.rawQuery(
            "SELECT command_id, normalized_command, user_language, execution_count, last_used_ms, avg_execution_ms, " +
                "success_count, fail_count, associated_app, required_permissions, execution_method " +
                "FROM $TABLE_LEARNED WHERE normalized_command = ? LIMIT 1",
            arrayOf(norm),
        ).use { c ->
            return if (c.moveToFirst()) rowToLearned(c) else null
        }
    }

    private fun rowToLearned(c: android.database.Cursor) = LearnedCommand(
        commandId = c.getString(0),
        normalizedCommand = c.getString(1),
        userLanguage = c.getString(2),
        executionCount = c.getInt(3),
        lastUsedMs = c.getLong(4),
        avgExecutionMs = c.getDouble(5),
        successCount = c.getInt(6),
        failCount = c.getInt(7),
        associatedApp = c.getString(8),
        requiredPermissions = c.getString(9),
        executionMethod = c.getString(10),
    )

    private fun normalize(raw: String): String =
        Lexicon.clean(raw).lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()

    private fun detectLanguage(raw: String): String = when {
        Regex("""[\u0900-\u097F]""").containsMatchIn(raw) -> "hi"
        Regex("""\b(karo|kholo|batao|band|chalu|neeche|upar|mera|mujhe|aawaz)\b""", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> "hinglish"
        else -> "en"
    }

    private class BrainDbHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE $TABLE_LEARNED (
                    command_id TEXT PRIMARY KEY,
                    normalized_command TEXT UNIQUE NOT NULL,
                    user_language TEXT NOT NULL,
                    execution_count INTEGER NOT NULL,
                    last_used_ms INTEGER NOT NULL,
                    avg_execution_ms REAL NOT NULL,
                    success_count INTEGER NOT NULL,
                    fail_count INTEGER NOT NULL,
                    associated_app TEXT NOT NULL,
                    required_permissions TEXT NOT NULL,
                    execution_method TEXT NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE $TABLE_HISTORY (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    raw_command TEXT NOT NULL,
                    normalized_command TEXT NOT NULL,
                    execution_path TEXT NOT NULL,
                    duration_ms INTEGER NOT NULL,
                    success INTEGER NOT NULL,
                    result_summary TEXT NOT NULL,
                    timestamp_ms INTEGER NOT NULL,
                    user_language TEXT NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX idx_learned_count ON $TABLE_LEARNED(execution_count DESC, last_used_ms DESC)")
            db.execSQL("CREATE INDEX idx_history_ts ON $TABLE_HISTORY(timestamp_ms DESC)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    companion object {
        private const val DB_NAME = "jarvis_command_brain.db"
        private const val DB_VERSION = 1
        private const val TABLE_LEARNED = "learned_commands"
        private const val TABLE_HISTORY = "command_history"
        private const val MAX_HISTORY = 500

        @android.annotation.SuppressLint("StaticFieldLeak") // Holds applicationContext only
        @Volatile private var instance: CommandBrain? = null

        fun get(context: Context): CommandBrain =
            instance ?: synchronized(this) {
                instance ?: CommandBrain(context).also { instance = it }
            }

        internal fun resetForTest() {
            instance = null
        }
    }
}
