package com.jarvis.assistant.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.jarvis.assistant.R
import com.jarvis.assistant.connectors.ConnectorCatalog
import com.jarvis.assistant.workflows.ConditionType
import com.jarvis.assistant.workflows.ConnectorWorkflow
import com.jarvis.assistant.workflows.StepKind
import com.jarvis.assistant.workflows.TriggerType
import com.jarvis.assistant.workflows.WorkflowCondition
import com.jarvis.assistant.workflows.WorkflowEngine
import com.jarvis.assistant.workflows.WorkflowSchedulerService
import com.jarvis.assistant.workflows.WorkflowStep
import com.jarvis.assistant.workflows.WorkflowStore
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors

/**
 * Visual Automation & Workflow Studio:
 * Chain Triggers -> Conditions -> Connector / AI / MCP Actions with JobScheduler scheduling
 * and live execution history.
 */
class WorkflowsActivity : AppCompatActivity() {

    private lateinit var store: WorkflowStore
    private lateinit var catalog: ConnectorCatalog
    private lateinit var engine: WorkflowEngine
    private lateinit var listContainer: LinearLayout
    private lateinit var historyContainer: LinearLayout
    private lateinit var statusView: TextView
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = WorkflowStore(this)
        catalog = ConnectorCatalog(this)
        engine = WorkflowEngine(this, catalog = catalog, store = store)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(ConnectorUiHelpers.c(this@WorkflowsActivity, R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = ConnectorUiHelpers.dp(this@WorkflowsActivity, 20)
            setPadding(p, ConnectorUiHelpers.dp(this@WorkflowsActivity, 16), p, ConnectorUiHelpers.dp(this@WorkflowsActivity, 28))
        }
        scroll.addView(root)

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topBar.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_back)
            iconTint = ColorStateList.valueOf(ConnectorUiHelpers.c(context, R.color.text))
            contentDescription = getString(R.string.back)
            setOnClickListener { finish() }
        })
        topBar.addView(TextView(this).apply {
            text = "Connector Workflows"
            typeface = ConnectorUiHelpers.displayFont(context)
            textSize = 21f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                marginStart = ConnectorUiHelpers.dp(context, 4)
            }
        })
        root.addView(topBar)

        root.addView(TextView(this).apply {
            text = "Combine Triggers, Conditions, Connectors, and AI Summaries. Scheduled workflows run via Android JobScheduler."
            textSize = 12f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
            setPadding(0, ConnectorUiHelpers.dp(context, 4), 0, ConnectorUiHelpers.dp(context, 10))
        })

        root.addView(ConnectorUiHelpers.primaryBtn(this, "Create Workflow") {
            showCreateWorkflowDialog()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, ConnectorUiHelpers.dp(context, 48))
                .apply { bottomMargin = ConnectorUiHelpers.dp(context, 10) }
        })

        statusView = TextView(this).apply {
            text = "Tap Run Now on any workflow to test step execution."
            typeface = ConnectorUiHelpers.monoFont(context)
            textSize = 11f
            setTextColor(ConnectorUiHelpers.c(context, R.color.accent_silver))
            setPadding(0, ConnectorUiHelpers.dp(context, 2), 0, ConnectorUiHelpers.dp(context, 10))
        }
        root.addView(statusView)

        root.addView(ConnectorUiHelpers.sectionLabel(this, "Configured Workflows"))
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listContainer)

        root.addView(ConnectorUiHelpers.sectionLabel(this, "Execution History"))
        historyContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(historyContainer)

        setContentView(scroll)
        scroll.padForSystemBars()
        render()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun render() {
        listContainer.removeAllViews()
        historyContainer.removeAllViews()

        val workflows = store.all()
        workflows.forEach { wf ->
            val card = ConnectorUiHelpers.card(this)
            val b = ConnectorUiHelpers.cardBody(this, card)
            val top = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            col.addView(TextView(this).apply {
                text = wf.name
                typeface = ConnectorUiHelpers.displayFont(context)
                textSize = 15f
                setTextColor(ConnectorUiHelpers.c(context, R.color.text))
            })
            val schedNote = if (wf.triggerType == TriggerType.SCHEDULED) {
                " · Every ${wf.intervalMinutes}m" + if (wf.requireWifi) " (Wi-Fi)" else ""
            } else if (wf.triggerPhrase.isNotBlank()) {
                " · Say \"${wf.triggerPhrase}\""
            } else ""
            col.addView(TextView(this).apply {
                text = "${wf.triggerType.label}$schedNote · ${wf.steps.size} steps"
                textSize = 11f
                setTextColor(ConnectorUiHelpers.c(context, R.color.accent_silver))
            })
            top.addView(col)
            top.addView(MaterialSwitch(this).apply {
                isChecked = wf.enabled
                minimumHeight = ConnectorUiHelpers.dp(context, 48)
                contentDescription = "Enable workflow ${wf.name}"
                setOnCheckedChangeListener { _, checked ->
                    store.setEnabled(wf.id, checked)
                    WorkflowSchedulerService.syncSchedules(this@WorkflowsActivity)
                }
            })
            b.addView(top)

            if (wf.description.isNotBlank()) {
                b.addView(TextView(this).apply {
                    text = wf.description
                    textSize = 12f
                    setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
                    setPadding(0, ConnectorUiHelpers.dp(context, 4), 0, ConnectorUiHelpers.dp(context, 6))
                })
            }

            // Visual Trigger -> Step chain
            val pipelineText = buildString {
                append("[Trigger: ${wf.triggerType.name}]")
                wf.steps.forEachIndexed { i, st ->
                    append(" -> [${i + 1}. ${st.title}")
                    if (st.condition.type != ConditionType.ALWAYS) append(" (if ${st.condition.type.label})")
                    append("]")
                }
            }
            b.addView(TextView(this).apply {
                text = pipelineText
                typeface = ConnectorUiHelpers.monoFont(context)
                textSize = 10f
                setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
            })

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, ConnectorUiHelpers.dp(this@WorkflowsActivity, 8), 0, 0)
            }
            row.addView(ConnectorUiHelpers.primaryBtn(this, "Run Now") { runWorkflowNow(wf) }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
                    .apply { marginEnd = ConnectorUiHelpers.dp(context, 6) }
            })
            row.addView(ConnectorUiHelpers.outlinedBtn(this, "Delete") {
                store.delete(wf.id)
                WorkflowSchedulerService.syncSchedules(this)
                render()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
            })
            b.addView(row)
            listContainer.addView(card)
        }

        val logs = store.runHistory()
        if (logs.isEmpty()) {
            val emptyCard = ConnectorUiHelpers.card(this)
            ConnectorUiHelpers.cardBody(this, emptyCard).addView(TextView(this).apply {
                text = "No workflow runs recorded yet."
                textSize = 12f
                setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
            })
            historyContainer.addView(emptyCard)
        } else {
            logs.take(15).forEach { rec ->
                val c = ConnectorUiHelpers.card(this, 6)
                val b = ConnectorUiHelpers.cardBody(this, c, 10)
                val ts = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(rec.timestampMs))
                b.addView(TextView(this).apply {
                    text = "${if (rec.success) "✓" else "✕"} ${rec.workflowName} · $ts (${rec.stepsExecuted} step(s))"
                    typeface = ConnectorUiHelpers.monoFont(context)
                    textSize = 11f
                    setTextColor(ConnectorUiHelpers.c(context, if (rec.success) R.color.ok else R.color.danger))
                })
                b.addView(TextView(this).apply {
                    text = rec.summary
                    textSize = 12f
                    setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
                })
                historyContainer.addView(c)
            }
        }
    }

    private fun runWorkflowNow(wf: ConnectorWorkflow) {
        statusView.text = "Running '${wf.name}'…"
        io.execute {
            val outcome = engine.runWorkflow(wf) { prompt ->
                var approved = false
                val latch = java.util.concurrent.CountDownLatch(1)
                runOnUiThread {
                    if (isFinishing || isDestroyed) {
                        latch.countDown()
                        return@runOnUiThread
                    }
                    AlertDialog.Builder(this@WorkflowsActivity)
                        .setTitle("Confirm Workflow Step")
                        .setMessage(prompt)
                        .setPositiveButton("Allow") { _, _ -> approved = true; latch.countDown() }
                        .setNegativeButton(R.string.cancel) { _, _ -> approved = false; latch.countDown() }
                        .setOnCancelListener { latch.countDown() }
                        .show()
                }
                latch.await()
                approved
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                statusView.text = if (outcome.success) {
                    "✓ ${wf.name}: ${outcome.summary.take(220)}"
                } else {
                    "✕ ${wf.name}: ${outcome.summary.take(220)}"
                }
                render()
            }
        }
    }

    private fun showCreateWorkflowDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = ConnectorUiHelpers.dp(this@WorkflowsActivity, 20)
            setPadding(p, ConnectorUiHelpers.dp(this@WorkflowsActivity, 10), p, ConnectorUiHelpers.dp(this@WorkflowsActivity, 4))
        }
        val availableConnectors = catalog.allManifests().filter { it.actions.isNotEmpty() }
        val nameIn = ConnectorUiHelpers.inputField(this, "Workflow Name (e.g. Daily AI News)")
        val triggerSpinner = Spinner(this).apply {
            minimumHeight = ConnectorUiHelpers.dp(context, 48)
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, TriggerType.entries.map { it.label })
        }
        val phraseIn = ConnectorUiHelpers.inputField(this, "Voice phrase or interval mins (default 60)", "")
        val connSpinner = Spinner(this).apply {
            minimumHeight = ConnectorUiHelpers.dp(context, 48)
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, availableConnectors.map { "${it.name} -> ${it.actions.first().name}" })
        }
        val condSpinner = Spinner(this).apply {
            minimumHeight = ConnectorUiHelpers.dp(context, 48)
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, ConditionType.entries.map { it.label })
        }
        val condValIn = ConnectorUiHelpers.inputField(this, "Condition match text (optional)")
        val aiSummaryCheck = CheckBox(this).apply {
            text = "Add Step 2: AI Summarize output & post notification"
            isChecked = true
            minimumHeight = ConnectorUiHelpers.dp(context, 48)
        }
        val wifiCheck = CheckBox(this).apply {
            text = "Require Wi-Fi when scheduled"
            isChecked = true
            minimumHeight = ConnectorUiHelpers.dp(context, 48)
        }
        box.addView(nameIn); box.addView(triggerSpinner); box.addView(phraseIn)
        box.addView(connSpinner); box.addView(condSpinner); box.addView(condValIn)
        box.addView(aiSummaryCheck); box.addView(wifiCheck)

        AlertDialog.Builder(this)
            .setTitle("Create Connector Workflow")
            .setView(box)
            .setPositiveButton(R.string.save) { _, _ ->
                val name = nameIn.text.toString().trim()
                if (name.isEmpty()) {
                    Toast.makeText(this, "Enter a workflow name", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (availableConnectors.isEmpty()) {
                    Toast.makeText(this, "No connectors with actions are available.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val trig = TriggerType.entries[triggerSpinner.selectedItemPosition]
                val conn = availableConnectors[connSpinner.selectedItemPosition.coerceIn(0, availableConnectors.lastIndex)]
                val act = conn.actions.first()
                val cond = WorkflowCondition(ConditionType.entries[condSpinner.selectedItemPosition], condValIn.text.toString().trim())
                val steps = buildList {
                    add(WorkflowStep(kind = StepKind.CONNECTOR_ACTION, title = "${conn.name}: ${act.name}", connectorId = conn.id, actionId = act.id))
                    if (aiSummaryCheck.isChecked) {
                        add(WorkflowStep(kind = StepKind.AI_SUMMARIZE, title = "Summarize Output", aiInstruction = "Summarize key takeaways concisely.", condition = cond))
                        add(WorkflowStep(kind = StepKind.NOTIFICATION, title = "Post Alert", condition = WorkflowCondition(ConditionType.NOT_EMPTY)))
                    }
                }
                val rawTrigVal = phraseIn.text.toString().trim()
                val interval = rawTrigVal.toIntOrNull()?.coerceAtLeast(15) ?: 60
                val phrase = if (trig == TriggerType.VOICE_PHRASE) rawTrigVal else ""
                store.save(
                    ConnectorWorkflow(
                        name = name,
                        description = "${conn.name} automation pipeline",
                        triggerType = trig,
                        triggerPhrase = phrase,
                        intervalMinutes = interval,
                        requireWifi = wifiCheck.isChecked,
                        enabled = true,
                        steps = steps,
                    ),
                )
                WorkflowSchedulerService.syncSchedules(this)
                render()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
