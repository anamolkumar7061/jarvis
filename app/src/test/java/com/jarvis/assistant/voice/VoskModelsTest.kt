package com.jarvis.assistant.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure logic of the offline Vosk recognizer: catalog metadata, JSON results and Hindi command handling. */
class VoskModelsTest {

    @Test
    fun catalogHasVerifiedSmallHindiAndEnglishModels() {
        assertEquals(listOf("hi", "en"), VoskModels.all.map { it.id })
        assertEquals(VoskModels.HINDI, VoskModels.forLanguage("hi"))
        assertEquals(VoskModels.ENGLISH, VoskModels.forLanguage("en"))
        assertEquals(VoskModels.ENGLISH, VoskModels.forLanguage("something-else"))
        assertEquals(VoskModels.HINDI, VoskModels.byId("hi"))
        assertEquals(VoskModels.ENGLISH, VoskModels.byId("en"))
        assertEquals(null, VoskModels.byId("fr"))

        val hi = VoskModels.HINDI
        assertEquals("vosk-model-small-hi-0.22", hi.folder)
        assertEquals("https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip", hi.url)
        assertEquals(44_458_845L, hi.sizeBytes)
        assertEquals("80f1265262c9a8a515f2707498e1b485", hi.md5)
        assertEquals("Apache-2.0", hi.license)
        assertEquals("44 MB", hi.sizeLabel)

        val en = VoskModels.ENGLISH
        assertEquals("vosk-model-small-en-us-0.15", en.folder)
        assertEquals("https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip", en.url)
        assertEquals(41_205_931L, en.sizeBytes)
        assertEquals("09ab50ccd62b674cbaa231b825f9c1cb", en.md5)
        assertEquals("Apache-2.0", en.license)
        assertEquals("41 MB", en.sizeLabel)

        for (info in VoskModels.all) {
            assertTrue(info.url.startsWith("https://"))
            assertTrue(info.url.endsWith(".zip"))
            assertTrue(info.md5.matches(Regex("[0-9a-f]{32}")))
            assertTrue(VoskModels.REQUIRED_FILES.all { "/" in it })
        }
        assertTrue("am/final.mdl" in VoskModels.REQUIRED_FILES)
        assertTrue("graph/HCLr.fst" in VoskModels.REQUIRED_FILES)
    }

    @Test
    fun parsesFinalAndPartialJsonResults() {
        assertEquals("open youtube", parseVoskText("""{"text" : "open youtube"}"""))
        assertEquals("open you", parseVoskText("""{"partial" : "open you"}"""))
        assertEquals("", parseVoskText("""{"text" : ""}"""))
        assertEquals("", parseVoskText("""{"result" : []}"""))
        assertEquals("", parseVoskText("not json"))
        assertEquals("यूट्यूब खोलो", parseVoskText("""{"text" : "यूट्यूब खोलो"}"""))
        assertEquals("यूट्यूब", parseVoskText("""{"partial" : "  यूट्यूब  "}"""))
    }

    @Test
    fun unescapesJsonStringsAndUnicode() {
        assertEquals("""say "hi" now""", parseVoskText("""{"text" : "say \"hi\" now"}"""))
        assertEquals("a\\b", parseVoskText("""{"text" : "a\\b"}"""))
        assertEquals("one two", parseVoskText("""{"text" : "one\ntwo"}"""))
        // \u escapes (as some Vosk builds emit for non-ASCII text).
        assertEquals("हाँ", parseVoskText("""{"text" : "\u0939\u093e\u0901"}"""))
        assertEquals("x", unescapeVoskText("""\u0078"""))
        assertEquals("", parseVoskText(""))
    }

    @Test
    fun hindiWakeWordAndStopCommandsAreUnderstood() {
        assertEquals("यूट्यूब खोलो", VoiceInput.clean("जार्विस यूट्यूब खोलो"))
        assertEquals("यूट्यूब खोलो", VoiceInput.clean("जारविस, यूट्यूब खोलो"))
        assertEquals("ओपन यूट्यूब", VoiceInput.clean("हाँ ओपन यूट्यूब"))
        assertTrue(VoiceInput.isStopCommand("रुको"))
        assertTrue(VoiceInput.isStopCommand("रुको!"))
        assertTrue(VoiceInput.isStopCommand("रोको"))
        assertTrue(VoiceInput.isStopCommand("बंद करो"))
        assertTrue(VoiceInput.isStopCommand("Ruko"))
        assertTrue(VoiceInput.isStopCommand("bas karo"))
        assertTrue(VoiceInput.isStopCommand("stop"))
        assertFalse("turning the torch off is not stopping Jarvis", VoiceInput.isStopCommand("टॉर्च बंद करो"))
        assertFalse(VoiceInput.isStopCommand("torch band karo"))
        assertFalse(VoiceInput.isStopCommand("open youtube"))
    }

    @Test
    fun hindiContinuationWordsWaitForTheRestOfTheSentence() {
        assertTrue(VoiceInput.endsMidSentence("यूट्यूब खोलो और"))
        assertTrue(VoiceInput.endsMidSentence("फिर"))
        assertTrue(VoiceInput.endsMidSentence("youtube kholo aur"))
        assertFalse(VoiceInput.endsMidSentence("टॉर्च जलाओ"))
        assertEquals(VoiceInput.CONTINUATION_MS, VoiceInput.silenceNeededMs("यूट्यूब खोलो और"))
    }

    @Test
    fun stopWordsIncludeHindiAndHinglishForInterruptions() {
        assertTrue("रुको" in VoiceInput.STOP_WORDS)
        assertTrue("ruko" in VoiceInput.STOP_WORDS)
        assertTrue("चुप" in VoiceInput.STOP_WORDS)
    }
}
