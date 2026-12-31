package com.jarvis.assistant.cursor.intelligence

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Component #7 — Cursor Memory Manager.
 * Remembers reliable UI target layouts and user-approved interaction habits per app/screen while
 * strictly scrubbing or blocking passwords, OTPs, emails, phone numbers, and secret fields.
 * Supports viewing, searching, editing, deleting, clearing all, disabling, and JSON export/import.
 */
class CursorMemoryManager(context: Context? = null) {

    private val prefs = context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val entries = LinkedHashMap<String, CursorMemoryEntry>()

    @Volatile
    var memoryEnabled: Boolean = true
        private set

    init {
        loadFromPrefs()
    }

    @Synchronized
    fun setEnabled(enabled: Boolean) {
        memoryEnabled = enabled
        prefs?.edit()?.putBoolean(KEY_ENABLED, enabled)?.apply()
    }

    @Synchronized
    fun recordInteraction(
        target: CursorTargetNode,
        screenSignature: String,
        viewportWidth: Int,
        viewportHeight: Int,
        success: Boolean,
    ): CursorMemoryEntry? {
        if (!memoryEnabled || target.isSensitive) return null
        if (containsPrivateData(target.label) || containsPrivateData(target.contentDescription)) return null
        // Never memorize raw typed body text inside editable fields — store only structural resourceId/type.
        val safeLabel = if (target.isEditable) "" else scrubText(target.primaryText).take(48)
        val safeRes = target.resourceId.take(64)
        if (safeLabel.isBlank() && safeRes.isBlank()) return null

        val key = buildKey(target.packageName, safeRes, safeLabel, target.targetType)
        val relX = if (viewportWidth > 0) (target.centerX / viewportWidth).coerceIn(0f, 1f) else 0.5f
        val relY = if (viewportHeight > 0) (target.centerY / viewportHeight).coerceIn(0f, 1f) else 0.5f
        val prev = entries[key]
        val updated = if (prev == null) {
            CursorMemoryEntry(
                entryId = UUID.randomUUID().toString().take(12),
                packageName = target.packageName,
                screenSignature = scrubText(screenSignature).take(96),
                resourceId = safeRes,
                normalizedLabel = safeLabel,
                targetType = target.targetType,
                preferredRelX = relX,
                preferredRelY = relY,
                successCount = if (success) 1 else 0,
                failureCount = if (success) 0 else 1,
                lastUsedMs = System.currentTimeMillis(),
            )
        } else {
            val blendedX = if (success) prev.preferredRelX * 0.7f + relX * 0.3f else prev.preferredRelX
            val blendedY = if (success) prev.preferredRelY * 0.7f + relY * 0.3f else prev.preferredRelY
            prev.copy(
                preferredRelX = blendedX,
                preferredRelY = blendedY,
                successCount = prev.successCount + if (success) 1 else 0,
                failureCount = prev.failureCount + if (success) 0 else 1,
                lastUsedMs = System.currentTimeMillis(),
            )
        }
        entries[key] = updated
        trimAndPersist()
        return updated
    }

    @Synchronized
    fun findForTarget(target: CursorTargetNode): CursorMemoryEntry? {
        if (!memoryEnabled) return null
        val safeLabel = if (target.isEditable) "" else scrubText(target.primaryText).take(48)
        val exactKey = buildKey(target.packageName, target.resourceId.take(64), safeLabel, target.targetType)
        entries[exactKey]?.let { return it }
        return entries.values.firstOrNull {
            it.packageName == target.packageName &&
                it.targetType == target.targetType &&
                ((target.resourceId.isNotBlank() && it.resourceId == target.resourceId) ||
                    (safeLabel.isNotBlank() && it.normalizedLabel.equals(safeLabel, ignoreCase = true)))
        }
    }

    @Synchronized
    fun listAll(): List<CursorMemoryEntry> = entries.values.sortedByDescending { it.lastUsedMs }

    @Synchronized
    fun search(query: String): List<CursorMemoryEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return listAll()
        return listAll().filter {
            it.packageName.lowercase().contains(q) ||
                it.normalizedLabel.lowercase().contains(q) ||
                it.resourceId.lowercase().contains(q) ||
                it.targetType.label.lowercase().contains(q) ||
                it.notes.lowercase().contains(q)
        }
    }

    @Synchronized
    fun updateEntry(entryId: String, newLabel: String, newNotes: String): Boolean {
        if (containsPrivateData(newLabel) || containsPrivateData(newNotes)) return false
        val pair = entries.entries.firstOrNull { it.value.entryId == entryId } ?: return false
        val cleanLabel = scrubText(newLabel).take(48)
        val cleanNotes = scrubText(newNotes).take(120)
        val updated = pair.value.copy(
            normalizedLabel = cleanLabel,
            notes = cleanNotes,
            lastUsedMs = System.currentTimeMillis(),
        )
        entries.remove(pair.key)
        val newKey = buildKey(updated.packageName, updated.resourceId, updated.normalizedLabel, updated.targetType)
        entries[newKey] = updated
        trimAndPersist()
        return true
    }

    @Synchronized
    fun deleteEntry(entryId: String): Boolean {
        val key = entries.entries.firstOrNull { it.value.entryId == entryId }?.key ?: return false
        entries.remove(key)
        trimAndPersist()
        return true
    }

    @Synchronized
    fun clearAll() {
        entries.clear()
        trimAndPersist()
    }

    @Synchronized
    fun count(): Int = entries.size

    @Synchronized
    fun exportJson(): String {
        val arr = JSONArray()
        listAll().forEach { e ->
            arr.put(
                JSONObject()
                    .put("entryId", e.entryId)
                    .put("packageName", e.packageName)
                    .put("screenSignature", e.screenSignature)
                    .put("resourceId", e.resourceId)
                    .put("normalizedLabel", e.normalizedLabel)
                    .put("targetType", e.targetType.name)
                    .put("preferredRelX", e.preferredRelX.toDouble())
                    .put("preferredRelY", e.preferredRelY.toDouble())
                    .put("successCount", e.successCount)
                    .put("failureCount", e.failureCount)
                    .put("lastUsedMs", e.lastUsedMs)
                    .put("notes", e.notes),
            )
        }
        return JSONObject()
            .put("version", 1)
            .put("enabled", memoryEnabled)
            .put("entries", arr)
            .toString(2)
    }

    @Synchronized
    fun importJson(raw: String, replaceExisting: Boolean = false): Int {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return 0
        val arr = root.optJSONArray("entries") ?: return 0
        if (replaceExisting) entries.clear()
        var imported = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val pkg = o.optString("packageName").trim()
            val label = scrubText(o.optString("normalizedLabel"))
            val resId = o.optString("resourceId").trim()
            val notes = scrubText(o.optString("notes"))
            if (pkg.isBlank() || containsPrivateData(label) || containsPrivateData(notes)) continue
            val type = runCatching { CursorTargetType.valueOf(o.optString("targetType")) }
                .getOrDefault(CursorTargetType.BUTTON)
            val entry = CursorMemoryEntry(
                entryId = o.optString("entryId").ifBlank { UUID.randomUUID().toString().take(12) },
                packageName = pkg,
                screenSignature = scrubText(o.optString("screenSignature")).take(96),
                resourceId = resId.take(64),
                normalizedLabel = label.take(48),
                targetType = type,
                preferredRelX = o.optDouble("preferredRelX", 0.5).toFloat().coerceIn(0f, 1f),
                preferredRelY = o.optDouble("preferredRelY", 0.5).toFloat().coerceIn(0f, 1f),
                successCount = o.optInt("successCount", 1).coerceAtLeast(0),
                failureCount = o.optInt("failureCount", 0).coerceAtLeast(0),
                lastUsedMs = o.optLong("lastUsedMs", System.currentTimeMillis()),
                notes = notes.take(120),
            )
            entries[buildKey(pkg, entry.resourceId, entry.normalizedLabel, type)] = entry
            imported++
        }
        trimAndPersist()
        return imported
    }

    private fun loadFromPrefs() {
        val p = prefs ?: return
        memoryEnabled = p.getBoolean(KEY_ENABLED, true)
        val raw = p.getString(KEY_DATA, null) ?: return
        importJson(raw, replaceExisting = true)
    }

    private fun trimAndPersist() {
        if (entries.size > MAX_ENTRIES) {
            val sorted = entries.entries.sortedByDescending { it.value.lastUsedMs }.take(MAX_ENTRIES)
            entries.clear()
            sorted.forEach { entries[it.key] = it.value }
        }
        prefs?.edit()
            ?.putBoolean(KEY_ENABLED, memoryEnabled)
            ?.putString(KEY_DATA, exportJson())
            ?.apply()
    }

    private fun buildKey(pkg: String, resId: String, label: String, type: CursorTargetType): String =
        "${pkg.lowercase()}|${resId.lowercase()}|${label.lowercase()}|${type.name}"

    companion object {
        const val PREFS_NAME = "cursor_intelligence_memory"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_DATA = "entries_json"
        private const val MAX_ENTRIES = 120

        private val EMAIL_REGEX = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
        private val OTP_REGEX = Regex("""\b\d{4,8}\b""")
        private val PHONE_REGEX = Regex("""(?:\+?\d[\d\s-]{6,}\d)""")
        private val SECRET_KEYWORDS = Regex("""\b(password|passcode|pin|otp|cvv|secret|token|bearer|api[_-]?key|upi)\b""", RegexOption.IGNORE_CASE)

        fun containsPrivateData(text: String): Boolean {
            if (text.isBlank()) return false
            return SECRET_KEYWORDS.containsMatchIn(text) ||
                EMAIL_REGEX.containsMatchIn(text) ||
                OTP_REGEX.containsMatchIn(text) ||
                PHONE_REGEX.containsMatchIn(text)
        }

        fun scrubText(text: String): String = text
            .replace(EMAIL_REGEX, "[email-redacted]")
            .replace(PHONE_REGEX, "[phone-redacted]")
            .replace(OTP_REGEX, "[num]")
            .trim()
    }
}
