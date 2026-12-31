package com.jarvis.assistant.cursor.intelligence

import java.util.UUID

/**
 * Component #8 — Interaction History Manager.
 * Maintains a bounded ring buffer of privacy-safe cursor interaction outcomes linked to
 * [taskId] and [cursorId] for decision calibration, Part C analytics, and diagnostics.
 */
class InteractionHistoryManager(
    private val capacity: Int = 120,
) {
    private val records = ArrayDeque<InteractionHistoryRecord>()

    @Synchronized
    fun record(
        taskId: String,
        cursorId: String,
        packageName: String,
        target: CursorTargetNode?,
        action: com.jarvis.assistant.cursor.CursorActionState,
        confidence: Float,
        decisionAction: CursorDecisionAction,
        dispatched: Boolean,
        verifiedSuccess: Boolean,
        detail: String,
    ): InteractionHistoryRecord {
        val safeTarget = when {
            target == null -> "none"
            target.isSensitive || target.isEditable -> "${target.targetType.label}:${target.resourceId.ifBlank { "field" }}"
            else -> "${target.targetType.label}:${CursorMemoryManager.scrubText(target.primaryText).take(32)}"
        }
        val rec = InteractionHistoryRecord(
            recordId = UUID.randomUUID().toString().take(10),
            taskId = taskId,
            cursorId = cursorId,
            packageName = packageName,
            targetSummary = safeTarget,
            action = action,
            confidence = confidence.coerceIn(0f, 1f),
            decisionAction = decisionAction,
            dispatched = dispatched,
            verifiedSuccess = verifiedSuccess,
            timestampMs = System.currentTimeMillis(),
            detail = CursorMemoryManager.scrubText(detail).take(120),
        )
        if (records.size >= capacity) records.removeFirst()
        records.addLast(rec)
        return rec
    }

    @Synchronized
    fun recent(limit: Int = 30): List<InteractionHistoryRecord> = records.takeLast(limit)

    @Synchronized
    fun forTask(taskId: String): List<InteractionHistoryRecord> = records.filter { it.taskId == taskId }

    @Synchronized
    fun forCursor(cursorId: String): List<InteractionHistoryRecord> = records.filter { it.cursorId == cursorId }

    @Synchronized
    fun successRate(): Float {
        if (records.isEmpty()) return 1f
        val ok = records.count { it.verifiedSuccess }
        return ok.toFloat() / records.size
    }

    @Synchronized
    fun count(): Int = records.size

    @Synchronized
    fun clear() {
        records.clear()
    }
}
