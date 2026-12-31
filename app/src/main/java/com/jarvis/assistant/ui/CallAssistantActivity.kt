package com.jarvis.assistant.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.call.ApprovalStatus
import com.jarvis.assistant.call.CallActionResult
import com.jarvis.assistant.call.CallCapabilityInspector
import com.jarvis.assistant.call.CallHandlingMode
import com.jarvis.assistant.call.CallPreferences
import com.jarvis.assistant.call.CallStatus
import com.jarvis.assistant.call.CallUrgency
import com.jarvis.assistant.call.JarvisPhoneCallManager
import com.jarvis.assistant.call.LiveCallSnapshot
import com.jarvis.assistant.call.ScreeningStatus
import com.jarvis.assistant.call.SupportLevel
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * Real-time AI Call Assistant Dashboard:
 * - Live incoming/active call status, duration timer, caller screening details, approval & call controls
 * - Call mode & master enable toggle
 * - Honest Android permission & system role setup (Call Screening / Default Phone App)
 * - Recent call summaries & collected caller messages
 * - Clear platform capability matrix (Implemented / Partially Supported / Not Supported)
 */
class CallAssistantActivity : AppCompatActivity() {

    private lateinit var manager: JarvisPhoneCallManager
    private lateinit var prefs: CallPreferences

    private lateinit var masterSwitch: MaterialSwitch
    private lateinit var modeGroup: ChipGroup
    private lateinit var statusBadge: TextView
    private lateinit var modeBadge: TextView
    private lateinit var callerTitle: TextView
    private lateinit var callerSub: TextView
    private lateinit var durationText: TextView
    private lateinit var screeningCard: LinearLayout
    private lateinit var screeningDetail: TextView
    private lateinit var actionFeedback: TextView
    private lateinit var answerBtn: MaterialButton
    private lateinit var rejectBtn: MaterialButton
    private lateinit var endBtn: MaterialButton
    private lateinit var speakerBtn: MaterialButton
    private lateinit var permsContainer: LinearLayout
    private lateinit var historyContainer: LinearLayout
    private lateinit var capabilityContainer: LinearLayout

    private var speakerOn = false

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        manager.startTelephonyMonitor()
        renderPermissionsAndCapabilities()
    }

    private val roleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        renderPermissionsAndCapabilities()
    }

    private val liveObserver: (LiveCallSnapshot) -> Unit = { snap ->
        renderLiveCall(snap)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        manager = JarvisPhoneCallManager.get(this)
        prefs = manager.prefs

        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(color(R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(28))
        }
        scroll.addView(root)

        // Top Bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        topBar.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_back)
            iconTint = ColorStateList.valueOf(color(R.color.text))
            contentDescription = getString(R.string.back)
            setOnClickListener { finish() }
        })
        topBar.addView(TextView(this).apply {
            text = getString(R.string.call_assistant_title)
            typeface = display
            textSize = 21f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        topBar.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_settings)
            iconTint = ColorStateList.valueOf(color(R.color.accent))
            contentDescription = getString(R.string.call_settings_title)
            setOnClickListener { startActivity(Intent(this@CallAssistantActivity, CallSettingsActivity::class.java)) }
        })
        root.addView(topBar)

        // Master Enable + Mode Quick Selector
        val modeCard = makeCard()
        val modeBody = cardBody(modeCard)
        masterSwitch = MaterialSwitch(this).apply {
            text = getString(R.string.call_enable_assistant)
            isChecked = prefs.enabled
            minHeight = dp(48)
            setTextColor(color(R.color.text))
            setOnCheckedChangeListener { _, checked ->
                prefs.enabled = checked
                if (checked) manager.startTelephonyMonitor()
            }
        }
        modeBody.addView(masterSwitch)

        modeGroup = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            CallHandlingMode.entries.forEach { m -> addChoice(m.shortLabel, m.name) }
            select(prefs.mode.name)
            setOnCheckedStateChangeListener { _, _ ->
                val chosen = CallHandlingMode.fromName(selectedTag)
                if (chosen == CallHandlingMode.AUTOMATIC && prefs.mode != CallHandlingMode.AUTOMATIC) {
                    MaterialAlertDialogBuilder(this@CallAssistantActivity)
                        .setTitle(R.string.call_confirm_auto_title)
                        .setMessage(R.string.call_confirm_auto_msg)
                        .setPositiveButton(R.string.confirm) { _, _ ->
                            prefs.mode = CallHandlingMode.AUTOMATIC
                            renderLiveCall(manager.liveState.value)
                        }
                        .setNegativeButton(R.string.cancel) { _, _ ->
                            select(prefs.mode.name)
                        }
                        .show()
                } else {
                    prefs.mode = chosen
                    renderLiveCall(manager.liveState.value)
                }
            }
        }
        modeBody.addView(modeGroup)
        modeBody.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.call_open_full_settings)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            setOnClickListener { startActivity(Intent(this@CallAssistantActivity, CallSettingsActivity::class.java)) }
        })
        root.addView(modeCard)

        // Live Call Status Card
        root.addView(sectionHeader(getString(R.string.call_live_section)))
        val liveCard = makeCard()
        val liveBody = cardBody(liveCard)

        val badgeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        statusBadge = TextView(this).apply {
            typeface = mono
            textSize = 11f
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setBackgroundResource(R.drawable.bg_pill)
        }
        modeBadge = TextView(this).apply {
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.accent_silver))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(8) }
        }
        durationText = TextView(this).apply {
            typeface = mono
            textSize = 14f
            setTextColor(color(R.color.text))
        }
        badgeRow.addView(statusBadge)
        badgeRow.addView(modeBadge)
        badgeRow.addView(durationText)
        liveBody.addView(badgeRow)

        callerTitle = TextView(this).apply {
            typeface = display
            textSize = 20f
            setTextColor(color(R.color.text))
            setPadding(0, dp(10), 0, dp(2))
        }
        callerSub = TextView(this).apply {
            textSize = 13f
            setTextColor(color(R.color.text_dim))
        }
        liveBody.addView(callerTitle)
        liveBody.addView(callerSub)

        screeningCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.color.surface_high))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        }
        screeningDetail = TextView(this).apply {
            textSize = 13f
            setTextColor(color(R.color.text))
        }
        screeningCard.addView(screeningDetail)
        liveBody.addView(screeningCard)

        val btnRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        }
        answerBtn = MaterialButton(this).apply {
            text = getString(R.string.call_answer)
            minimumHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) }
            setOnClickListener {
                val res = if (manager.liveState.value.screeningStatus == ScreeningStatus.AWAITING_DECISION) {
                    manager.approveConnectAndAnswer()
                } else {
                    manager.answerCall()
                }
                showActionFeedback(res)
            }
        }
        rejectBtn = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.call_reject)
            minimumHeight = dp(48)
            setTextColor(color(R.color.danger))
            strokeColor = ColorStateList.valueOf(color(R.color.danger))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            setOnClickListener {
                val res = if (manager.liveState.value.screeningStatus == ScreeningStatus.AWAITING_DECISION) {
                    manager.declineAndCollectMessage("Declined by user")
                } else {
                    manager.rejectCall()
                }
                showActionFeedback(res)
            }
        }
        btnRow1.addView(answerBtn)
        btnRow1.addView(rejectBtn)
        liveBody.addView(btnRow1)

        val btnRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        endBtn = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.call_end)
            minimumHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) }
            setOnClickListener { showActionFeedback(manager.endCall()) }
        }
        speakerBtn = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.call_speaker_off)
            minimumHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            setOnClickListener {
                speakerOn = !speakerOn
                val res = manager.setSpeakerphone(speakerOn)
                text = getString(if (speakerOn) R.string.call_speaker_on else R.string.call_speaker_off)
                showActionFeedback(res)
            }
        }
        btnRow2.addView(endBtn)
        btnRow2.addView(speakerBtn)
        liveBody.addView(btnRow2)

        actionFeedback = TextView(this).apply {
            textSize = 12f
            setTextColor(color(R.color.accent_silver))
            setPadding(0, dp(8), 0, 0)
            visibility = View.GONE
        }
        liveBody.addView(actionFeedback)
        root.addView(liveCard)

        // Permissions & System Roles Card
        root.addView(sectionHeader(getString(R.string.call_permissions_section)))
        val permCard = makeCard()
        permsContainer = cardBody(permCard)
        root.addView(permCard)

        // Recent Call Summaries & Collected Messages
        root.addView(sectionHeader(getString(R.string.call_history_section)))
        val histCard = makeCard()
        historyContainer = cardBody(histCard)
        root.addView(histCard)

        // Honest Platform Support Matrix
        root.addView(sectionHeader(getString(R.string.call_matrix_section)))
        val capCard = makeCard()
        capabilityContainer = cardBody(capCard)
        root.addView(capCard)

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onStart() {
        super.onStart()
        manager.addListener(liveObserver)
    }

    override fun onResume() {
        super.onResume()
        masterSwitch.isChecked = prefs.enabled
        modeGroup.select(prefs.mode.name)
        renderPermissionsAndCapabilities()
        renderHistory()
        renderLiveCall(manager.liveState.value)
    }

    override fun onStop() {
        manager.removeListener(liveObserver)
        super.onStop()
    }

    private fun showActionFeedback(res: CallActionResult) {
        actionFeedback.visibility = View.VISIBLE
        actionFeedback.text = res.message
        actionFeedback.setTextColor(color(if (res.success) R.color.ok else R.color.danger))
        if (res.missingRequirement == Manifest.permission.ANSWER_PHONE_CALLS) {
            requestCallPermissions()
        }
    }

    private fun renderLiveCall(snap: LiveCallSnapshot) {
        statusBadge.text = snap.status.label.uppercase(Locale.US)
        statusBadge.setTextColor(
            color(
                when (snap.status) {
                    CallStatus.ACTIVE, CallStatus.SCREENING -> R.color.ok
                    CallStatus.RINGING -> R.color.accent
                    else -> R.color.text_dim
                }
            )
        )
        modeBadge.text = "${prefs.mode.shortLabel} · ${snap.direction.label}"
        val mins = snap.durationSeconds / 60
        val secs = snap.durationSeconds % 60
        durationText.text = String.format(Locale.US, "%02d:%02d", mins, secs)

        callerTitle.text = if (snap.status == CallStatus.IDLE) getString(R.string.call_no_active) else snap.displayCaller
        callerSub.text = buildString {
            if (snap.callerNumber.isNotBlank() && snap.callerNumber != snap.displayCaller) append(snap.callerNumber).append(" · ")
            append(snap.statusDetail)
        }

        val showScreening = snap.status != CallStatus.IDLE &&
            (snap.screeningStatus != ScreeningStatus.NONE || snap.callerPurpose.isNotBlank() || snap.lastAiReply.isNotBlank())
        screeningCard.visibility = if (showScreening) View.VISIBLE else View.GONE
        if (showScreening) {
            screeningDetail.text = buildString {
                append("Screening: ").append(snap.screeningStatus.label)
                append(" | Approval: ").append(snap.approvalStatus.label)
                if (snap.callerProvidedName.isNotBlank()) append("\nCaller Name: ").append(snap.callerProvidedName)
                if (snap.callerPurpose.isNotBlank()) append("\nPurpose: ").append(snap.callerPurpose)
                if (snap.urgency != CallUrgency.LOW) append("\nUrgency: ").append(snap.urgency.label)
                if (snap.collectedMessage.isNotBlank()) append("\nMessage: ").append(snap.collectedMessage)
                if (snap.lastAiReply.isNotBlank()) append("\nAI Reply: ").append(snap.lastAiReply)
            }
        }

        answerBtn.text = getString(
            if (snap.approvalStatus == ApprovalStatus.PENDING && snap.screeningStatus == ScreeningStatus.AWAITING_DECISION) {
                R.string.call_approve_answer
            } else R.string.call_answer
        )
        val hasRinging = snap.status == CallStatus.RINGING || snap.status == CallStatus.SCREENING
        val hasActive = snap.status != CallStatus.IDLE && snap.status != CallStatus.ENDED
        answerBtn.isEnabled = hasRinging
        rejectBtn.isEnabled = hasRinging
        endBtn.isEnabled = hasActive
    }

    private fun renderPermissionsAndCapabilities() {
        val caps = CallCapabilityInspector.inspect(this)
        permsContainer.removeAllViews()

        fun permLine(label: String, ok: Boolean) {
            permsContainer.addView(TextView(this).apply {
                text = "${if (ok) "Granted" else "Missing"} · $label"
                textSize = 13f
                setTextColor(color(if (ok) R.color.ok else R.color.text_dim))
                setPadding(0, dp(3), 0, dp(3))
            })
        }

        permLine("Phone State Detection (READ_PHONE_STATE)", caps.hasReadPhoneState)
        permLine("Answer / Reject / End Calls (ANSWER_PHONE_CALLS)", caps.hasAnswerPhoneCalls)
        permLine("Place Outgoing Calls (CALL_PHONE)", caps.hasCallPhone)
        permLine("Contacts Lookup (READ_CONTACTS)", caps.hasReadContacts)
        permLine("Notifications (POST_NOTIFICATIONS)", caps.hasPostNotifications)
        permLine("Call Screening Role (ROLE_CALL_SCREENING)", caps.hasCallScreeningRole)
        permLine("Default Phone App Role (Optional · ROLE_DIALER)", caps.hasDefaultDialerRole)
        permLine("Unrestricted Background Battery", caps.batteryUnrestricted)

        permsContainer.addView(MaterialButton(this).apply {
            text = getString(R.string.call_grant_permissions)
            minimumHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
            setOnClickListener { requestCallPermissions() }
        })

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !caps.hasCallScreeningRole) {
            permsContainer.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = getString(R.string.call_request_screening_role)
                minimumHeight = dp(48)
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
                setOnClickListener {
                    val intent = CallCapabilityInspector.requestRoleIntent(this@CallAssistantActivity, RoleManager.ROLE_CALL_SCREENING)
                    if (intent != null) roleLauncher.launch(intent)
                    else Toast.makeText(context, R.string.call_role_unavailable, Toast.LENGTH_SHORT).show()
                }
            })
        }

        if (!caps.hasDefaultDialerRole) {
            permsContainer.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = getString(R.string.call_request_dialer_role)
                minimumHeight = dp(48)
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
                setOnClickListener {
                    val intent = CallCapabilityInspector.requestRoleIntent(this@CallAssistantActivity, CallCapabilityInspector.ROLE_DIALER_COMPAT)
                    if (intent != null) roleLauncher.launch(intent)
                    else Toast.makeText(context, R.string.call_role_unavailable, Toast.LENGTH_SHORT).show()
                }
            })
        }

        if (!caps.batteryUnrestricted) {
            permsContainer.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = getString(R.string.item_bg_title)
                minimumHeight = dp(48)
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
                setOnClickListener {
                    runCatching {
                        startActivity(Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                    }
                }
            })
        }

        // Honest Platform Support Matrix
        capabilityContainer.removeAllViews()
        caps.items.forEachIndexed { idx, item ->
            capabilityContainer.addView(TextView(this).apply {
                text = "[${item.level.label}] ${item.title}"
                textSize = 13f
                setTextColor(
                    color(
                        when (item.level) {
                            SupportLevel.IMPLEMENTED -> R.color.ok
                            SupportLevel.PARTIAL -> R.color.accent
                            SupportLevel.NOT_SUPPORTED -> R.color.danger
                        }
                    )
                )
                setPadding(0, if (idx == 0) 0 else dp(8), 0, dp(2))
            })
            capabilityContainer.addView(TextView(this).apply {
                text = item.detail
                textSize = 12f
                setTextColor(color(R.color.text_dim))
                setPadding(0, 0, 0, dp(6))
            })
        }
    }

    private fun renderHistory() {
        historyContainer.removeAllViews()
        val list = prefs.activityHistory()
        if (list.isEmpty()) {
            historyContainer.addView(TextView(this).apply {
                text = getString(R.string.call_history_empty)
                textSize = 13f
                setTextColor(color(R.color.text_dim))
            })
            return
        }
        val fmt = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        list.take(15).forEach { rec ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            val who = rec.callerName.ifBlank { rec.callerProvidedName }.ifBlank { rec.callerNumber.ifBlank { "Unknown" } }
            row.addView(TextView(this).apply {
                text = "${rec.direction.label} · $who · ${rec.outcome}"
                textSize = 14f
                setTextColor(color(R.color.text))
            })
            val meta = buildString {
                append(fmt.format(Date(rec.timestamp)))
                append(" · ").append(rec.modeUsed.shortLabel)
                if (rec.durationSeconds > 0) append(" · ${rec.durationSeconds}s")
                if (rec.urgency != CallUrgency.LOW) append(" · ${rec.urgency.label}")
                if (rec.callerPurpose.isNotBlank()) append("\nPurpose: ").append(rec.callerPurpose)
                if (rec.collectedMessage.isNotBlank()) append("\nMessage: ").append(rec.collectedMessage)
            }
            row.addView(TextView(this).apply {
                text = meta
                textSize = 12f
                setTextColor(color(R.color.text_dim))
            })
            if (rec.callerNumber.isNotBlank()) {
                row.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                    text = getString(R.string.call_back_action)
                    minimumHeight = dp(48)
                    layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) }
                    setOnClickListener {
                        startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(rec.callerNumber))))
                    }
                })
            }
            historyContainer.addView(row)
        }
        historyContainer.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.call_clear_data)
            minimumHeight = dp(48)
            setTextColor(color(R.color.danger))
            strokeColor = ColorStateList.valueOf(color(R.color.danger))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
            setOnClickListener {
                MaterialAlertDialogBuilder(this@CallAssistantActivity)
                    .setTitle(R.string.call_clear_data)
                    .setMessage(R.string.call_clear_data_confirm)
                    .setPositiveButton(R.string.confirm) { _, _ ->
                        prefs.clearCallData()
                        renderHistory()
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
        })
    }

    private fun requestCallPermissions() {
        val perms = buildList {
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.ANSWER_PHONE_CALLS)
            add(Manifest.permission.CALL_PHONE)
            add(Manifest.permission.READ_CONTACTS)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permLauncher.launch(perms.toTypedArray())
    }

    private fun sectionHeader(title: String) = TextView(this).apply {
        text = title.uppercase(Locale.US)
        typeface = ResourcesCompat.getFont(context, R.font.space_grotesk)
        textSize = 11f
        letterSpacing = 0.10f
        setTextColor(color(R.color.text_dim))
        setPadding(dp(4), dp(16), dp(4), dp(6))
    }

    private fun makeCard() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(16).toFloat()
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
    }

    private fun cardBody(card: MaterialCardView) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        card.addView(this)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
