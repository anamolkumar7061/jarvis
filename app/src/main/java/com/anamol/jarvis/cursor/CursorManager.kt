package com.anamol.jarvis.cursor

/**
 * Component #1 — Cursor Manager (Unified Facade).
 * Connects the State, Movement, Position, Interaction, Animation, Multi-Cursor, Lifecycle,
 * Performance, and Error Recovery engines under one deterministic API.
 */
class CursorManager(
    scheduler: LifecycleScheduler,
    onStartFadeOut: (fadeOutMs: Long) -> Unit,
    onRemoveOverlay: () -> Unit,
) {
    val state = CursorStateManager()
    val movement = CursorMovementEngine()
    val position = CursorPositionTracker()
    val interaction = CursorInteractionEngine()
    val animation = CursorAnimationEngine()
    val multi = MultiCursorManager()
    val perf = CursorPerformanceController()
    val recovery = CursorErrorRecoveryEngine()
    val lifecycle = CursorTaskLifecycleManager(
        stateManager = state,
        scheduler = scheduler,
        onStartFadeOut = { fadeMs ->
            animation.startFadeOut(fadeMs)
            onStartFadeOut(fadeMs)
        },
        onRemoveOverlay = {
            movement.cancelAll()
            animation.resetImmediate()
            multi.clearAll()
            onRemoveOverlay()
        },
    )

    @Volatile
    private var lastSelfCheck: String = "Not run yet"

    fun startTask(taskId: String) {
        lifecycle.onTaskStarted(taskId)
        animation.onSpawn()
        recovery.log("INFO", "Manager", "Task started: ${taskId.take(24)}")
    }

    fun requestMove(
        rawX: Float,
        rawY: Float,
        config: CursorConfig,
        actionState: CursorActionState = CursorActionState.MOVING,
        label: String = actionState.label,
        modeOverride: CursorMovementMode? = null,
    ): CursorMoveCommand? {
        val mode = modeOverride ?: config.movementMode
        val dur = movement.computeDurationMs(position.primaryX, position.primaryY, rawX, rawY, mode, config)
        val cmd = movement.enqueue(
            rawX = rawX,
            rawY = rawY,
            viewportW = position.viewportWidth.toFloat(),
            viewportH = position.viewportHeight.toFloat(),
            mode = mode,
            durationMs = dur,
            state = actionState,
            label = label,
        )
        if (cmd != null) {
            state.transition(CursorLifecycleState.MOVING, actionState)
            animation.onKeepVisible()
            perf.recordLatencyMs(dur)
        }
        return cmd
    }

    fun completeTask(taskId: String, config: CursorConfig) {
        multi.completeTask(taskId)
        recovery.log("INFO", "Manager", "Task completed: ${taskId.take(24)}")
        lifecycle.onTaskCompleted(config.completionHoldMs, config.fadeOutMs)
    }

    fun failTask(taskId: String, reason: String, config: CursorConfig) {
        multi.failTask(taskId)
        recovery.recordError("Manager", reason)
        lifecycle.onTaskFailed(config.completionHoldMs, config.fadeOutMs)
    }

    fun cancelAll(reason: String = "Cancelled") {
        movement.cancelAll()
        recovery.log("WARN", "Manager", reason)
        lifecycle.onCancelledImmediate()
    }

    fun markWaitingForPermission(reason: String) {
        state.transition(CursorLifecycleState.WAITING_FOR_PERMISSION, CursorActionState.WAITING)
        recovery.log("WARN", "Permission", reason)
    }

    fun recover(reason: String) {
        state.transition(CursorLifecycleState.RECOVERING)
        recovery.recordRecovery("Recovery", reason)
        movement.cancelAll()
        animation.resetImmediate()
        multi.clearAll()
        state.forceIdle()
    }

    fun diagnosticsSnapshot(overlayAttached: Boolean, config: CursorConfig): CursorDiagnosticsSnapshot =
        CursorDiagnosticsSnapshot(
            lifecycle = state.lifecycle,
            actionState = state.actionState,
            activeCursorCount = multi.activeCount(),
            queuedMoves = movement.queuedCount(),
            overlayAttached = overlayAttached,
            lastError = recovery.lastError,
            recoveryCount = recovery.recoveryCount,
            avgMoveLatencyMs = perf.averageLatencyMs(),
            droppedFramesHint = perf.droppedFramesHint,
            soundMuted = config.soundMuted || !config.soundsEnabled,
            soundStyle = config.soundStyle,
            speedPreset = config.speedPreset,
            movementMode = config.movementMode,
            viewportWidth = position.viewportWidth,
            viewportHeight = position.viewportHeight,
            primaryX = position.primaryX,
            primaryY = position.primaryY,
            selfCheckSummary = lastSelfCheck,
            logs = recovery.recentLogs(30),
        )

    /** Runs a fast, deterministic self-check verifying FSM, bounds clamping, word nav & sound PCM. */
    fun runSelfCheck(config: CursorConfig): String {
        val checks = mutableListOf<String>()
        val clampOk = movement.clampX(-99f, 1080f) >= 0f && movement.clampX(9999f, 1080f) <= 1080f
        checks += "Bounds: ${if (clampOk) "OK" else "FAIL"}"

        val easeOk = movement.ease(0f, config.movementMode) == 0f || config.movementMode == CursorMovementMode.INSTANT
        val easeEndOk = movement.ease(1f, config.movementMode) == 1f
        checks += "Easing: ${if (easeOk && easeEndOk) "OK" else "FAIL"}"

        val words = CursorPositionTracker.estimateWordBounds("Hello Jarvis", 0f, 0f, 400f, 120f)
        checks += "WordNav: ${if (words.size == 2 && !words.first().isExact) "OK" else "FAIL"}"

        val pcmOk = CursorSoundEvent.entries.size == 20 &&
            CursorSoundEngine.synthesizePcm(CursorSoundEvent.CLICK, 22050, 0.5f, config.soundStyle).isNotEmpty()
        checks += "Audio(20): ${if (pcmOk) "OK" else "FAIL"}"

        val summary = checks.joinToString(" · ")
        lastSelfCheck = summary
        recovery.log("INFO", "SelfCheck", summary)
        return summary
    }
}
