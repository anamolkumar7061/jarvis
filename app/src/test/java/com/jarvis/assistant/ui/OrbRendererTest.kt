package com.jarvis.assistant.ui

import com.jarvis.assistant.profile.OrbConfig
import com.jarvis.assistant.profile.OrbState
import com.jarvis.assistant.profile.OrbStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrbRendererTest {
    @Test
    fun eachStateHasDistinctMotion() {
        val cfg = OrbConfig(style = OrbStyle.GLOW)
        val listening = OrbRenderer.frame(OrbStyle.GLOW, OrbState.LISTENING, cfg, 0.3f, 0.8f)
        val thinking = OrbRenderer.frame(OrbStyle.GLOW, OrbState.THINKING, cfg, 0.3f)
        val working = OrbRenderer.frame(OrbStyle.GLOW, OrbState.WORKING, cfg, 0.3f)
        val speaking = OrbRenderer.frame(OrbStyle.GLOW, OrbState.SPEAKING, cfg, 0.3f, 0.9f)
        assertTrue("listening sends rings", listening.rings.isNotEmpty())
        assertTrue("thinking spins arcs", thinking.arcs.isNotEmpty())
        assertTrue("working sends particles", working.particles.isNotEmpty())
        assertTrue("speaking draws waveform", speaking.bars.isNotEmpty())
        assertTrue("voice level swells speaking core more than thinking", speaking.coreRadius > thinking.coreRadius)
    }

    @Test
    fun allFiveStylesProduceTheirOwnGeometry() {
        val cfg = OrbConfig()
        assertTrue(OrbRenderer.frame(OrbStyle.GLOW, OrbState.IDLE, cfg, 0.5f).rings.isNotEmpty())
        assertEquals(2, OrbRenderer.frame(OrbStyle.RINGS, OrbState.IDLE, OrbConfig(style = OrbStyle.RINGS), 0.5f).rings.size)
        assertTrue(OrbRenderer.frame(OrbStyle.WAVEFORM, OrbState.IDLE, cfg, 0.5f, 0.7f).bars.isNotEmpty())
        assertTrue(OrbRenderer.frame(OrbStyle.PARTICLES, OrbState.IDLE, cfg, 0.5f).particles.isNotEmpty())
        assertTrue(OrbRenderer.frame(OrbStyle.ARC, OrbState.IDLE, cfg, 0.5f).arcs.isNotEmpty())
    }

    @Test
    fun lowBatteryReducesComplexityAndGlow() {
        val normal = OrbRenderer.frame(OrbStyle.PARTICLES, OrbState.WORKING, OrbConfig(), 1.2f, 0.8f, lowBattery = false)
        val light = OrbRenderer.frame(OrbStyle.PARTICLES, OrbState.WORKING, OrbConfig(), 1.2f, 0.8f, lowBattery = true)
        assertTrue(light.particles.size < normal.particles.size)
        assertTrue(light.glowAlpha < normal.glowAlpha)
        assertFalse(light.arcs.size > normal.arcs.size)
    }

    @Test
    fun animatedFramesChangeOverTimeAndOffIsQuiet() {
        val cfg = OrbConfig()
        val a = OrbRenderer.frame(OrbStyle.RINGS, OrbState.LISTENING, cfg, 0.1f, 0.6f)
        val b = OrbRenderer.frame(OrbStyle.RINGS, OrbState.LISTENING, cfg, 0.6f, 0.6f)
        assertTrue(a.rings.first().radius != b.rings.first().radius)
        val off = OrbRenderer.frame(OrbStyle.GLOW, OrbState.OFF, cfg, 0.5f)
        assertEquals(0f, off.glowAlpha, 0.001f)
        assertTrue(off.rings.isEmpty() && off.particles.isEmpty() && off.bars.isEmpty())
    }

    @Test
    fun particlePositionsStayInsideTheUnitCircle() {
        val frame = OrbRenderer.frame(OrbStyle.PARTICLES, OrbState.WORKING, OrbConfig(), 2f)
        for (p in frame.particles) {
            val (x, y) = OrbRenderer.position(p)
            assertTrue("radius within unit circle", x * x + y * y <= 1.01f)
        }
    }
}
