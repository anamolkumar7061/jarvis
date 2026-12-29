package com.jarvis.assistant.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure logic of the Piper Hindi voices: catalog metadata and 22.05 kHz -> 24 kHz resampling. No Android needed. */
class PiperTest {

    @Test
    fun catalogHasTheThreeHindiVoicesWithVerifiedDownloads() {
        assertEquals(listOf("priyamvada", "pratham", "rohan"), PIPER_HINDI_VOICES.map { it.id })
        assertEquals(listOf("Priyamvada", "Pratham", "Rohan"), PIPER_HINDI_VOICES.map { it.name })
        for (voice in PIPER_HINDI_VOICES) {
            assertTrue(voice.url.startsWith("https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/"))
            assertTrue(voice.url.endsWith("vits-piper-hi_IN-${voice.id}-medium-int8.tar.bz2"))
            assertTrue("${voice.id} size", voice.sizeBytes in 20_000_000L..22_000_000L)
            assertEquals("hi_IN-${voice.id}-medium.onnx", voice.fileName)
            assertTrue(voice.description.isNotBlank())
            assertTrue(voice.sizeLabel.endsWith("MB"))
        }
        assertEquals(21_097_319L, piperVoice("priyamvada").sizeBytes)
        assertEquals(20_987_965L, piperVoice("pratham").sizeBytes)
        assertEquals(21_064_499L, piperVoice("rohan").sizeBytes)
    }

    @Test
    fun unknownOrMissingVoiceFallsBackToTheFirstVoice() {
        assertEquals("priyamvada", piperVoice(null).id)
        assertEquals("priyamvada", piperVoice("unknown").id)
        assertEquals("rohan", piperVoice("rohan").id)
        assertEquals(3, PIPER_HINDI_VOICES.map { it.id }.toSet().size)
    }

    @Test
    fun resamplingProducesTheSameDurationAtOutputRate() {
        val input = FloatArray(22_050) { 0.5f }
        val out = resampleTo24k(input, 22_050, 24_000)
        assertEquals(24_000, out.size)
        assertTrue(out.all { kotlin.math.abs(it - 0.5f) < 0.001f })

        assertEquals(10_000, resampleTo24k(FloatArray(10_000), 24_000, 24_000).size)
        assertEquals(0, resampleTo24k(FloatArray(0), 22_050, 24_000).size)
        // A ramp survives resampling in order.
        val ramp = resampleTo24k(FloatArray(100) { it / 100f }, 20_000, 24_000)
        assertEquals(120, ramp.size)
        assertTrue(ramp.first() < ramp.last())
        for (i in 1 until ramp.size) assertTrue(ramp[i] >= ramp[i - 1] - 0.02f)
    }

    @Test
    fun resamplingFollowsTheSourceRate() {
        val a = resampleTo24k(FloatArray(1_000) { it / 1_000f }, 16_000, 24_000)
        assertEquals(1_500, a.size)
        // 1/3 of a second at 16 kHz stays 1/3 of a second at 24 kHz.
        val b = resampleTo24k(FloatArray(16_000) { it / 16_000f }, 16_000, 24_000)
        assertEquals(24_000, b.size)
        assertTrue(b.last() > b.first())
        // The default output rate is the shared 24 kHz stream.
        val oneSecond = FloatArray(22_050)
        assertEquals(resampleTo24k(oneSecond, 22_050, 24_000).size, resampleTo24k(oneSecond, 22_050).size)
        assertNotNull(AudioOut.SAMPLE_RATE)
        assertFalse(PIPER_HINDI_VOICES.isEmpty())
    }
}
