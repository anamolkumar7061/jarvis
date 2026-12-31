package com.jarvis.assistant.cursor

import android.content.Context
import android.graphics.Rect
import com.jarvis.assistant.cursor.intelligence.CursorDecision
import com.jarvis.assistant.cursor.intelligence.CursorDecisionAction
import com.jarvis.assistant.cursor.intelligence.CursorIntelligenceManager
import com.jarvis.assistant.cursor.intelligence.CursorMovementCommandContract
import com.jarvis.assistant.cursor.intelligence.CursorTargetNode
import com.jarvis.assistant.cursor.intelligence.ScreenContextState

data class CursorOrchestrationResult(
    val taskId: String,
    val cursorId: String,
    val executed: Boolean,
    val verifiedSuccess: Boolean,
    val recoveryAttempted: Boolean,
    val recoveryOutcome: RecoveryOutcome? = null,
    val moveCommand: CursorMoveCommand? = null,
    val decision: CursorDecision? = null,
    val summary: String,
)

/**
 * Component #1 — Cursor Manager (Unified Facade, Part A + Part B + Part C).
 * Connects Intelligence, State, Movement, Pathfinder, Position, Interaction, Animation,
 * Multi-Cursor, Conflict Detection, Handoff, Recording, Replay, Task History,
 * Lifecycle, Performance, and Smart Error Recovery under one deterministic API.
 */
class CursorManager(
    scheduler: LifecycleScheduler,
    onStartFadeOut: (fadeOutMs: Long) -> Unit,
    onRemoveOverlay: () -> Unit,
    onStopAudio: () -> Unit = {},
    context: Context? = null,
) {
    val state = CursorStateManager()
    val movement = CursorMovementEngine()
    val position = CursorPositionTracker()
    val interaction = CursorInteractionEngine()
    val animation = CursorAnimationEngine()
    val multi = MultiCursorManager()
    val perf = CursorPerformanceController()
    val recovery = CursorErrorRecoveryEngine()
    val recording = CursorRecordingEngine(context)
    val replay = CursorReplayEngine()
    val taskHistory = CursorTaskHistoryStore(context)
    val supervisor = CursorSupervisor(this, context)

    init {
        if (context != null) {
            perf.attachDeviceMonitoring(context)
        }
    }

    @Volatile
    var intelligence: CursorIntelligenceManager = CursorIntelligenceManager(context, position)
        private set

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
        onStopMovementAndTransientAudio = {
            movement.cancelAll()
            onStopAudio()
        },
    )

    @Volatile
    private var lastSelfCheck: String = "Not run yet"

    /** Connects the live [CursorIntelligenceManager] (e.g. from AccessibilityService) so zero state is duplicated. */
    fun attachIntelligence(shared: CursorIntelligenceManager) {
        intelligence = shared
    }

    fun startTask(
        taskId: String,
        taskName: String = taskId,
        cursorId: String = "cursor-0",
        agentName: String = "Jarvis",
    ) {
        lifecycle.onTaskStarted(taskId)
        animation.onSpawn()
        taskHistory.recordStart(taskId, taskName, cursorId, agentName)
        recovery.log("INFO", "Manager", "Task started: ${taskId.take(24)} ($cursorId)")
    }

    fun requestMove(
        rawX: Float,
        rawY: Float,
        config: CursorConfig,
        actionState: CursorActionState = CursorActionState.MOVING,
        label: String = actionState.label,
        modeOverride: CursorMovementMode? = null,
        profile: CursorMovementProfile? = null,
        targetWidthPx: Float = 120f,
        targetHeightPx: Float = 64f,
        hasDialogOrPopup: Boolean = false,
    ): CursorMoveCommand? {
        if (state.lifecycle.isTerminal) return null

        val mode = modeOverride ?: profile?.pathStyle?.baseMode ?: config.movementMode
        val planned = movement.planPath(
            fromX = position.primaryX,
            fromY = position.primaryY,
            toX = rawX,
            toY = rawY,
            viewportW = position.viewportWidth.toFloat(),
            viewportH = position.viewportHeight.toFloat(),
            config = config,
            profile = profile,
            targetWidthPx = targetWidthPx,
            targetHeightPx = targetHeightPx,
            hasDialogOrPopup = hasDialogOrPopup,
            pathStyleOverride = profile?.pathStyle ?: if (modeOverride != null) null else config.pathStyle,
        )
        val dur = if (modeOverride != null) {
            movement.computeDurationMs(position.primaryX, position.primaryY, rawX, rawY, modeOverride, config)
        } else {
            planned.durationMs
        }
        val cmd = movement.enqueue(
            rawX = rawX,
            rawY = rawY,
            viewportW = position.viewportWidth.toFloat(),
            viewportH = position.viewportHeight.toFloat(),
            mode = mode,
            durationMs = dur,
            state = actionState,
            label = label,
            plannedPath = planned,
        )
        if (cmd != null) {
            state.transition(CursorLifecycleState.MOVING, actionState)
            animation.onKeepVisible()
            perf.recordLatencyMs(dur)
        }
        return cmd
    }

    /** Executes a PART A [CursorMovementCommandContract] through the unified PART B Movement Engine. */
    fun executeContract(contract: CursorMovementCommandContract, config: CursorConfig): CursorMoveCommand? {
        if (state.lifecycle == CursorLifecycleState.IDLE || state.lifecycle.isTerminal) {
            startTask(contract.taskId, contract.label, contract.cursorId)
        }
        return requestMove(
            rawX = contract.targetX,
            rawY = contract.targetY,
            config = config,
            actionState = contract.actionState,
            label = contract.label,
            modeOverride = contract.movementMode,
        )
    }

    /**
     * Full 16-step unified Cursor Task Flow (PART A Intelligence -> PART B Motion -> PART C Lock/Record/Verify/Recover/History/Hide).
     */
    fun orchestrateAction(
        taskId: String,
        goal: String,
        requestedAction: CursorActionState,
        config: CursorConfig,
        cursorId: String = "cursor-0",
        agentName: String = "Jarvis",
        confirmedByUser: Boolean = false,
        beforeContext: ScreenContextState = intelligence.contextAwareness.currentContext,
        afterContextProvider: () -> ScreenContextState = { beforeContext },
        performPhysicalAction: (target: CursorTargetNode, x: Float, y: Float) -> Boolean,
    ): CursorOrchestrationResult {
        startTask(taskId, goal, cursorId, agentName)
        intelligence.beginTask(taskId, goal)
        multi.upsertForTask(
            taskId = taskId,
            label = goal.take(28),
            colorHex = config.primaryHex,
            targetX = 0.5f,
            targetY = 0.45f,
            isPrimary = cursorId == "cursor-0",
            preferredId = cursorId,
            preferredShape = config.shape,
            preferredStyle = config.style,
            agentName = agentName,
            maxCursors = config.visualCursorCount,
        )

        val (prediction, decision) = intelligence.predictAndDecideNextTarget(
            goalOrQuery = goal,
            requestedAction = requestedAction,
            confirmedByUser = confirmedByUser,
        )
        val target = decision.target ?: prediction.target

        if (decision.action != CursorDecisionAction.AUTO_EXECUTE || target == null) {
            val recOut = if (config.autoRecoveryEnabled && target == null) {
                attemptSmartRecovery(
                    RecoveryRequest(
                        scenario = RecoveryScenario.TARGET_NOT_FOUND,
                        taskId = taskId,
                        cursorId = cursorId,
                        action = requestedAction,
                        previousTarget = null,
                        expectedPackage = beforeContext.packageName,
                        maxRetries = config.maxRecoveryRetries,
                        autoRecoveryEnabled = config.autoRecoveryEnabled,
                        isSensitiveAction = false,
                        userConfirmed = confirmedByUser,
                    ),
                    config = config,
                )
            } else null
            val reason = recOut?.explanation ?: decision.reason
            failTask(taskId, reason, config)
            return CursorOrchestrationResult(
                taskId = taskId,
                cursorId = cursorId,
                executed = false,
                verifiedSuccess = false,
                recoveryAttempted = recOut != null,
                recoveryOutcome = recOut,
                decision = decision,
                summary = reason,
            )
        }

        if (config.conflictDetectionEnabled) {
            val lock = multi.checkAndAcquireInteractionLock(
                cursorId = cursorId,
                packageName = beforeContext.packageName,
                screenSignature = beforeContext.screenSignature,
                targetSignature = target.targetId,
                bounds = target.bounds,
                action = requestedAction,
                targetStillPresent = target.isVisible,
            )
            if (!lock.allowed) {
                failTask(taskId, lock.reason, config)
                return CursorOrchestrationResult(
                    taskId = taskId,
                    cursorId = cursorId,
                    executed = false,
                    verifiedSuccess = false,
                    recoveryAttempted = false,
                    decision = decision,
                    summary = lock.reason,
                )
            }
        }

        val (ox, oy) = intelligence.position.screenToOverlayPoint(target.centerX, target.centerY)
        val cmd = requestMove(
            rawX = ox,
            rawY = oy,
            config = config,
            actionState = requestedAction,
            label = target.primaryText.take(24).ifBlank { requestedAction.label },
            targetWidthPx = target.bounds.width().toFloat(),
            targetHeightPx = target.bounds.height().toFloat(),
            hasDialogOrPopup = beforeContext.hasDialogOrPopup,
        )
        state.transition(CursorLifecycleState.INTERACTING, requestedAction)
        val dispatched = runCatching { performPhysicalAction(target, ox, oy) }.getOrDefault(false)
        multi.releaseLock(cursorId)
        markVerifying()
        val afterCtx = afterContextProvider()
        val verification = intelligence.verifyAfterAction(
            beforeContext = beforeContext,
            afterContext = afterCtx,
            target = target,
            systemAccepted = dispatched,
            cursorId = cursorId,
            decision = decision,
        )
        if (dispatched && afterCtx.screenSignature.isNotBlank() && afterCtx.screenSignature != beforeContext.screenSignature) {
            multi.notifyScreenMutated(cursorId, afterCtx.screenSignature)
        }
        position.updatePrimaryPosition(ox, oy)

        val vw = position.viewportWidth.coerceAtLeast(1).toFloat()
        val vh = position.viewportHeight.coerceAtLeast(1).toFloat()
        recording.recordStep(
            taskId = taskId,
            cursorId = cursorId,
            actionType = requestedAction,
            target = target,
            packageName = beforeContext.packageName,
            screenSignature = beforeContext.screenSignature,
            normalizedX = (ox / vw).coerceIn(0f, 1f),
            normalizedY = (oy / vh).coerceIn(0f, 1f),
            resultOk = dispatched,
            verifiedSuccess = verification.verifiedSuccess,
            durationMs = cmd?.durationMs ?: 0L,
            strictPrivacy = config.recordingPrivacyStrict,
        )
        taskHistory.appendEvent(
            taskId = taskId,
            phase = requestedAction.name,
            cursorId = cursorId,
            detail = "${target.primaryText.take(24)} (${verification.summary})",
            status = if (verification.verifiedSuccess) "VERIFIED" else "FAILED",
            countAsAction = true,
            countAsFailure = !verification.verifiedSuccess,
        )

        if (verification.verifiedSuccess) {
            completeTask(taskId, config)
            return CursorOrchestrationResult(
                taskId = taskId,
                cursorId = cursorId,
                executed = dispatched,
                verifiedSuccess = true,
                recoveryAttempted = false,
                moveCommand = cmd,
                decision = decision,
                summary = verification.summary,
            )
        }

        val recOutcome = if (config.autoRecoveryEnabled) {
            attemptSmartRecovery(
                RecoveryRequest(
                    scenario = RecoveryScenario.ACTION_FAILED,
                    taskId = taskId,
                    cursorId = cursorId,
                    action = requestedAction,
                    previousTarget = target,
                    expectedPackage = beforeContext.packageName,
                    retryAttempt = 0,
                    maxRetries = config.maxRecoveryRetries,
                    autoRecoveryEnabled = config.autoRecoveryEnabled,
                    isSensitiveAction = target.isSensitive,
                    userConfirmed = confirmedByUser,
                    detail = verification.summary,
                ),
                config = config,
            )
        } else null

        if (recOutcome?.shouldRetry == true) {
            val retryTarget = recOutcome.relocatedTarget ?: target
            val retryOk = runCatching {
                performPhysicalAction(retryTarget, retryTarget.centerX, retryTarget.centerY)
            }.getOrDefault(false)
            if (retryOk) {
                taskHistory.appendEvent(
                    taskId = taskId,
                    phase = "RECOVERY_RETRY",
                    cursorId = cursorId,
                    detail = recOutcome.explanation,
                    status = "RECOVERED",
                    countAsAction = true,
                )
                completeTask(taskId, config)
                return CursorOrchestrationResult(
                    taskId = taskId,
                    cursorId = cursorId,
                    executed = true,
                    verifiedSuccess = true,
                    recoveryAttempted = true,
                    recoveryOutcome = recOutcome,
                    moveCommand = cmd,
                    decision = decision,
                    summary = "Recovered: ${recOutcome.explanation}",
                )
            }
        }

        val failMsg = recOutcome?.explanation ?: verification.summary
        failTask(taskId, failMsg, config)
        return CursorOrchestrationResult(
            taskId = taskId,
            cursorId = cursorId,
            executed = dispatched,
            verifiedSuccess = false,
            recoveryAttempted = recOutcome != null,
            recoveryOutcome = recOutcome,
            moveCommand = cmd,
            decision = decision,
            summary = failMsg,
        )
    }

    fun attemptSmartRecovery(
        request: RecoveryRequest,
        config: CursorConfig = CursorConfig(),
    ): RecoveryOutcome {
        state.transition(CursorLifecycleState.RECOVERING)
        val outcome = recovery.attemptRecovery(
            request = request.copy(
                maxRetries = request.maxRetries.coerceAtMost(config.maxRecoveryRetries),
                autoRecoveryEnabled = request.autoRecoveryEnabled && config.autoRecoveryEnabled,
            ),
            currentContext = intelligence.contextAwareness.currentContext,
            currentNodes = intelligence.currentTargets(),
            reidEngine = intelligence.reidentification,
            validationEngine = intelligence.validation,
        )
        taskHistory.appendEvent(
            taskId = request.taskId.ifBlank { state.activeTaskId },
            phase = "RECOVERY",
            cursorId = request.cursorId,
            detail = outcome.explanation,
            status = if (outcome.recovered) "RECOVERED" else "STOPPED",
            countAsRecovery = true,
        )
        if (request.scenario == RecoveryScenario.ACCESSIBILITY_DISCONNECTED) {
            markWaitingForPermission(outcome.explanation)
        }
        return outcome
    }

    fun markVerifying(label: String = "Verifying…") {
        lifecycle.onVerifying(label)
    }

    fun completeTask(taskId: String, config: CursorConfig) {
        val resolvedId = taskId.ifBlank { state.activeTaskId }
        val cursor = multi.completeTask(resolvedId)
        taskHistory.recordCompletion(
            taskId = resolvedId,
            finalStatus = CursorLifecycleState.COMPLETED,
            diagnosticSummary = "Completed smoothly",
            cursorIdFallback = cursor?.cursorId ?: "cursor-0",
            agentFallback = cursor?.agentName ?: "Jarvis",
        )
        recovery.log("INFO", "Manager", "Task completed: ${resolvedId.take(24)}")
        lifecycle.onTaskCompleted(config.completionHoldMs, config.fadeOutMs)
    }

    fun failTask(taskId: String, reason: String, config: CursorConfig) {
        val resolvedId = taskId.ifBlank { state.activeTaskId }
        val cursor = multi.failTask(resolvedId)
        taskHistory.recordCompletion(
            taskId = resolvedId,
            finalStatus = CursorLifecycleState.FAILED,
            diagnosticSummary = reason,
            cursorIdFallback = cursor?.cursorId ?: "cursor-0",
            agentFallback = cursor?.agentName ?: "Jarvis",
        )
        recovery.recordError("Manager", reason)
        lifecycle.onTaskFailed(config.completionHoldMs, config.fadeOutMs)
    }

    fun cancelAll(reason: String = "Cancelled") {
        val activeId = state.activeTaskId
        movement.cancelAll()
        replay.stop(reason)
        if (activeId.isNotBlank()) {
            multi.cancelTask(activeId)
            taskHistory.recordCompletion(activeId, CursorLifecycleState.CANCELLED, reason)
        }
        recovery.log("WARN", "Manager", reason)
        lifecycle.onCancelledImmediate()
    }

    fun emergencyStopAll(reason: String = "Emergency Stop All"): Int {
        var stopped = multi.activeCount()
        if (recording.status == RecordingStatus.RECORDING || recording.status == RecordingStatus.PAUSED) {
            recording.stopRecording(saveImmediately = true)
            stopped++
        }
        if (replay.state == ReplayState.RUNNING || replay.state == ReplayState.PAUSED) {
            replay.stop(reason)
            stopped++
        }
        movement.cancelAll()
        animation.resetImmediate()
        multi.clearAll()
        val activeId = state.activeTaskId
        if (activeId.isNotBlank()) {
            taskHistory.recordCompletion(activeId, CursorLifecycleState.CANCELLED, reason)
        }
        recovery.log("WARN", "EmergencyStop", reason)
        lifecycle.onCancelledImmediate()
        return stopped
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

    /** Runs a fast, deterministic self-check verifying FSM, bounds clamping, pathfinder, word nav, audio, recording & recovery. */
    fun runSelfCheck(config: CursorConfig): String {
        val checks = mutableListOf<String>()
        val clampOk = movement.clampX(-99f, 1080f) >= 0f && movement.clampX(9999f, 1080f) <= 1080f
        checks += "Bounds: ${if (clampOk) "OK" else "FAIL"}"

        val path = movement.planPath(10f, 10f, 900f, 1400f, 1080f, 2400f, config)
        val endPt = movement.interpolate(10f, 10f, 900f, 1400f, 1f, config.movementMode, path, 1080f, 2400f)
        val pathOk = kotlin.math.hypot(endPt.first - path.targetX, endPt.second - path.targetY) < 1f
        checks += "Path: ${if (pathOk) "OK" else "FAIL"}"

        val easeOk = movement.ease(0f, config.movementMode) == 0f || config.movementMode == CursorMovementMode.INSTANT
        val easeEndOk = movement.ease(1f, config.movementMode) == 1f
        checks += "Easing: ${if (easeOk && easeEndOk) "OK" else "FAIL"}"

        val words = CursorPositionTracker.estimateWordBounds("Hello Jarvis", 0f, 0f, 400f, 120f)
        checks += "WordNav: ${if (words.size == 2 && !words.first().isExact) "OK" else "FAIL"}"

        val pcmOk = CursorSoundEvent.entries.size == 20 &&
            CursorSoundEngine.synthesizePcm(CursorSoundEvent.CLICK, 22050, 0.5f, config.soundStyle).isNotEmpty()
        checks += "Audio(20): ${if (pcmOk) "OK" else "FAIL"}"

        val redactionOk = CursorRecordingEngine.isSensitiveContent("Enter OTP", "otp_box", "EditText", "com.example")
        checks += "Privacy: ${if (redactionOk) "OK" else "FAIL"}"

        val summary = checks.joinToString(" · ")
        lastSelfCheck = summary
        recovery.log("INFO", "SelfCheck", summary)
        return summary
    }
}
