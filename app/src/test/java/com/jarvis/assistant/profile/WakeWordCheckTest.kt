package com.jarvis.assistant.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordCheckTest {
    private val pieces = mapOf(
        "▁HE" to -1f, "Y" to -2f, "▁JA" to -2f, "R" to -1f, "VI" to -2f, "S" to -1f,
        "▁UL" to -2f, "T" to -1f, "RO" to -2f, "N" to -1f, "▁NO" to -2f, "VA" to -2f,
    )

    @Test
    fun englishNamesKnownToTheModelAreAcceptedWithPieces() {
        val jarvis = WakeWordCheck.check("Hey Jarvis", pieces)
        assertTrue(jarvis.ok)
        assertEquals(listOf("▁HE", "Y", "▁JA", "R", "VI", "S"), jarvis.pieces)

        val ultron = WakeWordCheck.check("Hey Ultron", pieces)
        assertTrue(ultron.ok)
        assertEquals("▁HE Y ▁UL T RO N :2.0 #0.1 @CUSTOM", WakeWordCheck.keywordLine("Hey Ultron", pieces))
    }

    @Test
    fun hindiAndUnknownWordsAreRejectedWithAClearReason() {
        assertTrue(WakeWordCheck.check("हे जार्विस", pieces).reason!!.contains("English"))
        assertFalse(WakeWordCheck.check("Hey Zzzz", pieces).ok)
        assertTrue(WakeWordCheck.check("Hey Zzzz", pieces).reason!!.contains("Zzzz"))
        assertNull(WakeWordCheck.keywordLine("Hey Zzzz", pieces))
    }
}
