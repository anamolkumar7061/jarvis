package com.jarvis.assistant.cursor

/**
 * Deterministic scheduling seam so [CursorTaskLifecycleManager] works identically on
 * Android Handler main looper and pure-JVM unit tests (no sleeps or flaky timers).
 */
interface LifecycleScheduler {
    fun postDelayed(delayMs: Long, action: Runnable)
    fun cancel(action: Runnable)
}

/**
 * Component #9 — Cursor Task Lifecycle Manager (PART B hardened).
 * Enforces: start → active/moving/interacting/verifying → completionHoldMs (default 400ms, 300–500ms)
 * → HIDING + fadeOutMs (default 200ms, 150–250ms) → overlay removal & resource release → IDLE.
 * Stops movement & non-terminal audio immediately when a task finishes, fails, or is cancelled.
 */
class CursorTaskLifecycleManager(
    private val stateManager: CursorStateManager,
    private val scheduler: LifecycleScheduler,
    private val onStartFadeOut: (fadeOutMs: Long) -> Unit,
    private val onRemoveOverlay: () -> Unit,
    private val onStopMovementAndTransientAudio: () -> Unit = {},
) {
    private var holdRunnable: Runnable? = null
    private var removeRunnable: Runnable? = null

    @Synchronized
    fun onTaskStarted(taskId: String) {
        cancelPending()
        stateManager.transition(CursorLifecycleState.INITIALIZING, CursorActionState.WAITING, taskId)
        stateManager.transition(CursorLifecycleState.ACTIVE, CursorActionState.MOVING, taskId)
    }

    @Synchronized
    fun onVerifying(label: String = "Verifying…") {
        stateManager.transition(CursorLifecycleState.VERIFYING, CursorActionState.PROCESSING)
    }

    @Synchronized
    fun onPaused() {
        cancelPending()
        onStopMovementAndTransientAudio()
        stateManager.transition(CursorLifecycleState.PAUSED, CursorActionState.WAITING)
    }

    @Synchronized
    fun onTaskCompleted(holdMs: Long = 400L, fadeOutMs: Long = 200L) {
        cancelPending()
        onStopMovementAndTransientAudio()
        stateManager.transition(CursorLifecycleState.COMPLETED, CursorActionState.COMPLETED)
        scheduleHide(holdMs.coerceIn(0L, 3000L), fadeOutMs.coerceIn(50L, 1200L))
    }

    @Synchronized
    fun onTaskFailed(holdMs: Long = 400L, fadeOutMs: Long = 200L) {
        cancelPending()
        onStopMovementAndTransientAudio()
        stateManager.transition(CursorLifecycleState.FAILED, CursorActionState.ERROR)
        scheduleHide(holdMs.coerceIn(0L, 3000L), fadeOutMs.coerceIn(50L, 1200L))
    }

    /** Immediate cleanup for user cancel, Accessibility interrupt, or service disconnect. */
    @Synchronized
    fun onCancelledImmediate() {
        cancelPending()
        onStopMovementAndTransientAudio()
        stateManager.transition(CursorLifecycleState.CANCELLED, CursorActionState.CANCELLED)
        onRemoveOverlay()
        stateManager.forceIdle()
    }

    /** Smooth fade-out triggered by explicit hide or idle expiration. */
    @Synchronized
    fun scheduleIdleHide(delayMs: Long, fadeOutMs: Long) {
        cancelPending()
        val r = Runnable { beginFadeOut(fadeOutMs.coerceIn(50L, 1200L)) }
        holdRunnable = r
        scheduler.postDelayed(delayMs.coerceIn(0L, 10000L), r)
    }

    @Synchronized
    fun cancelPending() {
        holdRunnable?.let { scheduler.cancel(it) }
        removeRunnable?.let { scheduler.cancel(it) }
        holdRunnable = null
        removeRunnable = null
    }

    private fun scheduleHide(holdMs: Long, fadeOutMs: Long) {
        val r = Runnable { beginFadeOut(fadeOutMs) }
        holdRunnable = r
        if (holdMs == 0L) {
            r.run()
        } else {
            scheduler.postDelayed(holdMs, r)
        }
    }

    @Synchronized
    private fun beginFadeOut(fadeOutMs: Long) {
        holdRunnable = null
        if (stateManager.lifecycle == CursorLifecycleState.IDLE) return
        stateManager.transition(CursorLifecycleState.HIDING)
        onStartFadeOut(fadeOutMs)
        val finish = Runnable {
            synchronized(this@CursorTaskLifecycleManager) {
                removeRunnable = null
                onRemoveOverlay()
                stateManager.forceIdle()
            }
        }
        removeRunnable = finish
        scheduler.postDelayed(fadeOutMs, finish)
    }
}
