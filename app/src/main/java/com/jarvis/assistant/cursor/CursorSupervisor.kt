package com.jarvis.assistant.cursor

import android.content.Context
import com.jarvis.assistant.cursor.intelligence.CursorDecisionAction
import com.jarvis.assistant.cursor.intelligence.NoOpOcrFallbackProvider
import com.jarvis.assistant.cursor.intelligence.OcrAvailability
import com.jarvis.assistant.cursor.intelligence.OcrFallbackProvider
import com.jarvis.assistant.cursor.intelligence.ScreenContextState
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

data class DryRunStep(
    val stepIndex: Int,
    val action: CursorActionState,
    val targetLabel: String,
    val targetPackage: String,
    val confidence: Float,
    val requiresConfirmation: Boolean,
    val reason: String,
)

data class DryRunPlan(
    val goal: String,
    val dryRunMode: Boolean = true,
    val canExecuteSafely: Boolean,
    val ocrFallbackStatus: OcrAvailability,
    val steps: List<DryRunStep>,
    val summary: String,
)

data class CursorCheckpoint(
    val taskId: String,
    val goal: String,
    val stepIndex: Int,
    val packageName: String,
    val screenSignature: String,
    val cursorId: String,
    val timestampMs: Long,
    val safeToResume: Boolean,
    val rollbackHint: String = "",
)

data class SelfHealReport(
    val healthy: Boolean,
    val issuesFound: List<String>,
    val actionsTaken: List<String>,
    val checkedAtMs: Long,
)

data class SupervisorHealthSnapshot(
    val lifecycle: CursorLifecycleState,
    val dryRunEnabled: Boolean,
    val overlayAttached: Boolean,
    val accessibilityConnected: Boolean,
    val power: DevicePowerSnapshot,
    val effectiveMode: PerformanceMode,
    val ocrProvider: String,
    val ocrAvailability: OcrAvailability,
    val checkpointCount: Int,
    val selfHealCount: Int,
    val lastSelfHealSummary: String,
)

/**
 * Central Cursor Supervisor coordinating the complete Cursor Intelligence System without
 * duplicating any Part A/B/C modules.
 *
 * Unifies:
 * - [CursorManager] (Intelligence, Movement, Sound, Multi-Cursor, Recording, Replay, Recovery)
 * - Event-driven Battery & Thermal adaptation via [CursorPerformanceController]
 * - [OcrFallbackProvider] contract (honest availability when Accessibility nodes are absent)
 * - Self-Healing Watchdog (vanished overlay, frozen animations, repeated detection failures, a11y loss)
 * - Dry Run Preview Planner (zero physical gestures dispatched)
 * - Persistent Task Checkpoints & Reversible Rollback Hints
 */
class CursorSupervisor(
    private val manager: CursorManager,
    private val context: Context? = null,
    private val ocrFallback: OcrFallbackProvider = NoOpOcrFallbackProvider(),
) {
    @Volatile
    var dryRunMode: Boolean = false

    @Volatile
    var lastFrameHeartbeatMs: Long = 0L

    @Volatile
    var consecutiveDetectionFailures: Int = 0
        private set

    @Volatile
    var selfHealCount: Int = 0
        private set

    @Volatile
    var lastSelfHealSummary: String = "No healing required"
        private set

    private val checkpoints = mutableListOf<CursorCheckpoint>()
    private val checkpointFile: File? = context?.applicationContext?.let {
        File(it.filesDir, CHECKPOINT_FILE)
    }

    init {
        loadCheckpoints()
    }

    fun recordFrameHeartbeat(nowMs: Long = System.currentTimeMillis()) {
        lastFrameHeartbeatMs = nowMs
    }

    fun recordDetectionOutcome(foundTarget: Boolean) {
        if (foundTarget) {
            consecutiveDetectionFailures = 0
        } else {
            consecutiveDetectionFailures++
        }
    }

    /** Generates a read-only preview plan without dispatching any taps, scrolls, or text edits. */
    fun planDryRun(
        goal: String,
        requestedAction: CursorActionState,
        contextState: ScreenContextState = manager.intelligence.contextAwareness.currentContext,
    ): DryRunPlan {
        val (prediction, decision) = manager.intelligence.predictAndDecideNextTarget(
            goalOrQuery = goal,
            requestedAction = requestedAction,
            confirmedByUser = false,
        )
        val target = decision.target ?: prediction.target
        val steps = mutableListOf<DryRunStep>()
        if (target != null) {
            val needsConfirm = decision.action != CursorDecisionAction.AUTO_EXECUTE || target.isSensitive
            steps += DryRunStep(
                stepIndex = 1,
                action = requestedAction,
                targetLabel = target.primaryText.ifBlank { target.targetType.name },
                targetPackage = contextState.packageName,
                confidence = decision.confidence.score,
                requiresConfirmation = needsConfirm,
                reason = decision.reason,
            )
        } else {
            val ocrHits = if (ocrFallback.availability == OcrAvailability.AVAILABLE) {
                ocrFallback.detectTargets(goal, contextState.viewportWidthPx, contextState.viewportHeightPx)
            } else {
                emptyList()
            }
            if (ocrHits.isNotEmpty()) {
                val top = ocrHits.first()
                steps += DryRunStep(
                    stepIndex = 1,
                    action = requestedAction,
                    targetLabel = top.text,
                    targetPackage = contextState.packageName,
                    confidence = top.confidence,
                    requiresConfirmation = true,
                    reason = "Matched via OCR fallback (${ocrFallback.providerName}); user review advised.",
                )
            }
        }

        val canExec = steps.isNotEmpty() && steps.none { it.requiresConfirmation }
        val summary = when {
            steps.isEmpty() -> "Dry run: no matching target found (OCR: ${ocrFallback.availability.label})."
            canExec -> "Dry run: ${steps.size} safe step planned on \"${steps.first().targetLabel}\" (${String.format(Locale.US, "%.0f%%", steps.first().confidence * 100)} confidence)."
            else -> "Dry run: step found but needs confirmation — ${steps.first().reason}"
        }
        return DryRunPlan(
            goal = goal,
            dryRunMode = true,
            canExecuteSafely = canExec,
            ocrFallbackStatus = ocrFallback.availability,
            steps = steps,
            summary = summary,
        )
    }

    /** Saves a resumable checkpoint after a verified step. */
    @Synchronized
    fun saveCheckpoint(
        taskId: String,
        goal: String,
        stepIndex: Int,
        packageName: String,
        screenSignature: String,
        cursorId: String = "cursor-0",
        safeToResume: Boolean = true,
        rollbackHint: String = "",
    ): CursorCheckpoint {
        val cp = CursorCheckpoint(
            taskId = taskId,
            goal = goal.take(80),
            stepIndex = stepIndex,
            packageName = packageName,
            screenSignature = screenSignature,
            cursorId = cursorId,
            timestampMs = System.currentTimeMillis(),
            safeToResume = safeToResume,
            rollbackHint = rollbackHint.take(80),
        )
        checkpoints.removeAll { it.taskId == taskId }
        checkpoints.add(cp)
        while (checkpoints.size > MAX_CHECKPOINTS) {
            checkpoints.removeAt(0)
        }
        persistCheckpoints()
        return cp
    }

    @Synchronized
    fun allCheckpoints(): List<CursorCheckpoint> = checkpoints.toList()

    @Synchronized
    fun latestResumableCheckpoint(): CursorCheckpoint? =
        checkpoints.lastOrNull { it.safeToResume }

    @Synchronized
    fun clearCheckpoint(taskId: String) {
        if (checkpoints.removeAll { it.taskId == taskId }) {
            persistCheckpoints()
        }
    }

    @Synchronized
    fun clearAllCheckpoints() {
        checkpoints.clear()
        persistCheckpoints()
    }

    /**
     * Evaluates runtime health and triggers targeted self-healing without leaking orphaned overlays.
     */
    fun inspectAndHeal(
        overlayAttached: Boolean,
        accessibilityConnected: Boolean,
        nowMs: Long = System.currentTimeMillis(),
        onRequestReattachOverlay: (() -> Boolean)? = null,
    ): SelfHealReport {
        val issues = mutableListOf<String>()
        val actions = mutableListOf<String>()
        val state = manager.state.lifecycle

        if (!accessibilityConnected && state !in setOf(CursorLifecycleState.IDLE, CursorLifecycleState.WAITING_FOR_PERMISSION)) {
            issues += "Accessibility disconnected during active state ($state)"
            manager.markWaitingForPermission("Accessibility service disconnected; pausing automation safely.")
            actions += "Transitioned to WAITING_FOR_PERMISSION and halted motion"
        }

        if (state in ACTIVE_MOTION_STATES && !overlayAttached) {
            issues += "Overlay vanished while cursor was $state"
            val reattached = runCatching { onRequestReattachOverlay?.invoke() ?: false }.getOrDefault(false)
            if (reattached) {
                actions += "Re-attached cursor overlay"
            } else {
                manager.recover("Overlay disappeared and could not be re-attached; resetting safely to IDLE.")
                actions += "Cancelled motion and reset state to IDLE"
            }
        }

        if (state in ACTIVE_MOTION_STATES && lastFrameHeartbeatMs > 0L && (nowMs - lastFrameHeartbeatMs) > FROZEN_FRAME_THRESHOLD_MS) {
            issues += "Animation heartbeat stalled for ${nowMs - lastFrameHeartbeatMs}ms"
            manager.movement.cancelAll()
            manager.animation.resetImmediate()
            actions += "Cleared stalled movement queue and reset animation state"
        }

        if (consecutiveDetectionFailures >= MAX_DETECTION_FAILURES) {
            issues += "$consecutiveDetectionFailures consecutive target detection failures"
            manager.recovery.log("WARN", "Supervisor", "Detection degraded; OCR fallback=${ocrFallback.availability.label}")
            consecutiveDetectionFailures = 0
            actions += "Reset detection failure counter and flagged screen re-scan"
        }

        if (issues.isNotEmpty()) {
            selfHealCount += actions.size
            lastSelfHealSummary = actions.joinToString("; ")
            manager.recovery.recordRecovery("SelfHeal", lastSelfHealSummary)
        }

        return SelfHealReport(
            healthy = issues.isEmpty(),
            issuesFound = issues,
            actionsTaken = actions,
            checkedAtMs = nowMs,
        )
    }

    fun healthSnapshot(
        overlayAttached: Boolean,
        accessibilityConnected: Boolean,
        requestedMode: PerformanceMode,
    ): SupervisorHealthSnapshot {
        val power = manager.perf.powerSnapshot
        return SupervisorHealthSnapshot(
            lifecycle = manager.state.lifecycle,
            dryRunEnabled = dryRunMode,
            overlayAttached = overlayAttached,
            accessibilityConnected = accessibilityConnected,
            power = power,
            effectiveMode = manager.perf.effectiveMode(requestedMode, power),
            ocrProvider = ocrFallback.providerName,
            ocrAvailability = ocrFallback.availability,
            checkpointCount = synchronized(this) { checkpoints.size },
            selfHealCount = selfHealCount,
            lastSelfHealSummary = lastSelfHealSummary,
        )
    }

    private fun persistCheckpoints() {
        val file = checkpointFile ?: return
        runCatching {
            val arr = JSONArray()
            checkpoints.forEach { cp ->
                arr.put(
                    JSONObject()
                        .put("taskId", cp.taskId)
                        .put("goal", cp.goal)
                        .put("stepIndex", cp.stepIndex)
                        .put("packageName", cp.packageName)
                        .put("screenSignature", cp.screenSignature)
                        .put("cursorId", cp.cursorId)
                        .put("timestampMs", cp.timestampMs)
                        .put("safeToResume", cp.safeToResume)
                        .put("rollbackHint", cp.rollbackHint)
                )
            }
            file.writeText(arr.toString())
        }
    }

    private fun loadCheckpoints() {
        val file = checkpointFile ?: return
        if (!file.exists()) return
        runCatching {
            val arr = JSONArray(file.readText())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                checkpoints.add(
                    CursorCheckpoint(
                        taskId = o.optString("taskId"),
                        goal = o.optString("goal"),
                        stepIndex = o.optInt("stepIndex", 0),
                        packageName = o.optString("packageName"),
                        screenSignature = o.optString("screenSignature"),
                        cursorId = o.optString("cursorId", "cursor-0"),
                        timestampMs = o.optLong("timestampMs", 0L),
                        safeToResume = o.optBoolean("safeToResume", true),
                        rollbackHint = o.optString("rollbackHint"),
                    )
                )
            }
        }
    }

    companion object {
        private const val CHECKPOINT_FILE = "cursor_checkpoints.json"
        private const val MAX_CHECKPOINTS = 20
        private const val FROZEN_FRAME_THRESHOLD_MS = 3_500L
        private const val MAX_DETECTION_FAILURES = 4

        private val ACTIVE_MOTION_STATES = setOf(
            CursorLifecycleState.ACTIVE,
            CursorLifecycleState.DETECTING,
            CursorLifecycleState.MOVING,
            CursorLifecycleState.INTERACTING,
        )
    }
}
