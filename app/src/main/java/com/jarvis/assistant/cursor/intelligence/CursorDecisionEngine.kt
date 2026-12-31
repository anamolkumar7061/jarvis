package com.jarvis.assistant.cursor.intelligence

import com.jarvis.assistant.cursor.CursorActionState
import java.util.UUID

/**
 * Component #9 — Cursor Decision Engine.
 * Evaluates target prediction + validation + confidence and produces an explicit
 * [CursorDecision] explaining WHY the target was chosen, WHAT action will run,
 * confirmation requirements, and the verification plan.
 */
class CursorDecisionEngine {

    fun decide(
        prediction: TargetPrediction,
        validation: TargetValidationResult,
        requestedAction: CursorActionState,
    ): CursorDecision {
        val id = "dec-${UUID.randomUUID().toString().take(8)}"
        val target = prediction.target

        if (target == null || prediction.requiresAdditionalDetection || validation.invalidatedCoordinates) {
            val act = if (prediction.candidatesConsidered == 0 && target == null) {
                CursorDecisionAction.SAFE_CANCEL
            } else {
                CursorDecisionAction.RE_DETECT
            }
            return CursorDecision(
                decisionId = id,
                action = act,
                target = target,
                requestedAction = requestedAction,
                reason = validation.failureReason.ifBlank { prediction.reason },
                confidence = prediction.confidence,
                infoSummary = "No valid target locked; ${if (act == CursorDecisionAction.RE_DETECT) "triggering re-detection" else "canceling safely"}",
                verificationPlan = "Re-capture fresh Accessibility snapshot before moving cursor",
            )
        }

        if (validation.requiresConfirmation) {
            return CursorDecision(
                decisionId = id,
                action = CursorDecisionAction.REQUEST_CONFIRMATION,
                target = target,
                requestedAction = requestedAction,
                reason = validation.failureReason,
                confidence = prediction.confidence,
                infoSummary = "Sensitive action '${target.primaryText}' (${target.targetType.label}) held for confirmation",
                verificationPlan = "Await explicit user approval before performing action",
            )
        }

        if (!validation.isValid) {
            return CursorDecision(
                decisionId = id,
                action = CursorDecisionAction.SAFE_CANCEL,
                target = target,
                requestedAction = requestedAction,
                reason = validation.failureReason,
                confidence = prediction.confidence,
                infoSummary = "Blocked invalid action on '${target.primaryText}': ${validation.failureReason}",
                verificationPlan = "Skip dispatch and report failure safely",
            )
        }

        if (prediction.confidence.level == CursorConfidenceLevel.LOW) {
            return CursorDecision(
                decisionId = id,
                action = CursorDecisionAction.RE_DETECT,
                target = target,
                requestedAction = requestedAction,
                reason = "Confidence too low (${"%.2f".format(prediction.confidence.score)})",
                confidence = prediction.confidence,
                infoSummary = "Holding execution for higher-confidence re-detection",
                verificationPlan = "Refresh screen targets and re-score",
            )
        }

        return CursorDecision(
            decisionId = id,
            action = CursorDecisionAction.AUTO_EXECUTE,
            target = target,
            requestedAction = requestedAction,
            reason = prediction.reason,
            confidence = prediction.confidence,
            infoSummary = "${requestedAction.name} -> '${target.primaryText}' (${target.targetType.label}, conf=${"%.2f".format(prediction.confidence.score)})",
            verificationPlan = "Confirm UI transition or target state delta after dispatch",
        )
    }
}
