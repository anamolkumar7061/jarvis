package com.jarvis.assistant.hud

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.jarvis.assistant.router.AppMatcher

data class CachedQaEntry(
    val id: Long,
    val question: String,
    val answer: String,
    val updatedAt: Long,
    val hits: Int,
)

data class OfflineNote(
    val id: Long,
    val text: String,
    val createdAt: Long,
)

data class TrashedFileMeta(
    val trashName: String,
    val originalPath: String,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val deletedAt: Long,
)

/**
 * Local SQLite store backing offline-first QA replay cache, quick notes,
 * and undo-delete file trash metadata so everything works without internet.
 */
class LocalQaCache private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    private val appContext = context.applicationContext

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE qa_cache(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                norm_q TEXT NOT NULL UNIQUE,
                question TEXT NOT NULL,
                answer TEXT NOT NULL,
                hits INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE offline_notes(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                text TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE trash_meta(
                trash_name TEXT PRIMARY KEY,
                original_path TEXT NOT NULL,
                display_name TEXT NOT NULL,
                size_bytes INTEGER NOT NULL,
                mime_type TEXT NOT NULL,
                deleted_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    // ---- QA Cache ----

    fun saveQa(question: String, answer: String) {
        val cleanQ = question.trim().take(300)
        val cleanA = answer.trim().take(1200)
        if (cleanQ.length < 2 || cleanA.isEmpty()) return
        val norm = normalize(cleanQ)
        if (norm.isEmpty()) return
        val cv = ContentValues().apply {
            put("norm_q", norm)
            put("question", cleanQ)
            put("answer", cleanA)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("qa_cache", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        pruneQa()
    }

    fun lookupQa(question: String): CachedQaEntry? {
        val norm = normalize(question)
        if (norm.isEmpty()) return null
        val db = writableDatabase
        // 1. Exact normalized hit
        db.rawQuery("SELECT id, question, answer, updated_at, hits FROM qa_cache WHERE norm_q = ? LIMIT 1", arrayOf(norm)).use { c ->
            if (c.moveToFirst()) {
                val id = c.getLong(0)
                db.execSQL("UPDATE qa_cache SET hits = hits + 1 WHERE id = ?", arrayOf(id))
                return CachedQaEntry(id, c.getString(1), c.getString(2), c.getLong(3), c.getInt(4) + 1)
            }
        }
        // 2. Fuzzy token-overlap / edit-distance hit
        val queryTokens = norm.split(' ').filter { it.length >= 2 }.toSet()
        var best: CachedQaEntry? = null
        var bestScore = 0.0
        db.rawQuery("SELECT id, norm_q, question, answer, updated_at, hits FROM qa_cache ORDER BY updated_at DESC LIMIT 120", null).use { c ->
            while (c.moveToNext()) {
                val candNorm = c.getString(1)
                val candTokens = candNorm.split(' ').filter { it.length >= 2 }.toSet()
                val overlap = if (queryTokens.isEmpty() || candTokens.isEmpty()) 0.0 else {
                    val common = queryTokens.intersect(candTokens).size.toDouble()
                    common / maxOf(queryTokens.size, candTokens.size).toDouble()
                }
                val dist = if (norm.length <= 48 && candNorm.length <= 48) {
                    val maxLen = maxOf(norm.length, candNorm.length).toDouble().coerceAtLeast(1.0)
                    1.0 - (AppMatcher.editDistance(norm, candNorm) / maxLen)
                } else 0.0
                val score = maxOf(overlap, dist)
                if (score >= 0.72 && score > bestScore) {
                    bestScore = score
                    best = CachedQaEntry(c.getLong(0), c.getString(2), c.getString(3), c.getLong(4), c.getInt(5))
                }
            }
        }
        best?.let { hit ->
            db.execSQL("UPDATE qa_cache SET hits = hits + 1 WHERE id = ?", arrayOf(hit.id))
            return hit.copy(hits = hit.hits + 1)
        }
        return null
    }

    fun qaCount(): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM qa_cache", null).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }

    private fun pruneQa() {
        writableDatabase.execSQL(
            "DELETE FROM qa_cache WHERE id NOT IN (SELECT id FROM qa_cache ORDER BY updated_at DESC LIMIT 200)",
        )
    }

    // ---- Offline Notes ----

    fun addNote(text: String): Long {
        val clean = text.trim().take(500)
        if (clean.isEmpty()) return -1L
        val cv = ContentValues().apply {
            put("text", clean)
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("offline_notes", null, cv)
    }

    fun listNotes(limit: Int = 50): List<OfflineNote> {
        val out = mutableListOf<OfflineNote>()
        readableDatabase.rawQuery(
            "SELECT id, text, created_at FROM offline_notes ORDER BY created_at DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { c ->
            while (c.moveToNext()) out += OfflineNote(c.getLong(0), c.getString(1), c.getLong(2))
        }
        return out
    }

    fun deleteNote(id: Long) {
        writableDatabase.delete("offline_notes", "id = ?", arrayOf(id.toString()))
    }

    fun clearNotes() {
        writableDatabase.delete("offline_notes", null, null)
    }

    // ---- Trash Metadata ----

    fun recordTrash(meta: TrashedFileMeta) {
        val cv = ContentValues().apply {
            put("trash_name", meta.trashName)
            put("original_path", meta.originalPath)
            put("display_name", meta.displayName)
            put("size_bytes", meta.sizeBytes)
            put("mime_type", meta.mimeType)
            put("deleted_at", meta.deletedAt)
        }
        writableDatabase.insertWithOnConflict("trash_meta", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun listTrashMeta(): List<TrashedFileMeta> {
        val out = mutableListOf<TrashedFileMeta>()
        readableDatabase.rawQuery(
            "SELECT trash_name, original_path, display_name, size_bytes, mime_type, deleted_at FROM trash_meta ORDER BY deleted_at DESC",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                out += TrashedFileMeta(
                    trashName = c.getString(0),
                    originalPath = c.getString(1),
                    displayName = c.getString(2),
                    sizeBytes = c.getLong(3),
                    mimeType = c.getString(4),
                    deletedAt = c.getLong(5),
                )
            }
        }
        return out
    }

    fun removeTrashMeta(trashName: String) {
        writableDatabase.delete("trash_meta", "trash_name = ?", arrayOf(trashName))
    }

    fun clearAll() {
        writableDatabase.delete("qa_cache", null, null)
        writableDatabase.delete("offline_notes", null, null)
        writableDatabase.delete("trash_meta", null, null)
    }

    companion object {
        private const val DB_NAME = "jarvis_offline_qa.db"
        private const val DB_VERSION = 1

        @Volatile private var instance: LocalQaCache? = null

        fun get(context: Context): LocalQaCache {
            val app = context.applicationContext
            val existing = instance
            if (existing != null && existing.appContext === app) return existing
            return synchronized(this) {
                val again = instance
                if (again != null && again.appContext === app) again
                else LocalQaCache(app).also { instance = it }
            }
        }

        fun normalize(text: String): String =
            text.lowercase().replace(Regex("[^\\p{L}\\p{N}\\s]"), " ").replace(Regex("\\s+"), " ").trim()
    }
}
