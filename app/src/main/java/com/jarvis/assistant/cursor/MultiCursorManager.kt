package com.jarvis.assistant.cursor

import android.graphics.Rect
import java.util.concurrent.atomic.AtomicInteger

/** Represents an independent task-bound visual cursor managed by [MultiCursorManager]. */
data class ManagedCursor(
    val cursorId: String,
    val taskId: String,
    var agentName: String = "Jarvis",
    var colorHex: String,
    var shape: CursorShape = CursorShape.CLASSIC_POINTER,
    var style: CursorStyle,
    var label: String,
    var x: Float,
    var y: Float,
    var targetX: Float,
    var targetY: Float,
    var lifecycle: CursorLifecycleState = CursorLifecycleState.INITIALIZING,
    var actionState: CursorActionState = CursorActionState.WAITING,
    var movementState: String = "idle",
    var animationState: String = "none",
    var isPrimary: Boolean = false,
    var physicalUiOwner: Boolean = false,
    var soundMuted: Boolean = false,
    var progressPct: Int = 0,
    var sizeScale: Float = 1.0f,
    var soundProfileName: String = "Minimal Digital",
    var movementProfileName: String = "Professional",
    var animationIntensity: Float = 1.0f,
    var visible: Boolean = true,
    var priority: Int = 1,
    var dependsOnTaskId: String = "",
    var waitingReason: String = "",
    var handoffHistory: List<String> = emptyList(),
    var updatedAtMs: Long = System.currentTimeMillis(),
)

/** Shared-screen lock preventing two cursors from performing conflicting UI mutations at once. */
data class CursorTargetLock(
    val cursorId: String,
    val taskId: String,
    val packageName: String,
    val screenSignature: String,
    val targetSignature: String,
    val bounds: Rect,
    val action: CursorActionState,
    val lockedAtMs: Long = System.currentTimeMillis(),
)

enum class CursorConflictType(val label: String) {
    SAME_TARGET_LOCKED("Target locked by another cursor"),
    STALE_SCREEN_COORDINATES("Screen changed while holding old coordinates"),
    INCOMPATIBLE_UI_ACTION("Another cursor owns active screen interaction"),
    TARGET_DISAPPEARED("Assigned target disappeared"),
    DEPENDENCY_PENDING("Waiting for prerequisite task completion"),
}

data class CursorConflictCheck(
    val allowed: Boolean,
    val conflictType: CursorConflictType? = null,
    val blockingCursorId: String? = null,
    val reason: String = "",
)

/** Structured event emitted whenever one agent passes work cleanly to another agent. */
data class CursorHandoffEvent(
    val handoffId: String,
    val taskId: String,
    val fromAgent: String,
    val toAgent: String,
    val fromCursorId: String,
    val toCursorId: String,
    val transferredContext: Map<String, String>,
    val targetValidated: Boolean,
    val recovered: Boolean,
    val note: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Component #8 — Complete Multi-Cursor Manager, Conflict Detector & Handoff Coordinator (PART C).
 * - Independent IDs, task IDs, colors, shapes, styles, positions, sound/movement profiles, visibility, and lifecycles.
 * - Priority scheduling, dependency tracking, independent pause/resume/cancel/completion (sibling survival).
 * - Coordinated single-screen interaction locking: visually parallel tasks never fake simultaneous physical touches.
 * - Structured task handoff across agents (e.g. Browser -> Research -> File -> Main Jarvis) with validation & rollback.
 */
class MultiCursorManager {

    private val idCounter = AtomicInteger(1)
    private val handoffCounter = AtomicInteger(1)
    private val cursors = LinkedHashMap<String, ManagedCursor>()
    private val locks = LinkedHashMap<String, CursorTargetLock>()
    private val handoffs = ArrayList<CursorHandoffEvent>()
    private val conflictLog = ArrayList<CursorConflictCheck>()

    @Volatile
    var currentScreenSignature: String = ""
        private set

    @Synchronized
    fun activeCount(): Int = cursors.values.count {
        !it.lifecycle.isTerminal &&
            it.lifecycle != CursorLifecycleState.IDLE &&
            it.lifecycle != CursorLifecycleState.HIDING
    }

    @Synchronized
    fun snapshot(): List<ManagedCursor> = cursors.values.map { it.copy() }

    @Synchronized
    fun scheduledQueue(): List<ManagedCursor> = cursors.values
        .filter { !it.lifecycle.isTerminal && it.lifecycle != CursorLifecycleState.IDLE }
        .sortedWith(compareByDescending<ManagedCursor> { it.priority }.thenBy { it.updatedAtMs })
        .map { it.copy() }

    @Synchronized
    fun get(cursorId: String): ManagedCursor? = cursors[cursorId]?.copy()

    @Synchronized
    fun findByTask(taskId: String): ManagedCursor? = cursors.values.firstOrNull { it.taskId == taskId }?.copy()

    @Synchronized
    fun activeLocks(): List<CursorTargetLock> = locks.values.toList()

    @Synchronized
    fun handoffHistory(): List<CursorHandoffEvent> = handoffs.toList()

    @Synchronized
    fun recentConflicts(): List<CursorConflictCheck> = conflictLog.takeLast(20)

    /** Assigns or updates a cursor for [taskId] with completely independent identity & state. */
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
        preferredShape: CursorShape = CursorShape.CLASSIC_POINTER,
        agentName: String = "Jarvis",
        maxCursors: Int = 1000,
        sizeScale: Float = 1.0f,
        soundProfileName: String = "Minimal Digital",
        movementProfileName: String = "Professional",
        animationIntensity: Float = 1.0f,
        visible: Boolean = true,
        priority: Int = 1,
        dependsOnTaskId: String = "",
    ): ManagedCursor {
        cursors.values.firstOrNull { it.taskId == taskId }?.let { existing ->
            existing.agentName = agentName.ifBlank { existing.agentName }
            existing.label = label.take(32)
            existing.colorHex = colorHex
            existing.shape = preferredShape
            existing.style = preferredStyle
            existing.targetX = targetX
            existing.targetY = targetY
            existing.isPrimary = isPrimary
            existing.sizeScale = sizeScale.coerceIn(0.55f, 1.8f)
            existing.soundProfileName = soundProfileName
            existing.movementProfileName = movementProfileName
            existing.animationIntensity = animationIntensity.coerceIn(0f, 1.5f)
            existing.visible = visible
            existing.priority = priority
            existing.dependsOnTaskId = dependsOnTaskId
            existing.updatedAtMs = System.currentTimeMillis()
            if (existing.lifecycle == CursorLifecycleState.INITIALIZING) {
                existing.lifecycle = CursorLifecycleState.ACTIVE
            }
            return existing.copy()
        }

        pruneTerminal()
        val cap = maxCursors.coerceIn(1, 1000)
        if (cursors.size >= cap) {
            val victim = cursors.entries
                .filter { !it.value.isPrimary }
                .minByOrNull { it.value.priority }
                ?: cursors.entries.firstOrNull()
            if (victim != null) {
                locks.remove(victim.key)
                cursors.remove(victim.key)
            }
        }

        var id = preferredId?.takeIf { it.isNotBlank() && it !in cursors } ?: "cursor-${idCounter.getAndIncrement()}"
        while (id in cursors) id = "cursor-${idCounter.getAndIncrement()}"

        val created = ManagedCursor(
            cursorId = id,
            taskId = taskId,
            agentName = agentName.ifBlank { "Agent" },
            colorHex = colorHex,
            shape = preferredShape,
            style = preferredStyle,
            label = label.take(32),
            x = targetX,
            y = targetY,
            targetX = targetX,
            targetY = targetY,
            lifecycle = CursorLifecycleState.ACTIVE,
            actionState = CursorActionState.MOVING,
            movementState = "moving",
            animationState = "spawn",
            isPrimary = isPrimary,
            physicalUiOwner = isPrimary,
            sizeScale = sizeScale.coerceIn(0.55f, 1.8f),
            soundProfileName = soundProfileName,
            movementProfileName = movementProfileName,
            animationIntensity = animationIntensity.coerceIn(0f, 1.5f),
            visible = visible,
            priority = priority,
            dependsOnTaskId = dependsOnTaskId,
        )
        cursors[id] = created
        return created.copy()
    }

    /** Synchronizes active descriptors from TaskOrchestrator while preserving sibling cursors. */
    @Synchronized
    fun syncDescriptors(descriptors: List<CursorTaskDescriptor>, maxCursors: Int = 1000): List<ManagedCursor> {
        val activeTaskIds = descriptors.map { it.taskId }.toSet()
        cursors.values.filter { it.taskId !in activeTaskIds && !it.lifecycle.isTerminal }.forEach {
            it.lifecycle = CursorLifecycleState.COMPLETED
            it.actionState = CursorActionState.COMPLETED
            it.movementState = "stopped"
            it.physicalUiOwner = false
            locks.remove(it.cursorId)
            it.updatedAtMs = System.currentTimeMillis()
        }
        pruneTerminal()

        descriptors.forEach { d ->
            val shape = d.shape ?: CursorShape.CLASSIC_POINTER
            val style = d.style ?: shape.defaultStyle
            val existing = upsertForTask(
                taskId = d.taskId,
                label = d.label,
                colorHex = d.colorHex,
                targetX = d.targetXNorm,
                targetY = d.targetYNorm,
                isPrimary = d.isPrimary,
                preferredId = d.cursorId,
                preferredStyle = style,
                preferredShape = shape,
                agentName = d.agentName.ifBlank { d.label.substringBefore(':').ifBlank { "Jarvis" } },
                maxCursors = maxCursors,
                sizeScale = d.sizeScale,
                soundProfileName = d.soundProfileName,
                movementProfileName = d.movementProfileName,
                animationIntensity = d.animationIntensity,
                visible = d.visible,
                priority = d.priority,
                dependsOnTaskId = d.dependsOnTaskId,
            )
            cursors[existing.cursorId]?.let { c ->
                c.actionState = d.status
                c.progressPct = d.progressPct.coerceIn(0, 100)
                c.lifecycle = when (d.status) {
                    CursorActionState.COMPLETED -> CursorLifecycleState.COMPLETED
                    CursorActionState.ERROR -> CursorLifecycleState.FAILED
                    CursorActionState.CANCELLED -> CursorLifecycleState.CANCELLED
                    CursorActionState.WAITING -> CursorLifecycleState.ACTIVE
                    CursorActionState.MOVING, CursorActionState.WORD_NAV -> CursorLifecycleState.MOVING
                    CursorActionState.CLICKING, CursorActionState.DOUBLE_CLICKING,
                    CursorActionState.LONG_PRESSING, CursorActionState.TYPING,
                    CursorActionState.SELECTING, CursorActionState.DRAGGING -> CursorLifecycleState.INTERACTING
                    else -> CursorLifecycleState.ACTIVE
                }
                c.movementState = if (c.lifecycle == CursorLifecycleState.MOVING) "moving" else "idle"
                c.animationState = d.status.name.lowercase()
            }
        }
        return snapshot()
    }

    /**
     * Checks all conflict rules before permitting a cursor to perform an actual screen UI action:
     * 1. Dependency readiness
     * 2. Same-target / overlapping-bounds lock
     * 3. Coordinated single physical UI-mutation lock (no conflicting incompatible actions)
     * 4. Fresh screen coordinates check (detects if another cursor changed the screen)
     */
    @Synchronized
    fun checkAndAcquireInteractionLock(
        cursorId: String,
        packageName: String,
        screenSignature: String,
        targetSignature: String,
        bounds: Rect,
        action: CursorActionState,
        targetStillPresent: Boolean = true,
    ): CursorConflictCheck {
        val cursor = cursors[cursorId]
        if (!targetStillPresent) {
            return recordConflict(
                CursorConflictCheck(
                    allowed = false,
                    conflictType = CursorConflictType.TARGET_DISAPPEARED,
                    blockingCursorId = cursorId,
                    reason = "Target disappeared before interaction",
                ),
            )
        }
        if (cursor != null && cursor.dependsOnTaskId.isNotBlank()) {
            val dep = cursors.values.firstOrNull { it.taskId == cursor.dependsOnTaskId }
            if (dep != null && !dep.lifecycle.isTerminal && dep.lifecycle != CursorLifecycleState.IDLE) {
                cursor.waitingReason = "Waiting for ${dep.taskId}"
                return recordConflict(
                    CursorConflictCheck(
                        allowed = false,
                        conflictType = CursorConflictType.DEPENDENCY_PENDING,
                        blockingCursorId = dep.cursorId,
                        reason = "Task ${cursor.taskId} waits on ${dep.taskId}",
                    ),
                )
            }
        }
        if (currentScreenSignature.isNotBlank() && screenSignature.isNotBlank() && screenSignature != currentScreenSignature) {
            return recordConflict(
                CursorConflictCheck(
                    allowed = false,
                    conflictType = CursorConflictType.STALE_SCREEN_COORDINATES,
                    blockingCursorId = locks.keys.firstOrNull(),
                    reason = "Screen changed ($currentScreenSignature != $screenSignature); re-detection required",
                ),
            )
        }

        val requesterPriority = cursor?.priority ?: 1
        locks.values.firstOrNull { it.cursorId != cursorId }?.let { otherLock ->
            val overlap = boundsOverlap(bounds, otherLock.bounds)
            val sameTarget = targetSignature.isNotBlank() && otherLock.targetSignature == targetSignature
            if (sameTarget || overlap > 0.35f) {
                val otherPrio = cursors[otherLock.cursorId]?.priority ?: 1
                if (requesterPriority <= otherPrio) {
                    return recordConflict(
                        CursorConflictCheck(
                            allowed = false,
                            conflictType = CursorConflictType.SAME_TARGET_LOCKED,
                            blockingCursorId = otherLock.cursorId,
                            reason = "Target locked by ${otherLock.cursorId} (${otherLock.action.label})",
                        ),
                    )
                } else {
                    // Higher priority task safely preempts lower-priority lock before executing
                    releaseLock(otherLock.cursorId)
                }
            }
            if (isMutatingAction(action) && isMutatingAction(otherLock.action)) {
                val otherPrio = cursors[otherLock.cursorId]?.priority ?: 1
                if (requesterPriority <= otherPrio) {
                    return recordConflict(
                        CursorConflictCheck(
                            allowed = false,
                            conflictType = CursorConflictType.INCOMPATIBLE_UI_ACTION,
                            blockingCursorId = otherLock.cursorId,
                            reason = "${otherLock.cursorId} holds active UI lock for ${otherLock.action.label}",
                        ),
                    )
                } else {
                    releaseLock(otherLock.cursorId)
                }
            }
        }

        locks[cursorId] = CursorTargetLock(
            cursorId = cursorId,
            taskId = cursor?.taskId ?: "",
            packageName = packageName,
            screenSignature = screenSignature,
            targetSignature = targetSignature,
            bounds = Rect(bounds),
            action = action,
        )
        cursor?.physicalUiOwner = isMutatingAction(action)
        cursor?.waitingReason = ""
        if (screenSignature.isNotBlank()) currentScreenSignature = screenSignature
        return CursorConflictCheck(allowed = true)
    }

    /** Records a screen mutation caused by [cursorId], invalidating sibling stale coordinates. */
    @Synchronized
    fun notifyScreenMutated(cursorId: String, newScreenSignature: String) {
        currentScreenSignature = newScreenSignature
        locks.keys.filter { it != cursorId }.forEach { staleId ->
            locks.remove(staleId)
            cursors[staleId]?.let { c ->
                c.waitingReason = "Screen changed by $cursorId; refreshing target"
                c.physicalUiOwner = false
            }
        }
    }

    @Synchronized
    fun releaseLock(cursorId: String) {
        locks.remove(cursorId)
        cursors[cursorId]?.physicalUiOwner = false
    }

    /**
     * Hands off task ownership from one agent/cursor to another (e.g. Browser -> Research -> File -> Jarvis).
     * Validates target availability when [requiresTargetValidation] is true, and restores cleanly if rejected.
     */
    @Synchronized
    fun handoffTask(
        taskId: String,
        toAgentName: String,
        toCursorColorHex: String,
        toCursorId: String? = null,
        toShape: CursorShape = CursorShape.CLASSIC_POINTER,
        toStyle: CursorStyle = toShape.defaultStyle,
        transferredContext: Map<String, String> = emptyMap(),
        requiresTargetValidation: Boolean = false,
        targetValidationPassed: Boolean = true,
    ): CursorHandoffEvent? {
        val current = cursors.values.firstOrNull { it.taskId == taskId } ?: return null
        val fromAgent = current.agentName
        val fromCursorId = current.cursorId

        if (requiresTargetValidation && !targetValidationPassed) {
            current.waitingReason = "Handoff target validation failed; retained by $fromAgent"
            val failedEvent = CursorHandoffEvent(
                handoffId = "HO-${handoffCounter.getAndIncrement()}",
                taskId = taskId,
                fromAgent = fromAgent,
                toAgent = toAgentName,
                fromCursorId = fromCursorId,
                toCursorId = toCursorId ?: fromCursorId,
                transferredContext = transferredContext,
                targetValidated = false,
                recovered = true,
                note = "Post-handoff target validation failed; restored ownership to $fromAgent",
            )
            handoffs.add(failedEvent)
            return failedEvent
        }

        locks.remove(fromCursorId)
        val nextId = toCursorId?.takeIf { it.isNotBlank() } ?: fromCursorId
        val updated = current.copy(
            cursorId = nextId,
            agentName = toAgentName,
            colorHex = toCursorColorHex,
            shape = toShape,
            style = toStyle,
            label = "$toAgentName: Handoff",
            physicalUiOwner = false,
            waitingReason = "",
            handoffHistory = current.handoffHistory + "$fromAgent->$toAgentName",
            updatedAtMs = System.currentTimeMillis(),
        )
        if (nextId != fromCursorId) cursors.remove(fromCursorId)
        cursors[nextId] = updated

        val okEvent = CursorHandoffEvent(
            handoffId = "HO-${handoffCounter.getAndIncrement()}",
            taskId = taskId,
            fromAgent = fromAgent,
            toAgent = toAgentName,
            fromCursorId = fromCursorId,
            toCursorId = nextId,
            transferredContext = transferredContext,
            targetValidated = !requiresTargetValidation || targetValidationPassed,
            recovered = false,
            note = "Transferred ownership cleanly from $fromAgent ($fromCursorId) to $toAgentName ($nextId)",
        )
        handoffs.add(okEvent)
        return okEvent
    }

    @Synchronized
    fun updatePosition(cursorId: String, x: Float, y: Float, actionState: CursorActionState? = null) {
        cursors[cursorId]?.let {
            it.x = x
            it.y = y
            it.targetX = x
            it.targetY = y
            if (actionState != null) it.actionState = actionState
            it.updatedAtMs = System.currentTimeMillis()
        }
    }

    @Synchronized
    fun pauseTask(taskId: String): ManagedCursor? {
        val entry = cursors.values.firstOrNull { it.taskId == taskId } ?: return null
        if (entry.lifecycle.isTerminal) return entry.copy()
        entry.lifecycle = CursorLifecycleState.PAUSED
        entry.actionState = CursorActionState.WAITING
        entry.movementState = "paused"
        locks.remove(entry.cursorId)
        entry.physicalUiOwner = false
        entry.updatedAtMs = System.currentTimeMillis()
        return entry.copy()
    }

    @Synchronized
    fun resumeTask(taskId: String): ManagedCursor? {
        val entry = cursors.values.firstOrNull { it.taskId == taskId } ?: return null
        if (entry.lifecycle != CursorLifecycleState.PAUSED) return entry.copy()
        entry.lifecycle = CursorLifecycleState.ACTIVE
        entry.actionState = CursorActionState.PROCESSING
        entry.movementState = "active"
        entry.updatedAtMs = System.currentTimeMillis()
        return entry.copy()
    }

    @Synchronized
    fun completeTask(taskId: String): ManagedCursor? {
        val entry = cursors.values.firstOrNull { it.taskId == taskId } ?: return null
        entry.lifecycle = CursorLifecycleState.COMPLETED
        entry.actionState = CursorActionState.COMPLETED
        entry.movementState = "stopped"
        entry.animationState = "completed"
        entry.progressPct = 100
        entry.physicalUiOwner = false
        locks.remove(entry.cursorId)
        entry.updatedAtMs = System.currentTimeMillis()
        return entry.copy()
    }

    @Synchronized
    fun failTask(taskId: String): ManagedCursor? {
        val entry = cursors.values.firstOrNull { it.taskId == taskId } ?: return null
        entry.lifecycle = CursorLifecycleState.FAILED
        entry.actionState = CursorActionState.ERROR
        entry.movementState = "stopped"
        entry.animationState = "error"
        entry.physicalUiOwner = false
        locks.remove(entry.cursorId)
        entry.updatedAtMs = System.currentTimeMillis()
        return entry.copy()
    }

    @Synchronized
    fun cancelTask(taskId: String): ManagedCursor? {
        val entry = cursors.values.firstOrNull { it.taskId == taskId } ?: return null
        entry.lifecycle = CursorLifecycleState.CANCELLED
        entry.actionState = CursorActionState.CANCELLED
        entry.movementState = "stopped"
        entry.animationState = "cancelled"
        entry.physicalUiOwner = false
        locks.remove(entry.cursorId)
        entry.updatedAtMs = System.currentTimeMillis()
        return entry.copy()
    }

    @Synchronized
    fun setCursorVisibility(cursorId: String, visible: Boolean): ManagedCursor? {
        val entry = cursors[cursorId] ?: return null
        entry.visible = visible
        entry.updatedAtMs = System.currentTimeMillis()
        return entry.copy()
    }

    @Synchronized
    fun removeCursor(cursorId: String) {
        locks.remove(cursorId)
        cursors.remove(cursorId)
    }

    @Synchronized
    fun pruneTerminal(): Int {
        val before = cursors.size
        val expiredIds = cursors.values
            .filter { it.lifecycle.isTerminal || it.lifecycle == CursorLifecycleState.IDLE }
            .map { it.cursorId }
        expiredIds.forEach {
            locks.remove(it)
            cursors.remove(it)
        }
        return before - cursors.size
    }

    @Synchronized
    fun clearAll() {
        locks.clear()
        cursors.clear()
    }

    private fun recordConflict(check: CursorConflictCheck): CursorConflictCheck {
        conflictLog.add(check)
        while (conflictLog.size > 40) conflictLog.removeAt(0)
        return check
    }

    private fun isMutatingAction(action: CursorActionState): Boolean = action in setOf(
        CursorActionState.CLICKING,
        CursorActionState.DOUBLE_CLICKING,
        CursorActionState.LONG_PRESSING,
        CursorActionState.TYPING,
        CursorActionState.DRAGGING,
        CursorActionState.SCROLLING,
    )

    private fun boundsOverlap(a: Rect, b: Rect): Float {
        if (a.isEmpty || b.isEmpty) return 0f
        val left = maxOf(a.left, b.left)
        val top = maxOf(a.top, b.top)
        val right = minOf(a.right, b.right)
        val bottom = minOf(a.bottom, b.bottom)
        if (right <= left || bottom <= top) return 0f
        val inter = (right - left).toFloat() * (bottom - top).toFloat()
        val minArea = minOf(a.width().toFloat() * a.height(), b.width().toFloat() * b.height()).coerceAtLeast(1f)
        return (inter / minArea).coerceIn(0f, 1f)
    }
}
