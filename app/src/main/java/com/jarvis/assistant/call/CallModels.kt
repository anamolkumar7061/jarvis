package com.jarvis.assistant.call

/** Four selectable Call Assistant operating modes. */
enum class CallHandlingMode(val label: String, val shortLabel: String, val summary: String) {
    MANUAL(
        label = "Mode A · Manual",
        shortLabel = "Manual",
        summary = "Never auto-answers. Detects calls, announces caller if enabled, and answers or rejects only on your command.",
    ),
    SMART_SCREENING(
        label = "Mode B · Smart Screening",
        shortLabel = "Smart Screen",
        summary = "Screens callers when enabled, collects name, purpose & urgency, then asks your approval before connecting.",
    ),
    AUTOMATIC(
        label = "Mode C · Automatic",
        shortLabel = "Automatic",
        summary = "Explicit opt-in only. Executes your saved rules automatically for saved, unknown, and priority contacts.",
    ),
    CUSTOM(
        label = "Mode D · Custom Rules",
        shortLabel = "Custom",
        summary = "Applies per-contact overrides, VIP emergency alerts, quiet hours, and category-specific call rules.",
    );

    companion object {
        fun fromName(name: String?): CallHandlingMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: MANUAL
    }
}

/** Rule executed when an incoming call matches a category or selected contact. */
enum class CallerCategoryAction(val label: String, val description: String) {
    RING_NORMALLY("Ring normally", "Let the phone ring without assistant interruption"),
    ANNOUNCE_ONLY("Announce caller", "Speak caller name aloud and wait for your command"),
    SCREEN_AND_ASK("Screen & ask user", "Collect caller name, purpose & urgency, then request approval"),
    AUTO_ANSWER_AND_GREET("Auto-answer & greet", "Answer automatically (requires Auto-Answer + permissions) and greet"),
    COLLECT_MESSAGE("Collect message", "Explain you are unavailable and record caller's message"),
    SILENCE_OR_REJECT("Silence / Reject", "Silence or decline unwanted calls when Call Screening role is active");

    companion object {
        fun fromName(name: String?): CallerCategoryAction =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: RING_NORMALLY
    }
}

enum class CallUrgency(val label: String) {
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High"),
    EMERGENCY("Emergency");

    companion object {
        fun fromName(name: String?): CallUrgency =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: LOW
    }
}

enum class CallStatus(val label: String) {
    IDLE("Idle"),
    RINGING("Ringing"),
    SCREENING("Screening"),
    ACTIVE("Active"),
    ENDED("Ended"),
}

enum class ScreeningStatus(val label: String) {
    NONE("Not active"),
    ACTIVE("Screening caller"),
    AWAITING_DECISION("Awaiting your decision"),
    COMPLETED("Completed"),
    SKIPPED("Skipped"),
}

enum class ApprovalStatus(val label: String) {
    NOT_NEEDED("Not required"),
    PENDING("Pending your approval"),
    APPROVED("Approved to connect"),
    REJECTED("Declined by user"),
}

enum class CallDirection(val label: String) {
    INCOMING("Incoming"),
    OUTGOING("Outgoing"),
}

enum class SupportLevel(val label: String) {
    IMPLEMENTED("Implemented"),
    PARTIAL("Partially Supported"),
    NOT_SUPPORTED("Not Supported / OS-Restricted"),
}

data class CapabilityItem(
    val title: String,
    val level: SupportLevel,
    val detail: String,
)

data class CallCapabilities(
    val androidSdk: Int,
    val hasReadPhoneState: Boolean,
    val hasAnswerPhoneCalls: Boolean,
    val hasCallPhone: Boolean,
    val hasReadContacts: Boolean,
    val hasPostNotifications: Boolean,
    val hasRecordAudio: Boolean,
    val hasCallScreeningRole: Boolean,
    val hasDefaultDialerRole: Boolean,
    val batteryUnrestricted: Boolean,
    val items: List<CapabilityItem>,
) {
    val canDetectCalls: Boolean get() = hasReadPhoneState || hasCallScreeningRole || hasDefaultDialerRole
    val canControlAnswerEnd: Boolean get() = hasAnswerPhoneCalls || hasDefaultDialerRole
    val missingCorePermissionsCount: Int
        get() = listOf(hasReadPhoneState, hasAnswerPhoneCalls, hasCallPhone, hasReadContacts).count { !it }
}

data class SelectedContactRule(
    val id: String,
    val name: String,
    val phoneNumber: String,
    val action: CallerCategoryAction,
    val isPriorityEmergency: Boolean = false,
    val customNote: String = "",
)

data class CallConfig(
    val enabled: Boolean,
    val mode: CallHandlingMode,
    val autoAnswerEnabled: Boolean,
    val unknownCallerScreeningEnabled: Boolean,
    val savedContactsRule: CallerCategoryAction,
    val unknownCallersRule: CallerCategoryAction,
    val askCallerName: Boolean,
    val askCallerPurpose: Boolean,
    val askCallerUrgency: Boolean,
    val announceIncomingCalls: Boolean,
    val callNotificationsEnabled: Boolean,
    val callLanguage: String, // "auto", "en", "hi", "hinglish"
    val callVoiceId: String,
    val maxScreeningSeconds: Int,
    val quietHoursEnabled: Boolean,
    val quietStartHour: Int,
    val quietStartMinute: Int,
    val quietEndHour: Int,
    val quietEndMinute: Int,
    val respectDnd: Boolean,
    val emergencyBypassQuietHours: Boolean,
    val selectedRules: List<SelectedContactRule>,
)

data class LiveCallSnapshot(
    val callId: String = "",
    val direction: CallDirection = CallDirection.INCOMING,
    val callerNumber: String = "",
    val callerName: String = "",
    val isSavedContact: Boolean = false,
    val isPriorityContact: Boolean = false,
    val status: CallStatus = CallStatus.IDLE,
    val screeningStatus: ScreeningStatus = ScreeningStatus.NONE,
    val approvalStatus: ApprovalStatus = ApprovalStatus.NOT_NEEDED,
    val activeMode: CallHandlingMode = CallHandlingMode.MANUAL,
    val activeRule: CallerCategoryAction = CallerCategoryAction.RING_NORMALLY,
    val startedAtMs: Long = 0L,
    val connectedAtMs: Long = 0L,
    val durationSeconds: Int = 0,
    val callerProvidedName: String = "",
    val callerPurpose: String = "",
    val urgency: CallUrgency = CallUrgency.LOW,
    val collectedMessage: String = "",
    val lastAiReply: String = "",
    val lastCallerUtterance: String = "",
    val statusDetail: String = "No active phone call",
    val viaInCallService: Boolean = false,
    val viaScreeningService: Boolean = false,
) {
    val displayCaller: String
        get() = when {
            callerName.isNotBlank() -> callerName
            callerProvidedName.isNotBlank() -> "$callerProvidedName (Caller)"
            callerNumber.isNotBlank() -> callerNumber
            else -> "Unknown caller"
        }
}

data class CallActivityRecord(
    val id: String,
    val timestamp: Long,
    val direction: CallDirection,
    val callerNumber: String,
    val callerName: String,
    val isSavedContact: Boolean,
    val modeUsed: CallHandlingMode,
    val outcome: String,
    val durationSeconds: Int,
    val callerProvidedName: String,
    val callerPurpose: String,
    val urgency: CallUrgency,
    val collectedMessage: String,
    val summary: String,
)

data class CallActionResult(
    val success: Boolean,
    val message: String,
    val missingRequirement: String? = null,
)
