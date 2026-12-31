package com.jarvis.assistant.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.orb.OrbConfig
import com.jarvis.assistant.tasks.OrchestratedStatus
import com.jarvis.assistant.tasks.TaskOrchestrator
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Smart Task Orchestrator Screen (v0.5.0):
 * Displays every tracked task ID, instruction, execution path, assigned agent, assigned cursor,
 * start/end timing, result, error details, approval gate, cancel, and retry actions.
 */
class TaskOrchestratorActivity : AppCompatActivity() {

    private lateinit var summaryText: TextView
    private lateinit var taskList: LinearLayout
    private val listener: () -> Unit = { runOnUiThread { render() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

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
            text = getString(R.string.task_orchestrator_title)
            typeface = display
            textSize = 21f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        val sumCard = card().apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) } }
        val sumBody = body(sumCard)
        summaryText = TextView(this).apply {
            typeface = mono
            textSize = 11.5f
            setTextColor(color(R.color.text))
            setLineSpacing(dp(4).toFloat(), 1f)
        }
        sumBody.addView(summaryText)
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        }
        btnRow.addView(tonalBtn("Cursor Monitor") {
            startActivity(Intent(this, MultiCursorMonitorActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) } })
        btnRow.addView(outlinedBtn("Clear Finished") {
            TaskOrchestrator.clearFinished()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f) })
        sumBody.addView(btnRow)
        root.addView(sumCard)

        root.addView(sectionHeader("Orchestrated Tasks"))
        taskList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(taskList)

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onResume() {
        super.onResume()
        TaskOrchestrator.addListener(listener)
        render()
    }

    override fun onPause() {
        TaskOrchestrator.removeListener(listener)
        super.onPause()
    }

    private fun render() {
        val tasks = TaskOrchestrator.snapshot()
        val running = tasks.count { it.status == OrchestratedStatus.RUNNING }
        val waiting = tasks.count { it.status == OrchestratedStatus.WAITING_CONFIRMATION }
        val completed = tasks.count { it.status == OrchestratedStatus.COMPLETED }
        val failed = tasks.count { it.status == OrchestratedStatus.FAILED }

        summaryText.text = buildString {
            append("Running: $running · Needs Approval: $waiting\n")
            append("Completed: $completed · Failed: $failed · Total: ${tasks.size}\n")
            append("Concurrency: Independent non-UI parallel · UI mutex protected")
        }

        taskList.removeAllViews()
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

        if (tasks.isEmpty()) {
            val empty = card()
            body(empty).addView(TextView(this).apply {
                text = "No orchestrated tasks recorded yet. Issue commands via voice, Home, or the Coding Workspace to track execution paths and timings here."
                textSize = 12.5f
                setTextColor(color(R.color.text_dim))
            })
            taskList.addView(empty)
            return
        }

        tasks.forEach { t ->
            val c = card().apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) } }
            val b = body(c)

            val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(8) }
                setBackgroundColor(OrbConfig.safeParseColor(t.cursorColorHex, Color.WHITE))
            })
            top.addView(TextView(this).apply {
                text = "${t.taskId}  ·  ${t.status.label.uppercase(Locale.US)}"
                typeface = mono
                textSize = 11f
                setTextColor(color(when (t.status) {
                    OrchestratedStatus.COMPLETED -> R.color.ok
                    OrchestratedStatus.FAILED -> R.color.danger
                    else -> R.color.accent_silver
                }))
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            top.addView(TextView(this).apply {
                text = "${t.durationMs} ms"
                typeface = mono
                textSize = 10.5f
                setTextColor(color(R.color.text_dim))
            })
            b.addView(top)

            b.addView(TextView(this).apply {
                text = t.instruction
                textSize = 14f
                setTextColor(color(R.color.text))
                setPadding(0, dp(4), 0, dp(2))
            })

            val startStr = if (t.startTimeMs > 0) fmt.format(Date(t.startTimeMs)) else "—"
            val endStr = if (t.endTimeMs > 0) fmt.format(Date(t.endTimeMs)) else "—"
            b.addView(TextView(this).apply {
                text = "Path: ${t.executionPath.label} · Agent: ${t.assignedAgent} · Cursor: ${t.assignedCursorId}\n" +
                    "Lock: ${if (t.requiresUiLock) "UI Exclusive" else "Parallel Safe"} · Start: $startStr · End: $endStr"
                typeface = mono
                textSize = 10f
                setTextColor(color(R.color.text_dim))
            })

            if (t.result.isNotBlank()) {
                b.addView(TextView(this).apply {
                    text = "Result: ${t.result}"
                    textSize = 12f
                    setTextColor(color(R.color.text))
                    setPadding(0, dp(4), 0, 0)
                })
            }
            if (t.errorDetails.isNotBlank()) {
                b.addView(TextView(this).apply {
                    text = "Error: ${t.errorDetails}"
                    textSize = 12f
                    setTextColor(color(R.color.danger))
                    setPadding(0, dp(4), 0, 0)
                })
            }

            val actRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            }
            when (t.status) {
                OrchestratedStatus.WAITING_CONFIRMATION -> {
                    actRow.addView(primaryBtn("Approve & Run") { TaskOrchestrator.approveAndRun(t.taskId) }.apply {
                        layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) }
                    })
                    actRow.addView(outlinedBtn("Cancel") { TaskOrchestrator.cancel(t.taskId) }.apply {
                        layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
                    })
                }
                OrchestratedStatus.RUNNING, OrchestratedStatus.QUEUED -> {
                    actRow.addView(outlinedBtn("Cancel Task") { TaskOrchestrator.cancel(t.taskId) }.apply {
                        layoutParams = LinearLayout.LayoutParams(-1, dp(48))
                    })
                }
                OrchestratedStatus.FAILED, OrchestratedStatus.CANCELLED -> {
                    actRow.addView(tonalBtn("Retry Task") { TaskOrchestrator.retry(t.taskId) }.apply {
                        layoutParams = LinearLayout.LayoutParams(-1, dp(48))
                    })
                }
                else -> Unit
            }
            if (actRow.childCount > 0) b.addView(actRow)
            taskList.addView(c)
        }
    }

    private fun sectionHeader(title: String) = TextView(this).apply {
        text = title.uppercase(Locale.US)
        typeface = ResourcesCompat.getFont(this@TaskOrchestratorActivity, R.font.space_grotesk)
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(color(R.color.text_dim))
        setPadding(dp(2), dp(16), dp(2), dp(6))
    }

    private fun card() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(16).toFloat()
    }

    private fun body(c: MaterialCardView) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        c.addView(this)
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

    private fun tonalBtn(label: String, onClick: () -> Unit) = MaterialButton(this).apply {
        text = label
        minimumHeight = dp(48)
        setBackgroundColor(color(R.color.surface_high))
        setTextColor(color(R.color.text))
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
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
