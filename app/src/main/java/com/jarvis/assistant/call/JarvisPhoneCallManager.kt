package com.jarvis.assistant.call

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.TelecomManager
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.contacts.ContactMatcher
import com.jarvis.assistant.contacts.ContactResolver
import com.jarvis.assistant.notifications.NotificationLog
import com.jarvis.assistant.ui.CallAssistantActivity
import com.jarvis.assistant.voice.Speaker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Central real-time Call Assistant coordinator.
 *
 * Bridges Android telephony callbacks (`TelephonyManager`, `CallScreeningService`, optional `InCallService`),
 * rule evaluation, AI dialogue screening, user approval notifications, and call control commands.
 * Never simulates success when OS permissions or active calls are missing.
 */
class JarvisPhoneCallManager private constructor(context: Context) {
    private val app = context.applicationContext
    val prefs = CallPreferences(app)
    val dialogue = CallDialogueEngine(app)
    private val contacts = ContactResolver(app)
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "jarvis-call").apply { isDaemon = true } }
    private val main = Handler(Looper.getMainLooper())

    private val _liveState = MutableStateFlow(LiveCallSnapshot())
    val liveState: StateFlow<LiveCallSnapshot> = _liveState.asStateFlow()
    private val listeners = java.util.concurrent.CopyOnWriteArraySet<(LiveCallSnapshot) -> Unit>()

    fun addListener(listener: (LiveCallSnapshot) -> Unit) {
        listeners += listener
        main.post { listener(_liveState.value) }
    }

    fun removeListener(listener: (LiveCallSnapshot) -> Unit) {
        listeners -= listener
    }

    private var snapshotState: LiveCallSnapshot
        get() = _liveState.value
        set(value) {
            _liveState.value = value
            main.post { listeners.forEach { it(value) } }
        }

    @Volatile var inCallService: JarvisInCallService? = null
    @Volatile var activeTelecomCall: Call? = null
    @Volatile private var monitorRegistered = false
    @Volatile private var speakerInstance: Speaker? = null

    private var telephonyCallbackAny: Any? = null
    @Suppress("DEPRECATION")
    private var legacyPhoneListener: PhoneStateListener? = null

    private val durationTick = object : Runnable {
        override fun run() {
            val snap = _liveState.value
            if (snap.status == CallStatus.ACTIVE || snap.status == CallStatus.SCREENING || snap.status == CallStatus.RINGING) {
                val base = if (snap.connectedAtMs > 0L) snap.connectedAtMs else snap.startedAtMs
                val sec = if (base > 0L) ((System.currentTimeMillis() - base) / 1000L).toInt().coerceAtLeast(0) else 0
                if (sec != snap.durationSeconds) {
                    snapshotState = snap.copy(durationSeconds = sec)
                }
                if (snap.status == CallStatus.SCREENING &&
                    prefs.enabled &&
                    sec >= prefs.maxScreeningSeconds &&
                    snap.screeningStatus == ScreeningStatus.ACTIVE
                ) {
                    snapshotState = _liveState.value.copy(
                        screeningStatus = ScreeningStatus.AWAITING_DECISION,
                        approvalStatus = ApprovalStatus.PENDING,
                        statusDetail = "Screening time limit reached (${prefs.maxScreeningSeconds}s). Waiting for your decision.",
                    )
                    notifyLiveState(_liveState.value, urgent = true)
                }
                main.postDelayed(this, 1000L)
            }
        }
    }

    data class RuleEvaluation(
        val action: CallerCategoryAction,
        val isSavedContact: Boolean,
        val resolvedName: String,
        val isPriorityEmergency: Boolean,
        val suppressedByQuietHoursOrDnd: Boolean,
        val shouldAutoAnswer: Boolean,
    )

    fun startTelephonyMonitor() {
        if (monitorRegistered) return
        val caps = CallCapabilityInspector.inspect(app)
        if (!caps.hasReadPhoneState) return
        val tm = app.getSystemService(TelephonyManager::class.java) ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(state: Int) {
                        handleTelephonyCallState(state, incomingNumber = null)
                    }
                }
                tm.registerTelephonyCallback(app.mainExecutor, cb)
                telephonyCallbackAny = cb
            } else {
                @Suppress("DEPRECATION")
                val listener = object : PhoneStateListener() {
                    @Deprecated("Deprecated in Java")
                    override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                        handleTelephonyCallState(state, phoneNumber)
                    }
                }
                @Suppress("DEPRECATION")
                tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
                legacyPhoneListener = listener
            }
            monitorRegistered = true
        }
    }

    fun evaluateIncomingRule(
        number: String,
        resolvedName: String,
        isSavedContact: Boolean,
        config: CallConfig = prefs.snapshot(),
        isQuietHoursNow: Boolean = prefs.isInQuietHoursNow(),
        isDndActive: Boolean = CallCapabilityInspector.isDndActive(app),
    ): RuleEvaluation {
        val selected = prefs.matchSelectedRule(number, resolvedName)
        val priority = selected?.isPriorityEmergency == true
        val quietOrDnd = (isQuietHoursNow || (config.respectDnd && isDndActive))

        if (!config.enabled) {
            return RuleEvaluation(
                action = CallerCategoryAction.RING_NORMALLY,
                isSavedContact = isSavedContact,
                resolvedName = resolvedName,
                isPriorityEmergency = priority,
                suppressedByQuietHoursOrDnd = false,
                shouldAutoAnswer = false,
            )
        }

        if (priority && config.emergencyBypassQuietHours) {
            return RuleEvaluation(
                action = selected?.action ?: CallerCategoryAction.ANNOUNCE_ONLY,
                isSavedContact = isSavedContact,
                resolvedName = resolvedName,
                isPriorityEmergency = true,
                suppressedByQuietHoursOrDnd = false,
                shouldAutoAnswer = config.autoAnswerEnabled &&
                    selected?.action == CallerCategoryAction.AUTO_ANSWER_AND_GREET,
            )
        }

        if (quietOrDnd && !priority) {
            val quietAction = when (config.mode) {
                CallHandlingMode.MANUAL -> CallerCategoryAction.RING_NORMALLY
                CallHandlingMode.SMART_SCREENING -> if (!isSavedContact || config.unknownCallerScreeningEnabled) CallerCategoryAction.SCREEN_AND_ASK else CallerCategoryAction.COLLECT_MESSAGE
                CallHandlingMode.AUTOMATIC, CallHandlingMode.CUSTOM -> CallerCategoryAction.COLLECT_MESSAGE
            }
            return RuleEvaluation(
                action = quietAction,
                isSavedContact = isSavedContact,
                resolvedName = resolvedName,
                isPriorityEmergency = false,
                suppressedByQuietHoursOrDnd = true,
                shouldAutoAnswer = false,
            )
        }

        val ruleAction = when (config.mode) {
            CallHandlingMode.MANUAL -> CallerCategoryAction.RING_NORMALLY
            CallHandlingMode.SMART_SCREENING -> when {
                selected != null -> selected.action
                !isSavedContact && config.unknownCallerScreeningEnabled -> CallerCategoryAction.SCREEN_AND_ASK
                isSavedContact && config.savedContactsRule == CallerCategoryAction.SCREEN_AND_ASK -> CallerCategoryAction.SCREEN_AND_ASK
                else -> CallerCategoryAction.ANNOUNCE_ONLY
            }
            CallHandlingMode.AUTOMATIC -> when {
                selected != null -> selected.action
                isSavedContact -> config.savedContactsRule
                else -> if (config.unknownCallerScreeningEnabled) config.unknownCallersRule else CallerCategoryAction.RING_NORMALLY
            }
            CallHandlingMode.CUSTOM -> when {
                selected != null -> selected.action
                isSavedContact -> config.savedContactsRule
                else -> if (config.unknownCallerScreeningEnabled) config.unknownCallersRule else CallerCategoryAction.RING_NORMALLY
            }
        }

        // Strict safeguard: auto-answer NEVER engages without explicit user opt-in AND non-manual mode.
        val autoAllowed = config.autoAnswerEnabled &&
            config.mode != CallHandlingMode.MANUAL &&
            ruleAction == CallerCategoryAction.AUTO_ANSWER_AND_GREET

        return RuleEvaluation(
            action = ruleAction,
            isSavedContact = isSavedContact,
            resolvedName = resolvedName,
            isPriorityEmergency = priority,
            suppressedByQuietHoursOrDnd = false,
            shouldAutoAnswer = autoAllowed,
        )
    }

    /** Called by [JarvisCallScreeningService] before ringing (API 29+). */
    fun onIncomingCallScreened(number: String, resolvedName: String, isSavedContact: Boolean, evaluation: RuleEvaluation) {
        val now = System.currentTimeMillis()
        val config = prefs.snapshot()
        prefs.rememberLastCaller(number, resolvedName)

        val screeningActive = evaluation.action in setOf(
            CallerCategoryAction.SCREEN_AND_ASK,
            CallerCategoryAction.COLLECT_MESSAGE,
        ) && config.enabled

        val initialGreeting = if (screeningActive || evaluation.shouldAutoAnswer) {
            dialogue.buildInitialGreeting(config, resolvedName.ifBlank { number }, isSavedContact)
        } else ""

        val snap = LiveCallSnapshot(
            callId = UUID.randomUUID().toString(),
            direction = CallDirection.INCOMING,
            callerNumber = number,
            callerName = resolvedName,
            isSavedContact = isSavedContact,
            isPriorityContact = evaluation.isPriorityEmergency,
            status = if (screeningActive) CallStatus.SCREENING else CallStatus.RINGING,
            screeningStatus = if (screeningActive) ScreeningStatus.ACTIVE else ScreeningStatus.NONE,
            approvalStatus = if (screeningActive) ApprovalStatus.PENDING else ApprovalStatus.NOT_NEEDED,
            activeMode = config.mode,
            activeRule = evaluation.action,
            startedAtMs = now,
            lastAiReply = initialGreeting,
            statusDetail = buildStatusDetail(evaluation, config),
            viaScreeningService = true,
        )
        snapshotState = snap
        restartTicker()

        if (config.announceIncomingCalls && !evaluation.suppressedByQuietHoursOrDnd) {
            announceCaller(snap.displayCaller, evaluation.isPriorityEmergency)
        }
        if (config.callNotificationsEnabled) {
            notifyLiveState(snap, urgent = evaluation.isPriorityEmergency || screeningActive)
        }
        if (evaluation.shouldAutoAnswer) {
            worker.execute { answerCall() }
        }
    }

    /** Called from TelephonyManager / PHONE_STATE broadcast. */
    fun handleTelephonyCallState(state: Int, incomingNumber: String?) {
        val now = System.currentTimeMillis()
        val num = incomingNumber.orEmpty().trim()
        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> {
                val cur = _liveState.value
                if (cur.status == CallStatus.RINGING || cur.status == CallStatus.SCREENING) {
                    if (num.isNotBlank() && cur.callerNumber.isBlank()) {
                        val match = resolveContactName(num)
                        snapshotState = cur.copy(
                            callerNumber = num,
                            callerName = match.orEmpty(),
                            isSavedContact = match != null,
                        )
                        prefs.rememberLastCaller(num, match.orEmpty())
                    }
                    return
                }
                val resolved = if (num.isNotBlank()) resolveContactName(num) else null
                val eval = evaluateIncomingRule(num, resolved.orEmpty(), resolved != null)
                if (num.isNotBlank()) prefs.rememberLastCaller(num, resolved.orEmpty())
                val config = prefs.snapshot()
                val screeningActive = config.enabled && (eval.action == CallerCategoryAction.SCREEN_AND_ASK || eval.action == CallerCategoryAction.COLLECT_MESSAGE)
                val snap = LiveCallSnapshot(
                    callId = UUID.randomUUID().toString(),
                    direction = CallDirection.INCOMING,
                    callerNumber = num,
                    callerName = resolved.orEmpty(),
                    isSavedContact = resolved != null,
                    isPriorityContact = eval.isPriorityEmergency,
                    status = if (screeningActive) CallStatus.SCREENING else CallStatus.RINGING,
                    screeningStatus = if (screeningActive) ScreeningStatus.ACTIVE else ScreeningStatus.NONE,
                    approvalStatus = if (screeningActive) ApprovalStatus.PENDING else ApprovalStatus.NOT_NEEDED,
                    activeMode = config.mode,
                    activeRule = eval.action,
                    startedAtMs = now,
                    lastAiReply = if (screeningActive || eval.shouldAutoAnswer) {
                        dialogue.buildInitialGreeting(config, resolved ?: num, resolved != null)
                    } else "",
                    statusDetail = buildStatusDetail(eval, config),
                )
                snapshotState = snap
                restartTicker()
                if (config.announceIncomingCalls && !eval.suppressedByQuietHoursOrDnd && !eval.shouldAutoAnswer) {
                    announceCaller(snap.displayCaller, eval.isPriorityEmergency)
                }
                if (config.callNotificationsEnabled) {
                    notifyLiveState(snap, urgent = eval.isPriorityEmergency || screeningActive)
                }
                if (eval.shouldAutoAnswer) {
                    worker.execute { answerCall() }
                }
            }
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                val cur = _liveState.value
                if (cur.status == CallStatus.IDLE || cur.status == CallStatus.ENDED) {
                    val resolved = if (num.isNotBlank()) resolveContactName(num) else null
                    snapshotState = LiveCallSnapshot(
                        callId = UUID.randomUUID().toString(),
                        direction = CallDirection.OUTGOING,
                        callerNumber = num,
                        callerName = resolved.orEmpty(),
                        isSavedContact = resolved != null,
                        status = CallStatus.ACTIVE,
                        activeMode = prefs.mode,
                        startedAtMs = now,
                        connectedAtMs = now,
                        statusDetail = "Call in progress",
                    )
                } else {
                    snapshotState = cur.copy(
                        status = CallStatus.ACTIVE,
                        connectedAtMs = if (cur.connectedAtMs == 0L) now else cur.connectedAtMs,
                        statusDetail = "Call active",
                    )
                }
                restartTicker()
                if (prefs.callNotificationsEnabled) notifyLiveState(_liveState.value, urgent = false)
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                finalizeCurrentCall(outcome = if (_liveState.value.status == CallStatus.RINGING) "Missed / Ended" else "Completed")
            }
        }
    }

    /** Called by [JarvisInCallService] when Jarvis is Default Phone App. */
    fun onInCallStateChanged(call: Call?, state: Int, number: String?, connectTimeMs: Long) {
        activeTelecomCall = if (state == Call.STATE_DISCONNECTED) null else call
        val cleanNum = number.orEmpty().trim()
        val resolved = if (cleanNum.isNotBlank()) resolveContactName(cleanNum) else null
        when (state) {
            Call.STATE_RINGING -> {
                val eval = evaluateIncomingRule(cleanNum, resolved.orEmpty(), resolved != null)
                val config = prefs.snapshot()
                val screeningActive = config.enabled && (eval.action == CallerCategoryAction.SCREEN_AND_ASK || eval.action == CallerCategoryAction.COLLECT_MESSAGE)
                if (cleanNum.isNotBlank()) prefs.rememberLastCaller(cleanNum, resolved.orEmpty())
                val snap = LiveCallSnapshot(
                    callId = _liveState.value.callId.ifBlank { UUID.randomUUID().toString() },
                    direction = CallDirection.INCOMING,
                    callerNumber = cleanNum,
                    callerName = resolved.orEmpty(),
                    isSavedContact = resolved != null,
                    isPriorityContact = eval.isPriorityEmergency,
                    status = if (screeningActive) CallStatus.SCREENING else CallStatus.RINGING,
                    screeningStatus = if (screeningActive) ScreeningStatus.ACTIVE else ScreeningStatus.NONE,
                    approvalStatus = if (screeningActive) ApprovalStatus.PENDING else ApprovalStatus.NOT_NEEDED,
                    activeMode = config.mode,
                    activeRule = eval.action,
                    startedAtMs = System.currentTimeMillis(),
                    lastAiReply = if (screeningActive || eval.shouldAutoAnswer) {
                        dialogue.buildInitialGreeting(config, resolved ?: cleanNum, resolved != null)
                    } else "",
                    statusDetail = buildStatusDetail(eval, config),
                    viaInCallService = true,
                )
                snapshotState = snap
                restartTicker()
                if (config.callNotificationsEnabled) notifyLiveState(snap, urgent = true)
                if (eval.shouldAutoAnswer) worker.execute { answerCall() }
            }
            Call.STATE_ACTIVE, Call.STATE_DIALING, Call.STATE_CONNECTING -> {
                val cur = _liveState.value
                val now = System.currentTimeMillis()
                snapshotState = cur.copy(
                    callId = cur.callId.ifBlank { UUID.randomUUID().toString() },
                    callerNumber = cleanNum.ifBlank { cur.callerNumber },
                    callerName = resolved ?: cur.callerName,
                    isSavedContact = cur.isSavedContact || resolved != null,
                    status = CallStatus.ACTIVE,
                    startedAtMs = if (cur.startedAtMs == 0L) now else cur.startedAtMs,
                    connectedAtMs = if (state == Call.STATE_ACTIVE) (if (connectTimeMs > 0L) connectTimeMs else now) else cur.connectedAtMs,
                    viaInCallService = true,
                    statusDetail = if (state == Call.STATE_ACTIVE) "Connected via InCallService" else "Dialing…",
                )
                restartTicker()
            }
            Call.STATE_DISCONNECTED -> {
                finalizeCurrentCall("Disconnected")
            }
        }
    }

    /** Processes a caller utterance during AI Screening and notifies user when ready for decision. */
    fun processScreeningTurn(callerSpeech: String, useLlm: Boolean = true): ScreeningTurnResult {
        val config = prefs.snapshot()
        val cur = _liveState.value
        val result = dialogue.processCallerUtterance(
            callerSpeech = callerSpeech,
            snapshot = cur,
            config = config,
            useLlmIfAvailable = useLlm,
        )
        val nextUrgency = result.extractedUrgency
        val awaiting = result.readyForUserDecision
        val nextSnap = cur.copy(
            callerProvidedName = result.extractedName,
            callerPurpose = result.extractedPurpose,
            urgency = nextUrgency,
            collectedMessage = result.extractedMessage,
            lastCallerUtterance = callerSpeech.take(200),
            lastAiReply = result.replyToCaller,
            screeningStatus = if (awaiting) ScreeningStatus.AWAITING_DECISION else ScreeningStatus.ACTIVE,
            approvalStatus = if (awaiting && cur.approvalStatus != ApprovalStatus.APPROVED && cur.approvalStatus != ApprovalStatus.REJECTED) {
                ApprovalStatus.PENDING
            } else cur.approvalStatus,
            statusDetail = if (awaiting) {
                "Screened: ${result.extractedPurpose.ifBlank { "Ready for approval" }} (${result.extractedUrgency.label})"
            } else {
                "Collecting caller details…"
            },
        )
        snapshotState = nextSnap
        if (config.callNotificationsEnabled) {
            notifyLiveState(nextSnap, urgent = awaiting || nextUrgency >= CallUrgency.HIGH)
        }
        return result
    }

    fun approveConnectAndAnswer(): CallActionResult {
        val cur = _liveState.value
        if (cur.status == CallStatus.IDLE || cur.status == CallStatus.ENDED) {
            return CallActionResult(false, "There is no incoming call waiting for approval.")
        }
        snapshotState = cur.copy(
            approvalStatus = ApprovalStatus.APPROVED,
            screeningStatus = ScreeningStatus.COMPLETED,
            statusDetail = "Approved by you. Connecting call…",
        )
        return answerCall()
    }

    fun declineAndCollectMessage(reason: String = "User declined connection"): CallActionResult {
        val cur = _liveState.value
        snapshotState = cur.copy(
            approvalStatus = ApprovalStatus.REJECTED,
            screeningStatus = ScreeningStatus.COMPLETED,
            statusDetail = reason,
        )
        val endResult = rejectCall()
        finalizeCurrentCall(if (endResult.success) "Declined after screening" else "Declined (dialer reject unavailable)")
        return endResult
    }

    @SuppressLint("MissingPermission")
    fun answerCall(): CallActionResult {
        val cur = _liveState.value
        if (cur.status != CallStatus.RINGING && cur.status != CallStatus.SCREENING) {
            return CallActionResult(false, "No ringing call is currently active.")
        }
        activeTelecomCall?.let { call ->
            if (call.state == Call.STATE_RINGING) {
                return runCatching {
                    call.answer(0)
                    snapshotState = cur.copy(
                        status = CallStatus.ACTIVE,
                        connectedAtMs = System.currentTimeMillis(),
                        statusDetail = "Call answered via InCallService",
                    )
                    CallActionResult(true, "Call answered.")
                }.getOrElse { e ->
                    CallActionResult(false, "Couldn't answer via InCallService: ${e.message}")
                }
            }
        }
        val caps = CallCapabilityInspector.inspect(app)
        if (!caps.hasAnswerPhoneCalls) {
            return CallActionResult(
                success = false,
                message = "Missing ANSWER_PHONE_CALLS permission. Grant permission in Call Settings to let Jarvis answer calls.",
                missingRequirement = android.Manifest.permission.ANSWER_PHONE_CALLS,
            )
        }
        return runCatching {
            val tm = app.getSystemService(TelecomManager::class.java)
                ?: return@runCatching CallActionResult(false, "Telecom service unavailable on this device.")
            @Suppress("DEPRECATION")
            tm.acceptRingingCall()
            snapshotState = cur.copy(
                status = CallStatus.ACTIVE,
                connectedAtMs = System.currentTimeMillis(),
                statusDetail = "Call answered via TelecomManager",
            )
            CallActionResult(true, "Answered incoming call.")
        }.getOrElse { e ->
            CallActionResult(false, "Android refused acceptRingingCall(): ${e.message}")
        }
    }

    @SuppressLint("MissingPermission")
    fun rejectCall(): CallActionResult {
        val cur = _liveState.value
        if (cur.status != CallStatus.RINGING && cur.status != CallStatus.SCREENING) {
            return CallActionResult(false, "No ringing call to reject.")
        }
        activeTelecomCall?.let { call ->
            return runCatching {
                call.reject(false, null)
                finalizeCurrentCall("Rejected")
                CallActionResult(true, "Call rejected.")
            }.getOrElse { e ->
                CallActionResult(false, "Couldn't reject via InCallService: ${e.message}")
            }
        }
        return endCallInternal("Rejected")
    }

    fun endCall(): CallActionResult {
        val cur = _liveState.value
        if (cur.status == CallStatus.IDLE || cur.status == CallStatus.ENDED) {
            return CallActionResult(false, "No active call to end.")
        }
        activeTelecomCall?.let { call ->
            return runCatching {
                call.disconnect()
                finalizeCurrentCall("Ended by user")
                CallActionResult(true, "Call ended.")
            }.getOrElse { e ->
                CallActionResult(false, "Couldn't disconnect via InCallService: ${e.message}")
            }
        }
        return endCallInternal("Ended by user")
    }

    @SuppressLint("MissingPermission")
    private fun endCallInternal(outcome: String): CallActionResult {
        val caps = CallCapabilityInspector.inspect(app)
        if (!caps.hasAnswerPhoneCalls) {
            return CallActionResult(
                success = false,
                message = "Missing ANSWER_PHONE_CALLS permission to reject or end calls.",
                missingRequirement = android.Manifest.permission.ANSWER_PHONE_CALLS,
            )
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return CallActionResult(
                success = false,
                message = "Programmatic endCall() requires Android 9 (API 28) or Default Dialer role.",
                missingRequirement = "API_28",
            )
        }
        return runCatching {
            val tm = app.getSystemService(TelecomManager::class.java)
                ?: return@runCatching CallActionResult(false, "Telecom service unavailable.")
            @Suppress("DEPRECATION")
            val ok = tm.endCall()
            if (ok) {
                finalizeCurrentCall(outcome)
                CallActionResult(true, "Call ended.")
            } else {
                CallActionResult(false, "Android Telecom returned false for endCall() (no active call or OS restriction).")
            }
        }.getOrElse { e ->
            CallActionResult(false, "Telecom endCall() failed: ${e.message}")
        }
    }

    fun setSpeakerphone(enabled: Boolean): CallActionResult {
        val svc = inCallService
        if (svc != null) {
            val route = if (enabled) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_EARPIECE
            runCatching { svc.setAudioRoute(route) }
            return CallActionResult(true, if (enabled) "Speakerphone requested via InCallService." else "Earpiece requested via InCallService.")
        }
        val am = app.getSystemService(AudioManager::class.java)
            ?: return CallActionResult(false, "AudioManager unavailable.")
        @Suppress("DEPRECATION")
        am.isSpeakerphoneOn = enabled
        return CallActionResult(true, if (enabled) "Speakerphone enabled." else "Speakerphone disabled.")
    }

    fun finalizeCurrentCall(outcome: String) {
        main.removeCallbacks(durationTick)
        val snap = _liveState.value
        if (snap.status == CallStatus.IDLE || snap.status == CallStatus.ENDED) return
        val base = if (snap.connectedAtMs > 0L) snap.connectedAtMs else snap.startedAtMs
        val dur = if (snap.connectedAtMs > 0L && base > 0L) {
            ((System.currentTimeMillis() - snap.connectedAtMs) / 1000L).toInt().coerceAtLeast(0)
        } else snap.durationSeconds

        val record = CallActivityRecord(
            id = snap.callId.ifBlank { UUID.randomUUID().toString() },
            timestamp = System.currentTimeMillis(),
            direction = snap.direction,
            callerNumber = snap.callerNumber,
            callerName = snap.callerName,
            isSavedContact = snap.isSavedContact,
            modeUsed = snap.activeMode,
            outcome = outcome,
            durationSeconds = dur,
            callerProvidedName = snap.callerProvidedName,
            callerPurpose = snap.callerPurpose,
            urgency = snap.urgency,
            collectedMessage = snap.collectedMessage,
            summary = buildString {
                append(snap.displayCaller)
                append(" · ").append(outcome)
                if (snap.callerPurpose.isNotBlank()) append(" · ").append(snap.callerPurpose)
            },
        )
        prefs.recordCallActivity(record)
        NotificationLog.post(
            app,
            NotificationLog.Category.SERVICE,
            "Call: ${snap.displayCaller}",
            record.summary,
        )
        snapshotState = snap.copy(
            status = CallStatus.ENDED,
            durationSeconds = dur,
            statusDetail = outcome,
        )
        cancelLiveNotification()
    }

    fun resetToIdle() {
        main.removeCallbacks(durationTick)
        snapshotState = LiveCallSnapshot(activeMode = prefs.mode)
        cancelLiveNotification()
    }

    private fun resolveContactName(number: String): String? {
        if (!contacts.hasContactsPermission()) return null
        val targetDigits = CallPreferences.digitsKey(number)
        if (targetDigits.length < 6) return null
        return contacts.contacts().firstOrNull { c ->
            c.numbers.any { CallPreferences.digitsKey(it.number) == targetDigits }
        }?.name
    }

    private fun buildStatusDetail(eval: RuleEvaluation, config: CallConfig): String = when {
        !config.enabled -> "Call Assistant disabled (system Phone handles normally)"
        eval.isPriorityEmergency -> "Priority emergency caller alert"
        eval.suppressedByQuietHoursOrDnd -> "Quiet Hours / DND active · ${eval.action.label}"
        else -> "${config.mode.shortLabel} · ${eval.action.label}"
    }

    private fun restartTicker() {
        main.removeCallbacks(durationTick)
        main.postDelayed(durationTick, 1000L)
    }

    private fun announceCaller(callerDisplay: String, priority: Boolean) {
        worker.execute {
            val spk = speakerInstance ?: Speaker(app).also { speakerInstance = it }
            val text = if (priority) {
                "Priority incoming call from $callerDisplay."
            } else {
                "Incoming call from $callerDisplay."
            }
            runCatching { spk.speak(text) {} }
        }
    }

    private fun ensureChannel() {
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Jarvis Call Assistant",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = "Live incoming call screening summaries and controls"
                }
            )
        }
    }

    private fun notifyLiveState(snap: LiveCallSnapshot, urgent: Boolean) {
        val caps = CallCapabilityInspector.inspect(app)
        if (!caps.hasPostNotifications) return
        ensureChannel()
        val nm = app.getSystemService(NotificationManager::class.java) ?: return

        val openIntent = PendingIntent.getActivity(
            app,
            401,
            Intent(app, CallAssistantActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun actionPi(action: String, code: Int): PendingIntent = PendingIntent.getBroadcast(
            app,
            code,
            Intent(app, CallActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val body = buildString {
            append(snap.statusDetail)
            if (snap.callerPurpose.isNotBlank()) append("\nPurpose: ").append(snap.callerPurpose)
            if (snap.urgency >= CallUrgency.HIGH) append(" [").append(snap.urgency.label).append("]")
        }

        val builder = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle("${snap.status.label}: ${snap.displayCaller}")
            .setContentText(snap.statusDetail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(if (urgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setOngoing(snap.status == CallStatus.RINGING || snap.status == CallStatus.SCREENING || snap.status == CallStatus.ACTIVE)
            .setOnlyAlertOnce(!urgent)
            .setContentIntent(openIntent)

        when (snap.status) {
            CallStatus.RINGING, CallStatus.SCREENING -> {
                if (snap.screeningStatus == ScreeningStatus.AWAITING_DECISION) {
                    builder.addAction(0, "Approve & Answer", actionPi(CallActionReceiver.ACTION_APPROVE_CONNECT, 411))
                    builder.addAction(0, "Decline", actionPi(CallActionReceiver.ACTION_DECLINE_CONNECT, 412))
                } else {
                    builder.addAction(0, "Answer", actionPi(CallActionReceiver.ACTION_ANSWER_CALL, 413))
                    builder.addAction(0, "Reject", actionPi(CallActionReceiver.ACTION_REJECT_CALL, 414))
                }
            }
            CallStatus.ACTIVE -> {
                builder.addAction(0, "End Call", actionPi(CallActionReceiver.ACTION_END_CALL, 415))
            }
            else -> Unit
        }
        runCatching { nm.notify(NOTIF_ID, builder.build()) }
    }

    private fun cancelLiveNotification() {
        runCatching {
            app.getSystemService(NotificationManager::class.java)?.cancel(NOTIF_ID)
        }
    }

    companion object {
        private const val CHANNEL_ID = "jarvis_call_assistant"
        private const val NOTIF_ID = 42

        @android.annotation.SuppressLint("StaticFieldLeak") // Holds applicationContext only
        @Volatile private var instance: JarvisPhoneCallManager? = null

        fun get(context: Context): JarvisPhoneCallManager {
            val appCtx = context.applicationContext
            val existing = instance
            if (existing != null && existing.app === appCtx) return existing
            return synchronized(this) {
                val cur = instance
                if (cur != null && cur.app === appCtx) cur
                else JarvisPhoneCallManager(appCtx).also { instance = it }
            }
        }
    }
}
