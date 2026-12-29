package com.jarvis.assistant.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import com.jarvis.assistant.profile.OrbConfig
import com.jarvis.assistant.profile.OrbState
import com.jarvis.assistant.profile.OrbStyle
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The assistant's voice-reactive orb. [OrbRenderer] supplies the frame geometry for every style and
 * state; this View only paints it. The older [Mode] API is kept so the Task Island and existing tests
 * keep working unchanged, while the Home screen drives the full four-state [orbState] model.
 */
class ArcReactorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    enum class Mode { OFF, IDLE, LISTENING, WORKING }

    var mode: Mode = Mode.OFF
        set(value) { field = value; invalidate() }

    /** Full state model (सुनना / सोचना / काम करना / बोलना). Takes precedence over [mode] when set. */
    var orbState: OrbState? = null
        set(value) { field = value; invalidate() }

    /** Colours, size, glow, speed and per-state style chosen in Settings for the active profile. */
    var config: OrbConfig = OrbConfig.DEFAULT
        set(value) { field = value.sanitized(); invalidate() }

    /** Live microphone or speaker amplitude, 0..1. Null synthesizes a voice-like level while listening/speaking. */
    var level: Float? = null
        set(value) { field = value; invalidate() }

    /** Softer, lighter animation while the battery is low. */
    var lowBattery: Boolean = false
        set(value) { field = value; invalidate() }

    /** Disable for screenshots/tests so a single static frame is drawn. */
    var animate = true

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val arc = RectF()
    private val startTime = System.currentTimeMillis()

    private fun currentState(): OrbState = orbState ?: when (mode) {
        Mode.OFF -> OrbState.OFF
        Mode.IDLE -> OrbState.IDLE
        Mode.LISTENING -> OrbState.LISTENING
        Mode.WORKING -> OrbState.WORKING
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val t = if (animate) (System.currentTimeMillis() - startTime) / 1000f else 0.4f
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f
        if (r <= 0f) return

        val state = currentState()
        val c = if (lowBattery) config.lightMode() else config.sanitized()
        val color = c.colorArgb
        val frame = OrbRenderer.frame(config.style, state, config, t, level, lowBattery)

        // Soft outer halo. Low battery keeps it faint; GLOW emphasises it.
        if (frame.glowAlpha > 0.01f) {
            val gr = r * frame.glowRadius
            val a = (frame.glowAlpha * 255f).coerceIn(0f, 255f).toInt()
            val emphasis = if (c.styleFor(state) == OrbStyle.GLOW) 1f else 0.65f
            glowPaint.shader = RadialGradient(cx, cy, gr,
                intArrayOf(withAlpha(color, (a * emphasis).toInt()), withAlpha(color, (a * 0.35f * emphasis).toInt()), withAlpha(color, 0)),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, gr, glowPaint)
        }

        // Expanding rings.
        frame.rings.forEach { ringSpec ->
            ring.strokeWidth = maxStroke(r * ringSpec.stroke)
            ring.color = withAlpha(color, (ringSpec.alpha * 255).toInt())
            canvas.drawCircle(cx, cy, r * ringSpec.radius, ring)
        }

        // Spinning arcs (thinking / working / arc style).
        frame.arcs.forEach { a ->
            val radius = r * 0.68f
            ring.strokeWidth = maxStroke(r * a.stroke)
            ring.color = withAlpha(color, (a.alpha * 255).toInt())
            arc.set(cx - radius, cy - radius, cx + radius, cy + radius)
            canvas.drawArc(arc, a.startDeg, a.sweepDeg, false, ring)
        }

        // Orbiting particles.
        frame.particles.forEach { p ->
            val (px, py) = OrbRenderer.position(p)
            fill.color = withAlpha(color, (p.alpha * 255).toInt())
            canvas.drawCircle(cx + r * px, cy + r * py, maxStroke(r * p.size), fill)
        }

        // Voice waveform bars radiating around the core, reacting to the real mic / speaker level.
        frame.bars.forEach { b ->
            ring.strokeWidth = maxStroke(r * 0.035f)
            ring.color = withAlpha(color, (b.alpha * 255).toInt())
            val start = r * (frame.coreRadius + 0.06f)
            val end = start + r * b.height
            val rad = Math.toRadians(b.angleDeg.toDouble())
            canvas.drawLine(
                cx + start * kotlin.math.cos(rad).toFloat(), cy + start * kotlin.math.sin(rad).toFloat(),
                cx + end * kotlin.math.cos(rad).toFloat(), cy + end * kotlin.math.sin(rad).toFloat(), ring,
            )
        }

        // Core disc with a gentle inner highlight so it reads as a luminous orb on pure black.
        val core = r * frame.coreRadius
        fill.shader = RadialGradient(cx - core * 0.25f, cy - core * 0.25f, core * 1.1f,
            intArrayOf(withAlpha(mixWhite(color, 0.45f), (frame.coreAlpha * 255).roundToInt()),
                withAlpha(color, (frame.coreAlpha * 255).roundToInt()),
                withAlpha(darken(color, 0.55f), (frame.coreAlpha * 255).roundToInt())),
            floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, core, fill)
        fill.shader = null

        if (animate && state != OrbState.OFF && isAttachedToWindow) postInvalidateOnAnimation()
    }

    private fun maxStroke(v: Float) = v.coerceAtLeast(1f)

    private fun withAlpha(c: Int, a: Int) =
        Color.argb(a.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))

    private fun mixWhite(c: Int, amount: Float): Int = Color.rgb(
        (Color.red(c) + (255 - Color.red(c)) * amount).toInt().coerceIn(0, 255),
        (Color.green(c) + (255 - Color.green(c)) * amount).toInt().coerceIn(0, 255),
        (Color.blue(c) + (255 - Color.blue(c)) * amount).toInt().coerceIn(0, 255),
    )

    private fun darken(c: Int, factor: Float): Int = Color.rgb(
        (Color.red(c) * (1 - factor)).toInt(),
        (Color.green(c) * (1 - factor)).toInt(),
        (Color.blue(c) * (1 - factor)).toInt(),
    )
}
