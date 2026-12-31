package com.jarvis.assistant.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.call.CallHandlingMode
import com.jarvis.assistant.call.CallPreferences
import com.jarvis.assistant.call.CallerCategoryAction
import com.jarvis.assistant.call.JarvisPhoneCallManager
import com.jarvis.assistant.call.SelectedContactRule
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import java.util.Locale
import java.util.UUID

/**
 * Full User-Controlled Call Settings Dashboard:
 * - Master Enable, Call Modes A/B/C/D, explicit opt-in Auto-Answer confirmation
 * - Saved Contacts vs Unknown Callers rules + Selected Contact / Emergency VIP overrides
 * - Screening questions (name, purpose, urgency), Voice/Language, Max Screening duration
 * - Quiet Hours & DND behavior, and Privacy / Delete Call Data controls
 */
class CallSettingsActivity : AppCompatActivity() {

    private lateinit var prefs: CallPreferences
    private lateinit var selectedRulesContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = JarvisPhoneCallManager.get(this).prefs

        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val scroll = ScrollView(this).apply {
            setBackgroundColor(color(R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(28))
        }
        scroll.addView(root)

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
            text = getString(R.string.call_settings_title)
            typeface = display
            textSize = 21f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        root.addView(topBar)

        // 1. Mode & Auto-Answer
        val coreCard = makeCard()
        val cb = cardBody(coreCard)
        cb.addView(toggle(getString(R.string.call_enable_assistant), prefs.enabled) { prefs.enabled = it })

        cb.addView(label(getString(R.string.call_mode_label)))
        val modeDesc = hint(prefs.mode.summary)
        val modeChips = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            CallHandlingMode.entries.forEach { addChoice(it.label, it.name) }
            select(prefs.mode.name)
            setOnCheckedStateChangeListener { _, _ ->
                val chosen = CallHandlingMode.fromName(selectedTag)
                if (chosen == CallHandlingMode.AUTOMATIC && prefs.mode != CallHandlingMode.AUTOMATIC) {
                    MaterialAlertDialogBuilder(this@CallSettingsActivity)
                        .setTitle(R.string.call_confirm_auto_title)
                        .setMessage(R.string.call_confirm_auto_msg)
                        .setPositiveButton(R.string.confirm) { _, _ ->
                            prefs.mode = CallHandlingMode.AUTOMATIC
                            modeDesc.text = prefs.mode.summary
                        }
                        .setNegativeButton(R.string.cancel) { _, _ ->
                            select(prefs.mode.name)
                        }
                        .show()
                } else {
                    prefs.mode = chosen
                    modeDesc.text = chosen.summary
                }
            }
        }
        cb.addView(modeChips)
        cb.addView(modeDesc)

        // Explicit opt-in Auto-Answer switch
        lateinit var autoSwitch: MaterialSwitch
        autoSwitch = MaterialSwitch(this).apply {
            text = getString(R.string.call_auto_answer_toggle)
            isChecked = prefs.autoAnswerEnabled
            minHeight = dp(48)
            setTextColor(color(R.color.text))
            setOnCheckedChangeListener { _, want ->
                if (!want) {
                    prefs.setAutoAnswerExplicitly(enable = false, explicitUserConsent = true)
                } else if (!prefs.autoAnswerEnabled) {
                    isChecked = false
                    MaterialAlertDialogBuilder(this@CallSettingsActivity)
                        .setTitle(R.string.call_auto_answer_confirm_title)
                        .setMessage(R.string.call_auto_answer_confirm_msg)
                        .setPositiveButton(R.string.confirm) { _, _ ->
                            prefs.setAutoAnswerExplicitly(enable = true, explicitUserConsent = true)
                            autoSwitch.isChecked = true
                        }
                        .setNegativeButton(R.string.cancel, null)
                        .show()
                }
            }
        }
        cb.addView(autoSwitch)
        cb.addView(hint(getString(R.string.call_auto_answer_note)))
        root.addView(coreCard)

        // 2. Caller Category Rules
        val rulesCard = makeCard()
        val rb = cardBody(rulesCard)
        rb.addView(toggle(getString(R.string.call_unknown_screening_toggle), prefs.unknownCallerScreeningEnabled) {
            prefs.unknownCallerScreeningEnabled = it
        })
        rb.addView(label(getString(R.string.call_saved_contacts_rule)))
        rb.addView(ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            CallerCategoryAction.entries.forEach { addChoice(it.label, it.name) }
            select(prefs.savedContactsRule.name)
            setOnCheckedStateChangeListener { _, _ ->
                prefs.savedContactsRule = CallerCategoryAction.fromName(selectedTag)
            }
        })
        rb.addView(label(getString(R.string.call_unknown_callers_rule)))
        rb.addView(ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            CallerCategoryAction.entries.forEach { addChoice(it.label, it.name) }
            select(prefs.unknownCallersRule.name)
            setOnCheckedStateChangeListener { _, _ ->
                prefs.unknownCallersRule = CallerCategoryAction.fromName(selectedTag)
            }
        })
        root.addView(rulesCard)

        // 3. Selected Contact & Priority Emergency Rules
        val selectedCard = makeCard()
        val sb = cardBody(selectedCard)
        sb.addView(label(getString(R.string.call_selected_rules_title)))
        sb.addView(hint(getString(R.string.call_selected_rules_hint)))
        selectedRulesContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sb.addView(selectedRulesContainer)
        renderSelectedRules()
        sb.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.call_add_contact_rule)
            minimumHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            setOnClickListener { showAddSelectedRuleDialog() }
        })
        root.addView(selectedCard)

        // 4. AI Screening Questions, Language, Voice, Timing
        val aiCard = makeCard()
        val ab = cardBody(aiCard)
        ab.addView(label(getString(R.string.call_screening_questions)))
        ab.addView(toggle(getString(R.string.call_ask_name), prefs.askCallerName) { prefs.askCallerName = it })
        ab.addView(toggle(getString(R.string.call_ask_purpose), prefs.askCallerPurpose) { prefs.askCallerPurpose = it })
        ab.addView(toggle(getString(R.string.call_ask_urgency), prefs.askCallerUrgency) { prefs.askCallerUrgency = it })
        ab.addView(toggle(getString(R.string.call_announce_toggle), prefs.announceIncomingCalls) { prefs.announceIncomingCalls = it })
        ab.addView(toggle(getString(R.string.call_notifications_toggle), prefs.callNotificationsEnabled) { prefs.callNotificationsEnabled = it })

        ab.addView(label(getString(R.string.call_language_label)))
        ab.addView(ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            addChoice("Hinglish", "hinglish")
            addChoice("Hindi", "hi")
            addChoice("English", "en")
            select(prefs.callLanguage)
            setOnCheckedStateChangeListener { _, _ ->
                prefs.callLanguage = selectedTag ?: "hinglish"
            }
        })

        val durLabel = label(getString(R.string.call_max_screening_value, prefs.maxScreeningSeconds))
        ab.addView(durLabel)
        ab.addView(Slider(this).apply {
            valueFrom = 15f
            valueTo = 120f
            stepSize = 15f
            value = prefs.maxScreeningSeconds.toFloat().coerceIn(15f, 120f)
            addOnChangeListener { _, v, fromUser ->
                val sec = v.toInt()
                durLabel.text = getString(R.string.call_max_screening_value, sec)
                if (fromUser) prefs.maxScreeningSeconds = sec
            }
        })
        ab.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.voice_studio_title)
            minimumHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            setOnClickListener { startActivity(Intent(this@CallSettingsActivity, VoiceStudioActivity::class.java)) }
        })
        root.addView(aiCard)

        // 5. Quiet Hours & DND
        val quietCard = makeCard()
        val qb = cardBody(quietCard)
        qb.addView(label(getString(R.string.call_quiet_hours_title)))
        qb.addView(toggle(getString(R.string.call_quiet_enable), prefs.quietHoursEnabled) { prefs.quietHoursEnabled = it })
        qb.addView(toggle(getString(R.string.call_respect_dnd), prefs.respectDnd) { prefs.respectDnd = it })
        qb.addView(toggle(getString(R.string.call_emergency_bypass), prefs.emergencyBypassQuietHours) { prefs.emergencyBypassQuietHours = it })
        qb.addView(hint(String.format(Locale.US, "Quiet schedule: %02d:%02d – %02d:%02d", prefs.quietStartHour, prefs.quietStartMinute, prefs.quietEndHour, prefs.quietEndMinute)))
        root.addView(quietCard)

        // 6. Privacy & Data Control
        val privCard = makeCard()
        val pb = cardBody(privCard)
        pb.addView(label(getString(R.string.call_privacy_title)))
        pb.addView(hint(getString(R.string.call_privacy_note)))
        pb.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.call_clear_data)
            minimumHeight = dp(48)
            setTextColor(color(R.color.danger))
            strokeColor = ColorStateList.valueOf(color(R.color.danger))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            setOnClickListener {
                MaterialAlertDialogBuilder(this@CallSettingsActivity)
                    .setTitle(R.string.call_clear_data)
                    .setMessage(R.string.call_clear_data_confirm)
                    .setPositiveButton(R.string.confirm) { _, _ ->
                        prefs.clearCallData()
                        Toast.makeText(context, R.string.call_data_cleared, Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
        })
        root.addView(privCard)

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    private fun renderSelectedRules() {
        selectedRulesContainer.removeAllViews()
        val rules = prefs.selectedRules()
        if (rules.isEmpty()) {
            selectedRulesContainer.addView(hint(getString(R.string.call_no_selected_rules)))
            return
        }
        rules.forEach { rule ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(4))
            }
            row.addView(TextView(this).apply {
                text = buildString {
                    append(rule.name.ifBlank { rule.phoneNumber })
                    if (rule.isPriorityEmergency) append(" [Priority]")
                    append("\n").append(rule.action.label)
                }
                textSize = 13f
                setTextColor(color(R.color.text))
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            row.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                setIconResource(R.drawable.ic_delete)
                iconTint = ColorStateList.valueOf(color(R.color.danger))
                contentDescription = getString(R.string.delete)
                setOnClickListener {
                    prefs.removeSelectedRule(rule.id)
                    renderSelectedRules()
                }
            })
            selectedRulesContainer.addView(row)
        }
    }

    private fun showAddSelectedRuleDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        val nameField = EditText(this).apply { hint = "Contact name (e.g. Papa)" }
        val phoneField = EditText(this).apply {
            hint = "Phone number (optional if name exact)"
            inputType = InputType.TYPE_CLASS_PHONE
        }
        val prioritySwitch = MaterialSwitch(this).apply {
            text = getString(R.string.call_priority_emergency)
            minHeight = dp(48)
        }
        val actionChips = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            CallerCategoryAction.entries.forEach { addChoice(it.label, it.name) }
            select(CallerCategoryAction.ANNOUNCE_ONLY.name)
        }
        box.addView(nameField)
        box.addView(phoneField)
        box.addView(prioritySwitch)
        box.addView(actionChips)

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.call_add_contact_rule)
            .setView(box)
            .setPositiveButton(R.string.save) { _, _ ->
                val n = nameField.text.toString().trim()
                val p = phoneField.text.toString().trim()
                if (n.isEmpty() && p.isEmpty()) return@setPositiveButton
                prefs.saveSelectedRule(
                    SelectedContactRule(
                        id = UUID.randomUUID().toString(),
                        name = n,
                        phoneNumber = p,
                        action = CallerCategoryAction.fromName(actionChips.selectedTag),
                        isPriorityEmergency = prioritySwitch.isChecked,
                    )
                )
                renderSelectedRules()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun toggle(title: String, initial: Boolean, onChange: (Boolean) -> Unit) = MaterialSwitch(this).apply {
        text = title
        isChecked = initial
        minHeight = dp(48)
        setTextColor(color(R.color.text))
        setOnCheckedChangeListener { _, checked -> onChange(checked) }
    }

    private fun label(text: String) = TextView(this).apply {
        this.text = text
        typeface = ResourcesCompat.getFont(context, R.font.space_grotesk)
        textSize = 14f
        setTextColor(color(R.color.text))
        setPadding(0, dp(10), 0, dp(4))
    }

    private fun hint(text: String) = TextView(this).apply {
        this.text = text
        textSize = 12f
        setTextColor(color(R.color.text_dim))
        setPadding(0, dp(2), 0, dp(6))
    }

    private fun makeCard() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(16).toFloat()
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
    }

    private fun cardBody(card: MaterialCardView) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        card.addView(this)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
