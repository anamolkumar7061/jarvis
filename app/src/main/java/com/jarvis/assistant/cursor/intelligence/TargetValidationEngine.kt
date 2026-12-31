package com.jarvis.assistant.cursor.intelligence

import com.jarvis.assistant.agent.SensitiveActions
import com.jarvis.assistant.cursor.CursorActionState

/**
 * Component #6 — Target Validation Engine.
 * Performs 6-point pre-action validation (visibility, enabled status, valid bounds, action
 * compatibility, active window alignment, coordinate freshness) and 4-point post-action
 * verification (click dispatch alone is NOT treated as success).
 */
class TargetValidationEngine {

    fun validateBeforeAction(
        target: CursorTargetNode?,
        requestedAction: CursorActionState,
        currentContext: ScreenContextState,
        coordinatesValid: Boolean,
        confirmedByUser: Boolean = false,
    ): TargetValidationResult {
        if (target == null) {
            return TargetValidationResult(
                isValid = false,
                checksPassed = emptyList(),
                failureReason = "Target node is null",
            )
        }
        val passed = mutableListOf<String>()

        if (target.isSensitive) {
            return TargetValidationResult(
                isValid = false,
                checksPassed = passed,
                failureReason = "Target is marked sensitive/password-protected",
            )
        }
        passed += "non_sensitive"

        if (!target.isVisible) {
            return TargetValidationResult(
                isValid = false,
                checksPassed = passed,
                failureReason = "Target '${target.primaryText}' is not visible on screen",
            )
        }
        passed += "visible"

        if (!target.isEnabled) {
            return TargetValidationResult(
                isValid = false,
                checksPassed = passed,
                failureReason = "Target '${target.primaryText}' is disabled",
            )
        }
        passed += "enabled"

        val b = target.bounds
        val inViewport = if (currentContext.viewportWidthPx > 0 && currentContext.viewportHeightPx > 0) {
            b.right > 0 && b.bottom > 0 &&
                b.left < currentContext.viewportWidthPx &&
                b.top < currentContext.viewportHeightPx
        } else {
            !b.isEmpty
        }
        if (b.isEmpty || b.width() <= 0 || b.height() <= 0 || !inViewport) {
            return TargetValidationResult(
                isValid = false,
                checksPassed = passed,
                failureReason = "Target '${target.primaryText}' has invalid or off-screen bounds $b",
            )
        }
        passed += "valid_bounds"

        if (currentContext.windowId != -1 && target.windowId != -1 && target.windowId != currentContext.windowId &&
            target.targetType != CursorTargetType.POPUP_OR_DIALOG
        ) {
            return TargetValidationResult(
                isValid = false,
                checksPassed = passed,
                failureReason = "Window mismatch: target window ${target.windowId} != active ${currentContext.windowId}",
                invalidatedCoordinates = true,
            )
        }
        passed += "active_window"

        if (!coordinatesValid) {
            return TargetValidationResult(
                isValid = false,
                checksPassed = passed,
                failureReason = "Coordinates invalidated by recent UI/context change; re-detection required",
                invalidatedCoordinates = true,
            )
        }
        passed += "fresh_coordinates"

        if (requestedAction == CursorActionState.TYPING && !target.isEditable) {
            return TargetValidationResult(
                isValid = false,
                checksPassed = passed,
                failureReason = "Target '${target.primaryText}' is not editable",
            )
        }
        if (requestedAction == CursorActionState.SCROLLING && !target.isScrollable) {
            return TargetValidationResult(
                isValid = false,
                checksPassed = passed,
                failureReason = "Target '${target.primaryText}' is not scrollable",
            )
        }
        passed += "intent_match"

        val sensitiveLabel = SensitiveActions.needsConfirmation(target.primaryText)
        if (sensitiveLabel && !confirmedByUser) {
            return TargetValidationResult(
                isValid = false,
                checksPassed = passed,
                failureReason = "Sensitive action '${target.primaryText}' requires explicit confirmation",
                requiresConfirmation = true,
            )
        }

        return TargetValidationResult(
            isValid = true,
            checksPassed = passed,
            requiresConfirmation = false,
        )
    }

    /**
     * Verifies actual UI outcome after dispatch. Returning true from Accessibility performAction /
     * dispatchGesture alone without observable state/layout/screen change is flagged honestly.
     */
    fun verifyAfterAction(
        beforeContext: ScreenContextState,
        afterContext: ScreenContextState,
        beforeTarget: CursorTargetNode?,
        afterTargets: List<CursorTargetNode>,
        systemAccepted: Boolean,
    ): PostActionVerification {
        if (!systemAccepted) {
            return PostActionVerification(
                dispatchedOk = false,
                uiChanged = false,
                targetResponded = false,
                verifiedSuccess = false,
                summary = "System rejected action dispatch",
            )
        }

        val uiChanged = beforeContext.packageName != afterContext.packageName ||
            beforeContext.windowId != afterContext.windowId ||
            beforeContext.screenSignature != afterContext.screenSignature ||
            beforeContext.layoutHash != afterContext.layoutHash ||
            beforeContext.scrollSignature != afterContext.scrollSignature ||
            beforeContext.hasDialogOrPopup != afterContext.hasDialogOrPopup ||
            beforeContext.isKeyboardVisible != afterContext.isKeyboardVisible

        val targetResponded = if (beforeTarget == null) {
            uiChanged
        } else {
            val afterMatch = afterTargets.firstOrNull {
                (beforeTarget.resourceId.isNotEmpty() && it.resourceId == beforeTarget.resourceId) ||
                    (it.label == beforeTarget.label && it.targetType == beforeTarget.targetType)
            }
            uiChanged ||
                afterMatch == null ||
                afterMatch.isChecked != beforeTarget.isChecked ||
                afterMatch.isSelected != beforeTarget.isSelected ||
                afterMatch.isFocused != beforeTarget.isFocused ||
                afterMatch.textLength != beforeTarget.textLength ||
                afterMatch.label != beforeTarget.label
        }

        val verified = systemAccepted && (uiChanged || targetResponded)
        val summary = when {
            uiChanged -> "Verified: screen/UI state changed after action"
            targetResponded -> "Verified: target state changed in-place"
            else -> "Dispatched only: no observable UI or target state change"
        }
        return PostActionVerification(
            dispatchedOk = systemAccepted,
            uiChanged = uiChanged,
            targetResponded = targetResponded,
            verifiedSuccess = verified,
            summary = summary,
        )
    }
}
