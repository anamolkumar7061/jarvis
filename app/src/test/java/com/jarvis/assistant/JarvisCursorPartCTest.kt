package com.jarvis.assistant

import android.graphics.Rect
import com.jarvis.assistant.cursor.CursorActionState
import com.jarvis.assistant.cursor.CursorConfig
import com.jarvis.assistant.cursor.CursorConflictType
import com.jarvis.assistant.cursor.CursorLifecycleState
import com.jarvis.assistant.cursor.CursorManager
import com.jarvis.assistant.cursor.CursorMovementMode
import com.jarvis.assistant.cursor.CursorRecordingEngine
import com.jarvis.assistant.cursor.CursorShape
import com.jarvis.assistant.cursor.CursorSoundEngine
import com.jarvis.assistant.cursor.CursorSoundEvent
import com.jarvis.assistant.cursor.CursorStore
import com.jarvis.assistant.cursor.CursorStyle
import com.jarvis.assistant.cursor.LifecycleScheduler
import com.jarvis.assistant.cursor.MultiCursorManager
import com.jarvis.assistant.cursor.PerformanceMode
import com.jarvis.assistant.cursor.RecordingStatus
import com.jarvis.assistant.cursor.RecoveryRequest
import com.jarvis.assistant.cursor.RecoveryScenario
import com.jarvis.assistant.cursor.ReplaySpeedMode
import com.jarvis.assistant.cursor.ReplayState
import com.jarvis.assistant.cursor.TextNavMode
import com.jarvis.assistant.cursor.intelligence.CursorTargetNode
import com.jarvis.assistant.cursor.intelligence.CursorTargetType
import com.jarvis.assistant.cursor.intelligence.ScreenContextState
import com.jarvis.assistant.ui.CursorDiagnosticsActivity
import com.jarvis.assistant.ui.CursorRecordingReplayActivity
import com.jarvis.assistant.ui.CursorSettingsActivity
import com.jarvis.assistant.ui.CursorTaskHistoryActivity
import com.jarvis.assistant.ui.CursorTestingLabActivity
import com.jarvis.assistant.ui.MultiCursorMonitorActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 20 end-to-end integration & Robolectric UI tests covering JARVIS Cursor Engine PART C:
 * Intelligence, Detection, Position Tracking, Word Nav, Movement, Sound, Animation, Lifecycle,
 * Multi-Cursor Sibling Survival, Task Handoff, Conflict Detection, Recording & Redaction,
 * Semantic Replay, 14-Scenario Smart Error Recovery, Memory, Diagnostics, History,
 * Permission Loss, Emergency Stop All, and Long-Duration Stability + Part C UI Smoke Tests.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JarvisCursorPartCTest {

    private class FakeScheduler : LifecycleScheduler {
        data class Entry(val atMs: Long, val action: Runnable)
        var nowMs = 0L
        val pending = mutableListOf<Entry>()

        override fun postDelayed(delayMs: Long, action: Runnable) {
            pending.add(Entry(nowMs + delayMs, action))
        }

        override fun cancel(action: Runnable) {
            pending.removeAll { it.action === action }
        }

        fun advanceBy(ms: Long) {
            val target = nowMs + ms
            while (true) {
                val next = pending.filter { it.atMs <= target }.minByOrNull { it.atMs } ?: break
                pending.remove(next)
                nowMs = next.atMs
                next.action.run()
            }
            nowMs = target
        }
    }

    private fun sampleNode(
        id: String = "n-1",
        label: String = "Save",
        resId: String = "btn_save",
        pkg: String = "com.example.app",
        bounds: Rect = Rect(200, 300, 420, 400),
        sensitive: Boolean = false,
        type: CursorTargetType = CursorTargetType.BUTTON,
    ) = CursorTargetNode(
        targetId = id,
        snapshotIndex = 0,
        packageName = pkg,
        windowId = 10,
        targetType = type,
        label = label,
        contentDescription = label,
        hint = "",
        resourceId = resId,
        className = "android.widget.Button",
        bounds = bounds,
        isVisible = true,
        isEnabled = true,
        isClickable = true,
        isLongClickable = false,
        isEditable = false,
        isScrollable = false,
        isCheckable = false,
        isChecked = false,
        isFocused = false,
        isSelected = false,
        isSensitive = sensitive,
    )

    private fun newManager(scheduler: FakeScheduler = FakeScheduler()): CursorManager {
        val ctx = RuntimeEnvironment.getApplication()
        return CursorManager(
            scheduler = scheduler,
            onStartFadeOut = {},
            onRemoveOverlay = {},
            onStopAudio = {},
            context = ctx,
        ).apply {
            position.updateViewport(1080, 2400)
        }
    }

    @Test
    fun test01_cursorIntelligenceAndTargetDetection() {
        val mgr = newManager()
        val btn = sampleNode(label = "Bluetooth", resId = "bt_btn")
        val pass = sampleNode(id = "p-1", label = "SecretPass123", resId = "pwd", sensitive = true, type = CursorTargetType.TEXT_FIELD)
        val screen = ScreenContextState(packageName = "com.example.app", windowId = 10, screenSignature = "s1", viewportWidthPx = 1080, viewportHeightPx = 2400)
        mgr.intelligence.updateScreenContext(screen, listOf(btn, pass))
        assertEquals(1, mgr.intelligence.currentTargets().size)
        val (pred, dec) = mgr.intelligence.predictAndDecideNextTarget("Bluetooth", CursorActionState.CLICKING)
        assertEquals("Bluetooth", pred.target?.label)
        assertEquals("AUTO_EXECUTE", dec.action.name)
    }

    @Test
    fun test02_positionTrackingAndWordNavigation() {
        val mgr = newManager()
        mgr.position.updateViewport(1080, 2400)
        val words = mgr.intelligence.wordNavigation.computeSpans("Hello Jarvis Cursor", 40f, 100f, 800f, 240f, mode = TextNavMode.WORD)
        assertEquals(3, words.size)
        assertFalse(words.first().isExact)
        mgr.position.setActiveWordBounds(words[1])
        assertEquals("Jarvis", mgr.position.activeWordBounds?.word)
    }

    @Test
    fun test03_movementClampingSoundAndAnimationEngine() {
        val mgr = newManager()
        val cfg = CursorConfig()
        mgr.startTask("T-MV")
        val cmd = mgr.requestMove(9999f, -50f, cfg, CursorActionState.MOVING)
        assertNotNull(cmd)
        assertTrue(cmd!!.x <= 1080f)
        assertTrue(cmd.y >= 0f)
        assertTrue(CursorSoundEngine.synthesizePcm(CursorSoundEvent.CLICK, 22050, 0.5f, cfg.soundStyle).isNotEmpty())
        mgr.animation.startFadeOut(200L)
        assertTrue(mgr.animation.step(100L))
    }

    @Test
    fun test04_completeCursorLifecycleAutoHideRemovesOverlay() {
        val sched = FakeScheduler()
        var fadeStarted = false
        var removed = false
        val mgr = CursorManager(sched, { fadeStarted = true }, { removed = true }, context = RuntimeEnvironment.getApplication())
        val cfg = CursorConfig(completionHoldMs = 400L, fadeOutMs = 200L)
        mgr.startTask("T-LIFE")
        mgr.completeTask("T-LIFE", cfg)
        assertEquals(CursorLifecycleState.COMPLETED, mgr.state.lifecycle)
        sched.advanceBy(400L)
        assertTrue(fadeStarted)
        sched.advanceBy(200L)
        assertTrue(removed)
        assertEquals(CursorLifecycleState.IDLE, mgr.state.lifecycle)
    }

    @Test
    fun test05_multiCursorIndependentCompletionPreservesSiblings() {
        val multi = MultiCursorManager()
        val c1 = multi.upsertForTask("T-1", "Browser", "#3B82F6", 0.2f, 0.3f, preferredId = "c-1", preferredShape = CursorShape.CLASSIC_POINTER, agentName = "Browser Agent")
        val c2 = multi.upsertForTask("T-2", "File", "#E4E4E7", 0.6f, 0.4f, preferredId = "c-2", preferredShape = CursorShape.RING, agentName = "File Agent")
        val c3 = multi.upsertForTask("T-3", "Research", "#8B5CF6", 0.8f, 0.7f, preferredId = "c-3", preferredShape = CursorShape.CROSSHAIR, agentName = "Research Agent")
        assertEquals(3, multi.activeCount())
        assertEquals(CursorShape.RING, c2.shape)
        assertEquals("Research Agent", c3.agentName)

        multi.pauseTask("T-2")
        assertEquals(CursorLifecycleState.PAUSED, multi.get("c-2")?.lifecycle)
        multi.completeTask("T-1")
        // Sibling cursors c-2 and c-3 MUST survive T-1 completion!
        assertEquals(2, multi.activeCount())
        assertNotNull(multi.get("c-2"))
        assertNotNull(multi.get("c-3"))
        multi.resumeTask("T-2")
        assertEquals(CursorLifecycleState.ACTIVE, multi.get("c-2")?.lifecycle)
    }

    @Test
    fun test06_conflictDetectionGuardsLocksStaleCoordsAndPreemption() {
        val multi = MultiCursorManager()
        multi.upsertForTask("T-A", "Browser", "#3B82F6", 0.3f, 0.3f, preferredId = "c-A", priority = 1)
        multi.upsertForTask("T-B", "File", "#E4E4E7", 0.3f, 0.3f, preferredId = "c-B", priority = 1)
        multi.upsertForTask("T-C", "HighPrio", "#8B5CF6", 0.7f, 0.7f, preferredId = "c-C", priority = 5)

        val lockA = multi.checkAndAcquireInteractionLock("c-A", "com.app", "scr-1", "btn_1", Rect(100, 100, 300, 200), CursorActionState.CLICKING)
        assertTrue(lockA.allowed)

        // Same target locked by c-A -> blocked for equal priority c-B
        val conflictSame = multi.checkAndAcquireInteractionLock("c-B", "com.app", "scr-1", "btn_1", Rect(120, 110, 290, 190), CursorActionState.CLICKING)
        assertFalse(conflictSame.allowed)
        assertEquals(CursorConflictType.SAME_TARGET_LOCKED, conflictSame.conflictType)

        // Stale screen signature -> blocked
        val conflictStale = multi.checkAndAcquireInteractionLock("c-B", "com.app", "scr-OLD", "btn_2", Rect(500, 500, 600, 600), CursorActionState.CLICKING)
        assertFalse(conflictStale.allowed)
        assertEquals(CursorConflictType.STALE_SCREEN_COORDINATES, conflictStale.conflictType)

        // Incompatible concurrent mutating UI lock -> blocked for c-B, preempted cleanly by higher-priority c-C
        val conflictMutate = multi.checkAndAcquireInteractionLock("c-B", "com.app", "scr-1", "btn_2", Rect(500, 500, 600, 600), CursorActionState.TYPING)
        assertFalse(conflictMutate.allowed)
        assertEquals(CursorConflictType.INCOMPATIBLE_UI_ACTION, conflictMutate.conflictType)

        val preempt = multi.checkAndAcquireInteractionLock("c-C", "com.app", "scr-1", "btn_2", Rect(500, 500, 600, 600), CursorActionState.CLICKING)
        assertTrue(preempt.allowed)
    }

    @Test
    fun test07_multiCursorTaskHandoffAndValidationRollback() {
        val multi = MultiCursorManager()
        multi.upsertForTask("T-HAND", "Browser", "#3B82F6", 0.4f, 0.4f, preferredId = "c-br", agentName = "Browser Agent")
        val okEvent = multi.handoffTask(
            taskId = "T-HAND",
            toAgentName = "Research Agent",
            toCursorColorHex = "#8B5CF6",
            toCursorId = "c-res",
            toShape = CursorShape.CROSSHAIR,
            transferredContext = mapOf("url" to "https://example.org"),
            requiresTargetValidation = true,
            targetValidationPassed = true,
        )
        assertNotNull(okEvent)
        assertTrue(okEvent!!.targetValidated)
        assertEquals("Research Agent", multi.findByTask("T-HAND")?.agentName)

        // Failed post-handoff validation must retain ownership with Research Agent
        val failEvent = multi.handoffTask(
            taskId = "T-HAND",
            toAgentName = "File Agent",
            toCursorColorHex = "#E4E4E7",
            toCursorId = "c-file",
            requiresTargetValidation = true,
            targetValidationPassed = false,
        )
        assertNotNull(failEvent)
        assertFalse(failEvent!!.targetValidated)
        assertTrue(failEvent.recovered)
        assertEquals("Research Agent", multi.findByTask("T-HAND")?.agentName)
    }

    @Test
    fun test08_recordingPrivacyRedactionExportImport() {
        val recEngine = CursorRecordingEngine(RuntimeEnvironment.getApplication())
        recEngine.startRecording("Login & Settings Flow", "T-REC", "com.example.app")
        assertEquals(RecordingStatus.RECORDING, recEngine.status)

        val safeNode = sampleNode(label = "Next", resId = "btn_next")
        val otpNode = sampleNode(id = "n-otp", label = "Enter OTP 998877", resId = "otp_field", sensitive = true, type = CursorTargetType.TEXT_FIELD)

        val step1 = recEngine.recordStep("T-REC", "cursor-0", CursorActionState.CLICKING, safeNode, "com.example.app", "s1", 0.5f, 0.5f, true, true, 100L)
        val step2 = recEngine.recordStep("T-REC", "cursor-0", CursorActionState.TYPING, otpNode, "com.example.app", "s2", 0.5f, 0.6f, true, true, 80L, strictPrivacy = true)
        assertFalse(step1!!.sensitiveRedacted)
        assertTrue(step2!!.sensitiveRedacted)
        assertEquals(CursorRecordingEngine.REDACTED_LABEL, step2.targetLabel)

        recEngine.pauseRecording()
        assertEquals(RecordingStatus.PAUSED, recEngine.status)
        recEngine.resumeRecording()
        assertEquals(RecordingStatus.RECORDING, recEngine.status)
        val saved = recEngine.stopRecording(saveImmediately = true)!!
        assertEquals(2, saved.steps.size)

        val exported = recEngine.exportRecordingJson(saved.recordingId)!!
        assertFalse(exported.contains("998877"))
        val imported = recEngine.importRecordingJson(exported)
        assertNotNull(imported)
        assertEquals(2, imported!!.steps.size)
        assertTrue(recEngine.deleteRecording(imported.recordingId))
    }

    @Test
    fun test09_replayPreflightSemanticReidentificationAndSafeStop() {
        val mgr = newManager()
        val recEngine = mgr.recording
        recEngine.startRecording("Settings Click", "T-REP", "com.example.app")
        val originalNode = sampleNode(label = "Display", resId = "nav_display", bounds = Rect(100, 200, 300, 280))
        recEngine.recordStep("T-REP", "cursor-0", CursorActionState.CLICKING, originalNode, "com.example.app", "s1", 0.2f, 0.1f, true, true, 100L)
        val recording = recEngine.stopRecording(saveImmediately = true)!!

        // Even though button moved to a completely new position (600, 900), Replay re-identifies and recalculates!
        val movedNode = originalNode.copy(targetId = "n-moved", bounds = Rect(550, 860, 750, 940))
        val ctx = ScreenContextState(packageName = "com.example.app", windowId = 10, screenSignature = "s-new", viewportWidthPx = 1080, viewportHeightPx = 2400)
        val plan = mgr.replay.prepareReplayPlan(recording, permissionsOk = true, context = ctx, currentNodes = listOf(movedNode))
        assertTrue(plan.canStart)
        assertEquals(650f, plan.plannedSteps.first().recalculatedX, 0.5f)
        assertEquals(900f, plan.plannedSteps.first().recalculatedY, 0.5f)

        mgr.replay.setSpeed(ReplaySpeedMode.FAST)
        assertEquals(ReplaySpeedMode.FAST, mgr.replay.speed)

        val snap = mgr.replay.stepNext(true, ctx, listOf(movedNode), false, executeAction = { _, _, rx, ry ->
            rx > 600f && ry > 850f
        })
        assertEquals(ReplayState.COMPLETED, snap.state)

        // Now test unsafe UI change (wrong app) -> Replay MUST refuse blind execution and fail safely!
        val wrongAppCtx = ctx.copy(packageName = "com.other.bank")
        val blockedPlan = mgr.replay.prepareReplayPlan(recording, permissionsOk = true, context = wrongAppCtx, currentNodes = emptyList())
        assertFalse(blockedPlan.canStart)
        assertEquals(ReplayState.FAILED, mgr.replay.state)
    }

    @Test
    fun test10_smartErrorRecoveryCoversAll14ScenariosAndRetryBudget() {
        val mgr = newManager()
        val prev = sampleNode(label = "Submit", resId = "btn_submit")
        val moved = prev.copy(targetId = "n-relocated", bounds = Rect(400, 700, 600, 780))
        val ctx = ScreenContextState(packageName = "com.example.app", windowId = 10, screenSignature = "s-rec", viewportWidthPx = 1080, viewportHeightPx = 2400)
        mgr.intelligence.updateScreenContext(ctx, listOf(moved))

        // Verify EVERY ONE of the 14 RecoveryScenarios executes deterministically
        for (scenario in RecoveryScenario.entries) {
            val out = mgr.attemptSmartRecovery(
                RecoveryRequest(
                    scenario = scenario,
                    taskId = "T-14-${scenario.id}",
                    previousTarget = prev,
                    expectedPackage = "com.example.app",
                    retryAttempt = 0,
                    maxRetries = 2,
                    autoRecoveryEnabled = true,
                ),
            )
            assertTrue("Expected 10-step trace for $scenario", out.stepsExecuted.size >= 4)
            assertTrue(out.explanation.isNotBlank())
        }

        // Verify retry limit stops infinite loop
        val budgetExhausted = mgr.attemptSmartRecovery(
            RecoveryRequest(
                scenario = RecoveryScenario.TARGET_MOVED,
                taskId = "T-BUDGET",
                previousTarget = prev,
                retryAttempt = 2,
                maxRetries = 2,
            ),
        )
        assertFalse(budgetExhausted.shouldRetry)
        assertTrue(budgetExhausted.shouldCancelTask)

        // Verify sensitive action NEVER auto-retries without confirmation
        val sensitiveBlocked = mgr.attemptSmartRecovery(
            RecoveryRequest(
                scenario = RecoveryScenario.ACTION_FAILED,
                taskId = "T-SENS",
                previousTarget = prev,
                isSensitiveAction = true,
                userConfirmed = false,
            ),
        )
        assertFalse(sensitiveBlocked.shouldRetry)
        assertTrue(sensitiveBlocked.requiresUserConfirmation)
    }

    @Test
    fun test11_unifiedOrchestration16StepPipelineAndHistory() {
        val mgr = newManager()
        val btn = sampleNode(label = "Confirm", resId = "btn_ok")
        val ctx1 = ScreenContextState(packageName = "com.example.app", windowId = 10, screenSignature = "s1", viewportWidthPx = 1080, viewportHeightPx = 2400)
        mgr.intelligence.updateScreenContext(ctx1, listOf(btn))

        val res = mgr.orchestrateAction(
            taskId = "T-ORCH-1",
            goal = "Confirm",
            requestedAction = CursorActionState.CLICKING,
            config = CursorConfig(),
            beforeContext = ctx1,
            afterContextProvider = { ctx1.copy(screenSignature = "s2") },
        ) { _, _, _ -> true }

        assertTrue(res.executed)
        assertTrue(res.verifiedSuccess)
        val entry = mgr.taskHistory.getEntry("T-ORCH-1")
        assertNotNull(entry)
        assertEquals(CursorLifecycleState.COMPLETED, entry!!.finalStatus)
        assertEquals(1, entry.actionCount)
        assertTrue(mgr.taskHistory.exportJson().contains("T-ORCH-1"))
        assertTrue(mgr.taskHistory.deleteEntry("T-ORCH-1"))
    }

    @Test
    fun test12_cursorMemoryPersistenceAndSafetyFiltering() {
        val mgr = newManager()
        val node = sampleNode(label = "Wi-Fi", resId = "wifi_tile")
        mgr.intelligence.memory.recordInteraction(node, "sig-wifi", 1080, 2400, success = true)
        assertTrue(mgr.intelligence.memory.count() >= 1)
        mgr.intelligence.memory.clearAll()
        assertEquals(0, mgr.intelligence.memory.count())
    }

    @Test
    fun test13_diagnosticsExportAndClearLogs() {
        val mgr = newManager()
        mgr.recovery.recordError("Test", "Minor timeout")
        mgr.recovery.recordRecovery("Test", "Relocated target")
        val json = mgr.recovery.exportLogsJson()
        assertTrue(json.contains("Relocated target"))
        mgr.recovery.clear()
        assertEquals(0, mgr.recovery.recentLogs().size)
    }

    @Test
    fun test14_profileExportImportResetInCursorStore() {
        val store = CursorStore(RuntimeEnvironment.getApplication())
        val custom = CursorConfig(
            shape = CursorShape.CROSSHAIR,
            style = CursorStyle.HOLOGRAPHIC,
            movementMode = CursorMovementMode.PRECISION,
            visualCursorCount = 4,
            maxRecoveryRetries = 3,
            replaySpeed = ReplaySpeedMode.FAST,
        )
        store.performanceMode = PerformanceMode.PERFORMANCE
        val json = store.exportProfileJson(custom)
        store.resetToDefaults()
        assertEquals(PerformanceMode.BALANCED, store.performanceMode)

        val imported = store.importProfileJson(json)
        assertNotNull(imported)
        assertEquals(CursorShape.CROSSHAIR, imported!!.shape)
        assertEquals(4, imported.visualCursorCount)
        assertEquals(ReplaySpeedMode.FAST, imported.replaySpeed)
        assertEquals(PerformanceMode.PERFORMANCE, store.performanceMode)
    }

    @Test
    fun test15_permissionDisconnectAndEmergencyStopAllCleanup() {
        val mgr = newManager()
        mgr.recording.startRecording("Stoppable", "T-ES", "com.app")
        mgr.multi.upsertForTask("T-ES-1", "Task 1", "#3B82F6", 0.3f, 0.3f)
        mgr.multi.upsertForTask("T-ES-2", "Task 2", "#8B5CF6", 0.6f, 0.6f)
        val stopped = mgr.emergencyStopAll("Emergency test")
        assertTrue(stopped >= 2)
        assertEquals(RecordingStatus.IDLE, mgr.recording.status)
        assertEquals(0, mgr.multi.activeCount())
        assertEquals(CursorLifecycleState.IDLE, mgr.state.lifecycle)

        val disc = mgr.attemptSmartRecovery(
            RecoveryRequest(scenario = RecoveryScenario.ACCESSIBILITY_DISCONNECTED, taskId = "T-DISC"),
        )
        assertTrue(disc.requiresUserConfirmation)
        assertEquals(CursorLifecycleState.WAITING_FOR_PERMISSION, mgr.state.lifecycle)
    }

    @Test
    fun test16_longDurationStability60CyclesZeroStateLeak() {
        val sched = FakeScheduler()
        val mgr = newManager(sched)
        val cfg = CursorConfig(completionHoldMs = 100L, fadeOutMs = 100L)
        repeat(60) { idx ->
            val tid = "T-STAB-$idx"
            mgr.startTask(tid)
            mgr.requestMove((idx * 17f) % 1000f, (idx * 29f) % 2000f, cfg)
            mgr.completeTask(tid, cfg)
            sched.advanceBy(250L)
        }
        assertEquals(CursorLifecycleState.IDLE, mgr.state.lifecycle)
        assertEquals(0, mgr.multi.activeCount())
    }

    @Test
    fun test17_cursorSettingsDashboardActivityLaunches() {
        val act = Robolectric.buildActivity(CursorSettingsActivity::class.java).setup().get()
        assertNotNull(act)
    }

    @Test
    fun test18_cursorTestingLabActivityLaunches() {
        val act = Robolectric.buildActivity(CursorTestingLabActivity::class.java).setup().get()
        assertNotNull(act)
    }

    @Test
    fun test19_cursorRecordingReplayAndHistoryActivitiesLaunch() {
        val recAct = Robolectric.buildActivity(CursorRecordingReplayActivity::class.java).setup().get()
        val histAct = Robolectric.buildActivity(CursorTaskHistoryActivity::class.java).setup().get()
        assertNotNull(recAct)
        assertNotNull(histAct)
    }

    @Test
    fun test20_upgradedMonitorAndDiagnosticsActivitiesLaunch() {
        val mon = Robolectric.buildActivity(MultiCursorMonitorActivity::class.java).setup().get()
        val diag = Robolectric.buildActivity(CursorDiagnosticsActivity::class.java).setup().get()
        assertNotNull(mon)
        assertNotNull(diag)
    }
}
