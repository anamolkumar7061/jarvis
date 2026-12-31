package com.jarvis.assistant.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.agent.AgentRole
import com.jarvis.assistant.brain.JarvisBrain
import com.jarvis.assistant.tasks.PlanStepState
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import java.text.DateFormat
import java.util.Date

/**
 * Central Jarvis Brain, Multi-Agent Registry & Smart Task Planner console.
 * Displays live subsystem readiness, generates structured execution plans for complex goals,
 * lets users pause/resume/cancel/retry plans, and inspects or toggles every specialist agent.
 */
class AgentsHubActivity : AppCompatActivity() {

    private lateinit var brain: JarvisBrain
    private lateinit var brainSummary: TextView
    private lateinit var plansContainer: LinearLayout
    private lateinit var agentsContainer: LinearLayout
    private lateinit var historyContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        brain = JarvisBrain(this)
        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(color(R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(36))
        }
        scroll.addView(root)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = "Jarvis Brain & Agents"
            typeface = display
            textSize = 23f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        // Central Brain Snapshot
        val brainCard = card().apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        }
        val brainBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        brainBody.addView(TextView(this).apply {
            text = "CENTRAL INTELLIGENCE STATUS"
            typeface = display
            textSize = 11f
            letterSpacing = 0.12f
            setTextColor(color(R.color.accent_silver))
        })
        brainSummary = TextView(this).apply {
            textSize = 13f
            setTextColor(color(R.color.text))
            setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(0, dp(6), 0, 0)
        }
        brainBody.addView(brainSummary)
        brainCard.addView(brainBody)
        root.addView(brainCard)

        // Smart Task Planner Generator
        val planCard = sectionCard(root, "Smart Task Planner")
        val goalInput = EditText(this).apply {
            hint = "e.g. Organise my project, review Kotlin code, then summarize"
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            textSize = 14f
            minimumHeight = dp(48)
        }
        planCard.addView(goalInput)
        planCard.addView(primaryBtn("Generate Execution Plan") {
            val goal = goalInput.text.toString().trim()
            if (goal.isEmpty()) return@primaryBtn
            val decision = brain.planRequest(goal, saveToPlanner = true)
            goalInput.setText("")
            Toast.makeText(this, "Routed to ${decision.agentPlan.badge()}", Toast.LENGTH_SHORT).show()
            refresh()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) }
        })

        plansContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        planCard.addView(plansContainer)

        // Specialist Agents List
        root.addView(sectionHeader("Specialized Agents (${AgentRole.entries.size})"))
        agentsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(agentsContainer)

        // Execution History
        root.addView(sectionHeader("Recent Agent Activity"))
        historyContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(historyContainer)

        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val snap = brain.snapshot()
        brainSummary.text = buildString {
            append("Active AI: ${snap.activeAiName} · Model: ${snap.activeModelName}\n")
            append("Voice: ${snap.activeVoiceName} · Network: ${if (snap.online) "Online" else "Offline"}\n")
            append("Screen Access: ${if (snap.screenAccessActive) "Active" else "Off"} · Cursor: ${if (snap.cursorEnabled) "Enabled" else "Off"}\n")
            append("Skills: ${snap.installedSkillsCount} active · Routines: ${snap.routinesCount} · Memories: ${snap.memoriesCount}\n")
            append("Performance Mode: ${snap.performanceModeLabel}")
        }

        // Plans
        plansContainer.removeAllViews()
        val plans = brain.planner.allPlans().take(4)
        if (plans.isEmpty()) {
            plansContainer.addView(TextView(this).apply {
                text = "No active plans yet. Enter a complex instruction above to build a step-by-step plan."
                textSize = 12f
                setTextColor(color(R.color.text_dim))
            })
        } else {
            plans.forEach { plan ->
                val pBox = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setBackgroundColor(color(R.color.surface_high))
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
                }
                pBox.addView(TextView(this).apply {
                    text = "${plan.goal} (${plan.progressPercent}%)"
                    textSize = 13f
                    setTextColor(color(R.color.text))
                })
                plan.steps.forEach { st ->
                    val badge = when (st.state) {
                        PlanStepState.COMPLETED -> "✓"
                        PlanStepState.FAILED -> "✕"
                        PlanStepState.PAUSED -> "⏸"
                        PlanStepState.NEEDS_CONFIRMATION -> "!"
                        PlanStepState.CANCELLED -> "—"
                        else -> "○"
                    }
                    pBox.addView(TextView(this).apply {
                        text = "$badge ${st.index}. ${st.title}${if (st.sensitive) " [Confirm]" else ""}"
                        textSize = 11f
                        setTextColor(color(if (st.sensitive) R.color.accent else R.color.text_dim))
                        setPadding(0, dp(2), 0, 0)
                    })
                }
                val ctrlRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
                }
                ctrlRow.addView(outlinedBtn(if (plan.paused) "Resume" else "Pause") {
                    brain.planner.togglePause(plan.id, !plan.paused)
                    refresh()
                }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) } })
                ctrlRow.addView(outlinedBtn("Retry") {
                    brain.planner.retryFailed(plan.id)
                    refresh()
                }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) } })
                ctrlRow.addView(outlinedBtn("Cancel") {
                    brain.planner.cancelPlan(plan.id)
                    refresh()
                }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f) })
                pBox.addView(ctrlRow)
                plansContainer.addView(pBox)
            }
        }

        // Agents
        agentsContainer.removeAllViews()
        AgentRole.entries.forEach { role ->
            val c = card().apply {
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) }
            }
            col.addView(TextView(this).apply {
                text = "${role.title} · ${role.category}"
                textSize = 14f
                setTextColor(color(R.color.text))
            })
            col.addView(TextView(this).apply {
                text = "${role.focus}\nPermissions: ${role.permissions.joinToString(", ")}"
                textSize = 11f
                setTextColor(color(R.color.text_dim))
                setPadding(0, dp(2), 0, 0)
            })
            row.addView(col)
            row.addView(MaterialSwitch(this).apply {
                isChecked = brain.agentRegistry.isEnabled(role)
                minimumHeight = dp(48)
                contentDescription = "Enable ${role.title}"
                setOnCheckedChangeListener { _, v -> brain.agentRegistry.setEnabled(role, v) }
            })
            c.addView(row)
            agentsContainer.addView(c)
        }

        // Recent agent history
        historyContainer.removeAllViews()
        val runs = brain.agentRegistry.history().take(10)
        val df = DateFormat.getTimeInstance(DateFormat.SHORT)
        if (runs.isEmpty()) {
            historyContainer.addView(TextView(this).apply {
                text = "No agent runs recorded yet."
                textSize = 12f
                setTextColor(color(R.color.text_dim))
            })
        } else {
            val c = card()
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(10), dp(14), dp(10))
            }
            runs.forEach { r ->
                body.addView(TextView(this).apply {
                    text = "[${df.format(Date(r.timestamp))}] ${r.agent.title} (${r.status}): ${r.request}"
                    textSize = 11f
                    setTextColor(color(R.color.text_dim))
                    setPadding(0, dp(3), 0, dp(3))
                })
            }
            body.addView(outlinedBtn("Clear Agent Log") {
                brain.agentRegistry.clearHistory()
                refresh()
            }.apply { layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) } })
            c.addView(body)
            historyContainer.addView(c)
        }
    }

    private fun sectionHeader(title: String) = TextView(this).apply {
        text = title.uppercase()
        typeface = ResourcesCompat.getFont(this@AgentsHubActivity, R.font.space_grotesk)
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(color(R.color.text_dim))
        setPadding(dp(2), dp(18), dp(2), dp(6))
    }

    private fun sectionCard(parent: LinearLayout, title: String): LinearLayout {
        parent.addView(sectionHeader(title))
        val c = card()
        val b = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        c.addView(b)
        parent.addView(c)
        return b
    }

    private fun card() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(16).toFloat()
    }

    private fun primaryBtn(label: String, onClick: () -> Unit) = MaterialButton(this).apply {
        text = label
        minimumHeight = dp(48)
        setBackgroundColor(color(R.color.accent))
        setTextColor(color(R.color.on_accent))
        cornerRadius = dp(12)
        textSize = 12f
        setOnClickListener { onClick() }
    }

    private fun outlinedBtn(label: String, onClick: () -> Unit) = MaterialButton(
        this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle,
    ).apply {
        text = label
        minimumHeight = dp(48)
        setTextColor(color(R.color.text))
        strokeColor = ColorStateList.valueOf(color(R.color.stroke))
        cornerRadius = dp(12)
        textSize = 12f
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
