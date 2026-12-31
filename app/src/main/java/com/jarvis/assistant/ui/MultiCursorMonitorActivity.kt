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
import com.jarvis.assistant.cursor.CursorConfig
import com.jarvis.assistant.cursor.CursorOverlayController
import com.jarvis.assistant.cursor.CursorShape
import com.jarvis.assistant.cursor.CursorStore
import com.jarvis.assistant.orb.OrbConfig
import com.jarvis.assistant.tasks.OrchestratedStatus
import com.jarvis.assistant.tasks.TaskOrchestrator
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import java.util.Locale

/**
 * Multi-Cursor Live Monitor (v0.5.0):
 * Shows active task-assigned cursors, their distinct non-red colors, live status, progress,
 * and cancel controls. Zero fake or orbiting idle cursors.
 */
class MultiCursorMonitorActivity : AppCompatActivity() {

    private lateinit var store: CursorStore
    private lateinit var summaryText: TextView
    private lateinit var cursorList: LinearLayout
    private val listener: () -> Unit = { runOnUiThread { render() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = CursorStore(this)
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
            text = getString(R.string.multi_cursor_monitor_title)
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
        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        }
        navRow.addView(tonalBtn("Cursor Studio") {
            startActivity(Intent(this, CursorStudioActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) } })
        navRow.addView(outlinedBtn("Task Orchestrator") {
            startActivity(Intent(this, TaskOrchestratorActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f) })
        sumBody.addView(navRow)
        val extraRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        }
        extraRow.addView(tonalBtn("Sound Preview") {
            startActivity(Intent(this, CursorSoundPreviewActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) } })
        extraRow.addView(outlinedBtn("Diagnostics") {
            startActivity(Intent(this, CursorDiagnosticsActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f) })
        sumBody.addView(extraRow)

        val partCRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        }
        partCRow.addView(tonalBtn("Settings A–K") {
            startActivity(Intent(this, CursorSettingsActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) } })
        partCRow.addView(outlinedBtn("Testing Lab") {
            startActivity(Intent(this, CursorTestingLabActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) } })
        partCRow.addView(outlinedBtn("History") {
            startActivity(Intent(this, CursorTaskHistoryActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f) })
        sumBody.addView(partCRow)

        sumBody.addView(outlinedBtn("Emergency Stop All") {
            val stopped = CursorOverlayController.activeController?.emergencyStopAll("Monitor Emergency Stop")
                ?: TaskOrchestrator.emergencyStopAll()
            android.widget.Toast.makeText(this, "Emergency Stop All ($stopped stopped)", android.widget.Toast.LENGTH_SHORT).show()
            render()
        }.apply {
            setTextColor(color(R.color.danger))
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) }
        })
        root.addView(sumCard)

        root.addView(sectionHeader("Assigned Palette"))
        val palCard = card()
        val palRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            gravity = Gravity.CENTER_VERTICAL
        }
        listOf("Primary Silver", "Blue", "Purple", "Cyan", "Green").zip(CursorConfig.MULTI_CURSOR_PALETTE).forEach { (name, hex) ->
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            col.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
                setBackgroundColor(OrbConfig.safeParseColor(hex, Color.WHITE))
            })
            col.addView(TextView(this).apply {
                text = name.substringAfterLast(' ')
                textSize = 10f
                setTextColor(color(R.color.text_dim))
                setPadding(0, dp(4), 0, 0)
            })
            palRow.addView(col)
        }
        palCard.addView(palRow)
        root.addView(palCard)

        root.addView(sectionHeader("Active & Recent Task Cursors"))
        cursorList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(cursorList)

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
        val cfg = store.load()
        val tasks = TaskOrchestrator.snapshot()
        val active = tasks.filter { it.status == OrchestratedStatus.RUNNING || it.status == OrchestratedStatus.QUEUED }

        val multiMgr = CursorOverlayController.activeController?.manager?.multi
        val locksCount = multiMgr?.activeLocks()?.size ?: 0
        val handoffCount = multiMgr?.handoffHistory()?.size ?: 0

        summaryText.text = buildString {
            append("Master Overlay: ${if (cfg.masterEnabled && cfg.externalOverlayEnabled) "Enabled" else "Disabled"}\n")
            append("Quality Mode:   ${cfg.quality.label} · Conflicts: ${if (cfg.conflictDetectionEnabled) "Guarded" else "Off"}\n")
            append("Max Cursors:    ${cfg.visualCursorCount} task-bound pointers\n")
            append("Active Now:     ${active.size} running/queued · Locks: $locksCount · Handoffs: $handoffCount")
        }

        cursorList.removeAllViews()
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)
        if (tasks.isEmpty()) {
            val empty = card()
            body(empty).addView(TextView(this).apply {
                text = "No active cursors. Jarvis keeps the overlay hidden when idle and only spawns colored cursors when genuine tasks run."
                textSize = 12.5f
                setTextColor(color(R.color.text_dim))
            })
            cursorList.addView(empty)
            return
        }

        tasks.take(20).forEach { t ->
            val c = card().apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) } }
            val b = body(c)
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(12), dp(12)).apply { marginEnd = dp(10) }
                setBackgroundColor(OrbConfig.safeParseColor(t.cursorColorHex, Color.WHITE))
            })
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            col.addView(TextView(this).apply {
                text = "${t.assignedCursorId.uppercase(Locale.US)} · ${t.assignedAgent}"
                textSize = 13.5f
                setTextColor(color(R.color.text))
            })
            col.addView(TextView(this).apply {
                text = t.instruction.take(64)
                textSize = 12f
                setTextColor(color(R.color.text_dim))
            })
            row.addView(col)
            b.addView(row)
            b.addView(TextView(this).apply {
                text = "${t.taskId} · ${t.status.label} · ${t.executionPath.label} · ${t.durationMs} ms · ${t.progressPct}%"
                typeface = mono
                textSize = 10f
                setTextColor(color(if (t.status == OrchestratedStatus.FAILED) R.color.danger else R.color.accent_silver))
                setPadding(0, dp(6), 0, 0)
            })
            if (t.status == OrchestratedStatus.RUNNING || t.status == OrchestratedStatus.QUEUED || t.status == OrchestratedStatus.PAUSED) {
                val ctrlRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
                }
                if (t.status == OrchestratedStatus.PAUSED) {
                    ctrlRow.addView(tonalBtn("Resume") {
                        TaskOrchestrator.resume(t.taskId)
                        CursorOverlayController.activeController?.manager?.multi?.resumeTask(t.taskId)
                        render()
                    }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) } })
                } else {
                    ctrlRow.addView(tonalBtn("Pause") {
                        TaskOrchestrator.pause(t.taskId)
                        CursorOverlayController.activeController?.manager?.multi?.pauseTask(t.taskId)
                        render()
                    }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) } })
                }
                ctrlRow.addView(outlinedBtn("Handoff") {
                    val nextAgent = if (t.assignedAgent == "Research Agent") "File Agent" else "Research Agent"
                    val nextColor = if (nextAgent == "File Agent") "#E4E4E7" else "#8B5CF6"
                    TaskOrchestrator.handoff(t.taskId, nextAgent, nextColor)
                    CursorOverlayController.activeController?.manager?.multi?.handoffTask(
                        taskId = t.taskId,
                        toAgentName = nextAgent,
                        toCursorColorHex = nextColor,
                        toShape = CursorShape.RING,
                    )
                    render()
                }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) } })
                ctrlRow.addView(outlinedBtn("Cancel") {
                    TaskOrchestrator.cancel(t.taskId)
                    CursorOverlayController.activeController?.manager?.multi?.cancelTask(t.taskId)
                    render()
                }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f) })
                b.addView(ctrlRow)
            }
            cursorList.addView(c)
        }
    }

    private fun sectionHeader(title: String) = TextView(this).apply {
        text = title.uppercase(Locale.US)
        typeface = ResourcesCompat.getFont(this@MultiCursorMonitorActivity, R.font.space_grotesk)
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
