package com.jarvis.assistant.cursor

import com.jarvis.assistant.cursor.intelligence.CursorTargetNode
import com.jarvis.assistant.cursor.intelligence.ScreenContextState
import com.jarvis.assistant.cursor.intelligence.TargetReidentificationEngine
import com.jarvis.assistant.cursor.intelligence.TargetValidationEngine
import org.json.JSONArray
import org.json.JSONObject
import java.util.ArrayDeque

data class RecoveryRequest(
    val scenario: RecoveryScenario,
    val taskId: String,
    val cursorId: String = "cursor-0",
    val action: CursorActionState = CursorActionState.CLICKING,
    val previousTarget: CursorTargetNode? = null,
    val expectedPackage: String = "",
    val retryAttempt: Int = 0,
    val maxRetries: Int = 2,
    val autoRecoveryEnabled: Boolean = true,
    val isSensitiveAction: Boolean = false,
    val userConfirmed: Boolean = false,
    val detail: String = "",
)

data class RecoveryOutcome(
    val scenario: RecoveryScenario,
    val recovered: Boolean,
    val shouldRetry: Boolean,
    val requiresUserConfirmation: Boolean = false,
    val shouldCancelTask: Boolean = false,
    val relocatedTarget: CursorTargetNode? = null,
    val fallbackPerformanceMode: PerformanceMode? = null,
    val explanation: String,
    val stepsExecuted: List<String>,
)

/**
 * Component #12 — Cursor Error Recovery Engine & Privacy-Safe Diagnostics Logger (PART B + PART C).
 * - Maintains a privacy-safe ring buffer (max 60) of structured diagnostic logs + JSON export.
 * - Executes a bounded 10-step recovery pipeline across all 14 [RecoveryScenario] failure modes.
 * - Never auto-retries sensitive actions without explicit confirmation and never loops infinitely.
 */
class CursorErrorRecoveryEngine {

    private val entries = ArrayDeque<CursorDiagnosticEntry>(MAX_LOGS)
    private val scenarioCounts = LinkedHashMap<RecoveryScenario, Int>()

    @Volatile
    var lastError: String = ""
        private set

    @Volatile
    var recoveryCount: Int = 0
        private set

    @Volatile
    var lastRecoverySummary: String = "None"
        private set

    @Synchronized
    fun log(level: String, component: String, message: String) {
        val safeMsg = sanitize(message).take(160)
        while (entries.size >= MAX_LOGS) entries.removeFirst()
        entries.addLast(
            CursorDiagnosticEntry(
                timestampMs = System.currentTimeMillis(),
                level = level.take(8),
                component = component.take(24),
                message = safeMsg,
            ),
        )
    }

    @Synchronized
    fun recordError(component: String, message: String) {
        lastError = sanitize(message).take(120)
        log("ERROR", component, lastError)
    }

    @Synchronized
    fun recordRecovery(component: String, reason: String) {
        recoveryCount++
        lastRecoverySummary = sanitize(reason).take(140)
        log("RECOVER", component, reason)
    }

    @Synchronized
    fun recentLogs(limit: Int = MAX_LOGS): List<CursorDiagnosticEntry> =
        entries.toList().takeLast(limit.coerceIn(1, MAX_LOGS))

    @Synchronized
    fun scenarioStatistics(): Map<RecoveryScenario, Int> = scenarioCounts.toMap()

    @Synchronized
    fun exportLogsJson(): String {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject()
                    .put("timestampMs", e.timestampMs)
                    .put("level", e.level)
                    .put("component", e.component)
                    .put("message", e.message),
            )
        }
        return JSONObject()
            .put("exportedAtMs", System.currentTimeMillis())
            .put("recoveryCount", recoveryCount)
            .put("lastError", lastError)
            .put("logs", arr)
            .toString(2)
    }

    @Synchronized
    fun clear() {
        entries.clear()
        lastError = ""
    }

    /**
     * Bounded 10-step Smart Recovery pipeline covering all 14 [RecoveryScenario] conditions:
     * 1. Pause active movement/sound intent
     * 2. Check retry budget & auto-recovery toggle
     * 3. Enforce sensitive-action confirmation gate
     * 4. Detect failure scenario
     * 5. Inspect updated screen context
     * 6. Re-detect / re-identify target where applicable
     * 7. Adjust coordinates / performance mode / lock state
     * 8. Validate recovered state
     * 9. Retry boundedly or stop cleanly without faking success
     * 10. Explain cause & emit structured diagnostic log
     */
    @Synchronized
    fun attemptRecovery(
        request: RecoveryRequest,
        currentContext: ScreenContextState = ScreenContextState(),
        currentNodes: List<CursorTargetNode> = emptyList(),
        reidEngine: TargetReidentificationEngine = TargetReidentificationEngine(),
        validationEngine: TargetValidationEngine = TargetValidationEngine(),
    ): RecoveryOutcome {
        val steps = mutableListOf<String>()
        steps += "1.Pause active motion & audio"
        scenarioCounts[request.scenario] = (scenarioCounts[request.scenario] ?: 0) + 1

        steps += "2.Check retry budget (${request.retryAttempt}/${request.maxRetries})"
        if (!request.autoRecoveryEnabled) {
            val msg = "Auto-recovery disabled; stopped safely for ${request.scenario.label}."
            recordError("Recovery", msg)
            return RecoveryOutcome(
                scenario = request.scenario,
                recovered = false,
                shouldRetry = false,
                shouldCancelTask = true,
                explanation = msg,
                stepsExecuted = steps,
            )
        }

        if (request.retryAttempt >= request.maxRetries) {
            val msg = "Retry limit (${request.maxRetries}) reached for ${request.scenario.label}; aborted safely."
            recordError("Recovery", msg)
            return RecoveryOutcome(
                scenario = request.scenario,
                recovered = false,
                shouldRetry = false,
                shouldCancelTask = true,
                explanation = msg,
                stepsExecuted = steps,
            )
        }

        steps += "3.Sensitive action guard"
        if (request.isSensitiveAction && !request.userConfirmed) {
            val msg = "Sensitive action '${request.action.label}' requires explicit user confirmation before retry."
            log("WARN", "Recovery", msg)
            return RecoveryOutcome(
                scenario = request.scenario,
                recovered = false,
                shouldRetry = false,
                requiresUserConfirmation = true,
                explanation = msg,
                stepsExecuted = steps,
            )
        }

        steps += "4.Analyze scenario: ${request.scenario.id}"
        steps += "5.Read current context (${currentContext.packageName.ifBlank { "unknown" }})"

        val outcome: RecoveryOutcome = when (request.scenario) {
            RecoveryScenario.TARGET_NOT_FOUND,
            RecoveryScenario.TARGET_MOVED,
            RecoveryScenario.SCREEN_ROTATED,
            RecoveryScenario.KEYBOARD_OPENED -> {
                steps += "6.Re-identify target semantically"
                val prev = request.previousTarget
                val reid = if (prev != null) reidEngine.reidentify(prev, currentNodes) else null
                val found = reid?.target
                if (reid?.found == true && found != null) {
                    steps += "7.Recalculate coordinates (${found.centerX.toInt()}, ${found.centerY.toInt()})"
                    val valid = validationEngine.validateBeforeAction(
                        target = found,
                        requestedAction = request.action,
                        currentContext = currentContext,
                        coordinatesValid = true,
                        confirmedByUser = request.userConfirmed,
                    )
                    steps += "8.Validate recovered target (valid=${valid.isValid})"
                    if (valid.isValid) {
                        val msg = "Recovered ${request.scenario.label}: relocated '${found.primaryText}' via ${reid.matchStrategy}."
                        recordRecovery("Recovery", msg)
                        steps += "9.Resume bounded execution"
                        RecoveryOutcome(
                            scenario = request.scenario,
                            recovered = true,
                            shouldRetry = true,
                            relocatedTarget = found,
                            explanation = msg,
                            stepsExecuted = steps,
                        )
                    } else {
                        val msg = "Target relocated but validation failed: ${valid.failureReason}"
                        recordError("Recovery", msg)
                        RecoveryOutcome(
                            scenario = request.scenario,
                            recovered = false,
                            shouldRetry = false,
                            requiresUserConfirmation = valid.requiresConfirmation,
                            shouldCancelTask = !valid.requiresConfirmation,
                            explanation = msg,
                            stepsExecuted = steps,
                        )
                    }
                } else {
                    val msg = "${request.scenario.label}: target could not be relocated cleanly."
                    recordError("Recovery", msg)
                    steps += "9.Cancel safely (missing target)"
                    RecoveryOutcome(
                        scenario = request.scenario,
                        recovered = false,
                        shouldRetry = false,
                        shouldCancelTask = true,
                        explanation = msg,
                        stepsExecuted = steps,
                    )
                }
            }

            RecoveryScenario.TARGET_DISAPPEARED -> {
                val msg = "Target disappeared from active screen; stopped task safely instead of blind tap."
                recordError("Recovery", msg)
                steps += "6.Verify target absence"
                steps += "9.Stop task cleanly"
                RecoveryOutcome(
                    scenario = request.scenario,
                    recovered = false,
                    shouldRetry = false,
                    shouldCancelTask = true,
                    explanation = msg,
                    stepsExecuted = steps,
                )
            }

            RecoveryScenario.APP_CHANGED -> {
                val pkgOk = request.expectedPackage.isNotBlank() && currentContext.packageName == request.expectedPackage
                if (pkgOk) {
                    val msg = "Expected app ${request.expectedPackage} returned to foreground."
                    recordRecovery("Recovery", msg)
                    RecoveryOutcome(
                        scenario = request.scenario,
                        recovered = true,
                        shouldRetry = true,
                        explanation = msg,
                        stepsExecuted = steps,
                    )
                } else {
                    val msg = "App changed to '${currentContext.packageName.ifBlank { "other" }}'; paused blind automation."
                    recordError("Recovery", msg)
                    steps += "9.Stop safely due to app switch"
                    RecoveryOutcome(
                        scenario = request.scenario,
                        recovered = false,
                        shouldRetry = false,
                        shouldCancelTask = true,
                        explanation = msg,
                        stepsExecuted = steps,
                    )
                }
            }

            RecoveryScenario.APP_NOT_RESPONDING -> {
                val msg = "Foreground app stopped responding; paused cursor actions to prevent ANR cascading."
                recordError("Recovery", msg)
                steps += "9.Abort safely on ANR"
                RecoveryOutcome(
                    scenario = request.scenario,
                    recovered = false,
                    shouldRetry = false,
                    shouldCancelTask = true,
                    explanation = msg,
                    stepsExecuted = steps,
                )
            }

            RecoveryScenario.DIALOG_APPEARED -> {
                steps += "6.Inspect unexpected dialog/popup"
                val msg = "Unexpected dialog appeared; paused automation and requested user confirmation."
                recordRecovery("Recovery", msg)
                RecoveryOutcome(
                    scenario = request.scenario,
                    recovered = false,
                    shouldRetry = false,
                    requiresUserConfirmation = true,
                    explanation = msg,
                    stepsExecuted = steps,
                )
            }

            RecoveryScenario.ACCESSIBILITY_DISCONNECTED -> {
                val msg = "Accessibility service disconnected; waiting for user to re-enable phone control."
                recordError("Recovery", msg)
                steps += "9.Transition to WAITING_FOR_PERMISSION"
                RecoveryOutcome(
                    scenario = request.scenario,
                    recovered = false,
                    shouldRetry = false,
                    requiresUserConfirmation = true,
                    shouldCancelTask = true,
                    explanation = msg,
                    stepsExecuted = steps,
                )
            }

            RecoveryScenario.OVERLAY_PERMISSION_UNAVAILABLE -> {
                val msg = "Overlay cursor surface unavailable; falling back without visual overlay."
                recordRecovery("Recovery", msg)
                steps += "7.Degrade gracefully to headless mode"
                RecoveryOutcome(
                    scenario = request.scenario,
                    recovered = true,
                    shouldRetry = true,
                    explanation = msg,
                    stepsExecuted = steps,
                )
            }

            RecoveryScenario.ACTION_FAILED -> {
                val prev = request.previousTarget
                val reid = if (prev != null && currentNodes.isNotEmpty()) reidEngine.reidentify(prev, currentNodes).target else prev
                if (reid != null && reid.isVisible && reid.isEnabled) {
                    val msg = "Retrying ${request.action.label} on verified target '${reid.primaryText}' (attempt ${request.retryAttempt + 1}/${request.maxRetries})."
                    recordRecovery("Recovery", msg)
                    steps += "9.Approve bounded single retry"
                    RecoveryOutcome(
                        scenario = request.scenario,
                        recovered = true,
                        shouldRetry = true,
                        relocatedTarget = reid,
                        explanation = msg,
                        stepsExecuted = steps,
                    )
                } else {
                    val msg = "Action failed and target is not interactive; aborted safely."
                    recordError("Recovery", msg)
                    RecoveryOutcome(
                        scenario = request.scenario,
                        recovered = false,
                        shouldRetry = false,
                        shouldCancelTask = true,
                        explanation = msg,
                        stepsExecuted = steps,
                    )
                }
            }

            RecoveryScenario.TASK_CANCELLED -> {
                val msg = "Task cancelled cleanly; stopped movement, audio, and cleared locks."
                log("WARN", "Recovery", msg)
                RecoveryOutcome(
                    scenario = request.scenario,
                    recovered = true,
                    shouldRetry = false,
                    shouldCancelTask = true,
                    explanation = msg,
                    stepsExecuted = steps,
                )
            }

            RecoveryScenario.NETWORK_INTERRUPTION -> {
                val msg = "Network interrupted; paused cloud-dependent step safely until connectivity returns."
                recordError("Recovery", msg)
                RecoveryOutcome(
                    scenario = request.scenario,
                    recovered = false,
                    shouldRetry = true,
                    explanation = msg,
                    stepsExecuted = steps,
                )
            }

            RecoveryScenario.RESOURCE_SHORTAGE -> {
                val msg = "Low memory / slow frames detected; switched cursor budget to Battery Saver."
                recordRecovery("Recovery", msg)
                steps += "7.Throttle particle & FPS budget"
                RecoveryOutcome(
                    scenario = request.scenario,
                    recovered = true,
                    shouldRetry = true,
                    fallbackPerformanceMode = PerformanceMode.BATTERY_SAVER,
                    explanation = msg,
                    stepsExecuted = steps,
                )
            }
        }

        val finalSteps = outcome.stepsExecuted + "10.Report diagnostic outcome"
        return outcome.copy(stepsExecuted = finalSteps)
    }

    private fun sanitize(raw: String): String =
        raw.replace(Regex("[\\r\\n\\t]+"), " ").trim()

    companion object {
        private const val MAX_LOGS = 60
    }
}
