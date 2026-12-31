package com.jarvis.assistant.cursor.intelligence

import android.content.Context
import com.jarvis.assistant.cursor.CursorActionState
import com.jarvis.assistant.cursor.CursorMovementMode
import com.jarvis.assistant.cursor.CursorPositionTracker

/**
 * Component #1 — Cursor Intelligence Manager (Unified Part A Coordinator).
 * Implements [CursorAgentInterface] and orchestrates Detection, Prediction, Context Awareness,
 * Position Tracking, Validation, Memory, Interaction History, Decisioning, Task Context,
 * Re-identification, Confidence Scoring, and Word-by-Word Text Navigation while providing clean
 * contracts for Part B (Movement & Sound) and Part C (Multi-Cursor & Analytics).
 */
class CursorIntelligenceManager(
    context: Context? = null,
    positionTracker: CursorPositionTracker = CursorPositionTracker(),
) : CursorAgentInterface {

    val detection = SmartTargetDetectionEngine()
    val contextAwareness = ContextAwarenessEngine()
    val taskContext = CursorTaskContextManager()
    val confidence = CursorConfidenceManager()
    val prediction = TargetPredictionEngine(confidence)
    val position = PositionTrackingEngine(positionTracker)
    val validation = TargetValidationEngine()
    val memory = CursorMemoryManager(context)
    val history = InteractionHistoryManager()
    val decisionEngine = CursorDecisionEngine()
    val reidentification = TargetReidentificationEngine()
    val wordNavigation = WordNavigationEngine(positionTracker)

    @Volatile
    private var latestTargets: List<CursorTargetNode> = emptyList()

    @Volatile
    private var lastPrediction: TargetPrediction? = null

    @Volatile
    private var lastValidation: TargetValidationResult? = null

    @Volatile
    private var lastDecision: CursorDecision? = null

    @Volatile
    private var lastReidentification: ReidentificationResult? = null

    @Volatile
    private var activeCursorIds: List<String> = listOf("cursor-0")

    override fun beginTask(taskId: String, goal: String): CursorTaskContext {
        return taskContext.startTask(taskId, goal)
    }

    override fun updateScreenContext(
        newContext: ScreenContextState,
        nodes: List<CursorTargetNode>,
    ): ContextChangeReport {
        position.updateEnvironment(
            viewportWidthPx = newContext.viewportWidthPx,
            viewportHeightPx = newContext.viewportHeightPx,
            density = newContext.density,
            rotation = newContext.rotation,
            insetTopPx = newContext.insetTopPx,
            insetBottomPx = newContext.insetBottomPx,
            imeBottomPx = newContext.imeBottomPx,
        )
        val report = contextAwareness.update(newContext)
        latestTargets = nodes.filter { !it.isSensitive }
        if (report.changes.any {
                it == ContextChangeType.APP_CHANGED ||
                    it == ContextChangeType.SCREEN_CHANGED ||
                    it == ContextChangeType.WINDOW_CHANGED ||
                    it == ContextChangeType.DIALOG_CHANGED ||
                    it == ContextChangeType.LAYOUT_CHANGED
            }
        ) {
            taskContext.onScreenTransitioned()
        }
        // If targets are freshly supplied for the updated context, coordinates for THOSE fresh nodes are now valid.
        if (nodes.isNotEmpty() || !report.coordinatesInvalidated) {
            contextAwareness.markCoordinatesFresh()
        }
        return report
    }

    fun currentTargets(): List<CursorTargetNode> = latestTargets

    override fun predictAndDecideNextTarget(
        goalOrQuery: String,
        requestedAction: CursorActionState,
        confirmedByUser: Boolean,
    ): Pair<TargetPrediction, CursorDecision> {
        val ctx = contextAwareness.currentContext
        val pred = prediction.predict(
            query = goalOrQuery,
            requestedAction = requestedAction,
            candidates = latestTargets,
            context = ctx,
            contextFresh = contextAwareness.coordinatesValid,
            taskContext = taskContext.activeTask,
            memoryLookup = { node -> memory.findForTarget(node) },
        )
        lastPrediction = pred

        val valResult = validation.validateBeforeAction(
            target = pred.target,
            requestedAction = taskContext.activeStepOrAdHoc(goalOrQuery, requestedAction).desiredAction,
            currentContext = ctx,
            coordinatesValid = contextAwareness.coordinatesValid,
            confirmedByUser = confirmedByUser,
        )
        lastValidation = valResult

        val dec = decisionEngine.decide(
            prediction = pred,
            validation = valResult,
            requestedAction = taskContext.activeStepOrAdHoc(goalOrQuery, requestedAction).desiredAction,
        )
        lastDecision = dec
        return pred to dec
    }

    fun validateDirectNode(
        target: CursorTargetNode?,
        requestedAction: CursorActionState,
        confirmedByUser: Boolean = false,
    ): TargetValidationResult {
        val res = validation.validateBeforeAction(
            target = target,
            requestedAction = requestedAction,
            currentContext = contextAwareness.currentContext,
            coordinatesValid = contextAwareness.coordinatesValid,
            confirmedByUser = confirmedByUser,
        )
        lastValidation = res
        return res
    }

    fun reidentifyTarget(previous: CursorTargetNode): ReidentificationResult {
        val result = reidentification.reidentify(previous, latestTargets)
        lastReidentification = result
        return result
    }

    override fun verifyAfterAction(
        beforeContext: ScreenContextState,
        afterContext: ScreenContextState,
        target: CursorTargetNode?,
        systemAccepted: Boolean,
        cursorId: String,
        decision: CursorDecision?,
    ): PostActionVerification {
        val verification = validation.verifyAfterAction(
            beforeContext = beforeContext,
            afterContext = afterContext,
            beforeTarget = target,
            afterTargets = latestTargets,
            systemAccepted = systemAccepted,
        )
        val activeTask = taskContext.activeTask
        history.record(
            taskId = activeTask?.taskId ?: "ad-hoc",
            cursorId = cursorId,
            packageName = afterContext.packageName.ifBlank { beforeContext.packageName },
            target = target,
            action = decision?.requestedAction ?: CursorActionState.CLICKING,
            confidence = decision?.confidence?.score ?: lastPrediction?.confidence?.score ?: 0f,
            decisionAction = decision?.action ?: CursorDecisionAction.AUTO_EXECUTE,
            dispatched = systemAccepted,
            verifiedSuccess = verification.verifiedSuccess,
            detail = verification.summary,
        )
        if (target != null) {
            memory.recordInteraction(
                target = target,
                screenSignature = beforeContext.screenSignature,
                viewportWidth = beforeContext.viewportWidthPx,
                viewportHeight = beforeContext.viewportHeightPx,
                success = verification.verifiedSuccess,
            )
        }
        if (verification.verifiedSuccess && activeTask != null) {
            // `afterContext` has already been captured and reflected, so do not lock the next step
            // behind a pending screen-change gate after the transition already arrived.
            taskContext.markCurrentStepCompleted(waitForNextScreen = false)
        }
        return verification
    }

    override fun buildMovementCommand(
        decision: CursorDecision,
        cursorId: String,
        mode: CursorMovementMode,
    ): CursorMovementCommandContract? {
        if (decision.action != CursorDecisionAction.AUTO_EXECUTE) return null
        val target = decision.target ?: return null
        val (ox, oy) = position.screenToOverlayPoint(target.centerX, target.centerY)
        val prio = when {
            target.targetType == CursorTargetType.POPUP_OR_DIALOG -> MovementPriority.HIGH
            decision.confidence.level == CursorConfidenceLevel.HIGH -> MovementPriority.NORMAL
            else -> MovementPriority.LOW
        }
        return CursorMovementCommandContract(
            cursorId = cursorId,
            taskId = taskContext.activeTask?.taskId ?: "ad-hoc",
            targetX = ox,
            targetY = oy,
            actionState = decision.requestedAction,
            label = target.primaryText.take(24).ifBlank { decision.requestedAction.label },
            movementMode = mode,
            priority = prio,
            sourceMethod = target.detectionMethod,
            confidence = decision.confidence.score,
        )
    }

    fun registerActiveCursors(cursorIds: List<String>) {
        activeCursorIds = cursorIds.ifEmpty { listOf("cursor-0") }
    }

    override fun exportPartCContext(): PartCEngineContext {
        val recent = history.recent(20)
        val avgConf = if (recent.isEmpty()) {
            lastDecision?.confidence?.score ?: 0f
        } else {
            recent.map { it.confidence }.average().toFloat()
        }
        val t = taskContext.activeTask
        return PartCEngineContext(
            taskId = t?.taskId ?: "idle",
            activeStepIndex = t?.currentStepIndex ?: 0,
            totalSteps = t?.steps?.size ?: 0,
            cursorIds = activeCursorIds,
            avgConfidence = avgConf,
            recentSuccessRate = history.successRate(),
            activePackage = contextAwareness.currentContext.packageName,
        )
    }

    override fun diagnostics(): CursorIntelligenceDiagnostics {
        val ctx = contextAwareness.currentContext
        val pred = lastPrediction
        val valRes = lastValidation
        val dec = lastDecision
        val reid = lastReidentification
        return CursorIntelligenceDiagnostics(
            context = ctx,
            lastPredictionSummary = pred?.let {
                "${it.target?.primaryText ?: "None"} (${it.detectionMethod.label}, ${"%.2f".format(it.confidence.score)})"
            } ?: "None yet",
            lastValidationSummary = valRes?.let {
                if (it.isValid) "PASSED (${it.checksPassed.size} checks)" else "BLOCKED: ${it.failureReason}"
            } ?: "None yet",
            lastDecisionSummary = dec?.let {
                "${it.action.name}: ${it.infoSummary}"
            } ?: "None yet",
            lastConfidenceScore = dec?.confidence?.score ?: pred?.confidence?.score ?: 0f,
            memoryEnabled = memory.memoryEnabled,
            memoryCount = memory.count(),
            historyCount = history.count(),
            lastReidentificationSummary = reid?.let {
                if (it.found) "${it.matchStrategy} (${"%.2f".format(it.confidence)})" else "Not found (${it.matchStrategy})"
            } ?: "None yet",
            activeTaskSummary = taskContext.summary(),
            wordNavigationSummary = "${wordNavigation.lastMode.label} (${if (wordNavigation.lastIsExact) "Exact" else "Estimated"}) · ${wordNavigation.lastSummary}",
        )
    }
}
