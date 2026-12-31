package com.jarvis.assistant.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.cursor.CursorActionState
import com.jarvis.assistant.cursor.CursorOverlayController
import com.jarvis.assistant.cursor.CursorRecording
import com.jarvis.assistant.cursor.CursorRecordingEngine
import com.jarvis.assistant.cursor.CursorReplayEngine
import com.jarvis.assistant.cursor.CursorStore
import com.jarvis.assistant.cursor.RecordingStatus
import com.jarvis.assistant.cursor.ReplaySpeedMode
import com.jarvis.assistant.cursor.intelligence.CursorTargetType
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * PART C — Cursor Recording & Safe Semantic Replay Activity.
 * - Strictly user-controlled Recording (Start, Pause, Resume, Stop, Save, Delete, Export, Import)
 *   with automatic redaction of passwords, OTPs, and private messages.
 * - Preflight Replay Validation + Replay Plan inspection + Step-by-step / Timed Replay controls.
 */
class CursorRecordingReplayActivity : AppCompatActivity() {

    private lateinit var store: CursorStore
    private lateinit var fallbackRecording: CursorRecordingEngine
    private val fallbackReplay = CursorReplayEngine()
    private lateinit var nameInput: EditText
    private lateinit var recStatusText: TextView
    private lateinit var replayStatusText: TextView
    private lateinit var timelineList: LinearLayout
    private lateinit var replayPlanContainer: LinearLayout
    private var selectedRecordingId: String? = null
    private var exportPendingId: String? = null
    private val timeFmt = SimpleDateFormat("MMM d, HH:mm", Locale.US)

    private val recordingEngine: CursorRecordingEngine
        get() = CursorOverlayController.activeController?.manager?.recording ?: fallbackRecording

    private val replayEngine: CursorReplayEngine
        get() = CursorOverlayController.activeController?.manager?.replay ?: fallbackReplay

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val id = exportPendingId
        exportPendingId = null
        if (uri == null || id == null) return@registerForActivityResult
        val json = recordingEngine.exportRecordingJson(id) ?: return@registerForActivityResult
        val ok = runCatching {
            contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            true
        }.getOrDefault(false)
        toast(if (ok) "Exported recording JSON" else "Export failed")
    }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val imported = runCatching {
            val raw = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return@runCatching null
            recordingEngine.importRecordingJson(raw)
        }.getOrNull()
        if (imported != null) {
            selectedRecordingId = imported.recordingId
            toast("Imported '${imported.name}' (${imported.steps.size} steps)")
            render()
        } else {
            toast("Could not parse recording JSON")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = CursorStore(this)
        fallbackRecording = CursorRecordingEngine(this)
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
            text = "Recording & Replay"
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        // Recording Controls Card
        root.addView(sectionHeader("User-Controlled Recording"))
        val recCard = card()
        val recBody = body(recCard)
        recStatusText = TextView(this).apply {
            typeface = mono
            textSize = 11.5f
            setTextColor(color(R.color.text))
        }
        recBody.addView(recStatusText)
        nameInput = EditText(this).apply {
            hint = "Recording flow name (e.g. Open Settings)"
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            minimumHeight = dp(48)
        }
        recBody.addView(nameInput)

        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        row1.addView(primaryBtn("Start") {
            val pkg = JarvisAccessibilityService.instance?.cursorIntelligence?.contextAwareness?.currentContext?.packageName.orEmpty()
            val name = nameInput.text.toString().trim().ifBlank { "Cursor Flow" }
            val started = recordingEngine.startRecording(name, "manual-${System.currentTimeMillis() % 10000}", pkg)
            selectedRecordingId = started.recordingId
            toast("Recording started (strict privacy redaction ON)")
            render()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) } })
        row1.addView(tonalBtn("Pause / Resume") {
            when (recordingEngine.status) {
                RecordingStatus.RECORDING -> { recordingEngine.pauseRecording(); toast("Recording paused") }
                RecordingStatus.PAUSED -> { recordingEngine.resumeRecording(); toast("Recording resumed") }
                else -> toast("Start a recording first")
            }
            render()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.3f).apply { marginEnd = dp(4) } })
        row1.addView(outlinedBtn("Stop & Save") {
            val saved = recordingEngine.stopRecording(saveImmediately = true)
            if (saved != null) {
                selectedRecordingId = saved.recordingId
                toast("Saved '${saved.name}' (${saved.steps.size} steps)")
            } else {
                toast("No active recording")
            }
            render()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.1f) })
        recBody.addView(row1)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        }
        row2.addView(tonalBtn("Import JSON") {
            importLauncher.launch(arrayOf("application/json", "text/plain"))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) } })
        row2.addView(outlinedBtn("Capture Sample Step") {
            if (recordingEngine.status != RecordingStatus.RECORDING) {
                recordingEngine.startRecording(nameInput.text.toString().ifBlank { "Sample Flow" }, "sample", packageName)
            }
            recordingEngine.recordStep(
                taskId = "sample",
                cursorId = "cursor-0",
                actionType = CursorActionState.CLICKING,
                target = null,
                packageName = packageName,
                screenSignature = "sample-ui",
                normalizedX = 0.5f,
                normalizedY = 0.45f,
                resultOk = true,
                verifiedSuccess = true,
                durationMs = 140L,
                strictPrivacy = store.load().recordingPrivacyStrict,
            )
            toast("Added semantic non-sensitive step")
            render()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.3f) })
        recBody.addView(row2)
        root.addView(recCard)

        // Replay Controls Card
        root.addView(sectionHeader("Safe Semantic Replay"))
        val repCard = card()
        val repBody = body(repCard)
        replayStatusText = TextView(this).apply {
            typeface = mono
            textSize = 11.5f
            setTextColor(color(R.color.text))
        }
        repBody.addView(replayStatusText)

        val speedGroup = ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        ReplaySpeedMode.entries.forEach { sp ->
            speedGroup.addView(Chip(this).apply {
                text = sp.label
                isCheckable = true
                isChecked = replayEngine.speed == sp
                setOnClickListener {
                    replayEngine.setSpeed(sp)
                    store.save(store.load().copy(replaySpeed = sp))
                    render()
                }
            })
        }
        repBody.addView(speedGroup)

        val repRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        }
        repRow1.addView(tonalBtn("Prepare Plan") {
            val rec = selectedRecording() ?: run { toast("Select a recording first"); return@tonalBtn }
            val a11y = JarvisAccessibilityService.instance
            val ctx = a11y?.cursorIntelligence?.contextAwareness?.currentContext
                ?: com.jarvis.assistant.cursor.intelligence.ScreenContextState(packageName = rec.appPackage)
            val nodes = a11y?.cursorIntelligence?.currentTargets().orEmpty()
            val plan = replayEngine.prepareReplayPlan(rec, a11y != null, ctx, nodes)
            toast(if (plan.canStart) "Plan ready (${plan.targetAvailableCount}/${plan.totalSteps})" else plan.blockingReason)
            render()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.1f).apply { marginEnd = dp(4) } })
        repRow1.addView(primaryBtn("Step") {
            val a11y = JarvisAccessibilityService.instance
            val rec = selectedRecording()
            if (replayEngine.snapshot().recordingId.isBlank() && rec != null) {
                val ctx = a11y?.cursorIntelligence?.contextAwareness?.currentContext
                    ?: com.jarvis.assistant.cursor.intelligence.ScreenContextState(packageName = rec.appPackage)
                replayEngine.startReplay(rec, a11y != null, ctx, a11y?.cursorIntelligence?.currentTargets().orEmpty())
            }
            val ctx = a11y?.cursorIntelligence?.contextAwareness?.currentContext
                ?: com.jarvis.assistant.cursor.intelligence.ScreenContextState()
            val nodes = a11y?.cursorIntelligence?.currentTargets().orEmpty()
            val snap = replayEngine.stepNext(a11y != null, ctx, nodes, false, executeAction = { target, step, rx, ry ->
                a11y?.cursorOverlay?.showAction(rx, ry, step.actionType, target.primaryText, click = true)
                a11y != null
            })
            toast(snap.lastOutcome)
            render()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.9f).apply { marginEnd = dp(4) } })
        repRow1.addView(outlinedBtn("Stop") {
            replayEngine.stop("Stopped from UI")
            render()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.8f) })
        repBody.addView(repRow1)

        val repRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        }
        repRow2.addView(tonalBtn("Pause / Resume") {
            when (replayEngine.state) {
                com.jarvis.assistant.cursor.ReplayState.RUNNING -> replayEngine.pause()
                com.jarvis.assistant.cursor.ReplayState.PAUSED -> replayEngine.resume()
                else -> Unit
            }
            render()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) } })
        repRow2.addView(outlinedBtn("Restart") {
            val a11y = JarvisAccessibilityService.instance
            val ctx = a11y?.cursorIntelligence?.contextAwareness?.currentContext
                ?: com.jarvis.assistant.cursor.intelligence.ScreenContextState()
            val plan = replayEngine.restart(a11y != null, ctx, a11y?.cursorIntelligence?.currentTargets().orEmpty())
            if (plan == null) toast("Prepare a recording first")
            render()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f) })
        repBody.addView(repRow2)

        replayPlanContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, 0) }
        repBody.addView(replayPlanContainer)
        root.addView(repCard)

        // Saved Recordings & Timeline Inspection
        root.addView(sectionHeader("Saved Recordings & Timelines"))
        timelineList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(timelineList)

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun selectedRecording(): CursorRecording? {
        val list = recordingEngine.listRecordings()
        return list.firstOrNull { it.recordingId == selectedRecordingId } ?: list.firstOrNull()
    }

    private fun render() {
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)
        val activeDraft = recordingEngine.currentActiveRecording()
        recStatusText.text = buildString {
            append("Status:   ${recordingEngine.status.label}\n")
            append("Privacy:  ${if (store.load().recordingPrivacyStrict) "Strict Redaction ON (OTPs/Passwords blocked)" else "Standard"}\n")
            append("Saved:    ${recordingEngine.listRecordings().size} recording(s)")
            if (activeDraft != null) {
                append("\nActive:   ${activeDraft.name} (${activeDraft.steps.size} steps)")
            }
        }

        val rep = replayEngine.snapshot()
        replayStatusText.text = buildString {
            append("Replay State: ${rep.state.label}\n")
            append("Progress:     Step ${rep.currentStepIndex} / ${rep.totalSteps} · Speed: ${rep.speed.label}\n")
            append("Outcome:      ${rep.lastOutcome}")
        }

        replayPlanContainer.removeAllViews()
        rep.steps.forEach { st ->
            replayPlanContainer.addView(TextView(this).apply {
                text = "#${st.stepIndex + 1} ${st.description} · ${if (st.available) "OK (${st.matchStrategy})" else "BLOCKED: ${st.failureReason}"}"
                typeface = mono
                textSize = 10.5f
                setTextColor(color(if (st.available) R.color.ok else R.color.danger))
                setPadding(0, dp(2), 0, dp(2))
            })
        }

        timelineList.removeAllViews()
        val list = recordingEngine.listRecordings()
        if (list.isEmpty()) {
            val empty = card()
            body(empty).addView(TextView(this).apply {
                text = "No saved recordings yet. Tap Start to begin a user-controlled cursor recording or Import JSON."
                textSize = 12f
                setTextColor(color(R.color.text_dim))
            })
            timelineList.addView(empty)
            return
        }

        list.forEach { rec ->
            val isSel = selectedRecording()?.recordingId == rec.recordingId
            val c = card().apply {
                if (isSel) strokeColor = color(R.color.accent)
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
            }
            val b = body(c)
            b.addView(TextView(this).apply {
                text = "${rec.name} (${rec.steps.size} steps)"
                textSize = 14f
                setTextColor(color(R.color.text))
            })
            b.addView(TextView(this).apply {
                text = "${rec.recordingId} · ${rec.appPackage.ifBlank { "Any App" }} · ${timeFmt.format(Date(rec.updatedAtMs))} · ${rec.totalDurationMs}ms"
                typeface = mono
                textSize = 10f
                setTextColor(color(R.color.text_dim))
            })
            rec.steps.take(6).forEach { s ->
                b.addView(TextView(this).apply {
                    val priv = if (s.sensitiveRedacted) " [REDACTED]" else ""
                    text = "  ${s.stepIndex + 1}. [${s.actionType.name}] ${s.targetLabel.ifBlank { s.targetType.label }}$priv @ (${"%.2f".format(s.normalizedX)}, ${"%.2f".format(s.normalizedY)})"
                    typeface = mono
                    textSize = 10f
                    setTextColor(color(if (s.sensitiveRedacted) R.color.accent_silver else R.color.text_dim))
                })
            }
            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            }
            btnRow.addView(tonalBtn(if (isSel) "Selected" else "Select") {
                selectedRecordingId = rec.recordingId
                render()
            }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) } })
            btnRow.addView(outlinedBtn("Export") {
                exportPendingId = rec.recordingId
                exportLauncher.launch("${rec.name.replace(' ', '_').lowercase(Locale.US)}.json")
            }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) } })
            btnRow.addView(outlinedBtn("Delete") {
                recordingEngine.deleteRecording(rec.recordingId)
                render()
            }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f) })
            b.addView(btnRow)
            timelineList.addView(c)
        }
    }

    private fun sectionHeader(title: String) = TextView(this).apply {
        text = title.uppercase(Locale.US)
        typeface = ResourcesCompat.getFont(this@CursorRecordingReplayActivity, R.font.space_grotesk)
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
        textSize = 11.5f
        setOnClickListener { onClick() }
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
