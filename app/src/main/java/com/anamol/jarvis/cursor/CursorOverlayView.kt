package com.anamol.jarvis.cursor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Hardware-accelerated futuristic Multi-Cursor renderer.
 * Draws one clearly identified authoritative action pointer plus optional decorative visual
 * companion cursors, glowing movement trails, particle bursts, click rings, teleport flashes,
 * and synchronized action labels (never claiming an action succeeded before it actually does).
 *
 * All Paint/Path/RectF/trail buffers are pre-allocated to keep GC pressure zero during 60 FPS animation.
 */
class CursorOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var config: CursorConfig = CursorConfig()
        set(value) {
            field = value.normalized()
            reloadCustomBitmap()
            invalidate()
        }

    var performanceMode: PerformanceMode = PerformanceMode.BALANCED
        set(value) {
            field = value
            invalidate()
        }

    var actionState: CursorActionState = CursorActionState.IDLE
        private set

    var actionLabel: String = ""
        private set

    /** True only while animating inside the Cursor Studio playground or performing a live action. */
    var keepAliveInPlayground: Boolean = false

    private class TrailPoint(var x: Float = 0f, var y: Float = 0f, var alpha: Float = 0f)
    private class ClickRing(var x: Float = 0f, var y: Float = 0f, var progress: Float = 2f, var color: Int = Color.WHITE)
    private class Particle(var x: Float = 0f, var y: Float = 0f, var vx: Float = 0f, var vy: Float = 0f, var life: Float = 0f)

    private var primaryX = 220f
    private var primaryY = 260f
    private var targetX = 220f
    private var targetY = 260f
    private var teleportFlash = 0f
    private var lastFrameMs = SystemClock.uptimeMillis()

    // Companion decorative visual cursors (max 5 extra = 6 total).
    private val compX = FloatArray(MAX_COMPANIONS)
    private val compY = FloatArray(MAX_COMPANIONS)
    private val compPhase = FloatArray(MAX_COMPANIONS) { it * 1.25f }

    // Pre-allocated ring buffers.
    private val trail = Array(MAX_TRAIL) { TrailPoint() }
    private var trailHead = 0
    private val rings = Array(MAX_RINGS) { ClickRing() }
    private var ringHead = 0
    private val particles = Array(MAX_PARTICLES) { Particle() }
    private var particleHead = 0

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 26f
        color = Color.WHITE
    }
    private val bgPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(215, 17, 17, 17)
    }
    private val pointerPath = Path()
    private val pillRect = RectF()
    private var customBitmap: Bitmap? = null
    private var loadedCustomFile = ""

    private val soundDir: File get() = File(context.applicationContext.filesDir, "cursors")

    private fun reloadCustomBitmap() {
        val fileName = config.customImageFile
        if (config.style != CursorStyle.CUSTOM || fileName.isBlank()) {
            loadedCustomFile = ""
            customBitmap = null
            return
        }
        if (fileName == loadedCustomFile) return
        loadedCustomFile = fileName
        val file = File(soundDir, fileName)
        customBitmap = if (file.exists() && file.isFile) {
            runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
        } else null
    }

    /** Moves the authoritative pointer toward ([x], [y]) and updates the live action status. */
    fun moveTo(x: Float, y: Float, state: CursorActionState = CursorActionState.MOVING, label: String = state.label) {
        actionState = state
        actionLabel = label
        if (config.teleportTransitions && hypot(x - primaryX, y - primaryY) > 120f) {
            spawnRing(primaryX, primaryY, config.glowColor())
            primaryX = x
            primaryY = y
            teleportFlash = 1f
            spawnBurst(x, y, 8)
        }
        targetX = x
        targetY = y
        invalidate()
    }

    fun triggerClick(x: Float = targetX, y: Float = targetY, doubleClick: Boolean = false, label: String = "") {
        targetX = x
        targetY = y
        primaryX = x
        primaryY = y
        actionState = if (doubleClick) CursorActionState.DOUBLE_CLICKING else CursorActionState.CLICKING
        actionLabel = label.ifBlank { actionState.label }
        spawnRing(x, y, config.primaryColor())
        if (doubleClick) spawnRing(x, y, config.glowColor())
        spawnBurst(x, y, if (doubleClick) 14 else 10)
        invalidate()
    }

    fun setState(state: CursorActionState, label: String = state.label) {
        actionState = state
        actionLabel = label
        if (state == CursorActionState.COMPLETED) {
            spawnRing(primaryX, primaryY, 0xFF8FB8A4.toInt())
            spawnBurst(primaryX, primaryY, 12)
        } else if (state == CursorActionState.ERROR) {
            spawnRing(primaryX, primaryY, 0xFFDC4C4C.toInt())
        }
        invalidate()
    }

    private fun spawnRing(x: Float, y: Float, color: Int) {
        val r = rings[ringHead]
        r.x = x; r.y = y; r.progress = 0f; r.color = color
        ringHead = (ringHead + 1) % MAX_RINGS
    }

    private fun spawnBurst(x: Float, y: Float, requested: Int) {
        val maxAllowed = (performanceMode.maxParticles * config.particleDensity).toInt().coerceAtLeast(0)
        val count = requested.coerceAtMost(maxAllowed / 2 + 2)
        if (config.particleDensity <= 0.05f || count <= 0) return
        for (i in 0 until count) {
            val angle = (i * 2.0 * PI / count) + (SystemClock.uptimeMillis() % 100) * 0.05
            val speed = 65f + (i % 4) * 35f
            val p = particles[particleHead]
            p.x = x; p.y = y
            p.vx = (cos(angle) * speed).toFloat()
            p.vy = (sin(angle) * speed).toFloat()
            p.life = 1f
            particleHead = (particleHead + 1) % MAX_PARTICLES
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (oldw == 0 && oldh == 0) {
            primaryX = w * 0.5f; primaryY = h * 0.45f
            targetX = primaryX; targetY = primaryY
            for (i in 0 until MAX_COMPANIONS) {
                compX[i] = primaryX
                compY[i] = primaryY
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!config.masterEnabled || width <= 0 || height <= 0) return

        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastFrameMs).coerceIn(1L, 50L)) / 1000f
        lastFrameMs = now
        val lerpRate = (1f - kotlin.math.exp(-12f * config.animationSpeed * dt)).coerceIn(0.08f, 1f)

        val prevX = primaryX
        val prevY = primaryY
        primaryX += (targetX - primaryX) * lerpRate
        primaryY += (targetY - primaryY) * lerpRate
        val moved = hypot(primaryX - prevX, primaryY - prevY)
        if (moved > 1.5f && config.trailLength > 0.02f) {
            val tp = trail[trailHead]
            tp.x = primaryX; tp.y = primaryY; tp.alpha = 1f
            trailHead = (trailHead + 1) % MAX_TRAIL
            if (config.style == CursorStyle.PARTICLE && config.particleDensity > 0.2f && moved > 6f) {
                spawnBurst(primaryX, primaryY, 1)
            }
        }

        val alphaMul = (config.transparency * 255f).toInt().coerceIn(40, 255)
        val primary = config.primaryColor()
        val secondary = config.secondaryColor()
        val glow = config.glowColor()
        val trailCol = config.trailColor()
        val density = resources.displayMetrics.density
        val baseSize = 18f * density * config.sizeScale

        // 1. Movement trail
        val trailFade = (1.6f / config.trailLength.coerceAtLeast(0.18f)) * dt
        strokePaint.strokeWidth = (3.5f * density * config.sizeScale).coerceAtLeast(1.5f)
        for (i in 0 until MAX_TRAIL) {
            val tp = trail[i]
            if (tp.alpha <= 0.01f) continue
            tp.alpha = (tp.alpha - trailFade).coerceAtLeast(0f)
            fillPaint.color = withAlpha(trailCol, (tp.alpha * 115f * config.transparency).toInt())
            canvas.drawCircle(tp.x, tp.y, (baseSize * 0.22f) * tp.alpha + 1.5f, fillPaint)
        }

        // 2. Click / teleport rings
        strokePaint.strokeWidth = (2.4f * density).coerceAtLeast(1.6f)
        var activeEffects = moved > 0.6f || teleportFlash > 0.01f
        if (teleportFlash > 0f) teleportFlash = (teleportFlash - dt * 3.5f).coerceAtLeast(0f)

        for (r in rings) {
            if (r.progress >= 1f) continue
            activeEffects = true
            r.progress = (r.progress + dt * 2.4f * config.animationSpeed).coerceAtMost(1f)
            val rad = baseSize * (0.45f + r.progress * 2.1f)
            strokePaint.color = withAlpha(r.color, ((1f - r.progress) * 210f * config.transparency).toInt())
            canvas.drawCircle(r.x, r.y, rad, strokePaint)
        }

        // 3. Particle bursts
        for (p in particles) {
            if (p.life <= 0f) continue
            activeEffects = true
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.vx *= 0.92f
            p.vy *= 0.92f
            p.life = (p.life - dt * 2.2f).coerceAtLeast(0f)
            fillPaint.color = withAlpha(primary, (p.life * 220f * config.transparency).toInt())
            canvas.drawCircle(p.x, p.y, (2.2f * density * p.life).coerceAtLeast(1f), fillPaint)
        }

        // 4. Decorative visual companion cursors (clearly smaller/lighter than the authoritative pointer)
        val extraCount = (config.visualCursorCount - 1).coerceIn(0, MAX_COMPANIONS)
        val tSec = now / 1000f
        for (i in 0 until extraCount) {
            val orbitA = tSec * (0.9f + i * 0.25f) * config.animationSpeed + compPhase[i]
            val orbitR = baseSize * (1.8f + i * 0.55f)
            val desiredX = primaryX + cos(orbitA) * orbitR
            val desiredY = primaryY + sin(orbitA) * orbitR
            compX[i] += (desiredX - compX[i]) * (lerpRate * 0.7f)
            compY[i] += (desiredY - compY[i]) * (lerpRate * 0.7f)
            drawPointer(canvas, compX[i], compY[i], baseSize * 0.62f, secondary, glow, secondary, (alphaMul * 0.45f).toInt(), authoritative = false)
            activeEffects = true
        }

        // 5. Authoritative action pointer (clear halo + crisp primary silhouette)
        if (config.glowIntensity > 0.05f) {
            fillPaint.color = withAlpha(glow, (58f * config.glowIntensity * config.transparency).toInt().coerceIn(0, 120))
            canvas.drawCircle(primaryX, primaryY, baseSize * (0.95f + teleportFlash * 0.6f), fillPaint)
        }
        drawPointer(canvas, primaryX, primaryY, baseSize, primary, glow, secondary, alphaMul, authoritative = true)

        // 6. Action label pill (synchronised with actual status)
        if (config.showActionLabels && actionLabel.isNotBlank()) {
            labelPaint.textSize = 11.5f * density
            val textW = labelPaint.measureText(actionLabel)
            val padH = 9f * density
            val padV = 5f * density
            val left = (primaryX + baseSize * 0.7f).coerceIn(8f, (width - textW - padH * 2 - 8f).coerceAtLeast(8f))
            val top = (primaryY + baseSize * 0.65f).coerceIn(8f, (height - labelPaint.textSize - padV * 2 - 8f).coerceAtLeast(8f))
            pillRect.set(left, top, left + textW + padH * 2, top + labelPaint.textSize + padV * 2)
            bgPillPaint.color = Color.argb((215 * config.transparency).toInt(), 17, 17, 17)
            canvas.drawRoundRect(pillRect, 10f * density, 10f * density, bgPillPaint)
            strokePaint.strokeWidth = 1f * density
            strokePaint.color = withAlpha(primary, 95)
            canvas.drawRoundRect(pillRect, 10f * density, 10f * density, strokePaint)
            labelPaint.color = Color.WHITE
            canvas.drawText(actionLabel, left + padH, top + padV + labelPaint.textSize * 0.85f, labelPaint)
        }

        if ((activeEffects || keepAliveInPlayground || extraCount > 0 || actionState == CursorActionState.TYPING) && isAttachedToWindow) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawPointer(
        canvas: Canvas, x: Float, y: Float, size: Float,
        primary: Int, glow: Int, secondary: Int, alpha: Int, authoritative: Boolean,
    ) {
        val cPrimary = withAlpha(primary, alpha)
        val cSec = withAlpha(secondary, alpha)
        when (config.style) {
            CursorStyle.CUSTOM -> {
                val bmp = customBitmap
                if (bmp != null) {
                    val half = size * 0.65f
                    pillRect.set(x - half * 0.3f, y - half * 0.3f, x + half * 1.4f, y + half * 1.4f)
                    fillPaint.alpha = alpha
                    canvas.drawBitmap(bmp, null, pillRect, fillPaint)
                    fillPaint.alpha = 255
                } else drawClassicArrow(canvas, x, y, size, cPrimary, cSec)
            }
            CursorStyle.CLASSIC -> drawClassicArrow(canvas, x, y, size, cPrimary, cSec)
            CursorStyle.NEON -> {
                strokePaint.strokeWidth = (size * 0.16f).coerceAtLeast(2f)
                strokePaint.color = withAlpha(glow, (alpha * 0.45f).toInt())
                buildArrowPath(x, y, size)
                canvas.drawPath(pointerPath, strokePaint)
                strokePaint.strokeWidth = (size * 0.08f).coerceAtLeast(1.4f)
                strokePaint.color = cPrimary
                canvas.drawPath(pointerPath, strokePaint)
            }
            CursorStyle.GLASS -> {
                buildArrowPath(x, y, size)
                fillPaint.color = withAlpha(primary, (alpha * 0.42f).toInt())
                canvas.drawPath(pointerPath, fillPaint)
                strokePaint.strokeWidth = 1.6f
                strokePaint.color = withAlpha(Color.WHITE, (alpha * 0.85f).toInt())
                canvas.drawPath(pointerPath, strokePaint)
            }
            CursorStyle.HOLOGRAPHIC -> {
                strokePaint.strokeWidth = 1.6f
                strokePaint.color = cPrimary
                canvas.drawCircle(x, y, size * 0.56f, strokePaint)
                canvas.drawLine(x - size * 0.8f, y, x + size * 0.8f, y, strokePaint)
                canvas.drawLine(x, y - size * 0.8f, x, y + size * 0.8f, strokePaint)
                fillPaint.color = cPrimary
                canvas.drawCircle(x, y, size * 0.14f, fillPaint)
            }
            CursorStyle.ENERGY -> {
                pointerPath.reset()
                pointerPath.moveTo(x, y)
                pointerPath.lineTo(x + size * 0.35f, y + size * 0.95f)
                pointerPath.lineTo(x + size * 0.55f, y + size * 0.55f)
                pointerPath.lineTo(x + size * 0.95f, y + size * 0.35f)
                pointerPath.close()
                fillPaint.color = cPrimary
                canvas.drawPath(pointerPath, fillPaint)
                strokePaint.strokeWidth = 2f
                strokePaint.color = withAlpha(glow, alpha)
                canvas.drawCircle(x, y, size * 0.25f, strokePaint)
            }
            CursorStyle.PARTICLE -> {
                fillPaint.color = cPrimary
                canvas.drawCircle(x, y, size * 0.22f, fillPaint)
                strokePaint.strokeWidth = 1.5f
                strokePaint.color = cSec
                canvas.drawCircle(x, y, size * 0.52f, strokePaint)
            }
            CursorStyle.CIRCULAR -> {
                strokePaint.strokeWidth = (size * 0.12f).coerceAtLeast(1.6f)
                strokePaint.color = cPrimary
                canvas.drawCircle(x, y, size * 0.48f, strokePaint)
                fillPaint.color = cPrimary
                canvas.drawCircle(x, y, size * 0.14f, fillPaint)
            }
            CursorStyle.MINIMAL -> {
                fillPaint.color = cPrimary
                canvas.drawCircle(x, y, size * 0.24f, fillPaint)
            }
            CursorStyle.CYBER -> {
                val s = size * 0.55f
                strokePaint.strokeWidth = 2f
                strokePaint.color = cPrimary
                canvas.drawLine(x, y, x + s, y, strokePaint)
                canvas.drawLine(x, y, x, y + s, strokePaint)
                canvas.drawLine(x, y, x + s * 1.15f, y + s * 1.15f, strokePaint)
                fillPaint.color = cSec
                canvas.drawCircle(x + s * 1.15f, y + s * 1.15f, size * 0.12f, fillPaint)
            }
            CursorStyle.FUTURISTIC_AI -> {
                buildArrowPath(x, y, size * 1.05f)
                fillPaint.color = withAlpha(Color.rgb(12, 12, 14), alpha)
                canvas.drawPath(pointerPath, fillPaint)
                strokePaint.strokeWidth = (size * 0.09f).coerceAtLeast(1.6f)
                strokePaint.color = cPrimary
                canvas.drawPath(pointerPath, strokePaint)
                if (authoritative) {
                    fillPaint.color = cPrimary
                    canvas.drawCircle(x + size * 0.30f, y + size * 0.40f, size * 0.11f, fillPaint)
                }
            }
        }
    }

    private fun drawClassicArrow(canvas: Canvas, x: Float, y: Float, size: Float, fill: Int, stroke: Int) {
        buildArrowPath(x, y, size)
        fillPaint.color = fill
        canvas.drawPath(pointerPath, fillPaint)
        strokePaint.strokeWidth = 1.5f
        strokePaint.color = stroke
        canvas.drawPath(pointerPath, strokePaint)
    }

    private fun buildArrowPath(x: Float, y: Float, size: Float) {
        pointerPath.reset()
        pointerPath.moveTo(x, y)
        pointerPath.lineTo(x + size * 0.18f, y + size * 0.96f)
        pointerPath.lineTo(x + size * 0.42f, y + size * 0.68f)
        pointerPath.lineTo(x + size * 0.88f, y + size * 0.62f)
        pointerPath.close()
    }

    private fun withAlpha(c: Int, a: Int) = Color.argb(a.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))

    companion object {
        private const val MAX_TRAIL = 28
        private const val MAX_RINGS = 6
        private const val MAX_PARTICLES = 40
        private const val MAX_COMPANIONS = 5
    }
}
