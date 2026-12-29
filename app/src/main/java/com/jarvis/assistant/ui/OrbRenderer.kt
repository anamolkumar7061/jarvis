package com.jarvis.assistant.ui

import com.jarvis.assistant.profile.OrbConfig
import com.jarvis.assistant.profile.OrbState
import com.jarvis.assistant.profile.OrbStyle
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure drawing math for the assistant orb. Given a style, state, [OrbConfig], elapsed time and an
 * optional microphone/speaker level, it returns the geometry the View paints. Deterministic on
 * [timeSec] so every animation is unit-testable without Android or Robolectric.
 */
object OrbRenderer {

    data class Ring(val radius: Float, val alpha: Float, val stroke: Float)
    data class Particle(val angleDeg: Float, val radius: Float, val alpha: Float, val size: Float)
    data class Arc(val startDeg: Float, val sweepDeg: Float, val alpha: Float, val stroke: Float)
    data class Bar(val angleDeg: Float, val height: Float, val alpha: Float)
    data class Frame(
        val coreRadius: Float,
        val coreAlpha: Float,
        val glowRadius: Float,
        val glowAlpha: Float,
        val rings: List<Ring> = emptyList(),
        val particles: List<Particle> = emptyList(),
        val arcs: List<Arc> = emptyList(),
        val bars: List<Bar> = emptyList(),
    )

    /** Convenience for tests and previews: synthesise a speech-like level when a voice can't report one. */
    fun syntheticLevel(timeSec: Float): Float =
        (0.25f + 0.45f * abs(sin(timeSec * 7.3f) * sin(timeSec * 2.1f + 1f))).coerceIn(0f, 1f)

    fun frame(
        style: OrbStyle,
        state: OrbState,
        config: OrbConfig,
        timeSec: Float,
        level: Float? = null,
        lowBattery: Boolean = false,
    ): Frame {
        val c = if (lowBattery) config.lightMode() else config.sanitized()
        val t = timeSec * c.speed
        val voice = state == OrbState.LISTENING || state == OrbState.SPEAKING
        val loudness = (level ?: if (voice) syntheticLevel(t) else 0f).coerceIn(0f, 1f)
        if (state == OrbState.OFF) {
            return Frame(coreRadius = 0.36f, coreAlpha = 0.28f, glowRadius = 0.36f, glowAlpha = 0f)
        }

        val breathe = 1f + 0.04f * sin(t * 1.6f) + (if (voice) loudness * 0.14f else 0f)
        val core = (0.38f * breathe).coerceIn(0.3f, 0.56f)
        val glow = c.glow * (0.65f + 0.35f * loudness)
        val intensity = when (state) {
            OrbState.IDLE -> 0.45f
            OrbState.LISTENING -> 0.8f
            OrbState.THINKING -> 0.65f
            OrbState.WORKING -> 0.9f
            OrbState.SPEAKING -> 1f
            OrbState.OFF -> 0f
        }

        val actual = c.styleFor(state)
        // The chosen base style always contributes; the state override adds its characteristic motion.
        val styles = linkedSetOf(style, actual)
        val rings = mutableListOf<Ring>()
        val particles = mutableListOf<Particle>()
        val arcs = mutableListOf<Arc>()
        val bars = mutableListOf<Bar>()

        if (OrbStyle.GLOW in styles) {
            // Breathing halo is drawn as one soft outer ring plus the View's radial glow.
            rings += Ring(radius = (core + 0.16f + 0.04f * sin(t * 2f)).coerceIn(0.4f, 0.9f),
                alpha = 0.25f * c.glow * intensity, stroke = 0.05f)
        }
        if (OrbStyle.RINGS in styles) {
            val count = if (lowBattery) 1 else 2
            for (i in 0 until count) {
                val p = ((t * (0.55f + 0.15f * loudness) + i / count.toFloat()) % 1f + 1f) % 1f
                rings += Ring(
                    radius = core + (0.98f - core) * p,
                    alpha = (0.75f * (1f - p) * intensity).coerceIn(0f, 1f),
                    stroke = 0.018f,
                )
            }
        }
        if (OrbStyle.ARC in styles || state == OrbState.THINKING || state == OrbState.WORKING) {
            val count = if (lowBattery) 1 else 3
            for (i in 0 until count) {
                val spin = if (state == OrbState.WORKING) 220f else 95f
                arcs += Arc(
                    startDeg = (t * spin + i * (360f / count)) % 360f,
                    sweepDeg = if (state == OrbState.WORKING) 62f else 84f,
                    alpha = (0.72f * intensity).coerceIn(0f, 1f),
                    stroke = 0.028f,
                )
            }
        }
        if (OrbStyle.PARTICLES in styles || state == OrbState.WORKING) {
            val count = if (lowBattery) 6 else 12
            val orbitR = 0.78f + 0.08f * sin(t * 1.4f)
            for (i in 0 until count) {
                val a = (t * (70f + 40f * loudness) + i * (360f / count)) % 360f
                val jitter = 0.03f * sin(t * 3f + i * 1.7f)
                particles += Particle(
                    angleDeg = a,
                    radius = (orbitR + jitter).coerceIn(0.5f, 0.96f),
                    alpha = (0.35f + 0.55f * (0.5f + 0.5f * sin(t * 2.4f + i).toFloat()) * intensity).coerceIn(0f, 1f),
                    size = (0.025f + 0.025f * loudness) * (if (lowBattery) 0.8f else 1f),
                )
            }
        }
        if (OrbStyle.WAVEFORM in styles || voice) {
            val count = if (lowBattery) 6 else 12
            for (i in 0 until count) {
                val a = i * (360f / count) + (if (state == OrbState.SPEAKING) t * 24f else 0f)
                val wobble = 0.55f + 0.45f * sin(t * (7f + i * 1.1f) + i)
                val h = max(0.12f, min(1f, loudness * 1.45f * wobble)) * 0.28f
                bars += Bar(angleDeg = a % 360f, height = h, alpha = (0.45f + 0.5f * loudness).coerceIn(0f, 1f))
            }
        }
        return Frame(
            coreRadius = core, coreAlpha = 1f,
            glowRadius = max(0.5f, core + 0.3f * c.glow), glowAlpha = glow,
            rings = rings, particles = particles, arcs = arcs, bars = bars,
        )
    }

    /** Cartesian offset of a particle from the centre, as a fraction of the view radius. */
    fun position(p: Particle): Pair<Float, Float> {
        val rad = Math.toRadians(p.angleDeg.toDouble())
        return (cos(rad) * p.radius).toFloat() to (sin(rad) * p.radius).toFloat()
    }
}
