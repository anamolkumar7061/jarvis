package com.jarvis.assistant

import android.app.Application
import android.graphics.Rect
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.cursor.CursorActionState
import com.jarvis.assistant.cursor.CursorConfig
import com.jarvis.assistant.cursor.CursorLifecycleState
import com.jarvis.assistant.cursor.CursorManager
import com.jarvis.assistant.cursor.CursorPerformanceController
import com.jarvis.assistant.cursor.DevicePowerSnapshot
import com.jarvis.assistant.cursor.DeviceThermalLevel
import com.jarvis.assistant.cursor.LifecycleScheduler
import com.jarvis.assistant.cursor.PerformanceMode
import com.jarvis.assistant.cursor.intelligence.CursorTargetNode
import com.jarvis.assistant.cursor.intelligence.CursorTargetType
import com.jarvis.assistant.cursor.intelligence.NoOpOcrFallbackProvider
import com.jarvis.assistant.cursor.intelligence.OcrAvailability
import com.jarvis.assistant.cursor.intelligence.OcrFallbackProvider
import com.jarvis.assistant.cursor.intelligence.OcrTargetCandidate
import com.jarvis.assistant.cursor.intelligence.ScreenContextState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CursorSupervisorTest {

    private fun testManager(): CursorManager {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val scheduler = object : LifecycleScheduler {
            override fun postDelayed(delayMs: Long, action: Runnable) = Unit
            override fun cancel(action: Runnable) = Unit
        }
        return CursorManager(scheduler, {}, {}, {}, app)
    }

    @Test
    fun `dry run plans step without mutating lifecycle or dispatching actions`() {
        val mgr = testManager()
        val ctx = ScreenContextState(
            packageName = "com.example.shop",
            windowId = 10,
            screenSignature = "home",
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
        )
        val node = CursorTargetNode(
            targetId = "search_btn",
            snapshotIndex = 0,
            packageName = "com.example.shop",
            windowId = 10,
            targetType = CursorTargetType.BUTTON,
            label = "Search products",
            contentDescription = "Search products",
            hint = "",
            resourceId = "btn_search",
            className = "Button",
            bounds = Rect(100, 200, 400, 300),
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
            isSensitive = false,
        )
        mgr.intelligence.updateScreenContext(ctx, listOf(node))

        val plan = mgr.supervisor.planDryRun("Search products", CursorActionState.CLICKING, ctx)
        assertTrue(plan.dryRunMode)
        assertEquals(1, plan.steps.size)
        assertEquals(CursorLifecycleState.IDLE, mgr.state.lifecycle)
        assertEquals(OcrAvailability.NOT_CONFIGURED, plan.ocrFallbackStatus)
    }

    @Test
    fun `no-op ocr fallback never invents fake targets`() {
        val ocr = NoOpOcrFallbackProvider()
        assertEquals(OcrAvailability.NOT_CONFIGURED, ocr.availability)
        assertTrue(ocr.detectTargets("Submit", 1080, 2400).isEmpty())
    }

    @Test
    fun `custom ocr fallback integrates cleanly during dry run when node tree empty`() {
        val mgr = testManager()
        val ctx = ScreenContextState(packageName = "com.example.canvas", viewportWidthPx = 1080, viewportHeightPx = 2400)
        mgr.intelligence.updateScreenContext(ctx, emptyList())
        val ocr = object : OcrFallbackProvider {
            override val availability = OcrAvailability.AVAILABLE
            override val providerName = "TestOCR"
            override fun detectTargets(query: String, viewportWidth: Int, viewportHeight: Int) =
                listOf(OcrTargetCandidate("Continue", Rect(200, 1200, 600, 1300), 0.91f))
        }
        val sup = com.jarvis.assistant.cursor.CursorSupervisor(mgr, ocrFallback = ocr)
        val plan = sup.planDryRun("Continue", CursorActionState.CLICKING, ctx)
        assertEquals(1, plan.steps.size)
        assertTrue(plan.steps.first().requiresConfirmation)
    }

    @Test
    fun `checkpoints persist and return latest resumable step`() {
        val mgr = testManager()
        mgr.supervisor.clearAllCheckpoints()
        mgr.supervisor.saveCheckpoint(
            taskId = "T-101",
            goal = "Open settings",
            stepIndex = 2,
            packageName = "com.android.settings",
            screenSignature = "sig-2",
            safeToResume = true,
            rollbackHint = "Press Back to return",
        )
        val cp = mgr.supervisor.latestResumableCheckpoint()
        assertNotNull(cp)
        assertEquals("T-101", cp?.taskId)
        assertEquals(2, cp?.stepIndex)

        mgr.supervisor.clearCheckpoint("T-101")
        assertTrue(mgr.supervisor.allCheckpoints().isEmpty())
    }

    @Test
    fun `self healing recovers vanished overlay and accessibility disconnect`() {
        val mgr = testManager()
        mgr.startTask("T-HEAL", "Test Heal")
        mgr.requestMove(400f, 500f, CursorConfig())

        // Overlay vanished while MOVING and could not reattach -> resets safely to IDLE
        val r1 = mgr.supervisor.inspectAndHeal(
            overlayAttached = false,
            accessibilityConnected = true,
            onRequestReattachOverlay = { false },
        )
        assertFalse(r1.healthy)
        assertEquals(CursorLifecycleState.IDLE, mgr.state.lifecycle)
        assertTrue(mgr.supervisor.selfHealCount >= 1)

        // Accessibility disconnected while ACTIVE -> pauses in WAITING_FOR_PERMISSION
        mgr.startTask("T-HEAL-2", "Test A11y")
        mgr.state.transition(CursorLifecycleState.ACTIVE)
        val r2 = mgr.supervisor.inspectAndHeal(overlayAttached = true, accessibilityConnected = false)
        assertFalse(r2.healthy)
        assertEquals(CursorLifecycleState.WAITING_FOR_PERMISSION, mgr.state.lifecycle)
    }

    @Test
    fun `battery and thermal adaptation throttles particles cleanly`() {
        val perf = CursorPerformanceController()
        val normal = DevicePowerSnapshot(batteryPercent = 85, isCharging = false, isPowerSaveMode = false, thermalLevel = DeviceThermalLevel.NONE)
        val hot = DevicePowerSnapshot(batteryPercent = 50, isCharging = false, isPowerSaveMode = false, thermalLevel = DeviceThermalLevel.SEVERE)
        val lowBat = DevicePowerSnapshot(batteryPercent = 15, isCharging = false, isPowerSaveMode = true, thermalLevel = DeviceThermalLevel.MODERATE)

        assertEquals(PerformanceMode.PERFORMANCE, perf.effectiveMode(PerformanceMode.PERFORMANCE, normal))
        assertEquals(PerformanceMode.BATTERY_SAVER, perf.effectiveMode(PerformanceMode.PERFORMANCE, hot))
        assertEquals(PerformanceMode.BALANCED, perf.effectiveMode(PerformanceMode.PERFORMANCE, lowBat.copy(isPowerSaveMode = false)))
        assertEquals(PerformanceMode.BATTERY_SAVER, perf.effectiveMode(PerformanceMode.PERFORMANCE, lowBat))
        assertTrue(hot.shouldDisableParticles)
        assertFalse(normal.shouldThrottleEffects)
    }
}
