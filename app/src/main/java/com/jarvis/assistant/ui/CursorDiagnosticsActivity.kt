package com.jarvis.assistant.ui

import android.content.Intent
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
import com.jarvis.assistant.R
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.cursor.CursorOverlayController
import com.jarvis.assistant.cursor.CursorStore
import com.jarvis.assistant.cursor.intelligence.CursorIntelligenceManager
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Cursor Diagnostics screen (v0.6.1 + Part A Intelligence).
 * Displays live FSM telemetry, overlay status, Part A intelligence/target/memory diagnostics,
 * self-check runner, orphan-overlay emergency clear button, and privacy-safe structured logs.
 */
class CursorDiagnosticsActivity : AppCompatActivity() {

    private lateinit var store: CursorStore
    private lateinit var telemetryText: TextView
    private lateinit var intelligenceText: TextView
    private lateinit var selfCheckText: TextView
    private lateinit var logsContainer: LinearLayout
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val exportLogsLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val json = CursorOverlayController.activeController?.manager?.recovery?.exportLogsJson()
            ?: com.jarvis.assistant.cursor.CursorErrorRecoveryEngine().exportLogsJson()
        val ok = runCatching {
            contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            true
        }.getOrDefault(false)
        Toast.makeText(this, if (ok) "Exported Cursor logs JSON" else "Export failed", Toast.LENGTH_SHORT).show()
    }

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
                val noop = object : com.jarvis.assistant.cursor.LifecycleScheduler {
                    override fun postDelayed(delayMs: Long, action: Runnable) = Unit
                    override fun cancel(action: Runnable) = Unit
                }
                com.jarvis.assistant.cursor.CursorManager(noop, {}, {}).runSelfCheck(cfg)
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

        val btnRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        }
        btnRow2.addView(tonalBtn("Export Logs JSON") {
            exportLogsLauncher.launch("jarvis_cursor_diagnostics.json")
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) } })
        btnRow2.addView(outlinedBtn("Clear Logs") {
            CursorOverlayController.activeController?.manager?.recovery?.clear()
            Toast.makeText(this, "Diagnostic logs cleared", Toast.LENGTH_SHORT).show()
            render()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) } })
        btnRow2.addView(outlinedBtn("Testing Lab") {
            startActivity(Intent(this, CursorTestingLabActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f) })
        teleBody.addView(btnRow2)

        val btnRow3 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        }
        btnRow3.addView(tonalBtn("Self-Heal Check") {
            val ctrl = CursorOverlayController.activeController
            val diag = CursorOverlayController.currentDiagnostics(this)
            val report = ctrl?.manager?.supervisor?.inspectAndHeal(
                overlayAttached = diag.overlayAttached,
                accessibilityConnected = JarvisAccessibilityService.instance != null,
            )
            val msg = if (report == null) {
                "Connect Accessibility Service to run live self-healing."
            } else if (report.healthy) {
                "Supervisor healthy — no issues detected."
            } else {
                "Healed: ${report.actionsTaken.joinToString("; ")}"
            }
            selfCheckText.text = msg
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            render()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) } })
        btnRow3.addView(outlinedBtn("Dry Run Preview") {
            val ctrl = CursorOverlayController.activeController
            val plan = ctrl?.manager?.supervisor?.planDryRun("Primary Action", com.jarvis.assistant.cursor.CursorActionState.CLICKING)
            val msg = plan?.summary ?: "Connect Accessibility Service to preview live screen targets."
            selfCheckText.text = msg
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            render()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f) })
        teleBody.addView(btnRow3)
        root.addView(teleCard)

        // Part A Intelligence & Target Diagnostics
        root.addView(sectionHeader("Intelligence & Target Diagnostics (Part A)"))
        val intelCard = card()
        val intelBody = body(intelCard)
        intelligenceText = TextView(this).apply {
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.text))
            setLineSpacing(dp(4).toFloat(), 1f)
        }
        intelBody.addView(intelligenceText)
        val intelBtns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        }
        intelBtns.addView(tonalBtn("Cursor Memory") {
            startActivity(Intent(this, CursorMemoryActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) } })
        intelBtns.addView(tonalBtn("Task History") {
            startActivity(Intent(this, CursorTaskHistoryActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f) })
        intelBody.addView(intelBtns)
        root.addView(intelCard)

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
            append("Move Profile:   ${cfg.activeMovementProfileName} · Path: ${cfg.pathStyle.label}\n")
            append("Move Mode:      ${snap.movementMode.label} (${snap.speedPreset.label})\n")
            append("Appearance:     ${cfg.shape.label} / ${cfg.style.displayName} · Size: ${cfg.sizePreset.label} (${String.format(Locale.US, "%.2fx", cfg.sizeScale)})\n")
            append("Word Speeds:    ${com.jarvis.assistant.cursor.TextNavMode.entries.joinToString(" | ") { "${it.label}:${cfg.textModeSpeedsMs[it.id] ?: it.defaultSpeedMs}ms" }}\n")
            append("Completion:     hold ${cfg.completionHoldMs}ms → fade ${cfg.fadeOutMs}ms\n")
            append("Avg Latency:    ${String.format(Locale.US, "%.1f ms", snap.avgMoveLatencyMs)}\n")
            append("Slow Frames:    ${snap.droppedFramesHint}\n")
            append("Sound Profile:  ${if (snap.soundMuted) "MUTED" else "${cfg.activeSoundProfileName} (${cfg.soundCategory.label} / ${snap.soundStyle.label})"}\n")
            append("Position:       (${snap.primaryX.toInt()}, ${snap.primaryY.toInt()}) in ${snap.viewportWidth}×${snap.viewportHeight}\n")
            val activeMgr = CursorOverlayController.activeController?.manager
            append("Recording:      ${activeMgr?.recording?.status?.label ?: "Idle"} · Replay: ${activeMgr?.replay?.state?.label ?: "Idle"}\n")
            append("Recoveries:     ${snap.recoveryCount} (${activeMgr?.recovery?.lastRecoverySummary ?: "None"})\n")
            if (activeMgr != null) {
                val sup = activeMgr.supervisor.healthSnapshot(
                    overlayAttached = snap.overlayAttached,
                    accessibilityConnected = JarvisAccessibilityService.instance != null,
                    requestedMode = store.performanceMode,
                )
                val pwr = sup.power
                val batStr = if (pwr.batteryPercent >= 0) "${pwr.batteryPercent}%${if (pwr.isCharging) " (charging)" else ""}" else "n/a"
                append("Thermal/Power:  ${pwr.thermalLevel.label} · Bat $batStr · Save=${pwr.isPowerSaveMode} · Eff=${sup.effectiveMode.label}\n")
                append("OCR Fallback:   ${sup.ocrAvailability.label}\n")
                append("Supervisor:     DryRun=${sup.dryRunEnabled} · Checkpoints=${sup.checkpointCount} · SelfHeals=${sup.selfHealCount}\n")
            }
            append("Last Error:     ${snap.lastError.ifBlank { "None" }}")
        }
        val intel = JarvisAccessibilityService.instance?.cursorIntelligence?.diagnostics()
            ?: CursorIntelligenceManager(this).diagnostics()
        val ctx = intel.context
        intelligenceText.text = buildString {
            append("Active Context: ${ctx.packageName.ifBlank { "No foreground screen" }} (win=${ctx.windowId}, targets=${ctx.targetCount})\n")
            append("UI Flags:       dialog=${ctx.hasDialogOrPopup} ime=${ctx.isKeyboardVisible} rot=${ctx.rotation} density=${String.format(Locale.US, "%.2f", ctx.density)}\n")
            append("Task Context:   ${intel.activeTaskSummary}\n")
            append("Prediction:     ${intel.lastPredictionSummary}\n")
            append("Validation:     ${intel.lastValidationSummary}\n")
            append("Decision:       ${intel.lastDecisionSummary}\n")
            append("Confidence:     ${String.format(Locale.US, "%.2f", intel.lastConfidenceScore)}\n")
            append("Re-ID Status:   ${intel.lastReidentificationSummary}\n")
            append("Cursor Memory:  ${if (intel.memoryEnabled) "ENABLED" else "DISABLED"} (${intel.memoryCount} entries)\n")
            append("History Count:  ${intel.historyCount}\n")
            append("Word Nav:       ${intel.wordNavigationSummary}")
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
