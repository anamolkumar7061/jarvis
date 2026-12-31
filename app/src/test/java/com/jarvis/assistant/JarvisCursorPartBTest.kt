package com.jarvis.assistant

import android.graphics.Bitmap
import android.graphics.Canvas
import com.jarvis.assistant.cursor.CursorActionState
import com.jarvis.assistant.cursor.CursorConfig
import com.jarvis.assistant.cursor.CursorLifecycleState
import com.jarvis.assistant.cursor.CursorManager
import com.jarvis.assistant.cursor.CursorMovementMode
import com.jarvis.assistant.cursor.CursorMovementProfile
import com.jarvis.assistant.cursor.CursorMovementProfileType
import com.jarvis.assistant.cursor.CursorOverlayView
import com.jarvis.assistant.cursor.CursorPathStyle
import com.jarvis.assistant.cursor.CursorPathfinder
import com.jarvis.assistant.cursor.CursorShape
import com.jarvis.assistant.cursor.CursorSizePreset
import com.jarvis.assistant.cursor.CursorSoundCategory
import com.jarvis.assistant.cursor.CursorSoundEngine
import com.jarvis.assistant.cursor.CursorSoundEvent
import com.jarvis.assistant.cursor.CursorSoundProfile
import com.jarvis.assistant.cursor.CursorSoundStyle
import com.jarvis.assistant.cursor.CursorSpeedPreset
import com.jarvis.assistant.cursor.CursorStore
import com.jarvis.assistant.cursor.CursorStyle
import com.jarvis.assistant.cursor.CursorTaskDescriptor
import com.jarvis.assistant.cursor.LifecycleScheduler
import com.jarvis.assistant.cursor.MultiCursorManager
import com.jarvis.assistant.cursor.TextNavMode
import com.jarvis.assistant.cursor.intelligence.CursorMovementCommandContract
import com.jarvis.assistant.cursor.intelligence.DetectionMethod
import com.jarvis.assistant.cursor.intelligence.MovementPriority
import com.jarvis.assistant.cursor.intelligence.WordNavigationEngine
import com.jarvis.assistant.ui.CursorDiagnosticsActivity
import com.jarvis.assistant.ui.CursorSoundPreviewActivity
import com.jarvis.assistant.ui.CursorStudioActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.math.hypot

/**
 * 20 comprehensive unit & Robolectric verification scenarios for JARVIS Cursor Engine PART B:
 * Lifecycle, Smart Pathfinding, 7 Movement Profiles, 8 Path Styles, Interaction Animations,
 * 5-Mode Word Navigation, Appearance Studio, Sound Studio (Slots/Categories/Epoch),
 * Boundary Safety, Stability, and Part C Multi-Cursor Identity Readiness.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JarvisCursorPartBTest {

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
            onStopAudio = { events.add("stop_audio") },
        )
        return Triple(mgr, sched, events)
    }

    @Test fun test01_completeLifecycleWithVerifyingHoldFadeRemoveIdle() {
        val (mgr, sched, events) = buildManager()
        val cfg = CursorConfig(completionHoldMs = 400L, fadeOutMs = 200L)
        mgr.startTask("partb-t1")
        assertEquals(CursorLifecycleState.ACTIVE, mgr.state.lifecycle)

        mgr.requestMove(540f, 920f, cfg, CursorActionState.CLICKING, "Open Wi-Fi")
        assertEquals(CursorLifecycleState.MOVING, mgr.state.lifecycle)

        mgr.markVerifying("Checking Settings…")
        assertEquals(CursorLifecycleState.VERIFYING, mgr.state.lifecycle)

        mgr.completeTask("partb-t1", cfg)
        assertEquals(CursorLifecycleState.COMPLETED, mgr.state.lifecycle)
        assertTrue(events.contains("stop_audio"))

        sched.advanceBy(400L)
        assertEquals(CursorLifecycleState.HIDING, mgr.state.lifecycle)
        assertTrue(events.contains("fade:200"))

        sched.advanceBy(200L)
        assertEquals(CursorLifecycleState.IDLE, mgr.state.lifecycle)
        assertTrue(events.contains("remove"))
        assertEquals(0, mgr.movement.queuedCount())
    }

    @Test fun test02_smartPathfindingBezierCurveAndExactEndpoints() {
        val path = CursorPathfinder.plan(
            startX = 120f,
            startY = 200f,
            rawTargetX = 880f,
            rawTargetY = 1600f,
            viewportW = 1080f,
            viewportH = 2400f,
            pathStyle = CursorPathStyle.NATURAL_HUMAN,
        )
        val start = CursorPathfinder.evaluate(path, 0f, 1080f, 2400f)
        val mid = CursorPathfinder.evaluate(path, 0.5f, 1080f, 2400f)
        val end = CursorPathfinder.evaluate(path, 1f, 1080f, 2400f)

        assertEquals(120f, start.first, 0.5f)
        assertEquals(200f, start.second, 0.5f)
        assertEquals(880f, end.first, 0.5f)
        assertEquals(1600f, end.second, 0.5f)
        // Curved path midpoint differs slightly from pure straight chord line
        val lineMidX = (120f + 880f) * 0.5f
        val lineMidY = (200f + 1600f) * 0.5f
        assertTrue(hypot(mid.first - lineMidX, mid.second - lineMidY) > 1f)
    }

    @Test fun test03_sevenMovementProfilesAndCustomSaveApplyDelete() {
        assertEquals(7, CursorMovementProfile.BUILT_INS.size)
        val store = CursorStore(RuntimeEnvironment.getApplication())
        assertTrue(store.movementProfiles().size >= 7)

        val custom = CursorMovementProfile(
            name = "Turbo Studio",
            type = CursorMovementProfileType.CUSTOM,
            pathStyle = CursorPathStyle.VERY_FAST,
            speedPreset = CursorSpeedPreset.ULTRA_FAST,
            moveSpeedMultiplier = 2.0f,
            soundEnabled = false,
        )
        store.saveMovementProfile(custom)
        assertTrue(store.movementProfiles().any { it.name == "Turbo Studio" })

        val applied = store.applyMovementProfile(custom)
        assertEquals("Turbo Studio", applied.activeMovementProfileName)
        assertEquals(CursorPathStyle.VERY_FAST, applied.pathStyle)
        assertFalse(applied.soundsEnabled)

        assertFalse(store.deleteMovementProfile("Professional"))
        assertTrue(store.deleteMovementProfile("Turbo Studio"))
        assertFalse(store.movementProfiles().any { it.name == "Turbo Studio" })
    }

    @Test fun test04_precisionDampingAndAllEightPathStyles() {
        assertEquals(8, CursorPathStyle.entries.size)
        val widePath = CursorPathfinder.plan(
            startX = 100f,
            startY = 200f,
            rawTargetX = 900f,
            rawTargetY = 1200f,
            viewportW = 1080f,
            viewportH = 2400f,
            pathStyle = CursorPathStyle.NATURAL_HUMAN,
            targetWidthPx = 400f,
            targetHeightPx = 220f,
            hasDialogOrPopup = false,
        )
        val smallDialogPath = CursorPathfinder.plan(
            startX = 100f,
            startY = 200f,
            rawTargetX = 900f,
            rawTargetY = 1200f,
            viewportW = 1080f,
            viewportH = 2400f,
            pathStyle = CursorPathStyle.PRECISION,
            targetWidthPx = 32f,
            targetHeightPx = 32f,
            hasDialogOrPopup = true,
        )
        assertEquals(CursorPathStyle.PRECISION, smallDialogPath.pathStyle)
        assertTrue(smallDialogPath.deceleration > widePath.deceleration)

        CursorPathStyle.entries.forEach { style ->
            val p = CursorPathfinder.plan(40f, 80f, 820f, 1500f, 1080f, 2400f, pathStyle = style)
            val end = CursorPathfinder.evaluate(p, 1f, 1080f, 2400f)
            assertEquals("Arrival X failed for $style", 820f, end.first, 1f)
            assertEquals("Arrival Y failed for $style", 1500f, end.second, 1f)
        }
    }

    @Test fun test05_wordByWordNavigationAllFiveModesAndConfigurableSpeeds() {
        assertEquals(5, TextNavMode.entries.size)
        val engine = WordNavigationEngine()
        val text = "Hello Jarvis! How are you today?"

        val chars = engine.computeSpans(text, 20f, 40f, 800f, 200f, TextNavMode.CHARACTER)
        val words = engine.computeSpans(text, 20f, 40f, 800f, 200f, TextNavMode.WORD)
        val sents = engine.computeSpans(text, 20f, 40f, 800f, 200f, TextNavMode.SENTENCE)
        val paras = engine.computeSpans(text, 20f, 40f, 800f, 200f, TextNavMode.PARAGRAPH)
        val direct = engine.computeSpans(text, 20f, 40f, 800f, 200f, TextNavMode.DIRECT)

        assertTrue(chars.size > words.size)
        assertEquals(6, words.size)
        assertEquals(2, sents.size)
        assertEquals(1, paras.size)
        assertEquals(1, direct.size)

        val customCfg = CursorConfig(
            textModeSpeedsMs = mapOf(
                TextNavMode.CHARACTER.id to 50L,
                TextNavMode.WORD.id to 140L,
                TextNavMode.SENTENCE.id to 280L,
                TextNavMode.PARAGRAPH.id to 400L,
                TextNavMode.DIRECT.id to 30L,
            ),
        )
        assertEquals(50L, customCfg.effectiveWordNavMs(TextNavMode.CHARACTER))
        assertEquals(140L, customCfg.effectiveWordNavMs(TextNavMode.WORD))
        assertEquals(30L, customCfg.effectiveWordNavMs(TextNavMode.DIRECT))
    }

    @Test fun test06_textSelectionBoundsAndHonestFallbackFlag() {
        val engine = WordNavigationEngine()
        val spans = engine.computeSpans("Select This Phrase", 10f, 20f, 600f, 120f, TextNavMode.WORD)
        val sel = engine.placeCursorAtWord(node = null, spans = spans, index = 1, selectSpan = true)
        assertTrue(sel.success)
        assertEquals("This", sel.activeSpan?.word)
        assertFalse(sel.isExact)
        assertTrue(sel.selectionEnd > sel.selectionStart)
    }

    @Test fun test07_singleClickAndStrictErrorSuppression() {
        val app = RuntimeEnvironment.getApplication()
        val view = CursorOverlayView(app)
        view.layout(0, 0, 1080, 2400)
        view.triggerClick(360f, 640f, doubleClick = false, label = "Tap Send")
        assertEquals(CursorActionState.CLICKING, view.actionState)

        // Switching to ERROR state renders cleanly without claiming CLICKING
        view.setState(CursorActionState.ERROR, "Failed action")
        assertEquals(CursorActionState.ERROR, view.actionState)
        val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        view.layout(0, 0, 200, 200)
        view.draw(Canvas(bmp))
    }

    @Test fun test08_doubleClickDualRingRendersCleanly() {
        val app = RuntimeEnvironment.getApplication()
        val view = CursorOverlayView(app)
        view.layout(0, 0, 1080, 2400)
        view.triggerClick(500f, 900f, doubleClick = true, label = "Double Tap")
        assertEquals(CursorActionState.DOUBLE_CLICKING, view.actionState)
        val bmp = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
        view.layout(0, 0, 240, 240)
        view.draw(Canvas(bmp))
    }

    @Test fun test09_dragLongPressScrollTypingAnimations() {
        val app = RuntimeEnvironment.getApplication()
        val view = CursorOverlayView(app)
        view.layout(0, 0, 400, 400)
        val canvas = Canvas(Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888))

        view.setDragAnchor(80f, 80f)
        view.moveTo(220f, 220f, CursorActionState.DRAGGING, "Dragging")
        assertEquals(CursorActionState.DRAGGING, view.actionState)
        view.draw(canvas)

        view.releaseDrag(220f, 220f)
        assertEquals(CursorActionState.COMPLETED, view.actionState)

        view.triggerLongPress(180f, 180f, "Hold")
        assertEquals(CursorActionState.LONG_PRESSING, view.actionState)
        view.draw(canvas)

        view.triggerScroll(200f, 200f, "up", "Scroll Up")
        assertEquals(CursorActionState.SCROLLING, view.actionState)
        view.draw(canvas)

        view.triggerTyping(160f, 260f, "Typing…")
        assertEquals(CursorActionState.TYPING, view.actionState)
        view.draw(canvas)
    }

    @Test fun test10_soundPriorityAndDistinctSlotVariantPcmWaveforms() {
        assertTrue(CursorSoundEvent.TASK_COMPLETE.priority > CursorSoundEvent.MOVE.priority)
        assertTrue(CursorSoundEvent.CLICK.priority > CursorSoundEvent.SCROLL.priority)
        assertEquals(3, CursorSoundEvent.ASSIGNMENT_VARIANTS.size)

        val pcm0 = CursorSoundEngine.synthesizePcm(CursorSoundEvent.CLICK, 22050, 0.7f, CursorSoundStyle.DIGITAL, variantIndex = 0)
        val pcm1 = CursorSoundEngine.synthesizePcm(CursorSoundEvent.CLICK, 22050, 0.7f, CursorSoundStyle.DIGITAL, variantIndex = 1)
        val pcm2 = CursorSoundEngine.synthesizePcm(CursorSoundEvent.CLICK, 22050, 0.7f, CursorSoundStyle.DIGITAL, variantIndex = 2)
        assertTrue(pcm0.isNotEmpty() && pcm1.isNotEmpty() && pcm2.isNotEmpty())
        assertFalse(pcm0.contentEquals(pcm1))
        assertFalse(pcm1.contentEquals(pcm2))
    }

    @Test fun test11_appearancePresetsSoundCategoriesAndConfigJsonRoundTrip() {
        assertEquals(6, CursorShape.entries.size)
        assertEquals(5, CursorSizePreset.entries.size)
        assertEquals(4, CursorSoundCategory.entries.size)
        assertEquals(5, CursorSoundProfile.BUILT_INS.size)

        val original = CursorConfig(
            shape = CursorShape.RING,
            style = CursorStyle.CIRCULAR,
            sizePreset = CursorSizePreset.LARGE,
            sizeScale = 1.35f,
            pathStyle = CursorPathStyle.PRECISION,
            activeMovementProfileName = "Precision",
            soundCategory = CursorSoundCategory.MECHANICAL,
            soundStyle = CursorSoundStyle.MECHANICAL,
            showClickPulse = false,
            showFadeTransition = true,
            effectIntensity = 1.25f,
            soundAssignments = CursorSoundEvent.entries.associate { it.id to "02 (Crisp)" },
        )
        val decoded = CursorConfig.fromJson(original.toJson())
        assertEquals(CursorShape.RING, decoded.shape)
        assertEquals(CursorSizePreset.LARGE, decoded.sizePreset)
        assertEquals(CursorPathStyle.PRECISION, decoded.pathStyle)
        assertEquals("Precision", decoded.activeMovementProfileName)
        assertEquals(CursorSoundCategory.MECHANICAL, decoded.soundCategory)
        assertEquals("02 (Crisp)", decoded.soundAssignments[CursorSoundEvent.CLICK.id])
        assertEquals(1, decoded.assignmentVariantIndex(CursorSoundEvent.CLICK))
    }

    @Test fun test12_muteBlocksPlaybackVolumeAndSoundStudioLaunches() {
        val muted = CursorConfig(soundMuted = true, soundMasterVolume = 0.9f)
        assertEquals(0f, muted.volumeFor(CursorSoundEvent.CLICK), 0.0001f)
        val disabled = CursorConfig(soundsEnabled = false, soundMasterVolume = 0.9f)
        assertEquals(0f, disabled.volumeFor(CursorSoundEvent.CLICK), 0.0001f)

        val controller = Robolectric.buildActivity(CursorSoundPreviewActivity::class.java).setup()
        assertNotNull(controller.get())
        controller.pause().stop().destroy()
    }

    @Test fun test13_taskCompletionHoldAndFadeStopsAudioAndDetaches() {
        val (mgr, sched, events) = buildManager()
        val cfg = CursorConfig(completionHoldMs = 350L, fadeOutMs = 180L)
        mgr.startTask("done-1")
        mgr.completeTask("done-1", cfg)
        assertEquals("stop_audio", events.first())
        sched.advanceBy(350L)
        assertEquals(CursorLifecycleState.HIDING, mgr.state.lifecycle)
        sched.advanceBy(180L)
        assertEquals(CursorLifecycleState.IDLE, mgr.state.lifecycle)
        assertTrue(events.last() == "remove")
    }

    @Test fun test14_cancellationHidesAndStopsQueuedMovesImmediately() {
        val (mgr, sched, events) = buildManager()
        val cfg = CursorConfig()
        mgr.startTask("cancel-1")
        mgr.requestMove(400f, 900f, cfg)
        mgr.cancelAll("User pressed stop")
        assertEquals(CursorLifecycleState.IDLE, mgr.state.lifecycle)
        assertEquals(0, mgr.movement.queuedCount())
        assertTrue(events.contains("stop_audio"))
        assertTrue(events.contains("remove"))
        assertTrue(sched.pending.isEmpty())
    }

    @Test fun test15_errorAndPauseStatesTransitionCleanly() {
        val (mgr, sched, events) = buildManager()
        mgr.startTask("err-1")
        mgr.lifecycle.onPaused()
        assertEquals(CursorLifecycleState.PAUSED, mgr.state.lifecycle)
        assertTrue(events.contains("stop_audio"))

        mgr.failTask("err-1", "Node missing", CursorConfig(completionHoldMs = 300L, fadeOutMs = 150L))
        assertEquals(CursorLifecycleState.FAILED, mgr.state.lifecycle)
        sched.advanceBy(450L)
        assertEquals(CursorLifecycleState.IDLE, mgr.state.lifecycle)
        assertTrue(events.contains("remove"))
    }

    @Test fun test16_animationResetClearsAllEffectsImmediately() {
        val view = CursorOverlayView(RuntimeEnvironment.getApplication())
        view.layout(0, 0, 1080, 2400)
        view.triggerClick(300f, 400f, doubleClick = true, label = "Tap")
        view.triggerLongPress(300f, 400f, "Hold")
        view.resetEffects()
        assertEquals(CursorActionState.IDLE, view.actionState)
        assertEquals("", view.actionLabel)
        assertEquals(0, view.activeTaskCursorCount())
    }

    @Test fun test17_audioEpochInvalidationCancelsTransientSoundsWithoutError() {
        val engine = CursorSoundEngine(RuntimeEnvironment.getApplication())
        val cfg = CursorConfig(soundsEnabled = true, soundMuted = false)
        engine.play(CursorSoundEvent.MOVE, cfg)
        engine.cancelTransientSounds()
        engine.stopAll()
        assertEquals("", engine.lastError)
        engine.release()
    }

    @Test fun test18_screenBoundaryClampingAcrossOutOfBoundsTargets() {
        val path = CursorPathfinder.plan(
            startX = -500f,
            startY = -200f,
            rawTargetX = 5000f,
            rawTargetY = 8000f,
            viewportW = 1080f,
            viewportH = 2400f,
            pathStyle = CursorPathStyle.NATURAL_HUMAN,
        )
        listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEach { p ->
            val (x, y) = CursorPathfinder.evaluate(path, p, 1080f, 2400f)
            assertTrue("X out of bounds: $x", x in 0f..1080f)
            assertTrue("Y out of bounds: $y", y in 0f..2400f)
        }
    }

    @Test fun test19_longDurationStability100CyclesZeroOrphans() {
        val (mgr, sched, _) = buildManager()
        val cfg = CursorConfig(completionHoldMs = 300L, fadeOutMs = 150L)
        repeat(100) { idx ->
            val id = "cycle-$idx"
            mgr.startTask(id)
            val cmd = mgr.executeContract(
                CursorMovementCommandContract(
                    cursorId = "cursor-0",
                    taskId = id,
                    targetX = 100f + (idx * 7) % 800,
                    targetY = 200f + (idx * 13) % 1600,
                    actionState = CursorActionState.CLICKING,
                    label = "Step $idx",
                    movementMode = CursorMovementMode.ADAPTIVE,
                    priority = MovementPriority.NORMAL,
                    sourceMethod = DetectionMethod.ACCESSIBILITY_TREE,
                    confidence = 0.92f,
                ),
                cfg,
            )
            assertNotNull(cmd)
            when (idx % 4) {
                0 -> {
                    mgr.completeTask(id, cfg)
                    sched.advanceBy(450L)
                }
                1 -> mgr.cancelAll("Cancel $idx")
                2 -> {
                    mgr.failTask(id, "Fail $idx", cfg)
                    sched.advanceBy(450L)
                }
                else -> mgr.recover("Recover $idx")
            }
            assertEquals(CursorLifecycleState.IDLE, mgr.state.lifecycle)
            assertEquals(0, mgr.movement.queuedCount())
            assertEquals(0, mgr.multi.activeCount())
        }
        val check = mgr.runSelfCheck(cfg)
        assertTrue(check.contains("Bounds: OK"))
        assertTrue(check.contains("Path: OK"))
        assertTrue(check.contains("Audio(20): OK"))
    }

    @Test fun test20_partCMultiCursorIdentityAndActivitiesSmokeTest() {
        val multi = MultiCursorManager()
        val descs = listOf(
            CursorTaskDescriptor(
                cursorId = "cursor-0",
                colorHex = "#E4E4E7",
                label = "Primary",
                taskId = "t1",
                status = CursorActionState.CLICKING,
                style = CursorStyle.FUTURISTIC_AI,
                sizeScale = 1.0f,
                soundProfileName = "Minimal Digital",
                movementProfileName = "Professional",
                visible = true,
                isPrimary = true,
            ),
            CursorTaskDescriptor(
                cursorId = "cursor-1",
                colorHex = "#3B82F6",
                label = "Worker",
                taskId = "t2",
                status = CursorActionState.PROCESSING,
                style = CursorStyle.MINIMAL,
                sizeScale = 0.82f,
                soundProfileName = "Silent Focus",
                movementProfileName = "Silent",
                visible = true,
            ),
        )
        val managed = multi.syncDescriptors(descs, maxCursors = 3)
        assertEquals(2, managed.size)
        assertNotEquals(managed[0].style, managed[1].style)
        assertEquals(0.82f, managed[1].sizeScale, 0.01f)
        assertEquals("Silent Focus", managed[1].soundProfileName)
        assertEquals("Silent", managed[1].movementProfileName)

        val studio = Robolectric.buildActivity(CursorStudioActivity::class.java).setup()
        assertNotNull(studio.get())
        studio.pause().stop().destroy()

        val diag = Robolectric.buildActivity(CursorDiagnosticsActivity::class.java).setup()
        assertNotNull(diag.get())
        diag.pause().stop().destroy()
    }
}
