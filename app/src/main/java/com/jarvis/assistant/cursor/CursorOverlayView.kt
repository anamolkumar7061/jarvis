package com.jarvis.assistant.cursor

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
import com.jarvis.assistant.orb.OrbConfig
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Upgraded Multi-Cursor renderer (v0.6.1 + PART B).
 * Uses [CursorMovementEngine] + [CursorPathfinder] for smooth accelerated/decelerated Bezier
 * interpolation, [CursorAnimationEngine] for zero-loop lifecycle fades, distinct interaction
 * animations (Single Click pulse, Double Click dual ring, Long Press progress arc, Scroll chevron,
 * Typing keystroke bar, Drag tether, Text Selection highlight, Hover ring), 6 Shapes + 11 Styles,
 * per-cursor multi-cursor identities, and hardware-accelerated zero-idle-loop rendering.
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

    private val movementEngine = CursorMovementEngine()
    private val animator = CursorAnimationEngine()
    private val perfController = CursorPerformanceController()

    private class TrailPoint(var x: Float = 0f, var y: Float = 0f, var alpha: Float = 0f, var color: Int = Color.WHITE)
    private class ClickRing(var x: Float = 0f, var y: Float = 0f, var progress: Float = 2f, var color: Int = Color.WHITE, var delaySec: Float = 0f)
    private class Particle(var x: Float = 0f, var y: Float = 0f, var vx: Float = 0f, var vy: Float = 0f, var life: Float = 0f, var color: Int = Color.WHITE)
    private class TaskCursorState(
        var x: Float,
        var y: Float,
        var targetX: Float,
        var targetY: Float,
        var color: Int,
        var label: String,
        var agentName: String = "",
        var shape: CursorShape = CursorShape.CLASSIC_POINTER,
        var style: CursorStyle = CursorStyle.FUTURISTIC_AI,
        var status: CursorActionState,
        var sizeScale: Float = 1.0f,
        var visible: Boolean = true,
        var progressPct: Int = 0,
        var merging: Boolean = false,
    )

    private var primaryX = 220f
    private var primaryY = 260f
    private var moveStartX = 220f
    private var moveStartY = 260f
    private var targetX = 220f
    private var targetY = 260f
    private var moveElapsedMs = 0L
    private var moveDurationMs = 200L
    private var moveMode: CursorMovementMode = CursorMovementMode.ADAPTIVE
    private var activePlannedPath: CursorPlannedPath? = null
    private var isMoving = false

    private var teleportFlash = 0f
    private var clickPulse = 0f
    private var longPressTimer = 0f
    private var scrollTimer = 0f
    private var scrollDir = "down"
    private var typingTimer = 0f
    private var pulsePhase = 0f
    private var lastFrameMs = SystemClock.uptimeMillis()

    // Task-driven secondary cursors (keyed by cursorId). NEVER continuously orbit!
    private val taskCursors = LinkedHashMap<String, TaskCursorState>()

    // Pre-allocated ring buffers (zero per-frame heap allocations).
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

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        animator.onKeepVisible()
    }

    private fun reloadCustomBitmap() {
        val fileName = config.customImageFile
        if ((config.style != CursorStyle.CUSTOM && config.shape != CursorShape.CUSTOM_IMAGE) || fileName.isBlank()) {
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

    fun activeTaskCursorCount(): Int = taskCursors.count { !it.value.merging }

    fun setHighlightBox(bounds: CursorWordBounds?) {
        animator.setHighlight(bounds)
        invalidate()
    }

    fun setDragAnchor(x: Float?, y: Float?) {
        animator.setDragAnchor(x, y)
        if (x != null && y != null && config.showRipple) {
            spawnRing(x, y, config.secondaryColor())
        }
        invalidate()
    }

    fun releaseDrag(x: Float = primaryX, y: Float = primaryY) {
        animator.setDragAnchor(null, null)
        if (config.showRipple) spawnRing(x, y, config.glowColor())
        spawnBurst(x, y, 8, config.glowColor())
        setState(CursorActionState.COMPLETED, "Drag Released")
    }

    fun startFadeOut(durationMs: Long) {
        val effectiveFade = if (config.showFadeTransition) durationMs else 50L
        animator.startFadeOut(effectiveFade)
        invalidate()
    }

    fun resetEffects() {
        isMoving = false
        activePlannedPath = null
        clickPulse = 0f
        longPressTimer = 0f
        scrollTimer = 0f
        typingTimer = 0f
        teleportFlash = 0f
        taskCursors.clear()
        trail.forEach { it.alpha = 0f }
        rings.forEach { it.progress = 2f; it.delaySec = 0f }
        particles.forEach { it.life = 0f }
        animator.resetImmediate()
        actionState = CursorActionState.IDLE
        actionLabel = ""
        invalidate()
    }

    fun setActiveCursorTasks(tasks: List<CursorTaskDescriptor>) {
        val w = width.takeIf { it > 0 }?.toFloat() ?: 720f
        val h = height.takeIf { it > 0 }?.toFloat() ?: 1280f
        val limit = (config.visualCursorCount - 1).coerceIn(0, MAX_TASK_CURSORS)
        val secondary = tasks.filterNot { it.isPrimary }.take(limit)
        val keepIds = HashSet<String>(secondary.size)

        if (tasks.isNotEmpty()) animator.onKeepVisible()

        secondary.forEach { d ->
            keepIds.add(d.cursorId)
            val tx = movementEngine.clampX(d.targetXNorm * w, w)
            val ty = movementEngine.clampY(d.targetYNorm * h, h)
            val col = OrbConfig.safeParseColor(d.colorHex, 0xFF3B82F6.toInt())
            val resolvedShape = d.shape ?: CursorShape.CLASSIC_POINTER
            val resolvedStyle = d.style ?: resolvedShape.defaultStyle
            val existing = taskCursors[d.cursorId]
            if (existing == null) {
                taskCursors[d.cursorId] = TaskCursorState(
                    x = primaryX,
                    y = primaryY,
                    targetX = tx,
                    targetY = ty,
                    color = col,
                    label = d.label,
                    agentName = d.agentName,
                    shape = resolvedShape,
                    style = resolvedStyle,
                    status = d.status,
                    sizeScale = d.sizeScale.coerceIn(0.55f, 1.8f),
                    visible = d.visible,
                    progressPct = d.progressPct,
                    merging = d.status == CursorActionState.COMPLETED || d.status == CursorActionState.CANCELLED,
                )
            } else {
                existing.targetX = tx
                existing.targetY = ty
                existing.color = col
                existing.label = d.label
                existing.agentName = d.agentName
                existing.shape = resolvedShape
                existing.style = resolvedStyle
                existing.status = d.status
                existing.sizeScale = d.sizeScale.coerceIn(0.55f, 1.8f)
                existing.visible = d.visible
                existing.progressPct = d.progressPct
                existing.merging = d.status == CursorActionState.COMPLETED || d.status == CursorActionState.CANCELLED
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
            val pLabel = if (primary.progressPct in 1..99) "${primary.label} (${primary.progressPct}%)" else primary.label
            moveTo(
                movementEngine.clampX(primary.targetXNorm * w, w),
                movementEngine.clampY(primary.targetYNorm * h, h),
                primary.status,
                pLabel,
            )
        }
        invalidate()
    }

    /** Moves the authoritative pointer purposefully along [plannedPath] / [mode]'s easing curve toward ([x], [y]). */
    fun moveTo(
        x: Float,
        y: Float,
        state: CursorActionState = CursorActionState.MOVING,
        label: String = state.label,
        durationMs: Long = config.effectiveMoveDurationMs(),
        mode: CursorMovementMode = config.movementMode,
        plannedPath: CursorPlannedPath? = null,
    ) {
        val w = width.takeIf { it > 0 }?.toFloat() ?: 720f
        val h = height.takeIf { it > 0 }?.toFloat() ?: 1280f
        val cx = movementEngine.clampX(x, w)
        val cy = movementEngine.clampY(y, h)
        actionState = state
        actionLabel = label
        animator.onKeepVisible()
        lastFrameMs = SystemClock.uptimeMillis()

        if ((config.teleportTransitions || mode == CursorMovementMode.INSTANT) && hypot(cx - primaryX, cy - primaryY) > 120f) {
            if (config.showRipple) spawnRing(primaryX, primaryY, config.glowColor())
            primaryX = cx
            primaryY = cy
            targetX = cx
            targetY = cy
            activePlannedPath = null
            isMoving = false
            teleportFlash = 1f
            spawnBurst(cx, cy, 6, config.primaryColor())
        } else {
            moveStartX = primaryX
            moveStartY = primaryY
            targetX = cx
            targetY = cy
            moveElapsedMs = 0L
            moveDurationMs = durationMs.coerceIn(16L, 1200L)
            moveMode = mode
            activePlannedPath = plannedPath
            isMoving = hypot(cx - primaryX, cy - primaryY) > 0.5f
        }
        invalidate()
    }

    fun triggerClick(
        x: Float = targetX,
        y: Float = targetY,
        doubleClick: Boolean = false,
        label: String = "",
        plannedPath: CursorPlannedPath? = null,
    ) {
        val w = width.takeIf { it > 0 }?.toFloat() ?: 720f
        val h = height.takeIf { it > 0 }?.toFloat() ?: 1280f
        val cx = movementEngine.clampX(x, w)
        val cy = movementEngine.clampY(y, h)
        moveTo(
            cx,
            cy,
            if (doubleClick) CursorActionState.DOUBLE_CLICKING else CursorActionState.CLICKING,
            label.ifBlank { actionState.label },
            durationMs = (config.effectiveMoveDurationMs() * 0.65f).toLong().coerceAtLeast(16L),
            plannedPath = plannedPath,
        )
        if (config.showClickPulse) clickPulse = 1f
        if (config.showRipple) {
            spawnRing(cx, cy, config.primaryColor(), delaySec = 0f)
            if (doubleClick) {
                spawnRing(cx, cy, config.glowColor(), delaySec = 0.14f)
            }
        }
        spawnBurst(cx, cy, ((if (doubleClick) 12 else 7) * config.effectIntensity).toInt(), config.primaryColor())
        invalidate()
    }

    fun triggerLongPress(x: Float = targetX, y: Float = targetY, label: String = "Long Press") {
        val w = width.takeIf { it > 0 }?.toFloat() ?: 720f
        val h = height.takeIf { it > 0 }?.toFloat() ?: 1280f
        val cx = movementEngine.clampX(x, w)
        val cy = movementEngine.clampY(y, h)
        moveTo(cx, cy, CursorActionState.LONG_PRESSING, label)
        longPressTimer = 1f
        if (config.showRipple) spawnRing(cx, cy, config.secondaryColor())
        invalidate()
    }

    fun triggerScroll(x: Float = targetX, y: Float = targetY, direction: String = "down", label: String = "Scrolling…") {
        val w = width.takeIf { it > 0 }?.toFloat() ?: 720f
        val h = height.takeIf { it > 0 }?.toFloat() ?: 1280f
        val cx = movementEngine.clampX(x, w)
        val cy = movementEngine.clampY(y, h)
        scrollDir = direction
        scrollTimer = 1f
        moveTo(cx, cy, CursorActionState.SCROLLING, label)
        invalidate()
    }

    fun triggerTyping(x: Float = targetX, y: Float = targetY, label: String = "Typing…") {
        val w = width.takeIf { it > 0 }?.toFloat() ?: 720f
        val h = height.takeIf { it > 0 }?.toFloat() ?: 1280f
        val cx = movementEngine.clampX(x, w)
        val cy = movementEngine.clampY(y, h)
        typingTimer = 1f
        moveTo(cx, cy, CursorActionState.TYPING, label)
        invalidate()
    }

    fun setState(state: CursorActionState, label: String = state.label) {
        actionState = state
        actionLabel = label
        if (state != CursorActionState.IDLE) animator.onKeepVisible()
        if (state == CursorActionState.COMPLETED) {
            if (config.showClickPulse) clickPulse = 0.7f
            if (config.showRipple) spawnRing(primaryX, primaryY, 0xFF10B981.toInt())
            spawnBurst(primaryX, primaryY, (10 * config.effectIntensity).toInt(), 0xFF10B981.toInt())
        } else if (state == CursorActionState.ERROR) {
            if (config.showRipple) spawnRing(primaryX, primaryY, 0xFF64748B.toInt())
        }
        invalidate()
    }

    private fun spawnRing(x: Float, y: Float, color: Int, delaySec: Float = 0f) {
        val r = rings[ringHead]
        r.x = x; r.y = y; r.progress = 0f; r.color = color; r.delaySec = delaySec
        ringHead = (ringHead + 1) % MAX_RINGS
    }

    private fun spawnBurst(x: Float, y: Float, requested: Int, color: Int) {
        val maxAllowed = perfController.particleBudget(config, performanceMode)
        val count = requested.coerceIn(0, maxAllowed / 2 + 2)
        if (config.particleDensity <= 0.05f || config.effectIntensity <= 0.05f || count <= 0 || maxAllowed <= 0) return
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
        if (oldw == 0 && oldh == 0 && w > 0 && h > 0) {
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
        val dtMs = (now - lastFrameMs).coerceIn(1L, 64L)
        val dt = dtMs / 1000f
        lastFrameMs = now
        perfController.recordFrameTimeMs(dtMs)

        val prevX = primaryX
        val prevY = primaryY
        var activeEffects = false

        if (isMoving) {
            moveElapsedMs += dtMs
            val progress = (moveElapsedMs.toFloat() / moveDurationMs.toFloat()).coerceIn(0f, 1f)
            val (nx, ny) = movementEngine.interpolate(
                moveStartX,
                moveStartY,
                targetX,
                targetY,
                progress,
                moveMode,
                plannedPath = activePlannedPath,
                viewportW = width.toFloat(),
                viewportH = height.toFloat(),
            )
            primaryX = nx
            primaryY = ny
            if (progress >= 1f) {
                primaryX = targetX
                primaryY = targetY
                isMoving = false
                activePlannedPath = null
            } else {
                activeEffects = true
            }
        }

        if (animator.step(dtMs)) activeEffects = true
        val effectiveAlpha = if (keepAliveInPlayground && animator.alpha < 0.05f) 1f else animator.alpha
        if (effectiveAlpha <= 0.005f && !keepAliveInPlayground && taskCursors.isEmpty()) return

        val moved = hypot(primaryX - prevX, primaryY - prevY)
        val effectiveTrailLen = perfController.trailScale(config, performanceMode) * config.effectIntensity.coerceAtMost(1.25f)
        if (moved > 1.5f && effectiveTrailLen > 0.02f) {
            val tp = trail[trailHead]
            tp.x = primaryX; tp.y = primaryY; tp.alpha = 1f; tp.color = config.trailColor()
            trailHead = (trailHead + 1) % MAX_TRAIL
            if (config.style == CursorStyle.PARTICLE && config.particleDensity > 0.25f && moved > 6f) {
                spawnBurst(primaryX, primaryY, 1, config.primaryColor())
            }
        }

        if (teleportFlash > 0f) {
            teleportFlash = (teleportFlash - dt * 3.5f).coerceAtLeast(0f)
            if (teleportFlash > 0.01f) activeEffects = true
        }
        if (clickPulse > 0f) {
            clickPulse = (clickPulse - dt * 4.5f).coerceAtLeast(0f)
            if (clickPulse > 0.01f) activeEffects = true
        }
        if (longPressTimer > 0f) {
            longPressTimer = (longPressTimer - dt * 1.45f).coerceAtLeast(0f)
            if (longPressTimer > 0.01f) activeEffects = true
        }
        if (scrollTimer > 0f) {
            scrollTimer = (scrollTimer - dt * 2.2f).coerceAtLeast(0f)
            if (scrollTimer > 0.01f) activeEffects = true
        }
        if (typingTimer > 0f) {
            typingTimer = (typingTimer - dt * 2.5f).coerceAtLeast(0f)
            if (typingTimer > 0.01f) activeEffects = true
        }

        val alphaMul = (config.transparency * effectiveAlpha * 255f).toInt().coerceIn(0, 255)
        val primary = config.primaryColor()
        val secondary = config.secondaryColor()
        val glow = config.glowColor()
        val density = resources.displayMetrics.density
        val pulseScale = 1f - clickPulse * 0.16f
        val baseSize = 18f * density * config.sizeScale * animator.scale * pulseScale

        // 0. Word / Text-Selection highlight box
        animator.highlightBox?.let { wb ->
            pillRect.set(wb.left - 4f, wb.top - 2f, wb.right + 4f, wb.bottom + 2f)
            fillPaint.color = withAlpha(glow, (45f * effectiveAlpha * config.effectIntensity).toInt().coerceIn(0, 120))
            canvas.drawRoundRect(pillRect, 6f * density, 6f * density, fillPaint)
            strokePaint.strokeWidth = 1.6f * density
            strokePaint.color = withAlpha(glow, (190f * effectiveAlpha).toInt())
            canvas.drawRoundRect(pillRect, 6f * density, 6f * density, strokePaint)
        }

        // 0b. Drag tether line
        val dragX = animator.dragAnchorX
        val dragY = animator.dragAnchorY
        if (dragX != null && dragY != null) {
            strokePaint.strokeWidth = 2f * density
            strokePaint.color = withAlpha(secondary, (165f * effectiveAlpha).toInt())
            canvas.drawLine(dragX, dragY, primaryX, primaryY, strokePaint)
            fillPaint.color = withAlpha(secondary, (180f * effectiveAlpha).toInt())
            canvas.drawCircle(dragX, dragY, 4f * density, fillPaint)
        }

        // 1. Motion trails
        val trailFade = (1.8f / effectiveTrailLen.coerceAtLeast(0.18f)) * dt
        for (i in 0 until MAX_TRAIL) {
            val tp = trail[i]
            if (tp.alpha <= 0.01f) continue
            activeEffects = true
            tp.alpha = (tp.alpha - trailFade).coerceAtLeast(0f)
            fillPaint.color = withAlpha(tp.color, (tp.alpha * 110f * config.transparency * effectiveAlpha * config.effectIntensity).toInt().coerceIn(0, 180))
            canvas.drawCircle(tp.x, tp.y, (baseSize * 0.20f) * tp.alpha + 1.4f, fillPaint)
        }

        // 2. Click / Double-click / Target rings
        strokePaint.strokeWidth = (2.4f * density).coerceAtLeast(1.6f)
        for (r in rings) {
            if (r.progress >= 1f) continue
            activeEffects = true
            if (r.delaySec > 0f) {
                r.delaySec = (r.delaySec - dt).coerceAtLeast(0f)
                continue
            }
            r.progress = (r.progress + dt * 2.6f * config.animationSpeed).coerceAtMost(1f)
            val rad = baseSize * (0.45f + r.progress * 2.0f)
            strokePaint.color = withAlpha(r.color, ((1f - r.progress) * 205f * config.transparency * effectiveAlpha * config.effectIntensity).toInt().coerceIn(0, 230))
            canvas.drawCircle(r.x, r.y, rad, strokePaint)
        }

        // 2b. Long Press progress arc (0..360 deg)
        if (longPressTimer > 0f) {
            val sweep = (1f - longPressTimer) * 360f
            val rad = baseSize * 1.1f
            pillRect.set(primaryX - rad, primaryY - rad, primaryX + rad, primaryY + rad)
            strokePaint.strokeWidth = 2.6f * density
            strokePaint.color = withAlpha(glow, (220f * effectiveAlpha).toInt())
            canvas.drawArc(pillRect, -90f, sweep, false, strokePaint)
        }

        // 2c. Scroll directional chevron indicator
        if (scrollTimer > 0f) {
            val offset = (1f - scrollTimer) * 18f * density
            val arrowY = if (scrollDir == "up") primaryY - baseSize - offset else primaryY + baseSize + offset
            val dirSign = if (scrollDir == "up") -1f else 1f
            strokePaint.strokeWidth = 2.2f * density
            strokePaint.color = withAlpha(glow, (220f * scrollTimer * effectiveAlpha).toInt())
            canvas.drawLine(primaryX - 7f * density, arrowY - 5f * density * dirSign, primaryX, arrowY, strokePaint)
            canvas.drawLine(primaryX + 7f * density, arrowY - 5f * density * dirSign, primaryX, arrowY, strokePaint)
        }

        // 2d. Typing keystroke caret indicator
        if (typingTimer > 0f) {
            strokePaint.strokeWidth = 2.2f * density
            strokePaint.color = withAlpha(primary, (230f * typingTimer * effectiveAlpha).toInt())
            val barY = primaryY + baseSize * 0.9f
            canvas.drawLine(primaryX - 8f * density, barY, primaryX + 8f * density, barY, strokePaint)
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
            fillPaint.color = withAlpha(p.color, (p.life * 215f * config.transparency * effectiveAlpha).toInt())
            canvas.drawCircle(p.x, p.y, (2.2f * density * p.life).coerceAtLeast(1f), fillPaint)
        }

        // 4. Task-assigned Multi-Cursor pointers (independent targets & identity, merge cleanly when done)
        val iter = taskCursors.entries.iterator()
        while (iter.hasNext()) {
            val st = iter.next().value
            if (st.merging) {
                st.targetX = primaryX
                st.targetY = primaryY
            }
            val cxPrev = st.x
            val cyPrev = st.y
            val factor = (dt * 10f * config.animationSpeed).coerceIn(0.1f, 0.9f)
            st.x += (st.targetX - st.x) * factor
            st.y += (st.targetY - st.y) * factor
            val cMoved = hypot(st.x - cxPrev, st.y - cyPrev)
            val cRem = hypot(st.targetX - st.x, st.targetY - st.y)
            if (cMoved > 1.8f && effectiveTrailLen > 0.05f && st.visible) {
                val tp = trail[trailHead]
                tp.x = st.x; tp.y = st.y; tp.alpha = 0.85f; tp.color = st.color
                trailHead = (trailHead + 1) % MAX_TRAIL
            }
            if (st.merging && cRem < 6f) {
                iter.remove()
                continue
            }
            if (cRem > 1.0f || st.merging) activeEffects = true
            if (!st.visible) continue
            val cSize = baseSize * 0.82f * st.sizeScale
            if (config.quality.drawGlow && config.glowIntensity > 0.05f) {
                fillPaint.color = withAlpha(st.color, (48f * config.glowIntensity * config.transparency * effectiveAlpha).toInt().coerceIn(0, 110))
                canvas.drawCircle(st.x, st.y, cSize * 0.78f, fillPaint)
            }
            val cAlpha = if (st.status == CursorActionState.WAITING) (alphaMul * 0.58f).toInt() else (alphaMul * 0.92f).toInt()
            drawPointer(
                canvas,
                st.x,
                st.y,
                cSize,
                st.color,
                st.color,
                st.color,
                cAlpha,
                authoritative = false,
                shapeOverride = st.shape,
                styleOverride = st.style,
            )
            if (config.showActionLabels && st.label.isNotBlank() && !st.merging) {
                val prefix = if (st.agentName.isNotBlank() && !st.label.startsWith(st.agentName)) "${st.agentName}: " else ""
                val secLabel = if (st.progressPct in 1..99) "$prefix${st.label} ${st.progressPct}%" else "$prefix${st.label}"
                drawPill(canvas, st.x + cSize * 0.55f, st.y + cSize * 0.45f, secLabel.take(28), st.color, density, config.transparency * effectiveAlpha * 0.92f)
            }
        }

        // 5. Primary pointer shadow / focus ring / optional active pulse
        if (config.showShadow) {
            fillPaint.color = withAlpha(Color.BLACK, (95f * effectiveAlpha).toInt())
            canvas.drawCircle(primaryX + 2f * density, primaryY + 3f * density, baseSize * 0.42f, fillPaint)
        }
        if (config.showFocusRing && actionState != CursorActionState.IDLE) {
            strokePaint.strokeWidth = 1.4f * density
            strokePaint.color = withAlpha(glow, (125f * effectiveAlpha * config.effectIntensity).toInt().coerceIn(0, 220))
            canvas.drawCircle(primaryX, primaryY, baseSize * 0.78f, strokePaint)
        }
        if (config.showPulseOnActive && actionState != CursorActionState.IDLE && isMoving) {
            pulsePhase = (pulsePhase + dt * 5f) % (2f * PI.toFloat())
            val pulseRad = baseSize * (0.9f + 0.25f * sin(pulsePhase))
            strokePaint.strokeWidth = 1.2f * density
            strokePaint.color = withAlpha(primary, (90f * effectiveAlpha).toInt())
            canvas.drawCircle(primaryX, primaryY, pulseRad, strokePaint)
            activeEffects = true
        }
        if (config.quality.drawGlow && config.glowIntensity > 0.05f) {
            fillPaint.color = withAlpha(glow, (55f * config.glowIntensity * config.effectIntensity * config.transparency * effectiveAlpha).toInt().coerceIn(0, 140))
            canvas.drawCircle(primaryX, primaryY, baseSize * (0.95f + teleportFlash * 0.55f), fillPaint)
        }
        drawPointer(canvas, primaryX, primaryY, baseSize, primary, glow, secondary, alphaMul, authoritative = true)

        // 6. Compact non-intrusive status indicator pill
        if (config.showActionLabels && actionLabel.isNotBlank() && effectiveAlpha > 0.1f) {
            drawPill(canvas, primaryX + baseSize * 0.7f, primaryY + baseSize * 0.65f, actionLabel.take(36), primary, density, config.transparency * effectiveAlpha)
        }

        // Strict zero-idle-loop guarantee: only schedule next frame while actively moving/fading/animating.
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
        shapeOverride: CursorShape? = null,
        styleOverride: CursorStyle? = null,
    ) {
        val cPrimary = withAlpha(primary, alpha)
        val cSec = withAlpha(secondary, alpha)
        val effectiveShape = shapeOverride ?: config.shape
        val effectiveStyle = styleOverride ?: config.style
        val resolvedStyle = if (effectiveShape == CursorShape.SOFT_CIRCLE && effectiveStyle == CursorStyle.CLASSIC) {
            CursorStyle.PARTICLE
        } else {
            effectiveStyle
        }
        when (resolvedStyle) {
            CursorStyle.SPARKLE_CAT -> drawSparkleCat(canvas, x, y, size, cPrimary, cSec)
            CursorStyle.MINI_ROBOT -> drawMiniRobot(canvas, x, y, size, cPrimary, cSec)
            CursorStyle.PAPER_PLANE -> drawPaperPlane(canvas, x, y, size, cPrimary, cSec)
            CursorStyle.STAR_WAND -> drawStarWand(canvas, x, y, size, cPrimary, cSec)
            CursorStyle.HEART_ARROW -> drawHeartArrow(canvas, x, y, size, cPrimary, cSec)
            CursorStyle.PIXEL_GHOST -> drawPixelGhost(canvas, x, y, size, cPrimary, cSec)
            CursorStyle.GLASS_DROP -> drawGlassDrop(canvas, x, y, size, cPrimary, cSec)
            CursorStyle.CLOUD_PUFF -> drawCloudPuff(canvas, x, y, size, cPrimary, cSec)
            CursorStyle.BUNNY_PAW -> drawBunnyPaw(canvas, x, y, size, cPrimary, cSec)
            CursorStyle.DIAMOND_ORB -> drawDiamondOrb(canvas, x, y, size, cPrimary, cSec)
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
                fillPaint.color = withAlpha(glow, (alpha * 0.35f).toInt())
                canvas.drawCircle(x, y, size * 0.56f, fillPaint)
                fillPaint.color = cPrimary
                canvas.drawCircle(x, y, size * 0.26f, fillPaint)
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

    private fun drawSparkleCat(canvas: Canvas, x: Float, y: Float, size: Float, fill: Int, stroke: Int) {
        val cx = x + size * 0.42f
        val cy = y + size * 0.46f
        val r = size * 0.38f
        val darkInk = Color.argb(Color.alpha(fill), 18, 18, 22)
        // Ears
        pointerPath.reset()
        pointerPath.moveTo(cx - r * 0.85f, cy - r * 0.15f)
        pointerPath.lineTo(cx - r * 0.65f, cy - r * 1.18f)
        pointerPath.lineTo(cx - r * 0.12f, cy - r * 0.72f)
        pointerPath.close()
        fillPaint.color = fill
        canvas.drawPath(pointerPath, fillPaint)
        pointerPath.reset()
        pointerPath.moveTo(cx + r * 0.85f, cy - r * 0.15f)
        pointerPath.lineTo(cx + r * 0.65f, cy - r * 1.18f)
        pointerPath.lineTo(cx + r * 0.12f, cy - r * 0.72f)
        pointerPath.close()
        canvas.drawPath(pointerPath, fillPaint)
        // Head
        canvas.drawCircle(cx, cy, r, fillPaint)
        strokePaint.strokeWidth = (size * 0.06f).coerceAtLeast(1.2f)
        strokePaint.color = stroke
        canvas.drawCircle(cx, cy, r, strokePaint)
        // Cute eyes & nose
        fillPaint.color = darkInk
        canvas.drawCircle(cx - r * 0.34f, cy - r * 0.06f, r * 0.13f, fillPaint)
        canvas.drawCircle(cx + r * 0.34f, cy - r * 0.06f, r * 0.13f, fillPaint)
        canvas.drawCircle(cx, cy + r * 0.18f, r * 0.09f, fillPaint)
        // Precision tip dot at (x, y)
        fillPaint.color = fill
        canvas.drawCircle(x, y, size * 0.09f, fillPaint)
    }

    private fun drawMiniRobot(canvas: Canvas, x: Float, y: Float, size: Float, fill: Int, stroke: Int) {
        val cx = x + size * 0.45f
        val cy = y + size * 0.50f
        val hw = size * 0.40f
        val hh = size * 0.31f
        val darkInk = Color.argb(Color.alpha(fill), 18, 18, 22)
        // Antenna
        strokePaint.strokeWidth = (size * 0.06f).coerceAtLeast(1.2f)
        strokePaint.color = fill
        canvas.drawLine(cx, cy - hh, cx, cy - hh - size * 0.22f, strokePaint)
        fillPaint.color = fill
        canvas.drawCircle(cx, cy - hh - size * 0.25f, size * 0.09f, fillPaint)
        // Visor head
        pillRect.set(cx - hw, cy - hh, cx + hw, cy + hh)
        fillPaint.color = fill
        canvas.drawRoundRect(pillRect, size * 0.16f, size * 0.16f, fillPaint)
        strokePaint.color = stroke
        canvas.drawRoundRect(pillRect, size * 0.16f, size * 0.16f, strokePaint)
        // Screen face
        pillRect.set(cx - hw * 0.72f, cy - hh * 0.55f, cx + hw * 0.72f, cy + hh * 0.55f)
        fillPaint.color = darkInk
        canvas.drawRoundRect(pillRect, size * 0.10f, size * 0.10f, fillPaint)
        // Eyes
        fillPaint.color = fill
        canvas.drawCircle(cx - hw * 0.30f, cy, size * 0.075f, fillPaint)
        canvas.drawCircle(cx + hw * 0.30f, cy, size * 0.075f, fillPaint)
        // Tip dot
        canvas.drawCircle(x, y, size * 0.08f, fillPaint)
    }

    private fun drawPaperPlane(canvas: Canvas, x: Float, y: Float, size: Float, fill: Int, stroke: Int) {
        pointerPath.reset()
        pointerPath.moveTo(x, y)
        pointerPath.lineTo(x + size * 0.96f, y + size * 0.38f)
        pointerPath.lineTo(x + size * 0.50f, y + size * 0.54f)
        pointerPath.lineTo(x + size * 0.36f, y + size * 0.98f)
        pointerPath.close()
        fillPaint.color = fill
        canvas.drawPath(pointerPath, fillPaint)
        strokePaint.strokeWidth = (size * 0.055f).coerceAtLeast(1.1f)
        strokePaint.color = Color.argb((Color.alpha(stroke) * 0.8f).toInt(), 20, 20, 24)
        canvas.drawLine(x, y, x + size * 0.50f, y + size * 0.54f, strokePaint)
        canvas.drawPath(pointerPath, strokePaint)
    }

    private fun drawStarWand(canvas: Canvas, x: Float, y: Float, size: Float, fill: Int, stroke: Int) {
        // Stem
        strokePaint.strokeWidth = (size * 0.08f).coerceAtLeast(1.5f)
        strokePaint.color = stroke
        canvas.drawLine(x + size * 0.22f, y + size * 0.22f, x + size * 0.88f, y + size * 0.88f, strokePaint)
        // 4-point sparkle star right at tip (x, y)
        val r = size * 0.36f
        val inner = r * 0.30f
        pointerPath.reset()
        pointerPath.moveTo(x, y - r)
        pointerPath.lineTo(x + inner, y - inner)
        pointerPath.lineTo(x + r, y)
        pointerPath.lineTo(x + inner, y + inner)
        pointerPath.lineTo(x, y + r)
        pointerPath.lineTo(x - inner, y + inner)
        pointerPath.lineTo(x - r, y)
        pointerPath.lineTo(x - inner, y - inner)
        pointerPath.close()
        fillPaint.color = fill
        canvas.drawPath(pointerPath, fillPaint)
    }

    private fun drawHeartArrow(canvas: Canvas, x: Float, y: Float, size: Float, fill: Int, stroke: Int) {
        val cx = x + size * 0.36f
        val cy = y + size * 0.42f
        val s = size * 0.36f
        pointerPath.reset()
        pointerPath.moveTo(x, y)
        pointerPath.cubicTo(cx - s * 1.15f, cy - s * 0.75f, cx - s * 1.1f, cy + s * 0.55f, cx, cy + s * 1.05f)
        pointerPath.cubicTo(cx + s * 1.1f, cy + s * 0.55f, cx + s * 1.15f, cy - s * 0.75f, x, y)
        pointerPath.close()
        fillPaint.color = fill
        canvas.drawPath(pointerPath, fillPaint)
        strokePaint.strokeWidth = (size * 0.055f).coerceAtLeast(1.1f)
        strokePaint.color = stroke
        canvas.drawPath(pointerPath, strokePaint)
    }

    private fun drawPixelGhost(canvas: Canvas, x: Float, y: Float, size: Float, fill: Int, stroke: Int) {
        val cx = x + size * 0.42f
        val top = y + size * 0.08f
        val w = size * 0.36f
        val h = size * 0.76f
        val darkInk = Color.argb(Color.alpha(fill), 18, 18, 22)
        pointerPath.reset()
        pointerPath.moveTo(cx - w, top + h * 0.46f)
        pointerPath.cubicTo(cx - w, top, cx + w, top, cx + w, top + h * 0.46f)
        pointerPath.lineTo(cx + w, top + h)
        pointerPath.lineTo(cx + w * 0.45f, top + h * 0.80f)
        pointerPath.lineTo(cx, top + h)
        pointerPath.lineTo(cx - w * 0.45f, top + h * 0.80f)
        pointerPath.lineTo(cx - w, top + h)
        pointerPath.close()
        fillPaint.color = fill
        canvas.drawPath(pointerPath, fillPaint)
        strokePaint.strokeWidth = (size * 0.05f).coerceAtLeast(1f)
        strokePaint.color = stroke
        canvas.drawPath(pointerPath, strokePaint)
        fillPaint.color = darkInk
        canvas.drawCircle(cx - w * 0.36f, top + h * 0.42f, w * 0.16f, fillPaint)
        canvas.drawCircle(cx + w * 0.36f, top + h * 0.42f, w * 0.16f, fillPaint)
    }

    private fun drawGlassDrop(canvas: Canvas, x: Float, y: Float, size: Float, fill: Int, stroke: Int) {
        val r = size * 0.38f
        val cx = x + size * 0.34f
        val cy = y + size * 0.48f
        pointerPath.reset()
        pointerPath.moveTo(x, y)
        pointerPath.cubicTo(cx - r * 1.1f, cy - r * 0.1f, cx - r * 0.9f, cy + r * 1.15f, cx, cy + r * 1.15f)
        pointerPath.cubicTo(cx + r * 0.95f, cy + r * 1.15f, cx + r * 1.15f, cy - r * 0.05f, x, y)
        pointerPath.close()
        fillPaint.color = withAlpha(fill, (Color.alpha(fill) * 0.72f).toInt())
        canvas.drawPath(pointerPath, fillPaint)
        strokePaint.strokeWidth = (size * 0.07f).coerceAtLeast(1.3f)
        strokePaint.color = stroke
        canvas.drawPath(pointerPath, strokePaint)
        fillPaint.color = Color.argb((Color.alpha(fill) * 0.85f).toInt(), 255, 255, 255)
        canvas.drawCircle(cx - r * 0.25f, cy + r * 0.20f, r * 0.18f, fillPaint)
    }

    private fun drawCloudPuff(canvas: Canvas, x: Float, y: Float, size: Float, fill: Int, stroke: Int) {
        val cx = x + size * 0.44f
        val cy = y + size * 0.48f
        val r = size * 0.26f
        fillPaint.color = fill
        canvas.drawCircle(cx - r * 0.85f, cy + r * 0.18f, r * 0.82f, fillPaint)
        canvas.drawCircle(cx + r * 0.85f, cy + r * 0.18f, r * 0.82f, fillPaint)
        canvas.drawCircle(cx, cy - r * 0.35f, r * 1.05f, fillPaint)
        canvas.drawRoundRect(
            RectF(cx - r * 1.45f, cy, cx + r * 1.45f, cy + r * 1.0f),
            r * 0.5f, r * 0.5f, fillPaint,
        )
        fillPaint.color = Color.argb(Color.alpha(fill), 20, 20, 24)
        canvas.drawCircle(cx - r * 0.38f, cy + r * 0.12f, r * 0.18f, fillPaint)
        canvas.drawCircle(cx + r * 0.38f, cy + r * 0.12f, r * 0.18f, fillPaint)
        fillPaint.color = stroke
        canvas.drawCircle(x, y, size * 0.09f, fillPaint)
    }

    private fun drawBunnyPaw(canvas: Canvas, x: Float, y: Float, size: Float, fill: Int, stroke: Int) {
        val cx = x + size * 0.44f
        val cy = y + size * 0.54f
        val r = size * 0.24f
        fillPaint.color = fill
        canvas.drawCircle(cx, cy, r * 1.02f, fillPaint)
        canvas.drawCircle(cx - r * 1.1f, cy - r * 0.9f, r * 0.48f, fillPaint)
        canvas.drawCircle(cx - r * 0.35f, cy - r * 1.45f, r * 0.48f, fillPaint)
        canvas.drawCircle(cx + r * 0.45f, cy - r * 1.42f, r * 0.48f, fillPaint)
        canvas.drawCircle(cx + r * 1.12f, cy - r * 0.82f, r * 0.45f, fillPaint)
        strokePaint.strokeWidth = 1f
        strokePaint.color = stroke
        canvas.drawCircle(x, y, size * 0.08f, fillPaint)
    }

    private fun drawDiamondOrb(canvas: Canvas, x: Float, y: Float, size: Float, fill: Int, stroke: Int) {
        val cx = x + size * 0.38f
        val cy = y + size * 0.44f
        val rx = size * 0.36f
        val ry = size * 0.46f
        pointerPath.reset()
        pointerPath.moveTo(cx, cy - ry)
        pointerPath.lineTo(cx + rx, cy)
        pointerPath.lineTo(cx, cy + ry)
        pointerPath.lineTo(cx - rx, cy)
        pointerPath.close()
        fillPaint.color = withAlpha(fill, (Color.alpha(fill) * 0.85f).toInt())
        canvas.drawPath(pointerPath, fillPaint)
        strokePaint.strokeWidth = (size * 0.06f).coerceAtLeast(1.2f)
        strokePaint.color = stroke
        canvas.drawPath(pointerPath, strokePaint)
        canvas.drawLine(cx - rx, cy, cx + rx, cy, strokePaint)
        canvas.drawLine(cx, cy - ry, cx, cy + ry, strokePaint)
        fillPaint.color = fill
        canvas.drawCircle(x, y, size * 0.09f, fillPaint)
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
