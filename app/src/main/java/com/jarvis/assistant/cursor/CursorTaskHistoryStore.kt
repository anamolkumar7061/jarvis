package com.jarvis.assistant.cursor

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class TaskTimelineEvent(
    val timestampMs: Long,
    val phase: String,
    val cursorId: String,
    val detail: String,
    val status: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("timestampMs", timestampMs)
        .put("phase", phase)
        .put("cursorId", cursorId)
        .put("detail", detail)
        .put("status", status)

    companion object {
        fun fromJson(o: JSONObject): TaskTimelineEvent = TaskTimelineEvent(
            timestampMs = o.optLong("timestampMs", 0L),
            phase = o.optString("phase", ""),
            cursorId = o.optString("cursorId", ""),
            detail = o.optString("detail", ""),
            status = o.optString("status", ""),
        )
    }
}

data class CursorTaskHistoryEntry(
    val taskId: String,
    val taskName: String,
    val cursorId: String,
    val agentName: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val durationMs: Long,
    val finalStatus: CursorLifecycleState,
    val actionCount: Int,
    val failedActions: Int,
    val recoveryAttempts: Int,
    val handoffs: List<String> = emptyList(),
    val diagnosticSummary: String = "",
    val timeline: List<TaskTimelineEvent> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("taskId", taskId)
        .put("taskName", taskName)
        .put("cursorId", cursorId)
        .put("agentName", agentName)
        .put("startTimeMs", startTimeMs)
        .put("endTimeMs", endTimeMs)
        .put("durationMs", durationMs)
        .put("finalStatus", finalStatus.name)
        .put("actionCount", actionCount)
        .put("failedActions", failedActions)
        .put("recoveryAttempts", recoveryAttempts)
        .put("handoffs", JSONArray(handoffs))
        .put("diagnosticSummary", diagnosticSummary)
        .put("timeline", JSONArray(timeline.map { it.toJson() }))

    companion object {
        fun fromJson(o: JSONObject): CursorTaskHistoryEntry {
            val hArr = o.optJSONArray("handoffs") ?: JSONArray()
            val tArr = o.optJSONArray("timeline") ?: JSONArray()
            return CursorTaskHistoryEntry(
                taskId = o.optString("taskId", ""),
                taskName = o.optString("taskName", "Cursor Task"),
                cursorId = o.optString("cursorId", "cursor-0"),
                agentName = o.optString("agentName", "Jarvis"),
                startTimeMs = o.optLong("startTimeMs", 0L),
                endTimeMs = o.optLong("endTimeMs", 0L),
                durationMs = o.optLong("durationMs", 0L),
                finalStatus = runCatching { CursorLifecycleState.valueOf(o.optString("finalStatus")) }
                    .getOrDefault(CursorLifecycleState.COMPLETED),
                actionCount = o.optInt("actionCount", 0),
                failedActions = o.optInt("failedActions", 0),
                recoveryAttempts = o.optInt("recoveryAttempts", 0),
                handoffs = (0 until hArr.length()).mapNotNull { hArr.optString(it).takeIf { s -> s.isNotBlank() } },
                diagnosticSummary = o.optString("diagnosticSummary", ""),
                timeline = (0 until tArr.length()).mapNotNull { idx ->
                    tArr.optJSONObject(idx)?.let { TaskTimelineEvent.fromJson(it) }
                },
            )
        }
    }
}

/**
 * PART C — Cursor Task History Store.
 * Records complete non-sensitive execution history, timelines, failures, recovery counts, and handoffs.
 */
class CursorTaskHistoryStore(context: Context? = null) {

    private val file: File? = context?.applicationContext?.filesDir?.let { File(it, FILE_NAME) }
    private val entries = LinkedHashMap<String, CursorTaskHistoryEntry>()
    private val inFlightTimeline = LinkedHashMap<String, MutableList<TaskTimelineEvent>>()
    private val inFlightStart = LinkedHashMap<String, Long>()
    private val inFlightMeta = LinkedHashMap<String, Triple<String, String, String>>() // name, cursorId, agent
    private val inFlightHandoffs = LinkedHashMap<String, MutableList<String>>()
    private val inFlightCounts = LinkedHashMap<String, IntArray>() // [actions, failures, recoveries]

    init {
        load()
    }

    @Synchronized
    fun recordStart(
        taskId: String,
        taskName: String,
        cursorId: String = "cursor-0",
        agentName: String = "Jarvis",
    ) {
        val now = System.currentTimeMillis()
        inFlightStart[taskId] = now
        inFlightMeta[taskId] = Triple(sanitize(taskName).take(60).ifBlank { taskId }, cursorId, agentName)
        inFlightCounts[taskId] = intArrayOf(0, 0, 0)
        val list = inFlightTimeline.getOrPut(taskId) { ArrayList() }
        list.add(TaskTimelineEvent(now, "START", cursorId, "Task started ($agentName)", "ACTIVE"))
    }

    @Synchronized
    fun appendEvent(
        taskId: String,
        phase: String,
        cursorId: String,
        detail: String,
        status: String,
        countAsAction: Boolean = false,
        countAsFailure: Boolean = false,
        countAsRecovery: Boolean = false,
    ) {
        if (taskId.isBlank()) return
        val counts = inFlightCounts.getOrPut(taskId) { intArrayOf(0, 0, 0) }
        if (countAsAction) counts[0]++
        if (countAsFailure) counts[1]++
        if (countAsRecovery) counts[2]++
        inFlightTimeline.getOrPut(taskId) { ArrayList() }.add(
            TaskTimelineEvent(
                timestampMs = System.currentTimeMillis(),
                phase = phase.take(24),
                cursorId = cursorId,
                detail = sanitize(detail).take(140),
                status = status.take(24),
            ),
        )
    }

    @Synchronized
    fun recordHandoff(taskId: String, handoffDescription: String) {
        if (taskId.isBlank()) return
        inFlightHandoffs.getOrPut(taskId) { ArrayList() }.add(sanitize(handoffDescription).take(64))
    }

    @Synchronized
    fun recordCompletion(
        taskId: String,
        finalStatus: CursorLifecycleState,
        diagnosticSummary: String = "",
        cursorIdFallback: String = "cursor-0",
        agentFallback: String = "Jarvis",
    ): CursorTaskHistoryEntry {
        val now = System.currentTimeMillis()
        val start = inFlightStart.remove(taskId) ?: now
        val (name, cursorId, agent) = inFlightMeta.remove(taskId) ?: Triple(taskId, cursorIdFallback, agentFallback)
        val counts = inFlightCounts.remove(taskId) ?: intArrayOf(0, 0, 0)
        val handoffs = inFlightHandoffs.remove(taskId)?.toList().orEmpty()
        val timeline = inFlightTimeline.remove(taskId) ?: ArrayList()
        timeline.add(TaskTimelineEvent(now, "END", cursorId, diagnosticSummary.ifBlank { finalStatus.id }, finalStatus.name))

        val entry = CursorTaskHistoryEntry(
            taskId = taskId,
            taskName = name,
            cursorId = cursorId,
            agentName = agent,
            startTimeMs = start,
            endTimeMs = now,
            durationMs = (now - start).coerceAtLeast(0L),
            finalStatus = finalStatus,
            actionCount = counts[0],
            failedActions = counts[1],
            recoveryAttempts = counts[2],
            handoffs = handoffs,
            diagnosticSummary = sanitize(diagnosticSummary).take(180),
            timeline = timeline,
        )
        entries[taskId] = entry
        trimAndPersist()
        return entry
    }

    @Synchronized
    fun allEntries(): List<CursorTaskHistoryEntry> =
        entries.values.sortedByDescending { it.endTimeMs }

    @Synchronized
    fun getEntry(taskId: String): CursorTaskHistoryEntry? = entries[taskId]

    @Synchronized
    fun deleteEntry(taskId: String): Boolean {
        val removed = entries.remove(taskId) != null
        if (removed) persist()
        return removed
    }

    @Synchronized
    fun clearAll() {
        entries.clear()
        inFlightTimeline.clear()
        inFlightStart.clear()
        inFlightMeta.clear()
        inFlightHandoffs.clear()
        inFlightCounts.clear()
        persist()
    }

    @Synchronized
    fun exportJson(): String =
        JSONArray(allEntries().map { it.toJson() }).toString(2)

    private fun trimAndPersist() {
        if (entries.size > MAX_ENTRIES) {
            val keep = allEntries().take(MAX_ENTRIES)
            entries.clear()
            keep.forEach { entries[it.taskId] = it }
        }
        persist()
    }

    private fun load() {
        val f = file ?: return
        if (!f.exists() || !f.isFile) return
        runCatching {
            val arr = JSONArray(f.readText())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val e = CursorTaskHistoryEntry.fromJson(obj)
                if (e.taskId.isNotBlank()) entries[e.taskId] = e
            }
        }
    }

    private fun persist() {
        val f = file ?: return
        runCatching {
            f.parentFile?.mkdirs()
            f.writeText(JSONArray(allEntries().map { it.toJson() }).toString())
        }
    }

    private fun sanitize(raw: String): String =
        raw.replace(Regex("[\\r\\n\\t]+"), " ").trim()

    companion object {
        private const val FILE_NAME = "cursor_task_history.json"
        private const val MAX_ENTRIES = 100
    }
}
