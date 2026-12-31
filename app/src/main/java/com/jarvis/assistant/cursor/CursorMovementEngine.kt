package com.jarvis.assistant.cursor

import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.hypot
import kotlin.math.pow

data class CursorMoveCommand(
    val x: Float,
    val y: Float,
    val mode: CursorMovementMode,
    val durationMs: Long,
    val state: CursorActionState,
    val label: String,
    val token: Long,
    val path: CursorPlannedPath? = null,
)

/**
 * Component #3 — Cursor Movement Engine (PART B upgraded).
 * Handles easing curves, smart Bezier pathfinding ([CursorPathfinder]), viewport boundary clamping,
 * normalized↔pixel conversion, distance-scaled durations, FIFO move queue, dedup, and cancel tokens.
 */
class CursorMovementEngine {

    private val queue = ArrayDeque<CursorMoveCommand>()
    private val tokenGen = AtomicLong(1L)

    @Volatile
    private var activeToken: Long = 0L

    @Volatile
    private var lastEnqueuedX: Float = Float.NaN

    @Volatile
    private var lastEnqueuedY: Float = Float.NaN

    @Volatile
    private var lastEnqueuedState: CursorActionState? = null

    fun clampX(x: Float, viewportW: Float, margin: Float = 8f): Float {
        if (viewportW <= margin * 2f) return (viewportW * 0.5f).coerceAtLeast(0f)
        return x.coerceIn(margin, viewportW - margin)
    }

    fun clampY(y: Float, viewportH: Float, margin: Float = 8f): Float {
        if (viewportH <= margin * 2f) return (viewportH * 0.5f).coerceAtLeast(0f)
        return y.coerceIn(margin, viewportH - margin)
    }

    fun normToPx(norm: Float, size: Float): Float = (norm.coerceIn(0f, 1f) * size.coerceAtLeast(1f))

    fun pxToNorm(px: Float, size: Float): Float {
        if (size <= 0f) return 0f
        return (px / size).coerceIn(0f, 1f)
    }

    /** Plans a boundary-clamped smart movement path factoring target size, UI context, and profile. */
    fun planPath(
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
        viewportW: Float,
        viewportH: Float,
        config: CursorConfig,
        profile: CursorMovementProfile? = null,
        targetWidthPx: Float = 120f,
        targetHeightPx: Float = 64f,
        hasDialogOrPopup: Boolean = false,
        pathStyleOverride: CursorPathStyle? = null,
    ): CursorPlannedPath = CursorPathfinder.plan(
        startX = fromX,
        startY = fromY,
        rawTargetX = toX,
        rawTargetY = toY,
        viewportW = viewportW,
        viewportH = viewportH,
        pathStyle = pathStyleOverride ?: config.pathStyle,
        profile = profile,
        targetWidthPx = targetWidthPx,
        targetHeightPx = targetHeightPx,
        hasDialogOrPopup = hasDialogOrPopup,
        baseDurationMs = config.effectiveMoveDurationMs(),
    )

    /** Computes duration scaled gently by distance for ADAPTIVE/profile modes, or fixed mode duration. */
    fun computeDurationMs(
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
        mode: CursorMovementMode,
        config: CursorConfig,
    ): Long {
        val base = config.effectiveMoveDurationMs()
        if (mode == CursorMovementMode.INSTANT || config.speedPreset == CursorSpeedPreset.INSTANT) return 16L
        if (mode == CursorMovementMode.WORD_STEP) return config.effectiveWordNavMs()
        val dist = hypot(toX - fromX, toY - fromY)
        return when (mode) {
            CursorMovementMode.FAST_EASE -> (base * 0.65f).toLong().coerceIn(24L, 500L)
            CursorMovementMode.PRECISION -> (base * 1.25f).toLong().coerceIn(80L, 1200L)
            CursorMovementMode.ADAPTIVE -> {
                val factor = (dist / 420f).coerceIn(0.45f, 1.85f)
                (base * factor * config.pathStyle.durationMultiplier).toLong().coerceIn(20L, 900L)
            }
            else -> base.coerceIn(16L, 1200L)
        }
    }

    /** Pure easing function mapping progress [0f..1f] -> eased [0f..1f]. */
    fun ease(tRaw: Float, mode: CursorMovementMode): Float {
        val t = tRaw.coerceIn(0f, 1f)
        return when (mode) {
            CursorMovementMode.INSTANT -> 1f
            CursorMovementMode.LINEAR -> t
            CursorMovementMode.FAST_EASE -> 1f - (1f - t).pow(3f)
            CursorMovementMode.SMOOTH_BEZIER -> {
                if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).pow(3f) * 0.5f
            }
            CursorMovementMode.PRECISION -> 1f - (1f - t).pow(5f)
            CursorMovementMode.WORD_STEP -> 1f - (1f - t).pow(4f)
            CursorMovementMode.ADAPTIVE -> 1f - (1f - t).pow(3f)
        }
    }

    /** Interpolates between start and target using [mode]'s easing curve (or [plannedPath] if provided). */
    fun interpolate(
        startX: Float,
        startY: Float,
        targetX: Float,
        targetY: Float,
        progress: Float,
        mode: CursorMovementMode,
        plannedPath: CursorPlannedPath? = null,
        viewportW: Float = 1080f,
        viewportH: Float = 2400f,
    ): Pair<Float, Float> {
        if (plannedPath != null) {
            return CursorPathfinder.evaluate(plannedPath, progress, viewportW, viewportH)
        }
        val e = ease(progress, mode)
        return (startX + (targetX - startX) * e) to (startY + (targetY - startY) * e)
    }

    /**
     * Enqueues a clamped move command while rejecting near-identical duplicates (< 2px & same state).
     * Returns null when rejected as duplicate.
     */
    @Synchronized
    fun enqueue(
        rawX: Float,
        rawY: Float,
        viewportW: Float,
        viewportH: Float,
        mode: CursorMovementMode,
        durationMs: Long,
        state: CursorActionState,
        label: String,
        dedupEpsilonPx: Float = 2f,
        plannedPath: CursorPlannedPath? = null,
    ): CursorMoveCommand? {
        val cx = clampX(rawX, viewportW)
        val cy = clampY(rawY, viewportH)
        if (!lastEnqueuedX.isNaN() && lastEnqueuedState == state &&
            hypot(cx - lastEnqueuedX, cy - lastEnqueuedY) < dedupEpsilonPx
        ) {
            return null
        }
        val cmd = CursorMoveCommand(
            x = cx,
            y = cy,
            mode = mode,
            durationMs = durationMs.coerceIn(16L, 1200L),
            state = state,
            label = label,
            token = tokenGen.getAndIncrement(),
            path = plannedPath,
        )
        while (queue.size >= MAX_QUEUE) queue.removeFirst()
        queue.addLast(cmd)
        lastEnqueuedX = cx
        lastEnqueuedY = cy
        lastEnqueuedState = state
        activeToken = cmd.token
        return cmd
    }

    @Synchronized
    fun pollNext(): CursorMoveCommand? = queue.pollFirst()

    @Synchronized
    fun queuedCount(): Int = queue.size

    @Synchronized
    fun isTokenActive(token: Long): Boolean = token == activeToken

    @Synchronized
    fun cancelAll(): Long {
        queue.clear()
        lastEnqueuedX = Float.NaN
        lastEnqueuedY = Float.NaN
        lastEnqueuedState = null
        val invalidated = tokenGen.getAndIncrement()
        activeToken = invalidated
        return invalidated
    }

    companion object {
        private const val MAX_QUEUE = 24
    }
}
