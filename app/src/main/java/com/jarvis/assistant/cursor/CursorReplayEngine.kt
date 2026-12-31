package com.jarvis.assistant.cursor

import android.graphics.Rect
import com.jarvis.assistant.cursor.intelligence.CursorTargetNode
import com.jarvis.assistant.cursor.intelligence.ScreenContextState
import com.jarvis.assistant.cursor.intelligence.TargetReidentificationEngine
import com.jarvis.assistant.cursor.intelligence.TargetValidationEngine

enum class ReplayState(val label: String) {
    IDLE("Idle"),
    PREFLIGHT("Checking Preflight"),
    READY("Ready"),
    RUNNING("Replaying"),
    PAUSED("Paused"),
    COMPLETED("Completed"),
    FAILED("Stopped Safely"),
    CANCELLED("Cancelled"),
    NEEDS_USER_INPUT("Needs User Input"),
}

data class ReplayStepResolution(
    val stepIndex: Int,
    val actionType: CursorActionState,
    val description: String,
    val matchedTarget: CursorTargetNode?,
    val recalculatedX: Float,
    val recalculatedY: Float,
    val matchStrategy: String,
    val confidence: Float,
    val available: Boolean,
    val failureReason: String = "",
)

data class ReplayPreflightPlan(
    val recordingId: String,
    val recordingName: String,
    val targetPackage: String,
    val permissionsOk: Boolean,
    val expectedAppInForeground: Boolean,
    val targetAvailableCount: Int,
    val totalSteps: Int,
    val plannedSteps: List<ReplayStepResolution>,
    val canStart: Boolean,
    val blockingReason: String = "",
)

data class ReplayExecutionSnapshot(
    val state: ReplayState,
    val recordingId: String,
    val recordingName: String,
    val currentStepIndex: Int,
    val totalSteps: Int,
    val speed: ReplaySpeedMode,
    val lastOutcome: String,
    val failedStepIndex: Int = -1,
    val failureReason: String = "",
    val steps: List<ReplayStepResolution> = emptyList(),
)

/**
 * PART C — Safe Semantic Cursor Replay Engine.
 * - Never performs blind raw coordinate taps.
 * - Preflight checks permissions, app context, re-identifies each target semantically,
 *   recalculates live coordinates from fresh Accessibility bounds, and displays the replay plan.
 * - Supports step-by-step execution, Pause/Resume/Stop/Restart, Replay Speed, and safe stop on UI mismatch.
 */
class CursorReplayEngine(
    private val reidentification: TargetReidentificationEngine = TargetReidentificationEngine(),
    private val validation: TargetValidationEngine = TargetValidationEngine(),
) {
    @Volatile
    var state: ReplayState = ReplayState.IDLE
        private set

    @Volatile
    var speed: ReplaySpeedMode = ReplaySpeedMode.NORMAL
        private set

    private var activeRecording: CursorRecording? = null
    private var currentStepIndex = 0
    private val resolvedSteps = ArrayList<ReplayStepResolution>()
    private var lastOutcome = "No replay run yet"
    private var failedStepIndex = -1
    private var failureReason = ""

    @Synchronized
    fun setSpeed(mode: ReplaySpeedMode) {
        speed = mode
    }

    @Synchronized
    fun prepareReplayPlan(
        recording: CursorRecording,
        permissionsOk: Boolean,
        context: ScreenContextState,
        currentNodes: List<CursorTargetNode>,
    ): ReplayPreflightPlan {
        state = ReplayState.PREFLIGHT
        activeRecording = recording
        currentStepIndex = 0
        failedStepIndex = -1
        failureReason = ""
        resolvedSteps.clear()

        if (recording.steps.isEmpty()) {
            state = ReplayState.FAILED
            failureReason = "Recording has zero steps."
            lastOutcome = failureReason
            return ReplayPreflightPlan(
                recordingId = recording.recordingId,
                recordingName = recording.name,
                targetPackage = recording.appPackage,
                permissionsOk = permissionsOk,
                expectedAppInForeground = false,
                targetAvailableCount = 0,
                totalSteps = 0,
                plannedSteps = emptyList(),
                canStart = false,
                blockingReason = failureReason,
            )
        }

        val expectedPkg = recording.appPackage
        val appMatches = expectedPkg.isBlank() ||
            context.packageName.isBlank() ||
            context.packageName == expectedPkg

        val planSteps = recording.steps.map { step ->
            resolveStepTarget(step, context, currentNodes)
        }
        resolvedSteps.addAll(planSteps)

        val availableCount = planSteps.count { it.available }
        val blocking = when {
            !permissionsOk -> "Accessibility or overlay permission missing."
            !appMatches -> "Expected app $expectedPkg, current screen is ${context.packageName}."
            planSteps.firstOrNull()?.available != true ->
                planSteps.firstOrNull()?.failureReason ?: "First target is unavailable on current screen."
            else -> ""
        }

        state = if (blocking.isBlank()) ReplayState.READY else ReplayState.FAILED
        failureReason = blocking
        lastOutcome = if (blocking.isBlank()) {
            "Preflight ready: $availableCount/${planSteps.size} target(s) verified."
        } else {
            "Preflight blocked: $blocking"
        }

        return ReplayPreflightPlan(
            recordingId = recording.recordingId,
            recordingName = recording.name,
            targetPackage = expectedPkg,
            permissionsOk = permissionsOk,
            expectedAppInForeground = appMatches,
            targetAvailableCount = availableCount,
            totalSteps = planSteps.size,
            plannedSteps = planSteps,
            canStart = blocking.isBlank(),
            blockingReason = blocking,
        )
    }

    @Synchronized
    fun startReplay(
        recording: CursorRecording,
        permissionsOk: Boolean,
        context: ScreenContextState,
        currentNodes: List<CursorTargetNode>,
    ): ReplayPreflightPlan {
        val plan = prepareReplayPlan(recording, permissionsOk, context, currentNodes)
        if (plan.canStart) {
            state = ReplayState.RUNNING
            lastOutcome = "Replay started (${recording.steps.size} steps)"
        }
        return plan
    }

    /**
     * Executes a single step using fresh target re-identification & live coordinates.
     * Stops safely if target vanished, screen changed unexpectedly, sensitive content is hit, or verification fails.
     */
    @Synchronized
    fun stepNext(
        permissionsOk: Boolean,
        context: ScreenContextState,
        currentNodes: List<CursorTargetNode>,
        confirmedByUser: Boolean = false,
        executeAction: (target: CursorTargetNode, step: RecordedStep, recalculatedX: Float, recalculatedY: Float) -> Boolean,
        verifyOutcome: (step: RecordedStep, target: CursorTargetNode, executedOk: Boolean) -> Boolean = { _, _, ok -> ok },
    ): ReplayExecutionSnapshot {
        val rec = activeRecording
        if (rec == null || state == ReplayState.CANCELLED || state == ReplayState.FAILED) {
            return snapshot()
        }
        if (!permissionsOk) {
            return failSafely("Required permissions became unavailable.")
        }
        if (state == ReplayState.PAUSED) {
            lastOutcome = "Replay paused at step ${currentStepIndex + 1}."
            return snapshot()
        }
        if (currentStepIndex >= rec.steps.size) {
            state = ReplayState.COMPLETED
            lastOutcome = "Replay completed (${rec.steps.size}/${rec.steps.size} steps verified)."
            return snapshot()
        }

        state = ReplayState.RUNNING
        val step = rec.steps[currentStepIndex]

        if (step.sensitiveRedacted) {
            state = ReplayState.NEEDS_USER_INPUT
            failedStepIndex = step.stepIndex
            failureReason = "Step ${step.stepIndex + 1} was redacted for privacy; manual confirmation/entry required."
            lastOutcome = failureReason
            return snapshot()
        }

        if (step.packageName.isNotBlank() && context.packageName.isNotBlank() && step.packageName != context.packageName) {
            return failSafely("Unexpected app change (${context.packageName} != ${step.packageName}) at step ${step.stepIndex + 1}.")
        }

        val resolution = resolveStepTarget(step, context, currentNodes)
        resolvedSteps.getOrNull(currentStepIndex)?.let {
            resolvedSteps[currentStepIndex] = resolution
        } ?: resolvedSteps.add(resolution)

        val target = resolution.matchedTarget
        if (!resolution.available || target == null) {
            return failSafely(resolution.failureReason.ifBlank {
                "Target '${step.targetLabel}' could not be re-identified at step ${step.stepIndex + 1}."
            })
        }

        val valResult = validation.validateBeforeAction(
            target = target,
            requestedAction = step.actionType,
            currentContext = context,
            coordinatesValid = true,
            confirmedByUser = confirmedByUser,
        )
        if (!valResult.isValid) {
            return if (valResult.requiresConfirmation) {
                state = ReplayState.NEEDS_USER_INPUT
                failedStepIndex = step.stepIndex
                failureReason = "Confirmation required before '${target.primaryText}'."
                lastOutcome = failureReason
                snapshot()
            } else {
                failSafely("Validation failed at step ${step.stepIndex + 1}: ${valResult.failureReason}")
            }
        }

        val executedOk = runCatching {
            executeAction(target, step, resolution.recalculatedX, resolution.recalculatedY)
        }.getOrDefault(false)

        val verified = verifyOutcome(step, target, executedOk)
        if (!executedOk || !verified) {
            return failSafely("Action verification failed at step ${step.stepIndex + 1} (${target.primaryText}).")
        }

        currentStepIndex++
        if (currentStepIndex >= rec.steps.size) {
            state = ReplayState.COMPLETED
            lastOutcome = "Replay completed (${rec.steps.size}/${rec.steps.size} steps verified)."
        } else {
            lastOutcome = "Step $currentStepIndex/${rec.steps.size} verified (${resolution.matchStrategy})."
        }
        return snapshot()
    }

    @Synchronized
    fun runRemainingAuto(
        permissionsOk: Boolean,
        contextProvider: () -> Pair<ScreenContextState, List<CursorTargetNode>>,
        confirmedByUser: Boolean = false,
        executeAction: (target: CursorTargetNode, step: RecordedStep, recalculatedX: Float, recalculatedY: Float) -> Boolean,
        verifyOutcome: (step: RecordedStep, target: CursorTargetNode, executedOk: Boolean) -> Boolean = { _, _, ok -> ok },
    ): ReplayExecutionSnapshot {
        val total = activeRecording?.steps?.size ?: 0
        var guard = 0
        while (state == ReplayState.RUNNING || state == ReplayState.READY) {
            if (++guard > total + 2) break
            val (ctx, nodes) = contextProvider()
            stepNext(permissionsOk, ctx, nodes, confirmedByUser, executeAction, verifyOutcome)
            if (state != ReplayState.RUNNING) break
        }
        return snapshot()
    }

    @Synchronized
    fun pause(): Boolean {
        if (state != ReplayState.RUNNING && state != ReplayState.READY) return false
        state = ReplayState.PAUSED
        lastOutcome = "Replay paused at step ${currentStepIndex + 1}."
        return true
    }

    @Synchronized
    fun resume(): Boolean {
        if (state != ReplayState.PAUSED) return false
        state = ReplayState.RUNNING
        lastOutcome = "Replay resumed."
        return true
    }

    @Synchronized
    fun stop(reason: String = "Stopped by user") {
        state = ReplayState.CANCELLED
        lastOutcome = reason
    }

    @Synchronized
    fun restart(
        permissionsOk: Boolean,
        context: ScreenContextState,
        currentNodes: List<CursorTargetNode>,
    ): ReplayPreflightPlan? {
        val rec = activeRecording ?: return null
        return startReplay(rec, permissionsOk, context, currentNodes)
    }

    @Synchronized
    fun stepDelayMs(): Long = (350f * speed.delayScale).toLong().coerceIn(25L, 1200L)

    @Synchronized
    fun snapshot(): ReplayExecutionSnapshot = ReplayExecutionSnapshot(
        state = state,
        recordingId = activeRecording?.recordingId.orEmpty(),
        recordingName = activeRecording?.name.orEmpty(),
        currentStepIndex = currentStepIndex,
        totalSteps = activeRecording?.steps?.size ?: 0,
        speed = speed,
        lastOutcome = lastOutcome,
        failedStepIndex = failedStepIndex,
        failureReason = failureReason,
        steps = resolvedSteps.toList(),
    )

    private fun resolveStepTarget(
        step: RecordedStep,
        context: ScreenContextState,
        currentNodes: List<CursorTargetNode>,
    ): ReplayStepResolution {
        if (step.sensitiveRedacted) {
            return ReplayStepResolution(
                stepIndex = step.stepIndex,
                actionType = step.actionType,
                description = "${step.actionType.label}: [Protected Step]",
                matchedTarget = null,
                recalculatedX = 0f,
                recalculatedY = 0f,
                matchStrategy = "redacted_requires_user",
                confidence = 0f,
                available = false,
                failureReason = "Protected step requires user confirmation.",
            )
        }
        val vw = context.viewportWidthPx.takeIf { it > 0 } ?: 1080
        val vh = context.viewportHeightPx.takeIf { it > 0 } ?: 2400
        val hintX = (step.normalizedX * vw).toInt()
        val hintY = (step.normalizedY * vh).toInt()
        val previousNode = CursorTargetNode(
            targetId = "rec-${step.stepIndex}",
            snapshotIndex = step.stepIndex,
            packageName = step.packageName.ifBlank { context.packageName },
            windowId = context.windowId,
            targetType = step.targetType,
            label = step.targetLabel,
            contentDescription = step.targetLabel,
            hint = "",
            resourceId = step.resourceId,
            className = step.className,
            bounds = Rect(hintX - 24, hintY - 24, hintX + 24, hintY + 24),
            isVisible = true,
            isEnabled = true,
            isClickable = true,
            isLongClickable = false,
            isEditable = step.actionType == CursorActionState.TYPING,
            isScrollable = step.actionType == CursorActionState.SCROLLING,
            isCheckable = false,
            isChecked = false,
            isFocused = false,
            isSelected = false,
            isSensitive = false,
            parentSignature = step.parentSignature,
        )
        val reid = reidentification.reidentify(previousNode, currentNodes)
        val match = reid.target
        if (!reid.found || match == null || match.bounds.isEmpty || !match.isVisible || !match.isEnabled) {
            return ReplayStepResolution(
                stepIndex = step.stepIndex,
                actionType = step.actionType,
                description = "${step.actionType.label}: ${step.targetLabel.ifBlank { step.targetType.label }}",
                matchedTarget = null,
                recalculatedX = 0f,
                recalculatedY = 0f,
                matchStrategy = reid.matchStrategy,
                confidence = reid.confidence,
                available = false,
                failureReason = "Target '${step.targetLabel}' not found or disabled on screen (refusing blind tap).",
            )
        }
        return ReplayStepResolution(
            stepIndex = step.stepIndex,
            actionType = step.actionType,
            description = "${step.actionType.label}: ${match.primaryText.ifBlank { step.targetType.label }}",
            matchedTarget = match,
            recalculatedX = match.centerX,
            recalculatedY = match.centerY,
            matchStrategy = reid.matchStrategy,
            confidence = reid.confidence,
            available = true,
        )
    }

    private fun failSafely(reason: String): ReplayExecutionSnapshot {
        state = ReplayState.FAILED
        failedStepIndex = currentStepIndex
        failureReason = reason
        lastOutcome = reason
        return snapshot()
    }
}
