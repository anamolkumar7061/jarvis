package com.anamol.jarvis.cursor

import java.util.concurrent.atomic.AtomicInteger

data class ManagedCursor(
    val cursorId: String,
    val taskId: String,
    var colorHex: String,
    val style: CursorStyle,
    var label: String,
    var x: Float,
    var y: Float,
    var targetX: Float,
    var targetY: Float,
    var lifecycle: CursorLifecycleState = CursorLifecycleState.INITIALIZING,
    var actionState: CursorActionState = CursorActionState.WAITING,
    var isPrimary: Boolean = false,
    var soundMuted: Boolean = false,
    var progressPct: Int = 0,
    var updatedAtMs: Long = System.currentTimeMillis(),
)

/**
 * Component #8 — Multi-Cursor Manager.
 * Guarantees unique cursor IDs, independent lifecycle per task-bound cursor,
 * terminal-first cap pruning, and completion/failure isolation so sibling cursors continue smoothly.
 */
class MultiCursorManager {

    private val idCounter = AtomicInteger(1)
    private val cursors = LinkedHashMap<String, ManagedCursor>()

    @Synchronized
    fun activeCount(): Int = cursors.values.count {
        !it.lifecycle.isTerminal &&
            it.lifecycle != CursorLifecycleState.IDLE &&
            it.lifecycle != CursorLifecycleState.HIDING
    }

    @Synchronized
    fun snapshot(): List<ManagedCursor> = cursors.values.map { it.copy() }

    @Synchronized
    fun get(cursorId: String): ManagedCursor? = cursors[cursorId]?.copy()

    /** Assigns or updates a cursor for [taskId]. Guaranteed unique ID if newly spawned. */
    @Synchronized
    fun upsertForTask(
        taskId: String,
        label: String,
        colorHex: String,
        targetX: Float,
        targetY: Float,
        isPrimary: Boolean = false,
        preferredId: String? = null,
        preferredStyle: CursorStyle = CursorStyle.FUTURISTIC_AI,
        maxCursors: Int = 5,
    ): ManagedCursor {
        cursors.values.firstOrNull { it.taskId == taskId }?.let { existing ->
            existing.label = label.take(28)
            existing.colorHex = colorHex
            existing.targetX = targetX
            existing.targetY = targetY
            existing.isPrimary = isPrimary
            existing.updatedAtMs = System.currentTimeMillis()
            if (existing.lifecycle == CursorLifecycleState.INITIALIZING) {
                existing.lifecycle = CursorLifecycleState.ACTIVE
            }
            return existing.copy()
        }

        pruneTerminal()
        val cap = maxCursors.coerceIn(1, 5)
        if (cursors.size >= cap) {
            val oldest = cursors.entries.firstOrNull { !it.value.isPrimary } ?: cursors.entries.firstOrNull()
            if (oldest != null) cursors.remove(oldest.key)
        }

        var id = preferredId?.takeIf { it.isNotBlank() && it !in cursors } ?: "cursor-${idCounter.getAndIncrement()}"
        while (id in cursors) id = "cursor-${idCounter.getAndIncrement()}"

        val created = ManagedCursor(
            cursorId = id,
            taskId = taskId,
            colorHex = colorHex,
            style = preferredStyle,
            label = label.take(28),
            x = targetX,
            y = targetY,
            targetX = targetX,
            targetY = targetY,
            lifecycle = CursorLifecycleState.ACTIVE,
            actionState = CursorActionState.MOVING,
            isPrimary = isPrimary,
        )
        cursors[id] = created
        return created.copy()
    }

    /** Synchronizes active descriptors from TaskOrchestrator without disturbing unique IDs. */
    @Synchronized
    fun syncDescriptors(descriptors: List<CursorTaskDescriptor>, maxCursors: Int = 5): List<ManagedCursor> {
        val activeTaskIds = descriptors.map { it.taskId }.toSet()
        // Mark removed tasks as completed so they are pruned cleanly.
        cursors.values.filter { it.taskId !in activeTaskIds && !it.lifecycle.isTerminal }.forEach {
            it.lifecycle = CursorLifecycleState.COMPLETED
            it.actionState = CursorActionState.COMPLETED
            it.updatedAtMs = System.currentTimeMillis()
        }
        pruneTerminal()

        descriptors.forEach { d ->
            val existing = upsertForTask(
                taskId = d.taskId,
                label = d.label,
                colorHex = d.colorHex,
                targetX = d.targetXNorm,
                targetY = d.targetYNorm,
                isPrimary = d.isPrimary,
                preferredId = d.cursorId,
                maxCursors = maxCursors,
            )
            cursors[existing.cursorId]?.let { c ->
                c.actionState = d.status
                c.progressPct = d.progressPct.coerceIn(0, 100)
                c.lifecycle = when (d.status) {
                    CursorActionState.COMPLETED -> CursorLifecycleState.COMPLETED
                    CursorActionState.ERROR -> CursorLifecycleState.FAILED
                    CursorActionState.CANCELLED -> CursorLifecycleState.CANCELLED
                    CursorActionState.MOVING, CursorActionState.WORD_NAV -> CursorLifecycleState.MOVING
                    CursorActionState.CLICKING, CursorActionState.DOUBLE_CLICKING,
                    CursorActionState.LONG_PRESSING, CursorActionState.TYPING,
                    CursorActionState.SELECTING, CursorActionState.DRAGGING -> CursorLifecycleState.INTERACTING
                    else -> CursorLifecycleState.ACTIVE
                }
            }
        }
        return snapshot()
    }

    @Synchronized
    fun completeTask(taskId: String): ManagedCursor? {
        val entry = cursors.values.firstOrNull { it.taskId == taskId } ?: return null
        entry.lifecycle = CursorLifecycleState.COMPLETED
        entry.actionState = CursorActionState.COMPLETED
        entry.progressPct = 100
        entry.updatedAtMs = System.currentTimeMillis()
        return entry.copy()
    }

    @Synchronized
    fun failTask(taskId: String): ManagedCursor? {
        val entry = cursors.values.firstOrNull { it.taskId == taskId } ?: return null
        entry.lifecycle = CursorLifecycleState.FAILED
        entry.actionState = CursorActionState.ERROR
        entry.updatedAtMs = System.currentTimeMillis()
        return entry.copy()
    }

    @Synchronized
    fun cancelTask(taskId: String): ManagedCursor? {
        val entry = cursors.values.firstOrNull { it.taskId == taskId } ?: return null
        entry.lifecycle = CursorLifecycleState.CANCELLED
        entry.actionState = CursorActionState.CANCELLED
        entry.updatedAtMs = System.currentTimeMillis()
        return entry.copy()
    }

    @Synchronized
    fun removeCursor(cursorId: String) {
        cursors.remove(cursorId)
    }

    @Synchronized
    fun pruneTerminal(): Int {
        val before = cursors.size
        cursors.entries.removeAll { it.value.lifecycle.isTerminal || it.value.lifecycle == CursorLifecycleState.IDLE }
        return before - cursors.size
    }

    @Synchronized
    fun clearAll() {
        cursors.clear()
    }
}
