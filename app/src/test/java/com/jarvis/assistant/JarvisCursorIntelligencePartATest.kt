package com.jarvis.assistant

import android.content.Intent
import android.graphics.Rect
import android.view.Surface
import com.jarvis.assistant.cursor.CursorActionState
import com.jarvis.assistant.cursor.CursorMovementMode
import com.jarvis.assistant.cursor.TextNavMode
import com.jarvis.assistant.cursor.intelligence.ContextChangeType
import com.jarvis.assistant.cursor.intelligence.CursorDecisionAction
import com.jarvis.assistant.cursor.intelligence.CursorIntelligenceManager
import com.jarvis.assistant.cursor.intelligence.CursorMemoryManager
import com.jarvis.assistant.cursor.intelligence.CursorTargetNode
import com.jarvis.assistant.cursor.intelligence.CursorTargetType
import com.jarvis.assistant.cursor.intelligence.DetectionMethod
import com.jarvis.assistant.cursor.intelligence.ScreenContextState
import com.jarvis.assistant.cursor.intelligence.SmartTargetDetectionEngine
import com.jarvis.assistant.ui.CursorDiagnosticsActivity
import com.jarvis.assistant.ui.CursorMemoryActivity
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
 * Comprehensive verification suite for Cursor Engine PART A:
 * 1. Smart 14-type Target Detection + privacy exclusions
 * 2. Multi-step Target Prediction + transition gating
 * 3. Context Awareness + stale coordinate invalidation
 * 4. Position Tracking (resize projection, scroll delta, IME occlusion)
 * 5. Word-by-word Text Intelligence (char/word/sentence/paragraph + honest fallback reporting)
 * 6. 6-point Pre-Action Validation & 4-point Post-Action Verification (dispatch != success)
 * 7. Re-identification, Decision confirmation, Privacy-filtered Memory & Part B/C contracts
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JarvisCursorIntelligencePartATest {

    private fun sampleContext(
        pkg: String = "com.android.settings",
        winId: Int = 10,
        sig: String = "settings-home",
        hash: Int = 1001,
        scrollSig: String = "",
        dialog: Boolean = false,
        ime: Boolean = false,
        rot: Int = Surface.ROTATION_0,
        w: Int = 1080,
        h: Int = 2400,
    ) = ScreenContextState(
        packageName = pkg,
        windowId = winId,
        windowCount = 1,
        screenSignature = sig,
        layoutHash = hash,
        scrollSignature = scrollSig,
        hasDialogOrPopup = dialog,
        isKeyboardVisible = ime,
        imeBottomPx = if (ime) 760 else 0,
        rotation = rot,
        viewportWidthPx = w,
        viewportHeightPx = h,
        density = 2.5f,
        targetCount = 2,
    )

    private fun sampleTarget(
        id: String = "n1",
        pkg: String = "com.android.settings",
        winId: Int = 10,
        type: CursorTargetType = CursorTargetType.BUTTON,
        label: String = "Display",
        resId: String = "display_item",
        bounds: Rect = Rect(80, 400, 960, 520),
        visible: Boolean = true,
        enabled: Boolean = true,
        clickable: Boolean = true,
        editable: Boolean = false,
        scrollable: Boolean = false,
        sensitive: Boolean = false,
    ) = CursorTargetNode(
        targetId = id,
        snapshotIndex = 1,
        packageName = pkg,
        windowId = winId,
        targetType = type,
        label = label,
        contentDescription = "",
        hint = "",
        resourceId = resId,
        className = "Button",
        bounds = bounds,
        isVisible = visible,
        isEnabled = enabled,
        isClickable = clickable,
        isLongClickable = false,
        isEditable = editable,
        isScrollable = scrollable,
        isCheckable = false,
        isChecked = false,
        isFocused = false,
        isSelected = false,
        isSensitive = sensitive,
    )

    @Test
    fun `target classification supports all 14 UI categories accurately`() {
        assertEquals(CursorTargetType.BUTTON, SmartTargetDetectionEngine.classify("android.widget.Button", text = "Save"))
        assertEquals(CursorTargetType.TEXT_FIELD, SmartTargetDetectionEngine.classify("android.widget.EditText", isEditable = true))
        assertEquals(CursorTargetType.SEARCH_BOX, SmartTargetDetectionEngine.classify("android.widget.EditText", hint = "Search apps", isEditable = true))
        assertEquals(CursorTargetType.TEXT_LABEL, SmartTargetDetectionEngine.classify("android.widget.TextView", text = "Welcome"))
        assertEquals(CursorTargetType.LINK, SmartTargetDetectionEngine.classify("android.widget.TextView", text = "https://example.com"))
        assertEquals(CursorTargetType.MENU, SmartTargetDetectionEngine.classify("androidx.appcompat.view.menu.MenuItemView", text = "More"))
        assertEquals(CursorTargetType.LIST, SmartTargetDetectionEngine.classify("androidx.recyclerview.widget.RecyclerView", isScrollable = true))
        assertEquals(CursorTargetType.CARD, SmartTargetDetectionEngine.classify("androidx.cardview.widget.CardView"))
        assertEquals(CursorTargetType.SCROLLABLE_AREA, SmartTargetDetectionEngine.classify("android.widget.ScrollView", isScrollable = true))
        assertEquals(CursorTargetType.CHECKBOX, SmartTargetDetectionEngine.classify("android.widget.CheckBox", isCheckable = true))
        assertEquals(CursorTargetType.TOGGLE_SWITCH, SmartTargetDetectionEngine.classify("android.widget.Switch", isCheckable = true))
        assertEquals(CursorTargetType.ICON, SmartTargetDetectionEngine.classify("android.widget.ImageButton", contentDesc = "Back", isClickable = true))
        assertEquals(CursorTargetType.TAB, SmartTargetDetectionEngine.classify("com.google.android.material.tabs.TabLayout\$TabView", isSelected = true))
        assertEquals(CursorTargetType.POPUP_OR_DIALOG, SmartTargetDetectionEngine.classify("androidx.appcompat.app.AlertDialog"))
    }

    @Test
    fun `multiStepPredictionFollowsSettingsThenDisplaySequence`() {
        val mgr = CursorIntelligenceManager()
        val task = mgr.beginTask("t-settings", "Open Settings and then open Display settings")
        assertEquals(2, task.steps.size)
        assertEquals("Settings", task.steps[0].targetQuery)
        assertEquals("Display", task.steps[1].targetQuery)

        // Screen 1: Launcher showing Settings icon
        val settingsTarget = sampleTarget(id = "s1", pkg = "com.launcher", label = "Settings", resId = "icon_settings")
        val ctx1 = sampleContext(pkg = "com.launcher", sig = "launcher", hash = 11)
        mgr.updateScreenContext(ctx1, listOf(settingsTarget))

        val (step1Pred, step1Dec) = mgr.predictAndDecideNextTarget("Settings")
        assertEquals("s1", step1Pred.target?.targetId)
        assertEquals(CursorDecisionAction.AUTO_EXECUTE, step1Dec.action)

        // Pending transition gate pauses next detection until screen updates
        mgr.taskContext.markPendingScreenTransition()
        val (waitPred, waitDec) = mgr.predictAndDecideNextTarget("Display")
        assertNull(waitPred.target)
        assertTrue(waitPred.requiresAdditionalDetection)
        assertEquals(CursorDecisionAction.RE_DETECT, waitDec.action)

        // Screen 2 arrives cleanly
        val displayTarget = sampleTarget(id = "d1", pkg = "com.android.settings", label = "Display", resId = "dashboard_display")
        val ctx2 = sampleContext(pkg = "com.android.settings", sig = "settings-main", hash = 22)
        val report = mgr.updateScreenContext(ctx2, listOf(displayTarget))
        assertTrue(report.changes.contains(ContextChangeType.APP_CHANGED))

        // Verify step 1 completion -> step 2 becomes active
        val verify = mgr.verifyAfterAction(ctx1, ctx2, settingsTarget, systemAccepted = true, decision = step1Dec)
        assertTrue(verify.verifiedSuccess)
        assertEquals(1, mgr.taskContext.activeTask?.currentStepIndex)

        val (step2Pred, step2Dec) = mgr.predictAndDecideNextTarget("Display")
        assertEquals("d1", step2Pred.target?.targetId)
        assertEquals(CursorDecisionAction.AUTO_EXECUTE, step2Dec.action)
    }

    @Test
    fun `contextAwarenessDetectsChangesAndInvalidatesStaleCoordinates`() {
        val mgr = CursorIntelligenceManager()
        val c1 = sampleContext(pkg = "app.a", winId = 1, sig = "home", hash = 10, rot = Surface.ROTATION_0)
        mgr.updateScreenContext(c1, listOf(sampleTarget()))
        assertTrue(mgr.contextAwareness.coordinatesValid)

        val c2 = sampleContext(
            pkg = "app.b",
            winId = 2,
            sig = "dialog",
            hash = 20,
            scrollSig = "list@0,900;",
            dialog = true,
            ime = true,
            rot = Surface.ROTATION_90,
            w = 2400,
            h = 1080,
        )
        // Supplying empty target list simulates context drift prior to re-detection
        val report = mgr.updateScreenContext(c2, emptyList())
        assertTrue(report.changed)
        assertTrue(report.coordinatesInvalidated)
        assertFalse(mgr.contextAwareness.coordinatesValid)
        assertTrue(
            report.changes.containsAll(
                listOf(
                    ContextChangeType.APP_CHANGED,
                    ContextChangeType.SCREEN_CHANGED,
                    ContextChangeType.WINDOW_CHANGED,
                    ContextChangeType.LAYOUT_CHANGED,
                    ContextChangeType.DIALOG_CHANGED,
                    ContextChangeType.KEYBOARD_VISIBILITY_CHANGED,
                    ContextChangeType.ORIENTATION_CHANGED,
                    ContextChangeType.INSETS_OR_SIZE_CHANGED,
                ),
            ),
        )
    }

    @Test
    fun `preActionValidationRejectsInvalidStatesAndSensitiveConfirmations`() {
        val mgr = CursorIntelligenceManager()
        val ctx = sampleContext(winId = 10, w = 1080, h = 2400)
        mgr.updateScreenContext(ctx, emptyList())

        // Disabled
        val disabled = mgr.validateDirectNode(sampleTarget(enabled = false), CursorActionState.CLICKING)
        assertFalse(disabled.isValid)

        // Window mismatch
        val wrongWin = mgr.validateDirectNode(sampleTarget(winId = 99), CursorActionState.CLICKING)
        assertFalse(wrongWin.isValid)
        assertTrue(wrongWin.invalidatedCoordinates)

        // Offscreen bounds
        val offscreen = mgr.validateDirectNode(sampleTarget(bounds = Rect(1200, 100, 1500, 200)), CursorActionState.CLICKING)
        assertFalse(offscreen.isValid)

        // Sensitive action requires confirmation
        val sendBtn = sampleTarget(label = "Send")
        mgr.updateScreenContext(ctx, listOf(sendBtn))
        val (_, sendDec) = mgr.predictAndDecideNextTarget("Send", confirmedByUser = false)
        assertEquals(CursorDecisionAction.REQUEST_CONFIRMATION, sendDec.action)

        val (_, confirmedDec) = mgr.predictAndDecideNextTarget("Send", confirmedByUser = true)
        assertEquals(CursorDecisionAction.AUTO_EXECUTE, confirmedDec.action)
    }

    @Test
    fun `postActionVerificationDistinguishesDispatchFromActualOutcome`() {
        val mgr = CursorIntelligenceManager()
        val btn = sampleTarget(label = "Continue")
        val sameCtx = sampleContext(hash = 55)
        mgr.updateScreenContext(sameCtx, listOf(btn))

        // Dispatch succeeded but screen/layout/target did not change at all
        val noEffect = mgr.verifyAfterAction(sameCtx, sameCtx, btn, systemAccepted = true)
        assertTrue(noEffect.dispatchedOk)
        assertFalse(noEffect.verifiedSuccess)

        // After layout hash changes, verification confirms real outcome
        val changedCtx = sampleContext(hash = 77)
        mgr.updateScreenContext(changedCtx, emptyList())
        val realEffect = mgr.verifyAfterAction(sameCtx, changedCtx, btn, systemAccepted = true)
        assertTrue(realEffect.verifiedSuccess)
        assertTrue(realEffect.uiChanged)
    }

    @Test
    fun `wordNavigationSupportsModesMultiLineAndHonestFallbackFlag`() {
        val mgr = CursorIntelligenceManager()
        val text = "Hello Jarvis How Are You Today. Second sentence!\nNew paragraph here."
        val wordSpans = mgr.wordNavigation.computeSpans(text, 20f, 100f, 620f, 500f, TextNavMode.WORD, approxCharsPerLine = 18)
        assertTrue(wordSpans.size >= 11)
        assertEquals("Hello", wordSpans[0].word)
        assertEquals("Jarvis", wordSpans[1].word)
        assertTrue(wordSpans.all { !it.isExact }) // Honest fallback flag when Accessibility char locations unavailable
        assertTrue(wordSpans.last().top > wordSpans.first().top) // Wrapped across lines

        val step1 = mgr.wordNavigation.stepWord(wordSpans, -1, forward = true, mode = TextNavMode.WORD)
        assertTrue(step1.success)
        assertEquals("Hello", step1.activeSpan?.word)
        assertFalse(step1.isExact)

        val step2 = mgr.wordNavigation.stepWord(wordSpans, step1.currentIndex, forward = true, mode = TextNavMode.WORD)
        assertEquals("Jarvis", step2.activeSpan?.word)

        val charSpans = mgr.wordNavigation.computeSpans("Hello", 20f, 100f, 400f, 200f, TextNavMode.CHARACTER)
        assertEquals(listOf("H", "e", "l", "l", "o"), charSpans.map { it.word })

        val sentenceSpans = mgr.wordNavigation.computeSpans(text, 20f, 100f, 620f, 500f, TextNavMode.SENTENCE)
        assertEquals(3, sentenceSpans.size)

        val paraSpans = mgr.wordNavigation.computeSpans(text, 20f, 100f, 620f, 500f, TextNavMode.PARAGRAPH)
        assertEquals(2, paraSpans.size)

        // Editable guard on paste(null) safely returns false
        assertFalse(mgr.wordNavigation.paste(null))
    }

    @Test
    fun `targetReidentificationFindsScrolledTargetAfterMovement`() {
        val mgr = CursorIntelligenceManager()
        val oldTarget = sampleTarget(id = "old", label = "Battery", resId = "row_battery", bounds = Rect(50, 900, 950, 1040))
        val movedTarget = sampleTarget(id = "new", label = "Battery", resId = "row_battery", bounds = Rect(50, 320, 950, 460))
        mgr.updateScreenContext(sampleContext(scrollSig = "scrolled"), listOf(movedTarget))

        val reid = mgr.reidentifyTarget(oldTarget)
        assertTrue(reid.found)
        assertEquals("new", reid.target?.targetId)
        assertEquals(DetectionMethod.REIDENTIFIED, reid.target?.detectionMethod)
        assertEquals(390f, reid.target!!.centerY, 0.5f)
    }

    @Test
    fun `cursorMemoryBlocksSensitiveDataAndSupportsSearchEditDeleteExportImport`() {
        val mem = CursorMemoryManager()
        // Sensitive / private strings must never be stored
        assertNull(mem.recordInteraction(sampleTarget(label = "My password is 1234", sensitive = false), "sig", 1080, 2400, true))
        assertNull(mem.recordInteraction(sampleTarget(label = "OTP 482910"), "sig", 1080, 2400, true))
        assertNull(mem.recordInteraction(sampleTarget(label = "user@example.com"), "sig", 1080, 2400, true))
        assertNull(mem.recordInteraction(sampleTarget(label = "Save", sensitive = true), "sig", 1080, 2400, true))

        // Valid control saves cleanly
        val saved = mem.recordInteraction(
            sampleTarget(label = "Wi-Fi", resId = "wifi_tile", pkg = "com.android.settings"),
            "settings-home",
            1080,
            2400,
            true,
        )
        assertNotNull(saved)
        assertEquals(1, mem.count())
        assertEquals(1, mem.search("wifi").size)

        // Reject private edits, allow clean edits
        assertFalse(mem.updateEntry(saved!!.entryId, "OTP 998877", "secret"))
        assertTrue(mem.updateEntry(saved.entryId, "Wi-Fi Tile", "Primary toggle"))

        val json = mem.exportJson()
        mem.clearAll()
        assertEquals(0, mem.count())
        assertEquals(1, mem.importJson(json))
        assertEquals("Wi-Fi Tile", mem.listAll().first().normalizedLabel)

        // Disable stops recording new entries
        mem.setEnabled(false)
        assertNull(mem.recordInteraction(sampleTarget(label = "Bluetooth", resId = "bt"), "sig", 1080, 2400, true))
        assertTrue(mem.deleteEntry(saved.entryId))
        assertEquals(0, mem.count())
    }

    @Test
    fun `positionTrackingAndPartBPartCContractsWorkCleanly`() {
        val mgr = CursorIntelligenceManager()
        mgr.beginTask("t-contract", "Tap Search")
        val target = sampleTarget(label = "Search", resId = "search_btn", bounds = Rect(100, 200, 300, 320))
        mgr.updateScreenContext(sampleContext(w = 1080, h = 2400), listOf(target))
        val (_, dec) = mgr.predictAndDecideNextTarget("Search")
        val cmd = mgr.buildMovementCommand(dec, cursorId = "cursor-1", mode = CursorMovementMode.SMOOTH_BEZIER)
        assertNotNull(cmd)
        assertEquals("cursor-1", cmd?.cursorId)
        assertEquals(200f, cmd!!.targetX, 0.5f)
        assertEquals(260f, cmd.targetY, 0.5f)

        val projected = mgr.position.projectAcrossResize(540f, 1200f, 1080, 2400, 2160, 1200)
        assertEquals(1080f, projected.first, 0.5f)
        assertEquals(600f, projected.second, 0.5f)

        mgr.registerActiveCursors(listOf("cursor-0", "cursor-1"))
        val partC = mgr.exportPartCContext()
        assertEquals("t-contract", partC.taskId)
        assertEquals(listOf("cursor-0", "cursor-1"), partC.cursorIds)
    }

    @Test
    fun `robolectricLaunchesCursorMemoryAndDiagnosticsActivities`() {
        listOf(
            CursorDiagnosticsActivity::class.java,
            CursorMemoryActivity::class.java,
        ).forEach { cls ->
            val ctrl = Robolectric.buildActivity(cls, Intent(RuntimeEnvironment.getApplication(), cls)).setup()
            assertNotNull(ctrl.get())
            ctrl.pause().stop().destroy()
        }
    }
}
