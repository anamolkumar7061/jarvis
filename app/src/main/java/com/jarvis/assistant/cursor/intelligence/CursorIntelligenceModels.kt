package com.jarvis.assistant.cursor.intelligence

import android.graphics.Rect
import com.jarvis.assistant.cursor.CursorActionState
import com.jarvis.assistant.cursor.CursorMovementMode
import com.jarvis.assistant.cursor.CursorWordBounds
import com.jarvis.assistant.cursor.TextNavMode

/** All 14 UI target categories recognized by the Part A Smart Target Detection Engine. */
enum class CursorTargetType(val label: String) {
    BUTTON("Button"),
    TEXT_FIELD("Text Field"),
    SEARCH_BOX("Search Box"),
    TEXT_LABEL("Text Label"),
    LINK("Link"),
    MENU("Menu"),
    LIST("List"),
    CARD("Card"),
    SCROLLABLE_AREA("Scrollable Area"),
    CHECKBOX("Checkbox"),
    TOGGLE_SWITCH("Toggle Switch"),
    ICON("Icon"),
    TAB("Tab"),
    POPUP_OR_DIALOG("Popup / Dialog"),
}

/** How a target or text position was located. */
enum class DetectionMethod(val label: String) {
    ACCESSIBILITY_TREE("Accessibility Tree"),
    WORD_SPAN_EXACT("Accessibility Character Bounds (Exact)"),
    WORD_SPAN_ESTIMATED("Proportional Multi-Line Fallback"),
    REIDENTIFIED("Re-identified Node"),
    MEMORY_ASSISTED("Cursor Memory Assisted"),
}

enum class CursorConfidenceLevel {
    HIGH,
    MEDIUM,
    LOW,
}

enum class ContextChangeType {
    APP_CHANGED,
    SCREEN_CHANGED,
    WINDOW_CHANGED,
    LAYOUT_CHANGED,
    SCROLL_CHANGED,
    DIALOG_CHANGED,
    KEYBOARD_VISIBILITY_CHANGED,
    ORIENTATION_CHANGED,
    INSETS_OR_SIZE_CHANGED,
}

/** Clean, structured representation of a screen UI target (safe for logging & memory). */
data class CursorTargetNode(
    val targetId: String,
    val snapshotIndex: Int,
    val packageName: String,
    val windowId: Int,
    val targetType: CursorTargetType,
    val label: String,
    val contentDescription: String,
    val hint: String,
    val resourceId: String,
    val className: String,
    val bounds: Rect,
    val isVisible: Boolean,
    val isEnabled: Boolean,
    val isClickable: Boolean,
    val isLongClickable: Boolean,
    val isEditable: Boolean,
    val isScrollable: Boolean,
    val isCheckable: Boolean,
    val isChecked: Boolean,
    val isFocused: Boolean,
    val isSelected: Boolean,
    val isSensitive: Boolean,
    val textLength: Int = label.length,
    val parentSignature: String = "",
    val detectionMethod: DetectionMethod = DetectionMethod.ACCESSIBILITY_TREE,
) {
    val primaryText: String
        get() = label.ifBlank { contentDescription }.ifBlank { hint }.ifBlank { resourceId }

    val centerX: Float get() = bounds.exactCenterX()
    val centerY: Float get() = bounds.exactCenterY()
}

/** Live context snapshot tracking app, window, layout, scroll, dialog, keyboard, orientation, and insets. */
data class ScreenContextState(
    val packageName: String = "",
    val windowId: Int = -1,
    val windowCount: Int = 0,
    val screenSignature: String = "",
    val layoutHash: Int = 0,
    val scrollSignature: String = "",
    val hasDialogOrPopup: Boolean = false,
    val isKeyboardVisible: Boolean = false,
    val imeBottomPx: Int = 0,
    val rotation: Int = 0,
    val viewportWidthPx: Int = 0,
    val viewportHeightPx: Int = 0,
    val insetTopPx: Int = 0,
    val insetBottomPx: Int = 0,
    val density: Float = 1f,
    val targetCount: Int = 0,
    val capturedAtMs: Long = System.currentTimeMillis(),
)

data class ContextChangeReport(
    val changed: Boolean,
    val changes: Set<ContextChangeType>,
    val coordinatesInvalidated: Boolean,
    val scrollDeltaX: Float = 0f,
    val scrollDeltaY: Float = 0f,
    val summary: String = "No context change",
)

data class CursorConfidenceScore(
    val score: Float,
    val level: CursorConfidenceLevel,
    val factors: List<String>,
)

data class TargetPrediction(
    val target: CursorTargetNode?,
    val query: String,
    val confidence: CursorConfidenceScore,
    val detectionMethod: DetectionMethod,
    val reason: String,
    val requiresAdditionalDetection: Boolean,
    val candidatesConsidered: Int = 0,
)

data class TargetValidationResult(
    val isValid: Boolean,
    val checksPassed: List<String>,
    val failureReason: String = "",
    val requiresConfirmation: Boolean = false,
    val invalidatedCoordinates: Boolean = false,
)

data class PostActionVerification(
    val dispatchedOk: Boolean,
    val uiChanged: Boolean,
    val targetResponded: Boolean,
    val verifiedSuccess: Boolean,
    val summary: String,
)

enum class CursorDecisionAction {
    AUTO_EXECUTE,
    RE_DETECT,
    REQUEST_CONFIRMATION,
    SAFE_CANCEL,
}

data class CursorDecision(
    val decisionId: String,
    val action: CursorDecisionAction,
    val target: CursorTargetNode?,
    val requestedAction: CursorActionState,
    val reason: String,
    val confidence: CursorConfidenceScore,
    val infoSummary: String,
    val verificationPlan: String,
)

data class ReidentificationResult(
    val found: Boolean,
    val target: CursorTargetNode?,
    val matchStrategy: String,
    val confidence: Float,
)

/** Privacy-filtered learned target preference stored on device and editable/exportable by the user. */
data class CursorMemoryEntry(
    val entryId: String,
    val packageName: String,
    val screenSignature: String,
    val resourceId: String,
    val normalizedLabel: String,
    val targetType: CursorTargetType,
    val preferredRelX: Float,
    val preferredRelY: Float,
    val successCount: Int,
    val failureCount: Int,
    val lastUsedMs: Long,
    val notes: String = "",
)

data class InteractionHistoryRecord(
    val recordId: String,
    val taskId: String,
    val cursorId: String,
    val packageName: String,
    val targetSummary: String,
    val action: CursorActionState,
    val confidence: Float,
    val decisionAction: CursorDecisionAction,
    val dispatched: Boolean,
    val verifiedSuccess: Boolean,
    val timestampMs: Long,
    val detail: String,
)

data class CursorTaskStep(
    val stepIndex: Int,
    val rawInstruction: String,
    val targetQuery: String,
    val desiredAction: CursorActionState,
    val completed: Boolean = false,
)

data class CursorTaskContext(
    val taskId: String,
    val fullGoal: String,
    val steps: List<CursorTaskStep>,
    val currentStepIndex: Int = 0,
    val waitingForScreenChange: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
) {
    val currentStep: CursorTaskStep?
        get() = steps.getOrNull(currentStepIndex)

    val isFinished: Boolean
        get() = steps.isNotEmpty() && currentStepIndex >= steps.size
}

/** Diagnostic snapshot surfaced in CursorDiagnosticsActivity (Part A). */
data class CursorIntelligenceDiagnostics(
    val context: ScreenContextState,
    val lastPredictionSummary: String,
    val lastValidationSummary: String,
    val lastDecisionSummary: String,
    val lastConfidenceScore: Float,
    val memoryEnabled: Boolean,
    val memoryCount: Int,
    val historyCount: Int,
    val lastReidentificationSummary: String,
    val activeTaskSummary: String,
    val wordNavigationSummary: String,
)

/** Clean Part B Movement/Sound contract emitted by Part A. */
enum class MovementPriority {
    LOW,
    NORMAL,
    HIGH,
    URGENT,
}

data class CursorMovementCommandContract(
    val cursorId: String,
    val taskId: String,
    val targetX: Float,
    val targetY: Float,
    val actionState: CursorActionState,
    val label: String,
    val movementMode: CursorMovementMode,
    val priority: MovementPriority = MovementPriority.NORMAL,
    val sourceMethod: DetectionMethod = DetectionMethod.ACCESSIBILITY_TREE,
    val confidence: Float = 1f,
)

/** Clean Part C Multi-Cursor / Analytics / Profile handoff context. */
data class PartCEngineContext(
    val taskId: String,
    val activeStepIndex: Int,
    val totalSteps: Int,
    val cursorIds: List<String>,
    val avgConfidence: Float,
    val recentSuccessRate: Float,
    val activePackage: String,
)

/** Result of a word/sentence/paragraph/selection/clipboard navigation command. */
data class TextNavigationResult(
    val success: Boolean,
    val mode: TextNavMode,
    val activeSpan: CursorWordBounds?,
    val selectionStart: Int,
    val selectionEnd: Int,
    val totalTokens: Int,
    val currentIndex: Int,
    val isExact: Boolean,
    val message: String,
)

/** Shared contract between Jarvis AI Agent and the Cursor Intelligence Engine. */
interface CursorAgentInterface {
    fun beginTask(taskId: String, goal: String): CursorTaskContext
    fun updateScreenContext(
        newContext: ScreenContextState,
        nodes: List<CursorTargetNode>,
    ): ContextChangeReport

    fun predictAndDecideNextTarget(
        goalOrQuery: String,
        requestedAction: CursorActionState = CursorActionState.CLICKING,
        confirmedByUser: Boolean = false,
    ): Pair<TargetPrediction, CursorDecision>

    fun verifyAfterAction(
        beforeContext: ScreenContextState,
        afterContext: ScreenContextState,
        target: CursorTargetNode?,
        systemAccepted: Boolean,
        cursorId: String = "cursor-0",
        decision: CursorDecision? = null,
    ): PostActionVerification

    fun buildMovementCommand(
        decision: CursorDecision,
        cursorId: String = "cursor-0",
        mode: CursorMovementMode = CursorMovementMode.ADAPTIVE,
    ): CursorMovementCommandContract?

    fun exportPartCContext(): PartCEngineContext
    fun diagnostics(): CursorIntelligenceDiagnostics
}
