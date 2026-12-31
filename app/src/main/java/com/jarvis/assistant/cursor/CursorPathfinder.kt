package com.jarvis.assistant.cursor

import kotlin.math.hypot
import kotlin.math.pow

/**
 * Planned intelligent movement curve considering start, target, distance, target dimensions,
 * screen boundaries, active UI dialog state, precision requirement, and movement profile.
 */
data class CursorPlannedPath(
    val startX: Float,
    val startY: Float,
    val ctrl1X: Float,
    val ctrl1Y: Float,
    val ctrl2X: Float,
    val ctrl2Y: Float,
    val targetX: Float,
    val targetY: Float,
    val durationMs: Long,
    val pathStyle: CursorPathStyle,
    val acceleration: Float,
    val deceleration: Float,
    val distancePx: Float,
)

/**
 * Smart Pathfinding Engine (PART B).
 * Computes deterministic, boundary-clamped Bezier/direct curves scaled by target size, distance,
 * UI context, and active movement profile — zero random jumps and zero screen escapes.
 */
object CursorPathfinder {

    fun plan(
        startX: Float,
        startY: Float,
        rawTargetX: Float,
        rawTargetY: Float,
        viewportW: Float,
        viewportH: Float,
        pathStyle: CursorPathStyle = CursorPathStyle.NATURAL_HUMAN,
        profile: CursorMovementProfile? = null,
        targetWidthPx: Float = 120f,
        targetHeightPx: Float = 64f,
        hasDialogOrPopup: Boolean = false,
        baseDurationMs: Long = 200L,
        marginPx: Float = 8f,
    ): CursorPlannedPath {
        val sx = clamp(startX, viewportW, marginPx)
        val sy = clamp(startY, viewportH, marginPx)
        val tx = clamp(rawTargetX, viewportW, marginPx)
        val ty = clamp(rawTargetY, viewportH, marginPx)

        val dx = tx - sx
        val dy = ty - sy
        val dist = hypot(dx, dy)

        if (dist < 1f || pathStyle == CursorPathStyle.INSTANT) {
            return CursorPlannedPath(
                startX = sx,
                startY = sy,
                ctrl1X = tx,
                ctrl1Y = ty,
                ctrl2X = tx,
                ctrl2Y = ty,
                targetX = tx,
                targetY = ty,
                durationMs = if (dist < 1f) 16L else 16L,
                pathStyle = pathStyle,
                acceleration = 1f,
                deceleration = 1f,
                distancePx = dist,
            )
        }

        // Smaller targets get higher precision / lower arc amplitude so pointer lands squarely inside bounds.
        val minTargetDim = minOf(targetWidthPx, targetHeightPx).coerceAtLeast(24f)
        val smallTargetFactor = (minTargetDim / 96f).coerceIn(0.25f, 1f)
        val dialogDamping = if (hasDialogOrPopup) 0.35f else 1f
        val arcMag = (dist * pathStyle.arcFactor * smallTargetFactor * dialogDamping).coerceAtMost(48f)

        // Deterministic perpendicular vector (no Random anywhere).
        val nx = -dy / dist
        val ny = dx / dist
        val dirSign = if (dx >= 0f) 1f else -1f

        val c1x = clamp(sx + dx * 0.30f + nx * arcMag * dirSign, viewportW, marginPx)
        val c1y = clamp(sy + dy * 0.28f + ny * arcMag * dirSign, viewportH, marginPx)
        val c2x = clamp(sx + dx * 0.72f + nx * (arcMag * 0.35f) * dirSign, viewportW, marginPx)
        val c2y = clamp(sy + dy * 0.74f + ny * (arcMag * 0.35f) * dirSign, viewportH, marginPx)

        val speedMul = profile?.moveSpeedMultiplier?.coerceIn(0.25f, 3.0f) ?: 1f
        val distScale = (dist / 420f).coerceIn(0.45f, 1.85f)
        val plannedMs = ((baseDurationMs * distScale * pathStyle.durationMultiplier) / speedMul)
            .toLong()
            .coerceIn(16L, 1200L)

        val accel = profile?.acceleration ?: 0.85f
        val decel = (profile?.deceleration ?: 0.9f) * (if (smallTargetFactor < 0.6f) 1.15f else 1f)

        return CursorPlannedPath(
            startX = sx,
            startY = sy,
            ctrl1X = c1x,
            ctrl1Y = c1y,
            ctrl2X = c2x,
            ctrl2Y = c2y,
            targetX = tx,
            targetY = ty,
            durationMs = plannedMs,
            pathStyle = pathStyle,
            acceleration = accel,
            deceleration = decel,
            distancePx = dist,
        )
    }

    /** Evaluates cubic Bezier path with asymmetric acceleration/deceleration shaping, strictly clamped. */
    fun evaluate(path: CursorPlannedPath, progressRaw: Float, viewportW: Float, viewportH: Float, marginPx: Float = 8f): Pair<Float, Float> {
        if (path.pathStyle == CursorPathStyle.INSTANT) return path.targetX to path.targetY
        val p = progressRaw.coerceIn(0f, 1f)
        if (p <= 0f) return path.startX to path.startY
        if (p >= 1f) return path.targetX to path.targetY

        val t = shapeTime(p, path.pathStyle, path.acceleration, path.deceleration)
        val inv = 1f - t
        val inv2 = inv * inv
        val t2 = t * t
        val x = inv2 * inv * path.startX +
            3f * inv2 * t * path.ctrl1X +
            3f * inv * t2 * path.ctrl2X +
            t2 * t * path.targetX
        val y = inv2 * inv * path.startY +
            3f * inv2 * t * path.ctrl1Y +
            3f * inv * t2 * path.ctrl2Y +
            t2 * t * path.targetY

        return clamp(x, viewportW, marginPx) to clamp(y, viewportH, marginPx)
    }

    private fun shapeTime(t: Float, style: CursorPathStyle, accel: Float, decel: Float): Float {
        return when (style) {
            CursorPathStyle.INSTANT -> 1f
            CursorPathStyle.DIRECT_TARGET -> t
            CursorPathStyle.PRECISION -> 1f - (1f - t).pow((3.2f + decel).coerceIn(2f, 6f))
            CursorPathStyle.FAST, CursorPathStyle.VERY_FAST -> 1f - (1f - t).pow((2.4f + accel * 0.5f).coerceIn(1.5f, 4.5f))
            CursorPathStyle.WORD_BY_WORD -> 1f - (1f - t).pow(3.6f)
            CursorPathStyle.SMOOTH, CursorPathStyle.NATURAL_HUMAN -> {
                // Smooth acceleration + gentle precision deceleration
                val a = accel.coerceIn(0.3f, 1.8f)
                val d = decel.coerceIn(0.3f, 1.8f)
                val blend = (a / (a + d)).coerceIn(0.25f, 0.75f)
                if (t < blend) {
                    val norm = t / blend
                    blend * norm * norm
                } else {
                    val norm = (t - blend) / (1f - blend)
                    blend + (1f - blend) * (1f - (1f - norm).pow(2.4f))
                }
            }
        }.coerceIn(0f, 1f)
    }

    private fun clamp(v: Float, size: Float, margin: Float): Float {
        if (size <= margin * 2f) return (size * 0.5f).coerceAtLeast(0f)
        return v.coerceIn(margin, size - margin)
    }
}
