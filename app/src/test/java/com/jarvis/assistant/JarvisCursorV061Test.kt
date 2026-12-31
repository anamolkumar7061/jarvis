package com.jarvis.assistant

import android.content.Intent
import com.jarvis.assistant.cursor.CursorActionState
import com.jarvis.assistant.cursor.CursorAnimationEngine
import com.jarvis.assistant.cursor.CursorConfig
import com.jarvis.assistant.cursor.CursorLifecycleState
import com.jarvis.assistant.cursor.CursorManager
import com.jarvis.assistant.cursor.CursorMovementEngine
import com.jarvis.assistant.cursor.CursorMovementMode
import com.jarvis.assistant.cursor.CursorPositionTracker
import com.jarvis.assistant.cursor.CursorSoundEngine
import com.jarvis.assistant.cursor.CursorSoundEvent
import com.jarvis.assistant.cursor.CursorSoundStyle
import com.jarvis.assistant.cursor.CursorSpeedPreset
import com.jarvis.assistant.cursor.CursorStateManager
import com.jarvis.assistant.cursor.CursorTaskDescriptor
import com.jarvis.assistant.cursor.LifecycleScheduler
import com.jarvis.assistant.cursor.MultiCursorManager
import com.jarvis.assistant.ui.CursorDiagnosticsActivity
import com.jarvis.assistant.ui.CursorSoundPreviewActivity
import com.jarvis.assistant.ui.CursorStudioActivity
import com.jarvis.assistant.ui.MultiCursorMonitorActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * 20 targeted unit & Robolectric tests for the v0.6.1 Complete AI Cursor Engine Rebuild.
 * Pure deterministic scheduling (zero Thread.sleep / flaky timers).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JarvisCursorV061Test {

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

    private fun buildManager(): Triple<CursorManager, FakeScheduler, MutableList<String>> {
        val sched = FakeScheduler()
        val events = mutableListOf<String>()
        val mgr = CursorManager(
            scheduler = sched,
            onStartFadeOut = { fade -> events.add("fade:$fade") },
            onRemoveOverlay = { events.add("remove") },
        )
        return Triple(mgr, sched, events)
    }

    @Test fun test01_versionIsBumpedTo061() {
        val info = RuntimeEnvironment.getApplication().packageManager
            .getPackageInfo(RuntimeEnvironment.getApplication().packageName, 0)
        assertEquals("0.6.2", info.versionName)
    }

    @Test fun test02_lifecycleStartToCompleteHoldFadeRemoveIdle() {
        val (mgr, sched, events) = buildManager()
        val cfg = CursorConfig(completionHoldMs = 400L, fadeOutMs = 200L)
        mgr.startTask("t1")
        assertEquals(CursorLifecycleState.ACTIVE, mgr.state.lifecycle)
        mgr.completeTask("t1", cfg)
        assertEquals(CursorLifecycleState.COMPLETED, mgr.state.lifecycle)
        assertTrue(events.isEmpty())

        sched.advanceBy(399L)
        assertEquals(CursorLifecycleState.COMPLETED, mgr.state.lifecycle)
        sched.advanceBy(1L)
        assertEquals(CursorLifecycleState.HIDING, mgr.state.lifecycle)
        assertEquals(listOf("fade:200"), events)

        sched.advanceBy(200L)
        assertEquals(CursorLifecycleState.IDLE, mgr.state.lifecycle)
        assertEquals(listOf("fade:200", "remove"), events)
    }

    @Test fun test03_lifecycleCancelRemovesImmediately() {
        val (mgr, sched, events) = buildManager()
        mgr.startTask("t-cancel")
        mgr.cancelAll("User stopped")
        assertEquals(CursorLifecycleState.IDLE, mgr.state.lifecycle)
        assertEquals(listOf("remove"), events)
        assertTrue(sched.pending.isEmpty())
    }

    @Test fun test04_lifecycleFailTransitionsThroughHoldFadeToIdle() {
        val (mgr, sched, events) = buildManager()
        mgr.startTask("t-fail")
        mgr.failTask("t-fail", "Node disappeared", CursorConfig(completionHoldMs = 150L, fadeOutMs = 100L))
        assertEquals(CursorLifecycleState.FAILED, mgr.state.lifecycle)
        assertEquals("Node disappeared", mgr.recovery.lastError)
        sched.advanceBy(250L)
        assertEquals(CursorLifecycleState.IDLE, mgr.state.lifecycle)
        assertTrue(events.contains("remove"))
    }

    @Test fun test05_recoveryResetsStateAndIncrementsCount() {
        val (mgr, _, _) = buildManager()
        mgr.startTask("t-err")
        mgr.recover("Service interrupt")
        assertEquals(CursorLifecycleState.IDLE, mgr.state.lifecycle)
        assertEquals(1, mgr.recovery.recoveryCount)
    }

    @Test fun test06_waitingForPermissionStateIsReachable() {
        val fsm = CursorStateManager()
        assertTrue(fsm.transition(CursorLifecycleState.WAITING_FOR_PERMISSION))
        assertEquals(CursorLifecycleState.WAITING_FOR_PERMISSION, fsm.lifecycle)
    }

    @Test fun test07_movementClampingAndNormConversion() {
        val mv = CursorMovementEngine()
        assertEquals(8f, mv.clampX(-120f, 1080f), 0.001f)
        assertEquals(1072f, mv.clampX(1500f, 1080f), 0.001f)
        assertEquals(540f, mv.normToPx(0.5f, 1080f), 0.001f)
        assertEquals(0.5f, mv.pxToNorm(540f, 1080f), 0.001f)
        assertEquals(0f, mv.pxToNorm(100f, 0f), 0.001f)
    }

    @Test fun test08_movementDeduplicationRejectsNearDuplicate() {
        val mv = CursorMovementEngine()
        val first = mv.enqueue(200f, 300f, 1080f, 2400f, CursorMovementMode.ADAPTIVE, 180L, CursorActionState.MOVING, "A")
        val dup = mv.enqueue(200.5f, 300.5f, 1080f, 2400f, CursorMovementMode.ADAPTIVE, 180L, CursorActionState.MOVING, "A")
        val diff = mv.enqueue(250f, 350f, 1080f, 2400f, CursorMovementMode.ADAPTIVE, 180L, CursorActionState.MOVING, "B")
        assertNotNull(first)
        assertNull(dup)
        assertNotNull(diff)
        assertEquals(2, mv.queuedCount())
    }

    @Test fun test09_movementCancellationInvalidatesTokens() {
        val mv = CursorMovementEngine()
        val cmd = mv.enqueue(100f, 200f, 1080f, 2400f, CursorMovementMode.FAST_EASE, 120L, CursorActionState.MOVING, "Move")!!
        assertTrue(mv.isTokenActive(cmd.token))
        mv.cancelAll()
        assertFalse(mv.isTokenActive(cmd.token))
        assertEquals(0, mv.queuedCount())
    }

    @Test fun test10_allSevenMovementModesInterpolateEndpointsCleanly() {
        val mv = CursorMovementEngine()
        assertEquals(7, CursorMovementMode.entries.size)
        CursorMovementMode.entries.forEach { mode ->
            val (sx, sy) = mv.interpolate(10f, 20f, 210f, 420f, 0f, mode)
            val (ex, ey) = mv.interpolate(10f, 20f, 210f, 420f, 1f, mode)
            if (mode == CursorMovementMode.INSTANT) {
                assertEquals(210f, sx, 0.01f)
            } else {
                assertEquals(10f, sx, 0.01f)
                assertEquals(20f, sy, 0.01f)
            }
            assertEquals(210f, ex, 0.01f)
            assertEquals(420f, ey, 0.01f)
        }
    }

    @Test fun test11_wordByWordBoundsSingleLineAreMarkedFallback() {
        val words = CursorPositionTracker.estimateWordBounds("Hello Jarvis World", 0f, 0f, 600f, 100f)
        assertEquals(listOf("Hello", "Jarvis", "World"), words.map { it.word })
        assertTrue(words.all { !it.isExact })
        assertTrue(words[0].centerX < words[1].centerX && words[1].centerX < words[2].centerX)
    }

    @Test fun test12_multiLineWordWrappingAdvancesRows() {
        val text = "One Two Three Four Five Six Seven Eight Nine Ten"
        val words = CursorPositionTracker.estimateWordBounds(text, 0f, 0f, 400f, 300f, approxCharsPerLine = 16)
        assertEquals(10, words.size)
        assertTrue("Later words should wrap to lower rows", words.last().top > words.first().top)
    }

    @Test fun test13_sentenceAndParagraphSpanExtraction() {
        val sample = "First sentence. Second one!\nThird paragraph?"
        assertEquals(3, CursorPositionTracker.extractSentenceSpans(sample).size)
        assertEquals(2, CursorPositionTracker.extractParagraphSpans(sample).size)
    }

    @Test fun test14_speedPresetsAndCustomDurationConfig() {
        assertEquals(7, CursorSpeedPreset.entries.size)
        val fast = CursorConfig(speedPreset = CursorSpeedPreset.ULTRA_FAST)
        assertEquals(65L, fast.effectiveMoveDurationMs())
        val custom = CursorConfig(speedPreset = CursorSpeedPreset.CUSTOM, moveDurationMs = 310L, wordNavDurationMs = 240L)
        assertEquals(310L, custom.effectiveMoveDurationMs())
        assertEquals(240L, custom.effectiveWordNavMs())
        val restored = CursorConfig.fromJson(custom.toJson())
        assertEquals(CursorSpeedPreset.CUSTOM, restored.speedPreset)
        assertEquals(310L, restored.moveDurationMs)
    }

    @Test fun test15_allTwentySoundEventsAcrossThreeStylesSynthesizePcm() {
        assertEquals(20, CursorSoundEvent.entries.size)
        assertEquals(3, CursorSoundStyle.entries.size)
        CursorSoundStyle.entries.forEach { style ->
            CursorSoundEvent.entries.forEach { ev ->
                val pcm = CursorSoundEngine.synthesizePcm(ev, 22050, 0.7f, style)
                assertTrue("Empty PCM for $style/$ev", pcm.isNotEmpty())
                assertTrue("Silent PCM for $style/$ev", pcm.any { it.toInt() != 0 })
            }
        }
    }

    @Test fun test16_soundMuteToggleSilencesVolumeWithoutDisablingMaster() {
        val cfg = CursorConfig(masterEnabled = true, soundsEnabled = true, soundMuted = true, soundMasterVolume = 0.8f)
        CursorSoundEvent.entries.forEach { ev ->
            assertEquals(0f, cfg.volumeFor(ev), 0.0001f)
        }
    }

    @Test fun test17_multiCursorUniqueIdsAndIndependentCompletion() {
        val multi = MultiCursorManager()
        val c1 = multi.upsertForTask("T1", "Task 1", "#3B82F6", 0.2f, 0.3f, preferredId = "dup-id")
        val c2 = multi.upsertForTask("T2", "Task 2", "#8B5CF6", 0.8f, 0.7f, preferredId = "dup-id")
        assertTrue("Cursor IDs must stay unique", c1.cursorId != c2.cursorId)
        assertEquals(2, multi.activeCount())

        multi.completeTask("T1")
        assertEquals(1, multi.activeCount())
        assertEquals(CursorLifecycleState.ACTIVE, multi.get(c2.cursorId)?.lifecycle)
    }

    @Test fun test18_animationEngineFadesOutAndSettlesWithoutLoops() {
        val anim = CursorAnimationEngine()
        anim.onSpawn()
        assertEquals(1f, anim.alpha, 0.01f)
        anim.startFadeOut(200L)
        repeat(10) { anim.step(25L) }
        assertTrue(anim.isFadeComplete())
        assertFalse(anim.needsFrame())
    }

    @Test fun test19_managerSelfCheckAndConfigRoundTrip() {
        val (mgr, _, _) = buildManager()
        val cfg = CursorConfig(
            movementMode = CursorMovementMode.SMOOTH_BEZIER,
            soundStyle = CursorSoundStyle.MECHANICAL,
            completionHoldMs = 450L,
            fadeOutMs = 220L,
            showRipple = false,
            diagnosticMode = true,
        )
        val restored = CursorConfig.fromJson(cfg.toJson())
        assertEquals(CursorMovementMode.SMOOTH_BEZIER, restored.movementMode)
        assertEquals(CursorSoundStyle.MECHANICAL, restored.soundStyle)
        assertEquals(450L, restored.completionHoldMs)
        assertFalse(restored.showRipple)
        assertTrue(restored.diagnosticMode)

        val check = mgr.runSelfCheck(restored)
        assertTrue(check.contains("Bounds: OK"))
        assertTrue(check.contains("Easing: OK"))
        assertTrue(check.contains("WordNav: OK"))
        assertTrue(check.contains("Audio(20): OK"))
    }

    @Test fun test20_robolectricSmokeLaunchAllFourCursorActivities() {
        listOf(
            CursorStudioActivity::class.java,
            MultiCursorMonitorActivity::class.java,
            CursorSoundPreviewActivity::class.java,
            CursorDiagnosticsActivity::class.java,
        ).forEach { cls ->
            val ctrl = Robolectric.buildActivity(cls, Intent(RuntimeEnvironment.getApplication(), cls)).setup()
            assertNotNull(ctrl.get())
            ctrl.pause().stop().destroy()
        }
    }
}
