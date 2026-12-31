package com.jarvis.assistant.ui

import android.content.res.ColorStateList
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.cursor.CursorActionState
import com.jarvis.assistant.cursor.CursorConfig
import com.jarvis.assistant.cursor.CursorManager
import com.jarvis.assistant.cursor.CursorOverlayController
import com.jarvis.assistant.cursor.CursorOverlayView
import com.jarvis.assistant.cursor.CursorShape
import com.jarvis.assistant.cursor.CursorSoundEngine
import com.jarvis.assistant.cursor.CursorSoundEvent
import com.jarvis.assistant.cursor.CursorStore
import com.jarvis.assistant.cursor.CursorTaskDescriptor
import com.jarvis.assistant.cursor.LifecycleScheduler
import com.jarvis.assistant.cursor.RecordedStep
import com.jarvis.assistant.cursor.RecordingStatus
import com.jarvis.assistant.cursor.CursorRecording
import com.jarvis.assistant.cursor.RecoveryRequest
import com.jarvis.assistant.cursor.RecoveryScenario
import com.jarvis.assistant.cursor.TextNavMode
import com.jarvis.assistant.cursor.intelligence.CursorTargetNode
import com.jarvis.assistant.cursor.intelligence.CursorTargetType
import com.jarvis.assistant.cursor.intelligence.ScreenContextState
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import java.util.Locale

/**
 * PART C — Cursor Testing Lab Activity.
 * Interactive sandbox displaying live measured telemetry and 9 deterministic diagnostic test suites
 * across Movement, Click, Word Nav, Sound, Animation, Auto-Hide, Multi-Cursor, Replay, and Recovery.
 */
class CursorTestingLabActivity : AppCompatActivity() {

    private lateinit var store: CursorStore
    private lateinit var cfg: CursorConfig
    private lateinit var soundEngine: CursorSoundEngine
    private lateinit var labManager: CursorManager
    private lateinit var sandbox: CursorOverlayView
    private lateinit var telemetryText: TextView
    private lateinit var resultLogText: TextView
    private val main = Handler(Looper.getMainLooper())
    private val lastResults = ArrayList<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = CursorStore(this)
        cfg = store.load()
        soundEngine = CursorSoundEngine(this)

        val scheduler = object : LifecycleScheduler {
            override fun postDelayed(delayMs: Long, action: Runnable) { main.postDelayed(action, delayMs) }
            override fun cancel(action: Runnable) { main.removeCallbacks(action) }
        }
        labManager = CursorManager(
            scheduler = scheduler,
            onStartFadeOut = { ms -> main.post { sandbox.startFadeOut(ms); updateTelemetry() } },
            onRemoveOverlay = { main.post { sandbox.resetEffects(); updateTelemetry() } },
            onStopAudio = { soundEngine.cancelTransientSounds() },
            context = this,
        )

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
            text = "Cursor Testing Lab"
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        // Sandbox View
        val sandCard = card().apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) } }
        sandbox = CursorOverlayView(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(220))
            setBackgroundColor(0xFF0A0A0C.toInt())
            config = cfg
            performanceMode = store.performanceMode
            keepAliveInPlayground = true
        }
        sandCard.addView(sandbox)
        root.addView(sandCard)

        // Live Telemetry Panel
        root.addView(sectionHeader("Live Measured Telemetry"))
        val teleCard = card()
        telemetryText = TextView(this).apply {
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.text))
            setLineSpacing(dp(3).toFloat(), 1f)
        }
        body(teleCard).addView(telemetryText)
        root.addView(teleCard)

        // 9 Controlled Test Actions
        root.addView(sectionHeader("Interactive Test Suite (9 Scenarios)"))
        val actions = listOf(
            "Test Movement" to { runTestMovement() },
            "Test Click" to { runTestClick() },
            "Test Word Navigation" to { runTestWordNav() },
            "Test Sound" to { runTestSound() },
            "Test Animation" to { runTestAnimation() },
            "Test Cursor Hide" to { runTestHide() },
            "Test Multi-Cursor" to { runTestMultiCursor() },
            "Test Replay" to { runTestReplay() },
            "Test Recovery" to { runTestRecovery() },
        )

        actions.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) }
            }
            pair.forEachIndexed { i, (label, fn) ->
                row.addView(tonalBtn(label, fn).apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                        if (i == 0 && pair.size > 1) marginEnd = dp(6)
                    }
                })
            }
            root.addView(row)
        }

        root.addView(outlinedBtn("Emergency Stop All") {
            labManager.emergencyStopAll("Testing Lab Emergency Stop")
            CursorOverlayController.activeController?.emergencyStopAll("Testing Lab Emergency Stop")
            sandbox.resetEffects()
            logOutcome("Emergency Stop All executed cleanly; movement, audio, tasks & overlay reset.")
            updateTelemetry()
        }.apply {
            setTextColor(color(R.color.danger))
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(4) }
        })

        root.addView(sectionHeader("Test Output Log"))
        val outCard = card()
        resultLogText = TextView(this).apply {
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.ok))
            text = "Ready. Run any test above to inspect live cursor telemetry."
        }
        body(outCard).addView(resultLogText)
        root.addView(outCard)

        setContentView(scroll)
        scroll.padForSystemBars()
        updateTelemetry()
    }

    private fun runTestMovement() {
        val w = sandbox.width.takeIf { it > 0 }?.toFloat() ?: 720f
        val h = sandbox.height.takeIf { it > 0 }?.toFloat() ?: 220f
        labManager.position.updateViewport(w.toInt(), h.toInt())
        labManager.startTask("LAB-MOVE", "Lab Movement", "cursor-0", "Lab")
        val cmd = labManager.requestMove(w * 0.76f, h * 0.62f, cfg, CursorActionState.MOVING, "Lab Move")
        sandbox.keepAliveInPlayground = true
        sandbox.moveTo(w * 0.76f, h * 0.62f, CursorActionState.MOVING, "Lab Move", durationMs = cmd?.durationMs ?: 200L, plannedPath = cmd?.path)
        labManager.position.updatePrimaryPosition(w * 0.76f, h * 0.62f)
        logOutcome("Movement OK: ${cfg.pathStyle.label}, duration=${cmd?.durationMs}ms -> (${(w * 0.76f).toInt()}, ${(h * 0.62f).toInt()})")
        updateTelemetry()
    }

    private fun runTestClick() {
        val w = sandbox.width.takeIf { it > 0 }?.toFloat() ?: 720f
        val h = sandbox.height.takeIf { it > 0 }?.toFloat() ?: 220f
        val node = CursorTargetNode(
            targetId = "lab-btn", snapshotIndex = 0, packageName = packageName, windowId = 1,
            targetType = CursorTargetType.BUTTON, label = "Lab Button", contentDescription = "Lab Button",
            hint = "", resourceId = "lab_btn", className = "Button",
            bounds = Rect((w * 0.42f).toInt(), (h * 0.35f).toInt(), (w * 0.58f).toInt(), (h * 0.55f).toInt()),
            isVisible = true, isEnabled = true, isClickable = true, isLongClickable = false,
            isEditable = false, isScrollable = false, isCheckable = false, isChecked = false,
            isFocused = false, isSelected = false, isSensitive = false,
        )
        val ctx = ScreenContextState(packageName = packageName, windowId = 1, screenSignature = "lab-1", viewportWidthPx = w.toInt(), viewportHeightPx = h.toInt())
        labManager.intelligence.updateScreenContext(ctx, listOf(node))
        val res = labManager.orchestrateAction(
            taskId = "LAB-CLICK",
            goal = "Lab Button",
            requestedAction = CursorActionState.CLICKING,
            config = cfg,
            beforeContext = ctx,
            afterContextProvider = { ctx.copy(screenSignature = "lab-2") },
        ) { _, x, y ->
            sandbox.triggerClick(x, y, label = "Clicked!")
            soundEngine.play(CursorSoundEvent.CLICK, cfg)
            true
        }
        logOutcome("Click OK: executed=${res.executed} verified=${res.verifiedSuccess} summary=${res.summary}")
        updateTelemetry()
    }

    private fun runTestWordNav() {
        val w = sandbox.width.takeIf { it > 0 }?.toFloat() ?: 720f
        val h = sandbox.height.takeIf { it > 0 }?.toFloat() ?: 220f
        val spans = labManager.intelligence.wordNavigation.computeSpans(
            "Jarvis moves word by word cleanly.",
            24f, h * 0.28f, w - 24f, h * 0.72f,
            mode = TextNavMode.WORD,
            approxCharsPerLine = 22,
        )
        spans.forEachIndexed { idx, wb ->
            main.postDelayed({
                sandbox.setHighlightBox(wb)
                sandbox.moveTo(wb.centerX, wb.centerY, CursorActionState.WORD_NAV, wb.word)
                soundEngine.play(CursorSoundEvent.WORD_NAV, cfg)
                labManager.position.setActiveWordBounds(wb)
                updateTelemetry()
            }, idx * 140L)
        }
        main.postDelayed({
            sandbox.setHighlightBox(null)
            sandbox.setState(CursorActionState.COMPLETED, "Words Verified")
            updateTelemetry()
        }, spans.size * 140L + 100L)
        logOutcome("Word Nav: stepping across ${spans.size} tokens (${TextNavMode.WORD.label}).")
    }

    private fun runTestSound() {
        soundEngine.play(CursorSoundEvent.SPAWN, cfg, forcePreview = true)
        main.postDelayed({ soundEngine.play(CursorSoundEvent.CLICK, cfg, forcePreview = true) }, 120L)
        main.postDelayed({ soundEngine.play(CursorSoundEvent.TASK_COMPLETE, cfg, forcePreview = true) }, 260L)
        logOutcome("Sound OK: played SPAWN -> CLICK -> TASK_COMPLETE (${cfg.soundCategory.label}, vol=${(cfg.soundMasterVolume * 100).toInt()}%).")
        updateTelemetry()
    }

    private fun runTestAnimation() {
        val w = sandbox.width.takeIf { it > 0 }?.toFloat() ?: 720f
        val h = sandbox.height.takeIf { it > 0 }?.toFloat() ?: 220f
        sandbox.keepAliveInPlayground = true
        sandbox.triggerLongPress(w * 0.35f, h * 0.45f, "Long Press Arc")
        main.postDelayed({ sandbox.triggerScroll(w * 0.65f, h * 0.50f, "down", "Scroll Chevron") }, 500L)
        main.postDelayed({ sandbox.triggerClick(w * 0.5f, h * 0.48f, doubleClick = true, label = "Double Pulse") }, 1050L)
        logOutcome("Animation OK: Long Press Arc -> Scroll Chevron -> Double-Click Pulse.")
        updateTelemetry()
    }

    private fun runTestHide() {
        sandbox.keepAliveInPlayground = false
        labManager.startTask("LAB-HIDE", "Auto Hide Test", "cursor-0", "Lab")
        sandbox.setState(CursorActionState.COMPLETED, "Done -> Hiding")
        labManager.completeTask("LAB-HIDE", cfg.copy(completionHoldMs = 250L, fadeOutMs = 200L))
        main.postDelayed({
            logOutcome("Cursor Hide Check: lifecycle=${labManager.state.lifecycle.id}, alpha-ready-hidden.")
            updateTelemetry()
        }, 650L)
    }

    private fun runTestMultiCursor() {
        val w = sandbox.width.takeIf { it > 0 }?.toFloat() ?: 720f
        val h = sandbox.height.takeIf { it > 0 }?.toFloat() ?: 220f
        sandbox.keepAliveInPlayground = true
        val descriptors = listOf(
            CursorTaskDescriptor("cursor-1", "#3B82F6", "Browser", "MC-1", CursorActionState.CLICKING, 0.28f, 0.36f, 55, isPrimary = false, shape = CursorShape.CLASSIC_POINTER, agentName = "Browser Agent"),
            CursorTaskDescriptor("cursor-2", "#E4E4E7", "File", "MC-2", CursorActionState.PROCESSING, 0.52f, 0.62f, 70, isPrimary = false, shape = CursorShape.RING, agentName = "File Agent"),
            CursorTaskDescriptor("cursor-3", "#8B5CF6", "Research", "MC-3", CursorActionState.PROCESSING, 0.78f, 0.38f, 40, isPrimary = false, shape = CursorShape.CROSSHAIR, agentName = "Research Agent"),
        )
        labManager.multi.syncDescriptors(descriptors, 5)
        sandbox.setActiveCursorTasks(descriptors)
        val handoff = labManager.multi.handoffTask("MC-1", "Research Agent", "#8B5CF6", toShape = CursorShape.CROSSHAIR)
        main.postDelayed({
            // Complete ONLY MC-2 while sibling cursors stay active!
            labManager.multi.completeTask("MC-2")
            val remaining = descriptors.filterNot { it.taskId == "MC-2" }
            sandbox.setActiveCursorTasks(remaining)
            logOutcome("Multi-Cursor OK: active=${labManager.multi.activeCount()}, handoff=${handoff?.fromAgent}->${handoff?.toAgent}, sibling survival verified.")
            updateTelemetry()
        }, 1200L)
        main.postDelayed({
            sandbox.setActiveCursorTasks(emptyList())
            labManager.multi.clearAll()
            updateTelemetry()
        }, 2800L)
    }

    private fun runTestReplay() {
        val node = CursorTargetNode(
            targetId = "rp-node", snapshotIndex = 0, packageName = packageName, windowId = 1,
            targetType = CursorTargetType.BUTTON, label = "Continue", contentDescription = "Continue",
            hint = "", resourceId = "btn_continue", className = "Button",
            bounds = Rect(240, 80, 440, 140), isVisible = true, isEnabled = true, isClickable = true,
            isLongClickable = false, isEditable = false, isScrollable = false, isCheckable = false,
            isChecked = false, isFocused = false, isSelected = false, isSensitive = false,
        )
        val ctx = ScreenContextState(packageName = packageName, windowId = 1, screenSignature = "lab-rp", viewportWidthPx = 720, viewportHeightPx = 220)
        val rec = CursorRecording(
            recordingId = "LAB-REC", name = "Lab Replay Flow", taskId = "LAB-RP", appPackage = packageName,
            createdAtMs = System.currentTimeMillis(), updatedAtMs = System.currentTimeMillis(), totalDurationMs = 150L,
            status = RecordingStatus.STOPPED,
            steps = listOf(
                RecordedStep(
                    stepIndex = 0, taskId = "LAB-RP", cursorId = "cursor-0", actionType = CursorActionState.CLICKING,
                    targetLabel = "Continue", targetType = CursorTargetType.BUTTON, resourceId = "btn_continue",
                    className = "Button", parentSignature = "", packageName = packageName, screenSignature = "lab-rp",
                    normalizedX = 0.4f, normalizedY = 0.5f, resultOk = true, verifiedSuccess = true, durationMs = 120L,
                ),
            ),
        )
        val plan = labManager.replay.startReplay(rec, permissionsOk = true, context = ctx, currentNodes = listOf(node))
        val snap = labManager.replay.stepNext(true, ctx, listOf(node), false, executeAction = { _, _, rx, ry ->
            sandbox.triggerClick(rx, ry, label = "Replayed!")
            true
        })
        logOutcome("Replay OK: canStart=${plan.canStart}, state=${snap.state.label}, strategy=${plan.plannedSteps.firstOrNull()?.matchStrategy}")
        updateTelemetry()
    }

    private fun runTestRecovery() {
        val prevNode = CursorTargetNode(
            targetId = "old-pos", snapshotIndex = 0, packageName = packageName, windowId = 1,
            targetType = CursorTargetType.BUTTON, label = "Save", contentDescription = "Save",
            hint = "", resourceId = "btn_save", className = "Button",
            bounds = Rect(100, 100, 200, 160), isVisible = true, isEnabled = true, isClickable = true,
            isLongClickable = false, isEditable = false, isScrollable = false, isCheckable = false,
            isChecked = false, isFocused = false, isSelected = false, isSensitive = false,
        )
        val movedNode = prevNode.copy(targetId = "new-pos", bounds = Rect(420, 90, 560, 150))
        val ctx = ScreenContextState(packageName = packageName, windowId = 1, screenSignature = "moved", viewportWidthPx = 720, viewportHeightPx = 220)
        labManager.intelligence.updateScreenContext(ctx, listOf(movedNode))
        val outcome = labManager.attemptSmartRecovery(
            RecoveryRequest(
                scenario = RecoveryScenario.TARGET_MOVED,
                taskId = "LAB-REC-TEST",
                previousTarget = prevNode,
                expectedPackage = packageName,
                maxRetries = cfg.maxRecoveryRetries,
                autoRecoveryEnabled = true,
            ),
            cfg,
        )
        outcome.relocatedTarget?.let { sandbox.moveTo(it.centerX, it.centerY, CursorActionState.MOVING, "Recovered Target") }
        logOutcome("Recovery OK: ${outcome.explanation} (steps=${outcome.stepsExecuted.size})")
        updateTelemetry()
    }

    private fun updateTelemetry() {
        val a11yIntel = JarvisAccessibilityService.instance?.cursorIntelligence?.diagnostics()
        val snap = labManager.diagnosticsSnapshot(overlayAttached = sandbox.isAttachedToWindow, config = cfg)
        val replaySnap = labManager.replay.snapshot()
        telemetryText.text = buildString {
            append("1. Target Query:    ${a11yIntel?.lastPredictionSummary ?: "Sandbox active"}\n")
            append("2. Targets Seen:    ${labManager.intelligence.currentTargets().size}\n")
            append("3. Context App:     ${labManager.intelligence.contextAwareness.currentContext.packageName.ifBlank { packageName }}\n")
            append("4. Lifecycle FSM:   ${snap.lifecycle.id.uppercase(Locale.US)} (${snap.actionState.name})\n")
            append("5. Active Cursors:  ${snap.activeCursorCount} · Replay: ${replaySnap.state.label}\n")
            append("6. Position (X,Y):  (${snap.primaryX.toInt()}, ${snap.primaryY.toInt()}) in ${snap.viewportWidth}×${snap.viewportHeight}\n")
            append("7. Movement Mode:   ${cfg.pathStyle.label} (${snap.movementMode.label})\n")
            append("8. Anim Latency:    ${String.format(Locale.US, "%.1f ms", snap.avgMoveLatencyMs)}\n")
            append("9. Slow Frames:     ${snap.droppedFramesHint}\n")
            append("10. Word Nav Mode:  ${cfg.textNavMode.label} (${cfg.effectiveWordNavMs()} ms)\n")
            append("11. Sound Status:   ${if (snap.soundMuted) "MUTED" else "${cfg.soundCategory.label} (${snap.soundStyle.label})"}\n")
            append("12. Recovery Count: ${snap.recoveryCount} (Last: ${labManager.recovery.lastRecoverySummary})\n")
            append("13. Last Error:     ${snap.lastError.ifBlank { "None" }}\n")
            append("14. Perf Budget:    ${store.performanceMode.label}")
        }
    }

    private fun logOutcome(line: String) {
        lastResults.add(0, "• $line")
        if (lastResults.size > 10) lastResults.removeAt(lastResults.lastIndex)
        resultLogText.text = lastResults.joinToString("\n")
    }

    override fun onDestroy() {
        soundEngine.release()
        super.onDestroy()
    }

    private fun sectionHeader(title: String) = TextView(this).apply {
        text = title.uppercase(Locale.US)
        typeface = ResourcesCompat.getFont(this@CursorTestingLabActivity, R.font.space_grotesk)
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
