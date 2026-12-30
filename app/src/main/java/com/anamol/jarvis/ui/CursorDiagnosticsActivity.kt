package com.anamol.jarvis.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.anamol.jarvis.R
import com.anamol.jarvis.cursor.CursorOverlayController
import com.anamol.jarvis.cursor.CursorStore
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Cursor Diagnostics screen (v0.6.1).
 * Displays live FSM telemetry, overlay status, performance stats, self-check runner,
 * orphan-overlay emergency clear button, and privacy-safe structured logs.
 */
class CursorDiagnosticsActivity : AppCompatActivity() {

    private lateinit var store: CursorStore
    private lateinit var telemetryText: TextView
    private lateinit var selfCheckText: TextView
    private lateinit var logsContainer: LinearLayout
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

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
            text = "Cursor Diagnostics"
            typeface = display
            textSize = 21f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        // Diagnostic Mode toggle
        val modeCard = card().apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) } }
        body(modeCard).addView(MaterialSwitch(this).apply {
            text = "Diagnostic mode (extra non-sensitive lifecycle logs)"
            isChecked = store.load().diagnosticMode
            minimumHeight = dp(48)
            setTextColor(color(R.color.text))
            setOnCheckedChangeListener { _, checked ->
                store.save(store.load().copy(diagnosticMode = checked))
            }
        })
        root.addView(modeCard)

        // Live Telemetry
        root.addView(sectionHeader("Live Engine Telemetry"))
        val teleCard = card()
        val teleBody = body(teleCard)
        telemetryText = TextView(this).apply {
            typeface = mono
            textSize = 11.5f
            setTextColor(color(R.color.text))
            setLineSpacing(dp(4).toFloat(), 1f)
        }
        teleBody.addView(telemetryText)
        selfCheckText = TextView(this).apply {
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.ok))
            setPadding(0, dp(8), 0, 0)
        }
        teleBody.addView(selfCheckText)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        }
        btnRow.addView(tonalBtn("Refresh") { render() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) }
        })
        btnRow.addView(tonalBtn("Self-Check") {
            val ctrl = CursorOverlayController.activeController
            val summary = ctrl?.runSelfCheck() ?: run {
                val cfg = store.load()
                val noop = object : com.anamol.jarvis.cursor.LifecycleScheduler {
                    override fun postDelayed(delayMs: Long, action: Runnable) = Unit
                    override fun cancel(action: Runnable) = Unit
                }
                com.anamol.jarvis.cursor.CursorManager(noop, {}, {}).runSelfCheck(cfg)
            }
            selfCheckText.text = "Self-Check: $summary"
            Toast.makeText(this, summary, Toast.LENGTH_SHORT).show()
            render()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) }
        })
        btnRow.addView(outlinedBtn("Clear Overlay") {
            val ctrl = CursorOverlayController.activeController
            if (ctrl != null) {
                ctrl.cancelAll("Cleared from Cursor Diagnostics")
                Toast.makeText(this, "Overlay cleared & state reset to IDLE", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "No active overlay connected", Toast.LENGTH_SHORT).show()
            }
            render()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
        })
        teleBody.addView(btnRow)
        root.addView(teleCard)

        // Privacy-safe structured logs
        root.addView(sectionHeader("Recent Engine Logs (Privacy-Safe)"))
        logsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(logsContainer)

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val snap = CursorOverlayController.currentDiagnostics(this)
        val cfg = store.load()
        telemetryText.text = buildString {
            append("Lifecycle:      ${snap.lifecycle.id.uppercase(Locale.US)}\n")
            append("Action State:   ${snap.actionState.name}\n")
            append("Overlay View:   ${if (snap.overlayAttached) "ATTACHED" else "HIDDEN / DETACHED"}\n")
            append("Active Cursors: ${snap.activeCursorCount} / ${cfg.visualCursorCount}\n")
            append("Queued Moves:   ${snap.queuedMoves}\n")
            append("Move Mode:      ${snap.movementMode.label} (${snap.speedPreset.label})\n")
            append("Completion:     hold ${cfg.completionHoldMs}ms → fade ${cfg.fadeOutMs}ms\n")
            append("Avg Latency:    ${String.format(Locale.US, "%.1f ms", snap.avgMoveLatencyMs)}\n")
            append("Slow Frames:    ${snap.droppedFramesHint}\n")
            append("Sound:          ${if (snap.soundMuted) "MUTED" else snap.soundStyle.label}\n")
            append("Position:       (${snap.primaryX.toInt()}, ${snap.primaryY.toInt()}) in ${snap.viewportWidth}×${snap.viewportHeight}\n")
            append("Recoveries:     ${snap.recoveryCount}\n")
            append("Last Error:     ${snap.lastError.ifBlank { "None" }}")
        }
        if (selfCheckText.text.isNullOrBlank()) {
            selfCheckText.text = "Self-Check: ${snap.selfCheckSummary}"
        }

        logsContainer.removeAllViews()
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)
        if (snap.logs.isEmpty()) {
            val empty = card()
            body(empty).addView(TextView(this).apply {
                text = "No lifecycle logs recorded yet. Logs never capture passwords, OTPs, or typed message content."
                textSize = 12f
                setTextColor(color(R.color.text_dim))
            })
            logsContainer.addView(empty)
            return
        }
        snap.logs.asReversed().forEach { entry ->
            val c = card().apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) } }
            body(c).addView(TextView(this).apply {
                text = "[${timeFmt.format(Date(entry.timestampMs))}] ${entry.level} · ${entry.component}\n${entry.message}"
                typeface = mono
                textSize = 10.5f
                setTextColor(color(if (entry.level == "ERROR") R.color.danger else R.color.text))
            })
            logsContainer.addView(c)
        }
    }

    private fun sectionHeader(title: String) = TextView(this).apply {
        text = title.uppercase(Locale.US)
        typeface = ResourcesCompat.getFont(this@CursorDiagnosticsActivity, R.font.space_grotesk)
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

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
