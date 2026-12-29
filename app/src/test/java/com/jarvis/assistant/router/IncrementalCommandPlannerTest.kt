package com.jarvis.assistant.router

import com.jarvis.assistant.ai.AiMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM tests of streaming, safety-gated incremental command execution. */
class IncrementalCommandPlannerTest {
    private val settle = IncrementalCommandPlanner.DEFAULT_SETTLE_MS

    @Test
    fun onlyHarmlessCommandsAreSafeAndSensitiveWordsAreNeverStreamed() {
        for (cmd in listOf(
            FastCommand.OpenApp("youtube"), FastCommand.Flashlight(true), FastCommand.Volume(VolumeChange.UP),
            FastCommand.Media(MediaAction.PLAY), FastCommand.Ask(QueryKind.TIME), FastCommand.OpenCamera,
            FastCommand.OpenInstalledApp("com.whatsapp"),
        )) assertTrue(cmd.toString(), IncrementalCommands.isSafe(cmd))

        for (cmd in listOf(
            FastCommand.CallContact("mum"), FastCommand.Dial("9876543210"), FastCommand.TypeText("hello"),
            FastCommand.TapText("Send"), FastCommand.WebSearch("pizza"), FastCommand.PlayYouTube("despacito"),
            FastCommand.OpenSettings("wifi", toggleRequested = true), FastCommand.LockScreen, FastCommand.Screenshot,
            FastCommand.SetMode(AiMode.OFFLINE), FastCommand.SetLanguage("hi"), FastCommand.SetTimer(60),
            FastCommand.SetAlarm(7, 30), FastCommand.Press("back"), FastCommand.Guide(null),
            FastCommand.RuntimeControl(RuntimeAction.DOWNLOAD), null,
        )) assertFalse(cmd.toString(), IncrementalCommands.isSafe(cmd))

        // Opening an app whose name itself asks for something sensitive is not trusted either.
        assertFalse(IncrementalCommands.isSafe(FastCommand.OpenApp("message mom")))
        assertTrue(IncrementalCommands.containsSensitive("mummy ko call karo"))
        assertTrue(IncrementalCommands.containsSensitive("delete all photos"))
        assertTrue(IncrementalCommands.containsSensitive("उसे मैसेज भेजो"))
        assertTrue(IncrementalCommands.containsSensitive("₹500 pay karo"))
        assertFalse(IncrementalCommands.containsSensitive("open youtube"))
        assertFalse(IncrementalCommands.containsSensitive("play next song")) // "next" is not "text"
    }

    @Test
    fun connectorAfterYoutubeKholoExecutesItImmediatelyWhileSpeaking() {
        val p = IncrementalCommandPlanner()
        // "YouTube खोलो और ..." — the connector proves the first step is complete; no settle wait and no final yet.
        val plan = p.onPartial("YouTube खोलो और", 1_000)
        assertEquals(listOf("youtube kholo"), plan.execute.map { it.step })
        assertEquals(listOf(FastCommand.OpenApp("youtube")), plan.execute.map { it.command })
        assertFalse(plan.stop)
        assertNull(plan.settleInMs)

        // Same partial delivered again: never executed twice.
        assertTrue(p.onPartial("YouTube खोलो और", 1_200).execute.isEmpty())
        // The second step is a search (not safe to stream): nothing more runs early.
        assertTrue(p.onPartial("YouTube खोलो और ccna course search karo", 1_300).execute.isEmpty())

        val fin = p.onFinal("YouTube खोलो और ccna course search karo", 4_000)
        assertTrue(fin.execute.isEmpty())
        assertEquals("ccna course search karo", fin.remainder)
        assertEquals(listOf(FastCommand.OpenApp("youtube")), fin.executed.map { it.command })
    }

    @Test
    fun singleCommandWaitsForItToSettleSoYouTubeMusicIsNotOpenedAsYouTube() {
        val p = IncrementalCommandPlanner()
        val first = p.onPartial("open youtube", 1_000)
        assertTrue(first.execute.isEmpty())
        assertEquals(settle, first.settleInMs)

        // "Music" arrives before the settle time: the text changes, so "open youtube" must not have run.
        val second = p.onPartial("open youtube music", 1_000 + settle - 50)
        assertTrue(second.execute.isEmpty())
        assertEquals(settle, second.settleInMs)

        val stillNotYet = p.onPartial("open youtube music", 1_000 + settle + 100)
        assertTrue(stillNotYet.execute.isEmpty()) // only 150 ms since the text changed
        val settled = p.onPartial("open youtube music", 1_000 + 2 * settle)
        assertEquals(listOf(FastCommand.OpenApp("youtube music")), settled.execute.map { it.command })
        assertNull(settled.settleInMs)
        assertTrue(p.onPartial("open youtube music", 1_000 + 3 * settle).execute.isEmpty())
    }

    @Test
    fun settledSafeCommandRunsAndFinalDoesNotRepeatIt() {
        val p = IncrementalCommandPlanner()
        assertTrue(p.onPartial("torch on", 1_000).execute.isEmpty())
        assertEquals(listOf(FastCommand.Flashlight(true)), p.onPartial("torch on", 1_000 + settle).execute.map { it.command })
        val fin = p.onFinal("torch on", 2_000)
        assertTrue(fin.execute.isEmpty())
        assertNull(fin.remainder)
        assertEquals(listOf(FastCommand.Flashlight(true)), fin.executed.map { it.command })
    }

    @Test
    fun severalSafeStepsRunInSpokenOrder() {
        val p = IncrementalCommandPlanner()
        // Both first steps are followed by a connector, so they run at once, in order.
        val plan = p.onPartial("torch on and volume up and music play", 1_000)
        assertEquals(
            listOf(FastCommand.Flashlight(true), FastCommand.Volume(VolumeChange.UP)),
            plan.execute.map { it.command },
        )
        assertEquals(settle, plan.settleInMs)
        // The last step runs once its text has settled.
        assertEquals(listOf(FastCommand.Media(MediaAction.PLAY)), p.onPartial("torch on and volume up and music play", 1_000 + settle).execute.map { it.command })
        val fin = p.onFinal("torch on and volume up and music play", 2_000)
        assertTrue(fin.execute.isEmpty())
        assertNull(fin.remainder)
        assertEquals(3, fin.executed.size)
    }

    @Test
    fun callsMessagesDeletesPaymentsAndTypingNeverRunFromPartial() {
        val sentences = listOf(
            "call mom", "mummy ko call karo", "message mom that I am late", "send sms to rahul",
            "delete all photos", "remove that message", "pay 500 to rahul", "transfer money to mom",
            "open whatsapp and message mom", "type my password", "tap send", "open youtube and call mom",
        )
        for (sentence in sentences) {
            val p = IncrementalCommandPlanner()
            val partial = p.onPartial(sentence, 1_000)
            assertTrue("nothing safe in: $sentence", partial.execute.all { IncrementalCommands.isSafe(it.command) })
            // Even after settling, only harmless opening of YouTube may stream; nothing sensitive does.
            val settled = p.onPartial(sentence, 5_000)
            for (cmd in settled.execute) assertTrue("unsafe $cmd from $sentence", IncrementalCommands.isSafe(cmd.command))
            assertTrue(settled.execute.none { it.command is FastCommand.CallContact || it.command is FastCommand.Dial || it.command is FastCommand.TypeText || it.command is FastCommand.TapText })
            val fin = p.onFinal(sentence, 6_000)
            for (cmd in fin.execute) assertTrue("unsafe $cmd from $sentence", IncrementalCommands.isSafe(cmd.command))
            if (sentence != "open whatsapp and message mom" && sentence != "open youtube and call mom") {
                // These are all non-safe: the normal pipeline keeps the whole sentence (with its confirmations).
                // The planner normalises to lower case, as every router does.
                assertEquals(sentence.lowercase(), fin.remainder)
                assertTrue(fin.execute.isEmpty())
            }
        }
        // Opening WhatsApp/YouTube before the sensitive part is allowed (nothing is sent or called); the message
        // and call themselves wait for the final sentence and the normal confirmations.
        val p = IncrementalCommandPlanner()
        val partial = p.onPartial("open whatsapp and", 1_000)
        assertEquals(listOf(FastCommand.OpenApp("whatsapp")), partial.execute.map { it.command })
        val fin = p.onFinal("open whatsapp and message mom", 2_000)
        assertTrue(fin.execute.isEmpty())
        assertEquals("message mom", fin.remainder)

        val y = IncrementalCommandPlanner()
        assertEquals(listOf(FastCommand.OpenApp("youtube")), y.onPartial("open youtube and", 1_000).execute.map { it.command })
        val yFin = y.onFinal("open youtube and call mom", 2_000)
        assertTrue(yFin.execute.isEmpty())
        assertEquals("call mom", yFin.remainder)
    }

    @Test
    fun aCallAfterAnExecutedSafeStepIsLeftForTheNormalPipeline() {
        val p = IncrementalCommandPlanner()
        val partial = p.onPartial("youtube kholo aur mummy ko call karo", 1_000)
        assertEquals(listOf(FastCommand.OpenApp("youtube")), partial.execute.map { it.command })
        val fin = p.onFinal("youtube kholo aur mummy ko call karo", 2_000)
        assertTrue(fin.execute.isEmpty())
        assertEquals("mummy ko call karo", fin.remainder)
        assertEquals(listOf(FastCommand.OpenApp("youtube")), fin.executed.map { it.command })
    }

    @Test
    fun openYoutubeAndPlayKeepsTheCombinedCommandForTheFinalPipeline() {
        val p = IncrementalCommandPlanner()
        val partial = p.onPartial("open youtube and play despacito", 1_000)
        assertEquals(listOf(FastCommand.OpenApp("youtube")), partial.execute.map { it.command })
        val fin = p.onFinal("open youtube and play despacito", 2_000)
        // PlayYouTube is a single combined command; it runs through the normal router rather than as "play despacito".
        assertTrue(fin.execute.isEmpty())
        assertEquals("open youtube and play despacito", fin.remainder)
        assertEquals(FastCommand.PlayYouTube("despacito"), FastCommandRouter.parse(fin.remainder!!))
    }

    @Test
    fun correctionBeforeSettleOnlyRunsTheCorrectedCommand() {
        val p = IncrementalCommandPlanner()
        // "YouTube kholo ... nahi, Chrome kholo": the correction arrives before YouTube settled.
        assertTrue(p.onPartial("youtube kholo nahi chrome kholo", 1_000).execute.isEmpty())
        val fin = p.onFinal("youtube kholo nahi chrome kholo", 2_000)
        assertEquals(listOf(FastCommand.OpenApp("chrome")), fin.execute.map { it.command })
        assertNull(fin.remainder)

        // Object correction "YouTube nahi Chrome kholo" (no command before the marker).
        val p2 = IncrementalCommandPlanner()
        assertTrue(p2.onPartial("youtube nahi chrome kholo", 1_000).execute.isEmpty())
        assertEquals(listOf(FastCommand.OpenApp("chrome")), p2.onPartial("youtube nahi chrome kholo", 1_000 + settle).execute.map { it.command })
        assertEquals(null, p2.onFinal("youtube nahi chrome kholo", 2_000).remainder)

        // Hindi Devanagari correction.
        val p3 = IncrementalCommandPlanner()
        assertTrue(p3.onPartial("यूट्यूब खोलो नहीं क्रोम खोलो", 1_000).execute.isEmpty())
        assertEquals(listOf(FastCommand.OpenApp("chrome")), p3.onFinal("यूट्यूब खोलो नहीं क्रोम खोलो", 2_000).execute.map { it.command })
    }

    @Test
    fun correctionAfterAnEarlyCommandRunsTheReplacementAndTrailingNahiRetracts() {
        val p = IncrementalCommandPlanner()
        assertEquals(listOf(FastCommand.OpenApp("youtube")), p.onPartial("youtube kholo aur", 1_000).execute.map { it.command })
        // Already opened YouTube cannot be undone; the correction replaces the rest and Chrome becomes the front app.
        assertTrue(p.onPartial("youtube kholo aur nahi chrome kholo", 1_100).execute.isEmpty())
        val fin = p.onFinal("youtube kholo aur nahi chrome kholo", 2_000)
        assertEquals(listOf(FastCommand.OpenApp("chrome")), fin.execute.map { it.command })
        assertNull(fin.remainder)

        // "YouTube खोलो नहीं" with nothing after: retracted.
        val q = IncrementalCommandPlanner()
        val early = q.onPartial("youtube kholo nahi", 1_000)
        assertTrue(early.execute.isEmpty())
        assertFalse(early.stop)
        val retracted = q.onFinal("youtube kholo nahi", 2_000)
        assertTrue(retracted.cancelled)
        assertTrue(retracted.execute.isEmpty())
        assertNull(retracted.remainder)
    }

    @Test
    fun chatSentencesWithNoOrActuallyAreNotTreatedAsCorrections() {
        for (sentence in listOf(
            "what actually happened yesterday", "there is no milk in the fridge", "search for sorry",
            "tell me a joke about no parking", "why is the sky blue",
        )) {
            val p = IncrementalCommandPlanner()
            assertTrue("no early execution: $sentence", p.onPartial(sentence, 1_000).execute.isEmpty())
            assertTrue("no early execution: $sentence", p.onPartial(sentence, 5_000).execute.isEmpty())
            val fin = p.onFinal(sentence, 6_000)
            assertFalse(sentence, fin.cancelled)
            assertFalse(sentence, fin.stop)
            assertTrue(sentence, fin.execute.isEmpty())
            assertTrue("kept for the model: $sentence -> ${fin.remainder}", fin.remainder != null && fin.remainder!!.isNotBlank())
        }
        assertEquals("what actually happened yesterday", IncrementalCommandPlanner().onFinal("what actually happened yesterday", 1_000).remainder)
        assertEquals("there is no milk in the fridge", IncrementalCommandPlanner().onFinal("there is no milk in the fridge", 1_000).remainder)
        assertEquals("search for sorry", IncrementalCommandPlanner().onFinal("search for sorry", 1_000).remainder)
    }

    @Test
    fun stopWordStopsImmediatelyAndWhatsAfterItIsANewCommand() {
        val p = IncrementalCommandPlanner()
        // "YouTube kholo ... ruko": no early execution because the stop word arrives in the same single clause.
        // (With a connector, YouTube may already have opened before the user says ruko; then it cannot be undone.)
        val plan = p.onPartial("youtube kholo ruko", 1_000)
        assertTrue(plan.execute.isEmpty())
        assertTrue(plan.stop)
        // Same text again does not keep firing the stop.
        assertFalse(p.onPartial("youtube kholo ruko", 1_050).stop)

        val hindi = IncrementalCommandPlanner()
        val hi = hindi.onPartial("रुको", 1_000)
        assertTrue(hi.stop)
        assertTrue(hi.execute.isEmpty())
        val hiFinal = hindi.onFinal("रुको", 2_000)
        assertTrue(hiFinal.stop)
        assertTrue(hiFinal.execute.isEmpty())
        assertNull(hiFinal.remainder)

        // "ruko, Chrome kholo": stop cancels what was before; the command after it still runs.
        val q = IncrementalCommandPlanner()
        val stopped = q.onPartial("ruko chrome kholo", 1_000)
        assertTrue(stopped.stop)
        assertTrue(stopped.execute.isEmpty())
        assertEquals(listOf(FastCommand.OpenApp("chrome")), q.onPartial("ruko chrome kholo", 1_000 + settle).execute.map { it.command })
        val fin = q.onFinal("ruko chrome kholo", 2_000)
        assertTrue(fin.stop)
        assertEquals(listOf(FastCommand.OpenApp("chrome")), fin.executed.map { it.command })
        assertNull(fin.remainder)
    }

    @Test
    fun commandsThatContainStopWordsAreStillCommands() {
        // "Torch band karo" turns the torch off, "music stop" pauses music: neither stops Jarvis.
        val p = IncrementalCommandPlanner()
        val torch = p.onFinal("torch band karo", 1_000)
        assertFalse(torch.stop)
        assertEquals(listOf(FastCommand.Flashlight(false)), torch.execute.map { it.command })

        val q = IncrementalCommandPlanner()
        val music = q.onFinal("music stop", 1_000)
        assertFalse(music.stop)
        assertEquals(listOf(FastCommand.Media(MediaAction.PAUSE)), music.execute.map { it.command })

        val media = IncrementalCommandPlanner()
        val out = media.onPartial("gaana band karo", 1_000)
        assertFalse(out.stop)
        assertEquals(listOf(FastCommand.Media(MediaAction.PAUSE)), media.onPartial("gaana band karo", 1_000 + settle).execute.map { it.command })
        val both = IncrementalCommandPlanner().onPartial("youtube kholo aur gaana band karo", 1_000)
        assertFalse(both.stop)
        assertEquals(listOf(FastCommand.OpenApp("youtube")), both.execute.map { it.command })
    }

    @Test
    fun safeStepsAfterAnUnsafeStepDoNotJumpTheQueue() {
        val p = IncrementalCommandPlanner()
        // "call mom and torch on": torch is safe, but it must not run before the call (spoken order).
        val partial = p.onPartial("call mom and torch on", 1_000)
        assertTrue(partial.execute.isEmpty())
        val settled = p.onPartial("call mom and torch on", 5_000)
        assertTrue(settled.execute.isEmpty())
        val fin = p.onFinal("call mom and torch on", 6_000)
        assertTrue(fin.execute.isEmpty())
        assertEquals("call mom and torch on", fin.remainder)
    }

    @Test
    fun incompleteWordsDoNotCauseADuplicateOpenWhenTheAppNameArrives() {
        val p = IncrementalCommandPlanner()
        assertEquals(listOf(FastCommand.OpenApp("youtube")), p.onPartial("youtube kholo aur", 1_000).execute.map { it.command })
        // "chro" is not a command yet; YouTube was already opened and must not be opened again later.
        assertTrue(p.onPartial("youtube kholo aur chro", 1_100).execute.isEmpty())
        // The sentence ends before the last step settled: the final transcript runs it once.
        val fin = p.onFinal("youtube kholo aur chrome kholo", 1_200)
        assertEquals(listOf(FastCommand.OpenApp("chrome")), fin.execute.map { it.command })
        assertNull(fin.remainder)
        assertEquals(listOf(FastCommand.OpenApp("youtube"), FastCommand.OpenApp("chrome")), fin.executed.map { it.command })
    }

    @Test
    fun partialRevisionsDoNotExecuteACommandTwice() {
        val p = IncrementalCommandPlanner()
        assertEquals(listOf(FastCommand.OpenApp("youtube")), p.onPartial("youtube kholo aur", 1_000).execute.map { it.command })
        // A recognizer revision drops the trailing connector; the same step is still recognised as already done.
        assertTrue(p.onPartial("youtube kholo", 1_100).execute.isEmpty())
        assertTrue(p.onPartial("youtube kholo and open", 1_200).execute.isEmpty())
        assertTrue(p.onPartial("youtube kholo and open youtube", 1_300).execute.isEmpty()) // "open youtube" settles
        assertEquals(listOf(FastCommand.OpenApp("youtube")), p.onPartial("youtube kholo and open youtube", 1_300 + settle).execute.map { it.command })
    }

    @Test
    fun trailingConnectorAloneIsIgnoredAtFinal() {
        val p = IncrementalCommandPlanner()
        val fin = p.onFinal("youtube kholo aur", 1_000)
        assertEquals(listOf(FastCommand.OpenApp("youtube")), fin.execute.map { it.command })
        assertNull(fin.remainder)
        assertFalse(fin.stop)

        val q = IncrementalCommandPlanner()
        assertTrue(q.onPartial("open youtube and", 1_000).execute.map { it.command } == listOf(FastCommand.OpenApp("youtube")))
        val fin2 = q.onFinal("open youtube and", 2_000)
        assertTrue(fin2.execute.isEmpty())
        assertNull(fin2.remainder)
    }
}
