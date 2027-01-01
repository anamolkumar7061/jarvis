package com.jarvis.assistant.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.orb.OrbBorderStyle
import com.jarvis.assistant.orb.OrbConfig
import com.jarvis.assistant.orb.OrbDesign
import com.jarvis.assistant.orb.OrbShape
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Hardware-accelerated procedural AI Orb renderer supporting:
 * - 16 distinct [OrbDesign] styles
 * - 7 structural [OrbShape] geometries
 * - 5 [OrbBorderStyle] rim treatments
 * - Full color/HEX, glow, light, shadow, particle density, and animation controls
 * - Live voice/audio amplitude response (0f..1f)
 * - Distinct animations for OFF, IDLE, LISTENING, THINKING, SPEAKING, EXECUTING, PAUSED, WORKING, ERROR
 *
 * Pre-allocates all Paint/Path/RectF/array buffers to avoid allocations inside [onDraw].
 */
class ArcReactorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    enum class Mode { OFF, IDLE, LISTENING, THINKING, SPEAKING, EXECUTING, PAUSED, WORKING, ERROR }

    var mode: Mode = Mode.OFF
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    /** Optional full Orb customization. When null, uses theme silver/graphite defaults. */
    var orbConfig: OrbConfig? = null
        set(value) {
            val normalized = value?.normalized()
            if (field != normalized) {
                field = normalized
                invalidateShaders()
                invalidate()
            }
        }

    /** Disable for screenshots/tests, motion sensitivity, or low-power mode. */
    var animate: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    /** Real-time normalized microphone or TTS playback loudness (0f..1f). */
    var amplitude: Float = 0f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (kotlin.math.abs(field - clamped) > 0.01f) {
                field = clamped
                invalidate()
            }
        }

    /** Reduced complexity hint for floating bubble or low-power devices. */
    var compact: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    private val arcRect = RectF()
    private val startMs = SystemClock.uptimeMillis()

    // Cached shaders rebuilt only when geometry or colors change.
    private var lastW = -1
    private var lastH = -1
    private var lastPrimary = 0
    private var lastSecondary = 0
    private var lastGlow = 0
    private var lastGrad = 0
    private var lastModeKey = -1
    private var glowShader: Shader? = null
    private var coreShader: Shader? = null
    private var highlightShader: Shader? = null
    private var shadowShader: Shader? = null

    // Reusable buffers for neural / crystal / particle styles (zero alloc in onDraw).
    private val nodeX = FloatArray(MAX_NODES)
    private val nodeY = FloatArray(MAX_NODES)
    private val fibAngles = FloatArray(MAX_PARTICLES)
    private val fibRadii = FloatArray(MAX_PARTICLES)

    init {
        val golden = PI * (3.0 - sqrt(5.0))
        for (i in 0 until MAX_PARTICLES) {
            val y = 1f - (i / (MAX_PARTICLES - 1f)) * 2f
            fibRadii[i] = sqrt((1f - y * y).coerceAtLeast(0f))
            fibAngles[i] = (golden * i).toFloat()
        }
    }

    private fun invalidateShaders() {
        glowShader = null
        coreShader = null
        highlightShader = null
        shadowShader = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return

        val cfg = orbConfig
        val activeAnimate = animate && cfg?.disableAnimations != true
        val speedMul = cfg?.animationSpeed ?: 1f
        val rotMul = cfg?.rotationSpeed ?: 1f
        val pulseMul = cfg?.pulseIntensity ?: 1f
        val waveMul = cfg?.waveformResponse ?: 1.2f
        val particleMul = cfg?.particleDensity ?: 0.65f
        val partMove = cfg?.particleMovement ?: 1f
        val glowI = cfg?.glowIntensity ?: 0.70f
        val lightI = cfg?.lightIntensity ?: 0.80f
        val shadowI = cfg?.shadowIntensity ?: 0.50f
        val sizeScale = cfg?.sizeScale ?: 0.90f
        val globalAlpha = (cfg?.transparency ?: 1f).coerceIn(0.25f, 1f)
        val design = cfg?.design ?: OrbDesign.HOLOGRAPHIC
        val shape = cfg?.shape ?: OrbShape.CIRCLE
        val border = cfg?.borderStyle ?: OrbBorderStyle.HAIRLINE

        val t = if (activeAnimate) ((SystemClock.uptimeMillis() - startMs) / 1000f) * speedMul else 0.45f
        val cx = w / 2f
        val cy = h / 2f
        val fullR = (min(w, h) / 2f) * sizeScale
        if (fullR <= 1f) return

        val fallbackAccent = ContextCompat.getColor(context, R.color.accent)
        val fallbackSilver = ContextCompat.getColor(context, R.color.accent_silver)
        val fallbackStroke = ContextCompat.getColor(context, R.color.stroke)
        val fallbackBg = ContextCompat.getColor(context, R.color.surface)
        val errorColor = Color.rgb(220, 76, 76)

        val basePrimary = cfg?.primaryColor() ?: fallbackAccent
        val baseSecondary = cfg?.secondaryColor() ?: fallbackSilver
        val baseGlow = cfg?.glowColor() ?: basePrimary
        val baseGrad = cfg?.gradientColor() ?: fallbackBg

        val primary = when (mode) {
            Mode.OFF -> fallbackStroke
            Mode.PAUSED -> blend(basePrimary, fallbackSilver, 0.5f)
            Mode.ERROR -> errorColor
            else -> basePrimary
        }
        val secondary = when (mode) {
            Mode.OFF -> blend(fallbackStroke, Color.BLACK, 0.45f)
            Mode.ERROR -> Color.rgb(120, 28, 28)
            else -> baseSecondary
        }
        val glowCol = when (mode) {
            Mode.OFF -> Color.TRANSPARENT
            Mode.ERROR -> errorColor
            else -> baseGlow
        }

        val amp = (amplitude * waveMul).coerceIn(0f, 1.35f)
        val modeKey = when (mode) { Mode.OFF -> 0; Mode.ERROR -> 2; else -> 1 }
        ensureShaders(w, h, cx, cy, fullR, primary, secondary, glowCol, baseGrad, modeKey, glowI, lightI, shadowI)

        val savedAlpha = if (globalAlpha < 0.99f) {
            canvas.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), (globalAlpha * 255).toInt())
        } else {
            -1
        }

        // Dynamic breathing & audio-reactive scale.
        val breathePhase = when (mode) {
            Mode.IDLE -> sin(t * 1.4f) * 0.032f
            Mode.LISTENING -> sin(t * 3.8f) * 0.048f + amp * 0.14f
            Mode.SPEAKING -> sin(t * 8.2f) * 0.055f + amp * 0.18f
            Mode.THINKING -> sin(t * 2.6f) * 0.025f
            Mode.EXECUTING, Mode.WORKING -> sin(t * 4.5f) * 0.03f
            Mode.ERROR -> sin(t * 12f) * 0.035f
            else -> 0f
        } * pulseMul
        val coreR = fullR * (0.44f + breathePhase).coerceIn(0.28f, 0.60f)

        // 1. Optional shadow behind floating/glass spheres.
        if (shadowI > 0.05f) {
            fillPaint.shader = shadowShader
            canvas.drawCircle(cx, cy + fullR * 0.08f, fullR * 0.88f, fillPaint)
            fillPaint.shader = null
        }

        // 2. Outer halo glow.
        if (mode != Mode.OFF && glowI > 0.02f) {
            fillPaint.shader = glowShader
            val haloScale = (0.92f + amp * 0.08f).coerceAtMost(1.0f)
            canvas.drawCircle(cx, cy, fullR * haloScale, fillPaint)
            fillPaint.shader = null
        }

        // 3. Border / architectural rim treatment.
        drawBorder(canvas, cx, cy, fullR * 0.78f, primary, secondary, border, t * rotMul)

        // 4. Design-specific core & decorative visual system (all 16 distinct styles).
        when (design) {
            OrbDesign.CLASSIC_SPHERE -> drawClassic(canvas, cx, cy, coreR, fullR, primary, secondary, lightI)
            OrbDesign.GLASS_SPHERE -> drawGlass(canvas, cx, cy, coreR, fullR, primary, secondary, lightI)
            OrbDesign.LIQUID_SPHERE -> drawLiquid(canvas, cx, cy, coreR, fullR, primary, secondary, t, amp)
            OrbDesign.HOLOGRAPHIC -> drawHolographic(canvas, cx, cy, coreR, fullR, primary, secondary, t * rotMul, amp)
            OrbDesign.ENERGY_CORE -> drawEnergyCore(canvas, cx, cy, coreR, fullR, primary, secondary, t * rotMul, amp)
            OrbDesign.GALAXY -> drawGalaxy(canvas, cx, cy, coreR, fullR, primary, secondary, t * rotMul, particleMul, partMove)
            OrbDesign.PARTICLE_SPHERE -> drawParticleSphere(canvas, cx, cy, coreR, fullR, primary, secondary, t * partMove, particleMul, amp)
            OrbDesign.WAVEFORM -> drawWaveform(canvas, cx, cy, coreR, fullR, primary, secondary, t, amp)
            OrbDesign.PLASMA -> drawPlasma(canvas, cx, cy, coreR, fullR, primary, secondary, t, amp)
            OrbDesign.MINIMAL_GLOW -> drawMinimalGlow(canvas, cx, cy, coreR, fullR, primary, t, amp)
            OrbDesign.METALLIC -> drawMetallic(canvas, cx, cy, coreR, fullR, primary, secondary, t * rotMul, lightI)
            OrbDesign.AURORA -> drawAurora(canvas, cx, cy, coreR, fullR, primary, secondary, t, amp)
            OrbDesign.NEURAL_NETWORK -> drawNeuralNetwork(canvas, cx, cy, coreR, fullR, primary, secondary, t * partMove, particleMul)
            OrbDesign.CRYSTAL -> drawCrystal(canvas, cx, cy, coreR, fullR, primary, secondary, t * rotMul, lightI)
            OrbDesign.FUTURISTIC_3D -> drawFuturistic3D(canvas, cx, cy, coreR, fullR, primary, secondary, t * rotMul)
            OrbDesign.NEBULA -> drawNebula(canvas, cx, cy, coreR, fullR, primary, secondary, t * rotMul, particleMul)
        }

        // 5. Structural shape overlay modifier (all 7 shapes visibly modify the geometry).
        drawShapeOverlay(canvas, cx, cy, coreR, fullR, primary, secondary, shape, t * rotMul, amp, particleMul)

        // 6. State-driven feedback layer (makes LISTENING, THINKING, SPEAKING, EXECUTING, ERROR unmistakable).
        drawStateLayer(canvas, cx, cy, coreR, fullR, primary, secondary, t, amp)

        if (savedAlpha >= 0) {
            canvas.restoreToCount(savedAlpha)
        }

        if (activeAnimate && mode != Mode.OFF && mode != Mode.PAUSED && isAttachedToWindow) {
            postInvalidateOnAnimation()
        }
    }

    private fun ensureShaders(
        w: Int, h: Int, cx: Float, cy: Float, fullR: Float,
        primary: Int, secondary: Int, glowCol: Int, gradCol: Int,
        modeKey: Int, glowI: Float, lightI: Float, shadowI: Float,
    ) {
        if (glowShader != null && w == lastW && h == lastH &&
            primary == lastPrimary && secondary == lastSecondary &&
            glowCol == lastGlow && gradCol == lastGrad && modeKey == lastModeKey
        ) return

        lastW = w; lastH = h
        lastPrimary = primary; lastSecondary = secondary
        lastGlow = glowCol; lastGrad = gradCol; lastModeKey = modeKey

        val glowA = (96f * glowI).toInt().coerceIn(0, 170)
        glowShader = RadialGradient(
            cx, cy, fullR,
            intArrayOf(withAlpha(glowCol, glowA), withAlpha(glowCol, glowA / 4), Color.TRANSPARENT),
            floatArrayOf(0.28f, 0.68f, 1f),
            Shader.TileMode.CLAMP,
        )
        coreShader = LinearGradient(
            cx - fullR * 0.45f, cy - fullR * 0.45f,
            cx + fullR * 0.45f, cy + fullR * 0.45f,
            intArrayOf(primary, blend(primary, secondary, 0.55f), blend(secondary, gradCol, 0.5f)),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        val glareA = (170f * lightI).toInt().coerceIn(0, 220)
        highlightShader = RadialGradient(
            cx - fullR * 0.16f, cy - fullR * 0.18f, fullR * 0.34f,
            intArrayOf(withAlpha(Color.WHITE, glareA), withAlpha(Color.WHITE, 0)),
            null,
            Shader.TileMode.CLAMP,
        )
        val shA = (140f * shadowI).toInt().coerceIn(0, 180)
        shadowShader = RadialGradient(
            cx, cy + fullR * 0.08f, fullR * 0.88f,
            intArrayOf(withAlpha(Color.BLACK, shA), Color.TRANSPARENT),
            floatArrayOf(0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    private fun drawBorder(
        canvas: Canvas, cx: Float, cy: Float, r: Float,
        primary: Int, secondary: Int, border: OrbBorderStyle, rot: Float,
    ) {
        when (border) {
            OrbBorderStyle.NONE -> Unit
            OrbBorderStyle.HAIRLINE -> {
                strokePaint.strokeWidth = (r * 0.018f).coerceAtLeast(1.1f)
                strokePaint.color = withAlpha(secondary, 105)
                canvas.drawCircle(cx, cy, r, strokePaint)
            }
            OrbBorderStyle.DOUBLE -> {
                strokePaint.strokeWidth = (r * 0.016f).coerceAtLeast(1f)
                strokePaint.color = withAlpha(secondary, 100)
                canvas.drawCircle(cx, cy, r, strokePaint)
                strokePaint.color = withAlpha(primary, 70)
                canvas.drawCircle(cx, cy, r * 0.90f, strokePaint)
            }
            OrbBorderStyle.SEGMENTED -> {
                strokePaint.strokeWidth = (r * 0.028f).coerceAtLeast(1.6f)
                strokePaint.color = withAlpha(primary, 130)
                arcRect.set(cx - r, cy - r, cx + r, cy + r)
                val base = rot * 24f
                for (i in 0 until 4) {
                    canvas.drawArc(arcRect, base + i * 90f, 52f, false, strokePaint)
                }
            }
            OrbBorderStyle.GLOW_RIM -> {
                strokePaint.strokeWidth = (r * 0.055f).coerceAtLeast(3f)
                strokePaint.color = withAlpha(primary, 52)
                canvas.drawCircle(cx, cy, r, strokePaint)
                strokePaint.strokeWidth = (r * 0.018f).coerceAtLeast(1.2f)
                strokePaint.color = withAlpha(primary, 165)
                canvas.drawCircle(cx, cy, r, strokePaint)
            }
        }
    }

    private fun drawClassic(canvas: Canvas, cx: Float, cy: Float, coreR: Float, fullR: Float, primary: Int, secondary: Int, lightI: Float) {
        fillPaint.shader = coreShader
        canvas.drawCircle(cx, cy, coreR, fillPaint)
        fillPaint.shader = null
        if (lightI > 0.05f) {
            fillPaint.shader = highlightShader
            canvas.drawCircle(cx, cy, coreR, fillPaint)
            fillPaint.shader = null
        }
        strokePaint.strokeWidth = (fullR * 0.012f).coerceAtLeast(1f)
        strokePaint.color = withAlpha(secondary, 90)
        canvas.drawCircle(cx, cy, coreR * 0.72f, strokePaint)
    }

    private fun drawGlass(canvas: Canvas, cx: Float, cy: Float, coreR: Float, fullR: Float, primary: Int, secondary: Int, lightI: Float) {
        fillPaint.color = withAlpha(secondary, 72)
        canvas.drawCircle(cx, cy, coreR * 1.18f, fillPaint)
        fillPaint.shader = coreShader
        fillPaint.alpha = 185
        canvas.drawCircle(cx, cy, coreR * 1.06f, fillPaint)
        fillPaint.shader = null
        fillPaint.alpha = 255
        strokePaint.strokeWidth = (fullR * 0.02f).coerceAtLeast(1.4f)
        strokePaint.color = withAlpha(Color.WHITE, (130 * lightI).toInt().coerceIn(20, 210))
        arcRect.set(cx - coreR * 0.96f, cy - coreR * 0.96f, cx + coreR * 0.96f, cy + coreR * 0.96f)
        canvas.drawArc(arcRect, 200f, 95f, false, strokePaint)
        canvas.drawArc(arcRect, 30f, 55f, false, strokePaint)
        fillPaint.shader = highlightShader
        canvas.drawCircle(cx, cy, coreR * 1.04f, fillPaint)
        fillPaint.shader = null
    }

    private fun drawLiquid(canvas: Canvas, cx: Float, cy: Float, coreR: Float, fullR: Float, primary: Int, secondary: Int, t: Float, amp: Float) {
        val pts = if (compact) 24 else 40
        path.reset()
        for (i in 0 until pts) {
            val a = i * (2f * PI.toFloat() / pts)
            val wobble = 1f + 0.09f * sin(a * 3f + t * 2.4f) + 0.06f * cos(a * 5f - t * 1.9f) + amp * 0.08f * sin(a * 4f + t * 5f)
            val rad = coreR * 1.08f * wobble
            val x = cx + cos(a) * rad
            val y = cy + sin(a) * rad
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        fillPaint.shader = coreShader
        canvas.drawPath(path, fillPaint)
        fillPaint.shader = null
        strokePaint.strokeWidth = (fullR * 0.018f).coerceAtLeast(1.2f)
        strokePaint.color = withAlpha(primary, 130)
        canvas.drawPath(path, strokePaint)
        // Secondary inner liquid ribbon.
        path.reset()
        for (i in 0 until pts) {
            val a = i * (2f * PI.toFloat() / pts)
            val rad = coreR * 0.72f * (1f + 0.11f * sin(a * 4f - t * 3.1f))
            val x = cx + cos(a) * rad
            val y = cy + sin(a) * rad
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        fillPaint.color = withAlpha(secondary, 100)
        canvas.drawPath(path, fillPaint)
    }

    private fun drawHolographic(canvas: Canvas, cx: Float, cy: Float, coreR: Float, fullR: Float, primary: Int, secondary: Int, rot: Float, amp: Float) {
        fillPaint.shader = coreShader
        canvas.drawCircle(cx, cy, coreR * 0.88f, fillPaint)
        fillPaint.shader = null
        strokePaint.strokeWidth = (fullR * 0.016f).coerceAtLeast(1.1f)
        for (i in 0 until 3) {
            val rr = fullR * (0.52f + i * 0.10f) + amp * fullR * 0.03f
            strokePaint.color = withAlpha(if (i % 2 == 0) primary else secondary, 135 - i * 30)
            arcRect.set(cx - rr, cy - rr, cx + rr, cy + rr)
            val start = rot * (40f + i * 28f) * (if (i % 2 == 0) 1 else -1)
            canvas.drawArc(arcRect, start, 120f - i * 16f, false, strokePaint)
            canvas.drawArc(arcRect, start + 180f, 80f, false, strokePaint)
        }
        // Subtle horizontal holographic scanlines inside the core.
        val step = (coreR * 0.24f).coerceAtLeast(5f)
        strokePaint.strokeWidth = 1f
        strokePaint.color = withAlpha(Color.WHITE, 42)
        var y = cy - coreR * 0.72f
        while (y <= cy + coreR * 0.72f) {
            val dy = y - cy
            val halfW = sqrt((coreR * coreR * 0.74f - dy * dy).coerceAtLeast(0f))
            if (halfW > 2f) canvas.drawLine(cx - halfW, y, cx + halfW, y, strokePaint)
            y += step
        }
    }

    private fun drawEnergyCore(canvas: Canvas, cx: Float, cy: Float, coreR: Float, fullR: Float, primary: Int, secondary: Int, rot: Float, amp: Float) {
        val ringR = fullR * 0.62f
        strokePaint.strokeWidth = (fullR * 0.048f).coerceAtLeast(2.4f)
        arcRect.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
        val count = 6
        for (i in 0 until count) {
            strokePaint.color = withAlpha(if (i % 2 == 0) primary else secondary, if (i % 2 == 0) 200 else 110)
            canvas.drawArc(arcRect, rot * 38f + i * (360f / count), 38f, false, strokePaint)
        }
        val innerR = fullR * 0.50f
        strokePaint.strokeWidth = (fullR * 0.018f).coerceAtLeast(1.2f)
        strokePaint.color = withAlpha(primary, 150)
        canvas.drawCircle(cx, cy, innerR, strokePaint)
        fillPaint.color = primary
        canvas.drawCircle(cx, cy, coreR * (0.72f + amp * 0.14f), fillPaint)
        fillPaint.color = withAlpha(Color.WHITE, 210)
        canvas.drawCircle(cx, cy, coreR * 0.34f, fillPaint)
    }

    private fun drawGalaxy(canvas: Canvas, cx: Float, cy: Float, coreR: Float, fullR: Float, primary: Int, secondary: Int, rot: Float, density: Float, move: Float) {
        fillPaint.shader = coreShader
        canvas.drawCircle(cx, cy, coreR * 0.58f, fillPaint)
        fillPaint.shader = null
        val stars = ((if (compact) 26 else 56) * density).toInt().coerceAtLeast(10)
        val arms = 3
        for (i in 0 until stars) {
            val frac = i / stars.toFloat()
            val arm = (i % arms) * (2f * PI.toFloat() / arms)
            val spiral = frac * 3.8f + arm + rot * (0.55f + move * 0.25f)
            val dist = fullR * (0.20f + 0.56f * frac)
            val x = cx + cos(spiral) * dist
            val y = cy + sin(spiral) * dist * 0.88f
            val dotR = (fullR * (0.010f + (1f - frac) * 0.018f)).coerceAtLeast(1.3f)
            dotPaint.color = withAlpha(if (i % 3 == 0) Color.WHITE else if (i % 2 == 0) primary else secondary, (80 + 165 * (1f - frac * 0.6f)).toInt())
            canvas.drawCircle(x, y, dotR, dotPaint)
        }
    }

    private fun drawNebula(canvas: Canvas, cx: Float, cy: Float, coreR: Float, fullR: Float, primary: Int, secondary: Int, rot: Float, density: Float) {
        // Layered translucent cloud bands and a sparse star field give this design its own silhouette.
        fillPaint.shader = coreShader
        canvas.drawCircle(cx, cy, coreR * 0.58f, fillPaint)
        fillPaint.shader = null
        for (i in 0 until 5) {
            val phase = rot * (0.22f + i * 0.035f) + i * 1.25f
            val rx = fullR * (0.24f + i * 0.075f)
            val ry = rx * (0.40f + (i % 3) * 0.12f)
            strokePaint.color = withAlpha(if (i % 2 == 0) primary else secondary, 36 + i * 7)
            strokePaint.strokeWidth = fullR * (0.055f + (i % 2) * 0.018f)
            arcRect.set(cx - rx, cy - ry, cx + rx, cy + ry)
            canvas.drawArc(arcRect, phase * 57.3f, 118f + (i % 3) * 24f, false, strokePaint)
        }
        val stars = ((if (compact) 18 else 38) * density).toInt().coerceAtLeast(10)
        for (i in 0 until stars) {
            val angle = (i * 2.39996f) + rot * 0.08f
            val dist = fullR * (0.18f + ((i * 37 % 83) / 100f) * 0.60f)
            dotPaint.color = withAlpha(if (i % 4 == 0) Color.WHITE else if (i % 2 == 0) primary else secondary, 120 + (i % 3) * 40)
            canvas.drawCircle(cx + cos(angle) * dist, cy + sin(angle * 1.13f) * dist * 0.72f, (fullR * (0.008f + (i % 4) * 0.003f)).coerceAtLeast(1.2f), dotPaint)
        }
    }

    private fun drawParticleSphere(canvas: Canvas, cx: Float, cy: Float, coreR: Float, fullR: Float, primary: Int, secondary: Int, t: Float, density: Float, amp: Float) {
        fillPaint.color = withAlpha(secondary, 45)
        canvas.drawCircle(cx, cy, coreR * 0.65f, fillPaint)
        val count = ((if (compact) 28 else MAX_PARTICLES) * density).toInt().coerceIn(12, MAX_PARTICLES)
        val sphereR = fullR * (0.64f + amp * 0.08f)
        for (i in 0 until count) {
            val yNorm = 1f - (i / (count - 1f)) * 2f
            val rr = sqrt((1f - yNorm * yNorm).coerceAtLeast(0f))
            val ang = fibAngles[i] + t * 0.85f
            val x3 = cos(ang) * rr
            val z3 = sin(ang) * rr
            val depth = (z3 + 1f) * 0.5f
            val x = cx + x3 * sphereR
            val y = cy + yNorm * sphereR * 0.92f
            val dotR = (fullR * (0.010f + depth * 0.022f)).coerceAtLeast(1.2f)
            dotPaint.color = withAlpha(if (depth > 0.6f) primary else secondary, (45 + depth * 200).toInt())
            canvas.drawCircle(x, y, dotR, dotPaint)
        }
    }

    private fun drawWaveform(canvas: Canvas, cx: Float, cy: Float, coreR: Float, fullR: Float, primary: Int, secondary: Int, t: Float, amp: Float) {
        fillPaint.shader = coreShader
        canvas.drawCircle(cx, cy, coreR * 0.72f, fillPaint)
        fillPaint.shader = null
        val bars = if (compact) 16 else 28
        strokePaint.strokeWidth = (fullR * 0.022f).coerceAtLeast(1.6f)
        val inner = coreR * 0.92f
        for (i in 0 until bars) {
            val a = i * (2f * PI.toFloat() / bars)
            val env = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * 5.2f + i * 0.65f))
            val len = fullR * (0.08f + env * 0.16f + amp * 0.22f * env)
            strokePaint.color = withAlpha(if (i % 3 == 0) primary else secondary, (110 + 135 * env).toInt())
            canvas.drawLine(
                cx + cos(a) * inner,
                cy + sin(a) * inner,
                cx + cos(a) * (inner + len),
                cy + sin(a) * (inner + len),
                strokePaint,
            )
        }
    }

    private fun drawPlasma(canvas: Canvas, cx: Float, cy: Float, coreR: Float, fullR: Float, primary: Int, secondary: Int, t: Float, amp: Float) {
        fillPaint.color = withAlpha(secondary, 150)
        canvas.drawCircle(cx, cy, coreR * 1.15f, fillPaint)
        val strands = if (compact) 4 else 6
        strokePaint.strokeWidth = (fullR * 0.022f).coerceAtLeast(1.4f)
        for (s in 0 until strands) {
            path.reset()
            val baseAngle = s * (2f * PI.toFloat() / strands) + t * 0.65f
            val steps = 8
            for (j in 0..steps) {
                val frac = j / steps.toFloat()
                val rr = coreR * 0.25f + (fullR * 0.72f - coreR * 0.25f) * frac
                val jitter = sin(t * 6.5f + j * 1.7f + s * 2.3f) * (0.20f + amp * 0.15f)
                val x = cx + cos(baseAngle + jitter) * rr
                val y = cy + sin(baseAngle + jitter) * rr
                if (j == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            strokePaint.color = withAlpha(primary, if (s % 2 == 0) 210 else 130)
            canvas.drawPath(path, strokePaint)
        }
        fillPaint.color = primary
        canvas.drawCircle(cx, cy, coreR * 0.44f, fillPaint)
        fillPaint.color = Color.WHITE
        canvas.drawCircle(cx, cy, coreR * 0.20f, fillPaint)
    }

    private fun drawMinimalGlow(canvas: Canvas, cx: Float, cy: Float, coreR: Float, fullR: Float, primary: Int, t: Float, amp: Float) {
        val breathe = 1f + 0.04f * sin(t * 1.2f) + amp * 0.08f
        fillPaint.color = withAlpha(primary, 38)
        canvas.drawCircle(cx, cy, coreR * 1.48f * breathe, fillPaint)
        fillPaint.color = withAlpha(primary, 75)
        canvas.drawCircle(cx, cy, coreR * 1.16f * breathe, fillPaint)
        fillPaint.color = primary
        canvas.drawCircle(cx, cy, coreR * 0.80f * breathe, fillPaint)
        strokePaint.strokeWidth = (fullR * 0.01f).coerceAtLeast(1f)
        strokePaint.color = withAlpha(Color.WHITE, 90)
        canvas.drawCircle(cx, cy, coreR * 0.80f * breathe, strokePaint)
    }

    private fun drawMetallic(canvas: Canvas, cx: Float, cy: Float, coreR: Float, fullR: Float, primary: Int, secondary: Int, rot: Float, lightI: Float) {
        fillPaint.shader = coreShader
        canvas.drawCircle(cx, cy, coreR * 1.06f, fillPaint)
        fillPaint.shader = null
        // Concentric brushed titanium bevel rings.
        for (i in 0 until 3) {
            val rr = coreR * (0.98f - i * 0.24f)
            strokePaint.strokeWidth = (fullR * 0.022f).coerceAtLeast(1.4f)
            strokePaint.color = withAlpha(if (i % 2 == 0) Color.WHITE else secondary, (80 * lightI).toInt().coerceIn(25, 160))
            canvas.drawCircle(cx, cy, rr, strokePaint)
        }
        // Moving specular arc around the bevel.
        strokePaint.strokeWidth = (fullR * 0.032f).coerceAtLeast(2f)
        strokePaint.color = withAlpha(Color.WHITE, (170 * lightI).toInt().coerceIn(40, 220))
        arcRect.set(cx - coreR * 1.06f, cy - coreR * 1.06f, cx + coreR * 1.06f, cy + coreR * 1.06f)
        canvas.drawArc(arcRect, rot * 32f - 45f, 58f, false, strokePaint)
    }

    private fun drawAurora(canvas: Canvas, cx: Float, cy: Float, coreR: Float, fullR: Float, primary: Int, secondary: Int, t: Float, amp: Float) {
        fillPaint.color = withAlpha(secondary, 42)
        canvas.drawCircle(cx, cy, coreR * 1.25f, fillPaint)
        for (band in 0 until 3) {
            path.reset()
            val pts = if (compact) 20 else 36
            val baseR = coreR * (0.72f + band * 0.22f) + amp * fullR * 0.05f
            for (i in 0 until pts) {
                val a = i * (2f * PI.toFloat() / pts)
                val rWave = baseR * (1f + 0.14f * sin(a * (2 + band) + t * (1.2f + band * 0.4f)))
                val x = cx + cos(a) * rWave
                val y = cy + sin(a) * rWave * (0.86f + 0.10f * sin(t + band))
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            strokePaint.strokeWidth = (fullR * (0.045f - band * 0.01f)).coerceAtLeast(2f)
            strokePaint.color = withAlpha(if (band % 2 == 0) primary else secondary, 130 - band * 25)
            canvas.drawPath(path, strokePaint)
        }
        fillPaint.color = primary
        canvas.drawCircle(cx, cy, coreR * 0.45f, fillPaint)
    }

    private fun drawNeuralNetwork(canvas: Canvas, cx: Float, cy: Float, coreR: Float, fullR: Float, primary: Int, secondary: Int, t: Float, density: Float) {
        val count = ((if (compact) 8 else MAX_NODES) * (0.45f + density * 0.55f)).toInt().coerceIn(6, MAX_NODES)
        val spread = fullR * 0.64f
        for (i in 0 until count) {
            val a = i * (2f * PI.toFloat() / count) + t * 0.35f
            val rMod = if (i % 3 == 0) 0.44f else 0.92f
            val wobble = 0.08f * sin(t * 1.8f + i * 1.1f)
            nodeX[i] = cx + cos(a) * spread * (rMod + wobble)
            nodeY[i] = cy + sin(a) * spread * (rMod - wobble)
        }
        strokePaint.strokeWidth = (fullR * 0.010f).coerceAtLeast(1f)
        strokePaint.color = withAlpha(secondary, 105)
        for (i in 0 until count) {
            val next = (i + 1) % count
            val across = (i + 3) % count
            canvas.drawLine(nodeX[i], nodeY[i], nodeX[next], nodeY[next], strokePaint)
            if (i % 2 == 0) canvas.drawLine(nodeX[i], nodeY[i], nodeX[across], nodeY[across], strokePaint)
        }
        val nodeR = (fullR * 0.028f).coerceAtLeast(2f)
        for (i in 0 until count) {
            val pulse = 0.5f + 0.5f * sin(t * 3.2f + i * 0.8f)
            dotPaint.color = withAlpha(if (i % 3 == 0) Color.WHITE else primary, (130 + 120 * pulse).toInt())
            canvas.drawCircle(nodeX[i], nodeY[i], nodeR * (0.85f + 0.35f * pulse), dotPaint)
        }
        fillPaint.color = primary
        canvas.drawCircle(cx, cy, coreR * 0.28f, fillPaint)
    }

    private fun drawCrystal(canvas: Canvas, cx: Float, cy: Float, coreR: Float, fullR: Float, primary: Int, secondary: Int, rot: Float, lightI: Float) {
        val sides = 6
        val outerR = coreR * 1.18f
        val base = rot * 0.45f
        path.reset()
        for (i in 0 until sides) {
            val a = base + i * (2f * PI.toFloat() / sides)
            val x = cx + cos(a) * outerR
            val y = cy + sin(a) * outerR
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        fillPaint.shader = coreShader
        canvas.drawPath(path, fillPaint)
        fillPaint.shader = null
        // Facet lines from vertices to core center.
        strokePaint.strokeWidth = (fullR * 0.015f).coerceAtLeast(1.1f)
        strokePaint.color = withAlpha(Color.WHITE, (130 * lightI).toInt().coerceIn(30, 210))
        for (i in 0 until sides) {
            val a = base + i * (2f * PI.toFloat() / sides)
            canvas.drawLine(cx, cy, cx + cos(a) * outerR, cy + sin(a) * outerR, strokePaint)
        }
        strokePaint.color = withAlpha(primary, 210)
        canvas.drawPath(path, strokePaint)
        // Inner counter-rotated diamond prism.
        path.reset()
        for (i in 0 until 4) {
            val a = -base * 1.5f + i * (PI.toFloat() / 2f)
            val x = cx + cos(a) * coreR * 0.56f
            val y = cy + sin(a) * coreR * 0.56f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        fillPaint.color = withAlpha(secondary, 110)
        canvas.drawPath(path, fillPaint)
    }

    private fun drawFuturistic3D(canvas: Canvas, cx: Float, cy: Float, coreR: Float, fullR: Float, primary: Int, secondary: Int, rot: Float) {
        fillPaint.shader = coreShader
        canvas.drawCircle(cx, cy, coreR * 0.90f, fillPaint)
        fillPaint.shader = null
        val r = fullR * 0.66f
        strokePaint.strokeWidth = (fullR * 0.016f).coerceAtLeast(1.1f)
        // Horizontal latitude ellipses.
        for (k in -1..1) {
            val yy = cy + k * r * 0.42f
            val rx = sqrt((r * r - (yy - cy) * (yy - cy)).coerceAtLeast(0f))
            val ry = rx * 0.22f
            strokePaint.color = withAlpha(secondary, 130)
            arcRect.set(cx - rx, yy - ry, cx + rx, yy + ry)
            canvas.drawOval(arcRect, strokePaint)
        }
        // Rotating tilted longitude rings.
        canvas.save()
        canvas.rotate(rot * 28f, cx, cy)
        strokePaint.color = withAlpha(primary, 175)
        arcRect.set(cx - r * 0.46f, cy - r, cx + r * 0.46f, cy + r)
        canvas.drawOval(arcRect, strokePaint)
        canvas.rotate(60f, cx, cy)
        strokePaint.color = withAlpha(secondary, 135)
        canvas.drawOval(arcRect, strokePaint)
        canvas.restore()
    }

    private fun drawShapeOverlay(
        canvas: Canvas, cx: Float, cy: Float, coreR: Float, fullR: Float,
        primary: Int, secondary: Int, shape: OrbShape, rot: Float, amp: Float, density: Float,
    ) {
        when (shape) {
            OrbShape.CIRCLE -> Unit
            OrbShape.SOFT_ORGANIC -> {
                strokePaint.strokeWidth = (fullR * 0.014f).coerceAtLeast(1f)
                strokePaint.color = withAlpha(primary, 85)
                path.reset()
                val pts = if (compact) 20 else 32
                for (i in 0 until pts) {
                    val a = i * (2f * PI.toFloat() / pts)
                    val rr = fullR * 0.72f * (1f + 0.06f * sin(a * 3f + rot * 1.4f))
                    val x = cx + cos(a) * rr
                    val y = cy + sin(a) * rr
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                canvas.drawPath(path, strokePaint)
            }
            OrbShape.MULTI_LAYER -> {
                strokePaint.strokeWidth = (fullR * 0.012f).coerceAtLeast(1f)
                strokePaint.color = withAlpha(primary, 65)
                canvas.drawCircle(cx, cy, coreR * 1.38f, strokePaint)
                strokePaint.color = withAlpha(secondary, 55)
                canvas.drawCircle(cx, cy, fullR * 0.84f, strokePaint)
            }
            OrbShape.RING_BASED -> {
                strokePaint.strokeWidth = (fullR * 0.025f).coerceAtLeast(1.5f)
                strokePaint.color = withAlpha(primary, 135)
                canvas.drawCircle(cx, cy, fullR * 0.70f, strokePaint)
                strokePaint.strokeWidth = (fullR * 0.014f).coerceAtLeast(1f)
                strokePaint.color = withAlpha(secondary, 100)
                canvas.drawCircle(cx, cy, fullR * 0.86f, strokePaint)
            }
            OrbShape.PARTICLE_BASED -> {
                val n = ((if (compact) 8 else 16) * (0.4f + density * 0.6f)).toInt().coerceAtLeast(6)
                val rr = fullR * 0.84f
                for (i in 0 until n) {
                    val a = rot * 0.55f + i * (2f * PI.toFloat() / n)
                    dotPaint.color = withAlpha(primary, 150)
                    canvas.drawCircle(cx + cos(a) * rr, cy + sin(a) * rr, (fullR * 0.018f).coerceAtLeast(1.5f), dotPaint)
                }
            }
            OrbShape.WAVE_BASED -> {
                strokePaint.strokeWidth = (fullR * 0.014f).coerceAtLeast(1f)
                strokePaint.color = withAlpha(primary, 110)
                path.reset()
                val pts = if (compact) 24 else 40
                for (i in 0 until pts) {
                    val a = i * (2f * PI.toFloat() / pts)
                    val rr = fullR * 0.75f + sin(a * 8f + rot * 4f) * fullR * (0.028f + amp * 0.04f)
                    val x = cx + cos(a) * rr
                    val y = cy + sin(a) * rr
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                canvas.drawPath(path, strokePaint)
            }
            OrbShape.GEOMETRIC -> {
                strokePaint.strokeWidth = (fullR * 0.016f).coerceAtLeast(1.2f)
                strokePaint.color = withAlpha(primary, 115)
                val rr = fullR * 0.80f
                val base = rot * 0.25f
                path.reset()
                for (i in 0 until 6) {
                    val a = base + i * (PI.toFloat() / 3f)
                    val x = cx + cos(a) * rr
                    val y = cy + sin(a) * rr
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                canvas.drawPath(path, strokePaint)
            }
        }
    }

    private fun drawStateLayer(
        canvas: Canvas, cx: Float, cy: Float, coreR: Float, fullR: Float,
        primary: Int, secondary: Int, t: Float, amp: Float,
    ) {
        when (mode) {
            Mode.LISTENING -> {
                strokePaint.strokeWidth = (fullR * 0.022f).coerceAtLeast(1.5f)
                val count = if (compact) 2 else 3
                for (i in 0 until count) {
                    val p = ((t * 0.72f + i * (1f / count)) % 1f)
                    strokePaint.color = withAlpha(primary, (150 * (1f - p)).toInt())
                    val expand = coreR + (fullR * (0.94f + amp * 0.05f) - coreR) * p
                    canvas.drawCircle(cx, cy, expand, strokePaint)
                }
            }
            Mode.THINKING -> {
                val orbitR = fullR * 0.72f
                val count = if (compact) 6 else 8
                for (i in 0 until count) {
                    val angle = t * 2.1f + (i * PI * 2.0 / count)
                    val x = cx + (orbitR * cos(angle)).toFloat()
                    val y = cy + (orbitR * sin(angle)).toFloat()
                    val alpha = (55 + 190 * ((i + 1f) / count)).toInt()
                    dotPaint.color = withAlpha(primary, alpha)
                    canvas.drawCircle(x, y, (fullR * 0.028f).coerceAtLeast(2f), dotPaint)
                }
            }
            Mode.SPEAKING -> {
                val waveR = fullR * 0.58f
                val bars = if (compact) 8 else 12
                strokePaint.strokeWidth = (fullR * 0.026f).coerceAtLeast(1.8f)
                for (i in 0 until bars) {
                    val rad = (i * 2.0 * PI / bars)
                    val pulse = 0.45f + 0.55f * sin(t * 7.8f + i * 0.9f)
                    val inner = waveR
                    val outer = waveR + fullR * (0.06f + 0.14f * pulse + amp * 0.16f)
                    strokePaint.color = withAlpha(primary, (95 + 145 * pulse).toInt())
                    canvas.drawLine(
                        cx + (inner * cos(rad)).toFloat(),
                        cy + (inner * sin(rad)).toFloat(),
                        cx + (outer * cos(rad)).toFloat(),
                        cy + (outer * sin(rad)).toFloat(),
                        strokePaint,
                    )
                }
            }
            Mode.EXECUTING, Mode.WORKING -> {
                val ar = fullR * 0.68f
                strokePaint.strokeWidth = (fullR * 0.032f).coerceAtLeast(2f)
                strokePaint.color = withAlpha(secondary, 55)
                canvas.drawCircle(cx, cy, ar, strokePaint)
                arcRect.set(cx - ar, cy - ar, cx + ar, cy + ar)
                strokePaint.color = primary
                canvas.drawArc(arcRect, t * 215f, 96f, false, strokePaint)
                strokePaint.color = withAlpha(primary, 130)
                canvas.drawArc(arcRect, t * 215f + 180f, 38f, false, strokePaint)
            }
            Mode.PAUSED -> {
                strokePaint.strokeWidth = (fullR * 0.022f).coerceAtLeast(1.6f)
                strokePaint.color = withAlpha(secondary, 130)
                canvas.drawCircle(cx, cy, fullR * 0.68f, strokePaint)
            }
            Mode.ERROR -> {
                val ar = fullR * 0.72f
                strokePaint.strokeWidth = (fullR * 0.032f).coerceAtLeast(2f)
                strokePaint.color = withAlpha(primary, 210)
                canvas.drawCircle(cx, cy, ar, strokePaint)
                val xSize = coreR * 0.36f
                strokePaint.color = Color.WHITE
                canvas.drawLine(cx - xSize, cy - xSize, cx + xSize, cy + xSize, strokePaint)
                canvas.drawLine(cx + xSize, cy - xSize, cx - xSize, cy + xSize, strokePaint)
            }
            Mode.IDLE -> {
                val breatheR = fullR * (0.60f + 0.025f * sin(t * 1.4f))
                strokePaint.strokeWidth = (fullR * 0.014f).coerceAtLeast(1.1f)
                strokePaint.color = withAlpha(primary, 52)
                canvas.drawCircle(cx, cy, breatheR, strokePaint)
            }
            Mode.OFF -> Unit
        }
    }

    private fun withAlpha(c: Int, a: Int) = Color.argb(a.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))

    private fun blend(a: Int, b: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val inv = 1f - t
        return Color.rgb(
            (Color.red(a) * inv + Color.red(b) * t).toInt(),
            (Color.green(a) * inv + Color.green(b) * t).toInt(),
            (Color.blue(a) * inv + Color.blue(b) * t).toInt(),
        )
    }

    companion object {
        private const val MAX_PARTICLES = 64
        private const val MAX_NODES = 14
    }
}
