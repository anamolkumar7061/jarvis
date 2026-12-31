package com.jarvis.assistant.cursor

import java.util.concurrent.CopyOnWriteArrayList

/**
 * Component #10 — Cursor State Manager.
 * Thread-safe 13-state FSM enforcing legal lifecycle transitions and notifying listeners.
 */
class CursorStateManager(initial: CursorLifecycleState = CursorLifecycleState.IDLE) {

    @Volatile
    var lifecycle: CursorLifecycleState = initial
        private set

    @Volatile
    var actionState: CursorActionState = CursorActionState.IDLE
        private set

    @Volatile
    var activeTaskId: String = ""
        private set

    private val listeners = CopyOnWriteArrayList<(CursorLifecycleState, CursorLifecycleState) -> Unit>()

    fun addListener(listener: (CursorLifecycleState, CursorLifecycleState) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (CursorLifecycleState, CursorLifecycleState) -> Unit) {
        listeners.remove(listener)
    }

    fun canTransition(from: CursorLifecycleState, to: CursorLifecycleState): Boolean {
        if (from == to) return true
        // Emergency reset / recovery / permission gating are always legal from non-IDLE states.
        if (to == CursorLifecycleState.IDLE && from == CursorLifecycleState.HIDING) return true
        if (to == CursorLifecycleState.CANCELLED || to == CursorLifecycleState.FAILED) return true
        if (to == CursorLifecycleState.RECOVERING || to == CursorLifecycleState.WAITING_FOR_PERMISSION) return true
        return ALLOWED[from]?.contains(to) == true
    }

    @Synchronized
    fun transition(to: CursorLifecycleState, action: CursorActionState? = null, taskId: String? = null): Boolean {
        val from = lifecycle
        if (!canTransition(from, to)) return false
        lifecycle = to
        if (action != null) actionState = action
        if (taskId != null) activeTaskId = taskId
        if (to == CursorLifecycleState.IDLE) {
            actionState = CursorActionState.IDLE
            activeTaskId = ""
        }
        if (from != to) {
            listeners.forEach { runCatching { it(from, to) } }
        }
        return true
    }

    @Synchronized
    fun forceIdle() {
        val from = lifecycle
        lifecycle = CursorLifecycleState.IDLE
        actionState = CursorActionState.IDLE
        activeTaskId = ""
        if (from != CursorLifecycleState.IDLE) {
            listeners.forEach { runCatching { it(from, CursorLifecycleState.IDLE) } }
        }
    }

    companion object {
        private val ALLOWED: Map<CursorLifecycleState, Set<CursorLifecycleState>> = mapOf(
            CursorLifecycleState.IDLE to setOf(
                CursorLifecycleState.INITIALIZING,
                CursorLifecycleState.ACTIVE,
                CursorLifecycleState.MOVING,
                CursorLifecycleState.WAITING_FOR_PERMISSION,
            ),
            CursorLifecycleState.INITIALIZING to setOf(
                CursorLifecycleState.ACTIVE,
                CursorLifecycleState.MOVING,
                CursorLifecycleState.HIDING,
                CursorLifecycleState.IDLE,
            ),
            CursorLifecycleState.ACTIVE to setOf(
                CursorLifecycleState.MOVING,
                CursorLifecycleState.INTERACTING,
                CursorLifecycleState.VERIFYING,
                CursorLifecycleState.PAUSED,
                CursorLifecycleState.COMPLETED,
                CursorLifecycleState.HIDING,
                CursorLifecycleState.IDLE,
            ),
            CursorLifecycleState.MOVING to setOf(
                CursorLifecycleState.ACTIVE,
                CursorLifecycleState.INTERACTING,
                CursorLifecycleState.VERIFYING,
                CursorLifecycleState.PAUSED,
                CursorLifecycleState.COMPLETED,
                CursorLifecycleState.HIDING,
            ),
            CursorLifecycleState.INTERACTING to setOf(
                CursorLifecycleState.ACTIVE,
                CursorLifecycleState.MOVING,
                CursorLifecycleState.VERIFYING,
                CursorLifecycleState.PAUSED,
                CursorLifecycleState.COMPLETED,
                CursorLifecycleState.HIDING,
            ),
            CursorLifecycleState.VERIFYING to setOf(
                CursorLifecycleState.ACTIVE,
                CursorLifecycleState.MOVING,
                CursorLifecycleState.INTERACTING,
                CursorLifecycleState.COMPLETED,
                CursorLifecycleState.HIDING,
            ),
            CursorLifecycleState.PAUSED to setOf(
                CursorLifecycleState.ACTIVE,
                CursorLifecycleState.MOVING,
                CursorLifecycleState.INTERACTING,
                CursorLifecycleState.HIDING,
            ),
            CursorLifecycleState.COMPLETED to setOf(
                CursorLifecycleState.HIDING,
                CursorLifecycleState.INITIALIZING,
                CursorLifecycleState.ACTIVE,
                CursorLifecycleState.IDLE,
            ),
            CursorLifecycleState.CANCELLED to setOf(
                CursorLifecycleState.HIDING,
                CursorLifecycleState.INITIALIZING,
                CursorLifecycleState.IDLE,
            ),
            CursorLifecycleState.FAILED to setOf(
                CursorLifecycleState.HIDING,
                CursorLifecycleState.RECOVERING,
                CursorLifecycleState.INITIALIZING,
                CursorLifecycleState.IDLE,
            ),
            CursorLifecycleState.RECOVERING to setOf(
                CursorLifecycleState.INITIALIZING,
                CursorLifecycleState.ACTIVE,
                CursorLifecycleState.HIDING,
                CursorLifecycleState.IDLE,
            ),
            CursorLifecycleState.WAITING_FOR_PERMISSION to setOf(
                CursorLifecycleState.INITIALIZING,
                CursorLifecycleState.ACTIVE,
                CursorLifecycleState.HIDING,
                CursorLifecycleState.IDLE,
            ),
            CursorLifecycleState.HIDING to setOf(
                CursorLifecycleState.IDLE,
                CursorLifecycleState.INITIALIZING,
                CursorLifecycleState.ACTIVE,
            ),
        )
    }
}
