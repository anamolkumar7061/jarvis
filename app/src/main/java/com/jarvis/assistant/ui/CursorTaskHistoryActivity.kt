package com.jarvis.assistant.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.cursor.CursorLifecycleState
import com.jarvis.assistant.cursor.CursorOverlayController
import com.jarvis.assistant.cursor.CursorTaskHistoryEntry
import com.jarvis.assistant.cursor.CursorTaskHistoryStore
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * PART C — Cursor Task History UI.
 * Displays complete task execution history: Task Name, Task ID, Cursor ID, Agent,
 * Start/End/Duration, Final Status, Action/Failure/Recovery counts, Details & Timeline viewer,
 * Delete, Clear, and JSON Export.
 */
class CursorTaskHistoryActivity : AppCompatActivity() {

    private lateinit var fallbackStore: CursorTaskHistoryStore
    private lateinit var summaryText: TextView
    private lateinit var listContainer: LinearLayout
    private val timeFmt = SimpleDateFormat("MMM d, HH:mm:ss", Locale.US)

    private val historyStore: CursorTaskHistoryStore
        get() = CursorOverlayController.activeController?.manager?.taskHistory ?: fallbackStore

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val ok = runCatching {
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(historyStore.exportJson().toByteArray(Charsets.UTF_8))
            }
            true
        }.getOrDefault(false)
        toast(if (ok) "Exported Cursor Task History JSON" else "Export failed")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fallbackStore = CursorTaskHistoryStore(this)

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
            text = "Cursor Task History"
            typeface = display
            textSize = 22f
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
        }
        sumBody.addView(summaryText)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        }
        btnRow.addView(tonalBtn("Export JSON") {
            exportLauncher.launch("jarvis_cursor_task_history.json")
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) } })
        btnRow.addView(outlinedBtn("Clear All") {
            historyStore.clearAll()
            toast("History cleared")
            render()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f) })
        sumBody.addView(btnRow)
        root.addView(sumCard)

        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        }
        root.addView(listContainer)

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val entries = historyStore.allEntries()
        val totalActions = entries.sumOf { it.actionCount }
        val totalFailures = entries.sumOf { it.failedActions }
        val totalRecoveries = entries.sumOf { it.recoveryAttempts }

        summaryText.text = buildString {
            append("Total Tasks:    ${entries.size}\n")
            append("Actions Tracked:$totalActions  ·  Failures: $totalFailures  ·  Recoveries: $totalRecoveries")
        }

        listContainer.removeAllViews()
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)
        if (entries.isEmpty()) {
            val empty = card()
            body(empty).addView(TextView(this).apply {
                text = "No cursor task history recorded yet. Completed, failed, or cancelled cursor tasks appear here with full timelines."
                textSize = 12f
                setTextColor(color(R.color.text_dim))
            })
            listContainer.addView(empty)
            return
        }

        entries.forEach { e ->
            val c = card().apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) } }
            val b = body(c)
            b.addView(TextView(this).apply {
                text = "${e.taskName} (${e.finalStatus.name})"
                textSize = 14f
                setTextColor(color(when (e.finalStatus) {
                    CursorLifecycleState.COMPLETED -> R.color.ok
                    CursorLifecycleState.FAILED -> R.color.danger
                    else -> R.color.text
                }))
            })
            b.addView(TextView(this).apply {
                text = "Task ${e.taskId} · ${e.cursorId} · Agent: ${e.agentName}\n" +
                    "Start: ${timeFmt.format(Date(e.startTimeMs))} · Dur: ${e.durationMs} ms\n" +
                    "Actions: ${e.actionCount} · Failures: ${e.failedActions} · Recoveries: ${e.recoveryAttempts}"
                typeface = mono
                textSize = 10.5f
                setTextColor(color(R.color.text_dim))
                setPadding(0, dp(4), 0, dp(6))
            })

            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(tonalBtn("Details & Timeline") {
                showDetailsDialog(e)
            }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.4f).apply { marginEnd = dp(6) } })
            row.addView(outlinedBtn("Delete") {
                historyStore.deleteEntry(e.taskId)
                render()
            }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.9f) })
            b.addView(row)
            listContainer.addView(c)
        }
    }

    private fun showDetailsDialog(e: CursorTaskHistoryEntry) {
        val msg = buildString {
            append("Task ID: ${e.taskId}\n")
            append("Cursor ID: ${e.cursorId} (${e.agentName})\n")
            append("Start: ${timeFmt.format(Date(e.startTimeMs))}\n")
            append("End:   ${timeFmt.format(Date(e.endTimeMs))} (${e.durationMs} ms)\n")
            append("Final Status: ${e.finalStatus.name}\n")
            append("Counts: actions=${e.actionCount}, failures=${e.failedActions}, recoveries=${e.recoveryAttempts}\n")
            if (e.handoffs.isNotEmpty()) append("Handoffs: ${e.handoffs.joinToString(" | ")}\n")
            if (e.diagnosticSummary.isNotBlank()) append("Diagnostics: ${e.diagnosticSummary}\n")
            append("\nTIMELINE:\n")
            e.timeline.forEach { ev ->
                append("• [${timeFmt.format(Date(ev.timestampMs))}] ${ev.phase} (${ev.cursorId}) -> ${ev.status}: ${ev.detail}\n")
            }
        }
        AlertDialog.Builder(this)
            .setTitle(e.taskName)
            .setMessage(msg)
            .setPositiveButton(getString(R.string.close), null)
            .show()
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
        textSize = 11.5f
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
        textSize = 11.5f
        setOnClickListener { onClick() }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
