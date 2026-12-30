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
import com.anamol.jarvis.orb.OrbConfig
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Purpose-driven Multi-Cursor renderer (v0.5.0).
 *
 * Key upgrades over v0.4.0:
 * - Zero continuous circling/orbiting: cursors ONLY move toward genuine targets or assigned tasks.
 * - Zero idle redraw loops: stops calling `postInvalidateOnAnimation()` once settled and effects fade.
 * - Task-assigned parallel cursors: each active [CursorTaskDescriptor] renders in its own distinct
 *   color (Silver, Blue, Purple, Cyan, Green) with a compact status label, then merges smoothly back
 *   to the primary pointer when tasks finish.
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

    /** True only inside the Cursor Studio playground so the user can see the resting pointer. */
    var keepAliveInPlayground: Boolean = false

    private class TrailPoint(var x: Float = 0f, var y: Float = 0f, var alpha: Float = 0f, var color: Int = Color.WHITE)
    private class ClickRing(var x: Float = 0f, var y: Float = 0f, var progress: Float = 2f, var color: Int = Color.WHITE)
    private class Particle(var x: Float = 0f, var y: Float = 0f, var vx: Float = 0f, var vy: Float = 0f, var life: Float = 0f, var color: Int = Color.WHITE)
    private class TaskCursorState(
        var x: Float,
        var y: Float,
        var targetX: Float,
        var targetY: Float,
        var color: Int,
        var label: String,
        var status: CursorActionState,
        var merging: Boolean = false,
    )

    private var primaryX = 220f
    private var primaryY = 260f
    private var targetX = 220f
    private var targetY = 260f
    private var teleportFlash = 0f
    private var idleAlpha = 1f
    private var lastActivityMs = SystemClock.uptimeMillis()
    private var lastFrameMs = SystemClock.uptimeMillis()

    // Task-driven secondary cursors (keyed by cursorId). NEVER continuously orbit!
    private val taskCursors = LinkedHashMap<String, TaskCursorState>()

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
        color = Color.argb(220, 14, 14, 18)
    }
    private val pointerPath = Path()
    private val pillRect = RectF()
    private var customBitmap: Bitmap? = null
    private var loadedCustomFile = ""

    private val cursorDir: File get() = File(context.applicationContext.filesDir, "cursors")

    private fun reloadCustomBitmap() {
        val fileName = config.customImageFile
        if (config.style != CursorStyle.CUSTOM || fileName.isBlank()) {
            loadedCustomFile = ""
            customBitmap = null
            return
        }
        if (fileName == loadedCustomFile) return
        loadedCustomFile = fileName
        val file = File(cursorDir, fileName)
        customBitmap = if (file.exists() && file.isFile) {
            runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
        } else null
    }

    /** Returns count of currently rendered secondary task cursors (used by tests & monitor). */
    fun activeTaskCursorCount(): Int = taskCursors.count { !it.value.merging }

    /**
     * Synchronizes active task-assigned cursors. Removed cursors smoothly merge back into
     * the authoritative primary pointer rather than lingering or orbiting.
     */
    fun setActiveCursorTasks(tasks: List<CursorTaskDescriptor>) {
        val w = width.takeIf { it > 0 }?.toFloat() ?: 720f
        val h = height.takeIf { it > 0 }?.toFloat() ?: 1280f
        val limit = (config.visualCursorCount - 1).coerceIn(0, MAX_TASK_CURSORS)
        val secondary = tasks.filterNot { it.isPrimary }.take(limit)
        val keepIds = HashSet<String>(secondary.size)

        secondary.forEach { d ->
            keepIds.add(d.cursorId)
            val tx = (d.targetXNorm.coerceIn(0.08f, 0.92f)) * w
            val ty = (d.targetYNorm.coerceIn(0.08f, 0.92f)) * h
            val col = OrbConfig.safeParseColor(d.colorHex, 0xFF3B82F6.toInt())
            val existing = taskCursors[d.cursorId]
            if (existing == null) {
                taskCursors[d.cursorId] = TaskCursorState(primaryX, primaryY, tx, ty, col, d.label, d.status, merging = false)
            } else {
                existing.targetX = tx
                existing.targetY = ty
                existing.color = col
                existing.label = d.label
                existing.status = d.status
                existing.merging = false
            }
        }

        taskCursors.entries.forEach { (id, st) ->
            if (id !in keepIds) {
                st.merging = true
                st.targetX = primaryX
                st.targetY = primaryY
            }
        }

        tasks.firstOrNull { it.isPrimary }?.let { primary ->
            moveTo(
                primary.targetXNorm.coerceIn(0.08f, 0.92f) * w,
                primary.targetYNorm.coerceIn(0.08f, 0.92f) * h,
                primary.status,
                primary.label,
            )
        }
        markActive()
        invalidate()
    }

    /** Moves the authoritative pointer purposefully toward ([x], [y]). */
    fun moveTo(x: Float, y: Float, state: CursorActionState = CursorActionState.MOVING, label: String = state.label) {
        actionState = state
        actionLabel = label
        markActive()
        if (config.teleportTransitions && hypot(x - primaryX, y - primaryY) > 120f) {
            spawnRing(primaryX, primaryY, config.glowColor())
            primaryX = x
            primaryY = y
            teleportFlash = 1f
            spawnBurst(x, y, 6, config.primaryColor())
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
        markActive()
        actionState = if (doubleClick) CursorActionState.DOUBLE_CLICKING else CursorActionState.CLICKING
        actionLabel = label.ifBlank { actionState.label }
        spawnRing(x, y, config.primaryColor())
        if (doubleClick) spawnRing(x, y, config.glowColor())
        spawnBurst(x, y, if (doubleClick) 12 else 8, config.primaryColor())
        invalidate()
    }

    fun setState(state: CursorActionState, label: String = state.label) {
        actionState = state
        actionLabel = label
        markActive()
        if (state == CursorActionState.COMPLETED) {
            spawnRing(primaryX, primaryY, 0xFF10B981.toInt())
            spawnBurst(primaryX, primaryY, 10, 0xFF10B981.toInt())
        } else if (state == CursorActionState.ERROR) {
            spawnRing(primaryX, primaryY, 0xFF64748B.toInt())
        }
        invalidate()
    }

    private fun markActive() {
        lastActivityMs = SystemClock.uptimeMillis()
        idleAlpha = 1f
    }

    private fun spawnRing(x: Float, y: Float, color: Int) {
        val r = rings[ringHead]
        r.x = x; r.y = y; r.progress = 0f; r.color = color
        ringHead = (ringHead + 1) % MAX_RINGS
    }

    private fun spawnBurst(x: Float, y: Float, requested: Int, color: Int) {
        val qualityMul = config.quality.particleMultiplier
        val maxAllowed = (performanceMode.maxParticles * config.particleDensity * qualityMul).toInt().coerceAtLeast(0)
        val count = requested.coerceAtMost(maxAllowed / 2 + 2)
        if (config.particleDensity <= 0.05f || count <= 0 || qualityMul <= 0.01f) return
        for (i in 0 until count) {
            val angle = (i * 2.0 * PI / count) + (SystemClock.uptimeMillis() % 100) * 0.05
            val speed = 60f + (i % 4) * 32f
            val p = particles[particleHead]
            p.x = x; p.y = y
            p.vx = (cos(angle) * speed).toFloat()
            p.vy = (sin(angle) * speed).toFloat()
            p.life = 1f
            p.color = color
            particleHead = (particleHead + 1) % MAX_PARTICLES
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (oldw == 0 && oldh == 0) {
            primaryX = w * 0.5f
            primaryY = h * 0.45f
            targetX = primaryX
            targetY = primaryY
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!config.masterEnabled || width <= 0 || height <= 0) return

        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastFrameMs).coerceIn(1L, 50L)) / 1000f
        lastFrameMs = now
        val lerpRate = (1f - exp(-12f * config.animationSpeed * dt)).coerceIn(0.1f, 1f)

        val prevX = primaryX
        val prevY = primaryY
        primaryX += (targetX - primaryX) * lerpRate
        primaryY += (targetY - primaryY) * lerpRate
        val moved = hypot(primaryX - prevX, primaryY - prevY)
        val remainingDist = hypot(targetX - primaryX, targetY - primaryY)
        val effectiveTrailLen = config.trailLength * config.quality.trailMultiplier

        if (moved > 1.5f && effectiveTrailLen > 0.02f) {
            val tp = trail[trailHead]
            tp.x = primaryX; tp.y = primaryY; tp.alpha = 1f; tp.color = config.trailColor()
            trailHead = (trailHead + 1) % MAX_TRAIL
            if (config.style == CursorStyle.PARTICLE && config.particleDensity > 0.25f && moved > 6f) {
                spawnBurst(primaryX, primaryY, 1, config.primaryColor())
            }
        }

        // Smooth idle fade-out when not in playground and no active task is running.
        val isIdle = actionState == CursorActionState.IDLE && taskCursors.isEmpty() && remainingDist <= 1.0f
        var activeEffects = remainingDist > 0.8f || teleportFlash > 0.01f
        if (!keepAliveInPlayground && isIdle) {
            val idleDur = now - lastActivityMs
            if (idleDur > config.idleHideMs * 0.55f) {
                idleAlpha = (idleAlpha - dt * 2.2f).coerceAtLeast(0f)
                if (idleAlpha > 0f) activeEffects = true
            }
        } else {
            idleAlpha = 1f
        }
        if (idleAlpha <= 0.01f && !keepAliveInPlayground && taskCursors.isEmpty()) return

        val alphaMul = (config.transparency * idleAlpha * 255f).toInt().coerceIn(0, 255)
        val primary = config.primaryColor()
        val secondary = config.secondaryColor()
        val glow = config.glowColor()
        val density = resources.displayMetrics.density
        val baseSize = 18f * density * config.sizeScale

        // 1. Purposeful movement trails
        val trailFade = (1.8f / effectiveTrailLen.coerceAtLeast(0.18f)) * dt
        for (i in 0 until MAX_TRAIL) {
            val tp = trail[i]
            if (tp.alpha <= 0.01f) continue
            activeEffects = true
            tp.alpha = (tp.alpha - trailFade).coerceAtLeast(0f)
            fillPaint.color = withAlpha(tp.color, (tp.alpha * 110f * config.transparency * idleAlpha).toInt())
            canvas.drawCircle(tp.x, tp.y, (baseSize * 0.20f) * tp.alpha + 1.4f, fillPaint)
        }

        // 2. Click / target rings
        strokePaint.strokeWidth = (2.4f * density).coerceAtLeast(1.6f)
        if (teleportFlash > 0f) teleportFlash = (teleportFlash - dt * 3.5f).coerceAtLeast(0f)
        for (r in rings) {
            if (r.progress >= 1f) continue
            activeEffects = true
            r.progress = (r.progress + dt * 2.6f * config.animationSpeed).coerceAtMost(1f)
            val rad = baseSize * (0.45f + r.progress * 2.0f)
            strokePaint.color = withAlpha(r.color, ((1f - r.progress) * 205f * config.transparency).toInt())
            canvas.drawCircle(r.x, r.y, rad, strokePaint)
        }

        // 3. Particle bursts
        for (p in particles) {
            if (p.life <= 0f) continue
            activeEffects = true
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.vx *= 0.91f
            p.vy *= 0.91f
            p.life = (p.life - dt * 2.3f).coerceAtLeast(0f)
            fillPaint.color = withAlpha(p.color, (p.life * 215f * config.transparency).toInt())
            canvas.drawCircle(p.x, p.y, (2.2f * density * p.life).coerceAtLeast(1f), fillPaint)
        }

        // 4. Task-assigned Multi-Cursor pointers (distinct color per task, merge back when done)
        val iter = taskCursors.entries.iterator()
        while (iter.hasNext()) {
            val st = iter.next().value
            if (st.merging) {
                st.targetX = primaryX
                st.targetY = primaryY
            }
            val cxPrev = st.x
            val cyPrev = st.y
            st.x += (st.targetX - st.x) * (lerpRate * 0.9f)
            st.y += (st.targetY - st.y) * (lerpRate * 0.9f)
            val cMoved = hypot(st.x - cxPrev, st.y - cyPrev)
            val cRem = hypot(st.targetX - st.x, st.targetY - st.y)
            if (cMoved > 1.8f && effectiveTrailLen > 0.05f) {
                val tp = trail[trailHead]
                tp.x = st.x; tp.y = st.y; tp.alpha = 0.85f; tp.color = st.color
                trailHead = (trailHead + 1) % MAX_TRAIL
            }
            if (st.merging && cRem < 6f) {
                iter.remove()
                continue
            }
            if (cRem > 1.0f || st.merging) activeEffects = true
            if (config.quality.drawGlow && config.glowIntensity > 0.05f) {
                fillPaint.color = withAlpha(st.color, (48f * config.glowIntensity * config.transparency).toInt().coerceIn(0, 110))
                canvas.drawCircle(st.x, st.y, baseSize * 0.72f, fillPaint)
            }
            drawPointer(canvas, st.x, st.y, baseSize * 0.82f, st.color, st.color, st.color, (alphaMul * 0.92f).toInt(), authoritative = false)
            if (config.showActionLabels && st.label.isNotBlank() && !st.merging) {
                drawPill(canvas, st.x + baseSize * 0.55f, st.y + baseSize * 0.45f, st.label.take(26), st.color, density, config.transparency * 0.92f)
            }
        }

        // 5. Primary authoritative action pointer
        if (config.quality.drawGlow && config.glowIntensity > 0.05f) {
            fillPaint.color = withAlpha(glow, (55f * config.glowIntensity * config.transparency * idleAlpha).toInt().coerceIn(0, 120))
            canvas.drawCircle(primaryX, primaryY, baseSize * (0.95f + teleportFlash * 0.55f), fillPaint)
        }
        drawPointer(canvas, primaryX, primaryY, baseSize, primary, glow, secondary, alphaMul, authoritative = true)

        // 6. Primary status pill
        if (config.showActionLabels && actionLabel.isNotBlank() && idleAlpha > 0.1f) {
            drawPill(canvas, primaryX + baseSize * 0.7f, primaryY + baseSize * 0.65f, actionLabel.take(36), primary, density, config.transparency * idleAlpha)
        }

        // Only continue animating while actually moving or fading — NEVER spin endlessly when idle.
        if (activeEffects && isAttachedToWindow) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawPill(canvas: Canvas, rawX: Float, rawY: Float, text: String, accent: Int, density: Float, alpha: Float) {
        labelPaint.textSize = 11f * density
        val textW = labelPaint.measureText(text)
        val padH = 9f * density
        val padV = 5f * density
        val left = rawX.coerceIn(8f, (width - textW - padH * 2 - 8f).coerceAtLeast(8f))
        val top = rawY.coerceIn(8f, (height - labelPaint.textSize - padV * 2 - 8f).coerceAtLeast(8f))
        pillRect.set(left, top, left + textW + padH * 2, top + labelPaint.textSize + padV * 2)
        bgPillPaint.color = Color.argb((215 * alpha).toInt().coerceIn(0, 255), 14, 14, 18)
        canvas.drawRoundRect(pillRect, 10f * density, 10f * density, bgPillPaint)
        strokePaint.strokeWidth = 1f * density
        strokePaint.color = withAlpha(accent, (115 * alpha).toInt().coerceIn(0, 255))
        canvas.drawRoundRect(pillRect, 10f * density, 10f * density, strokePaint)
        labelPaint.color = withAlpha(Color.WHITE, (245 * alpha).toInt().coerceIn(0, 255))
        canvas.drawText(text, left + padH, top + padV + labelPaint.textSize * 0.85f, labelPaint)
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
                fillPaint.color = withAlpha(Color.rgb(12, 12, 16), alpha)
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
        private const val MAX_TASK_CURSORS = 4
    }
}
