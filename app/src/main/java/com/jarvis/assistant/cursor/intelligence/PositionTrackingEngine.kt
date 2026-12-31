package com.jarvis.assistant.cursor.intelligence

import android.graphics.Rect
import android.view.Surface
import com.jarvis.assistant.cursor.CursorPositionTracker
import com.jarvis.assistant.cursor.CursorWordBounds

/**
 * Component #5 — Position Tracking Engine.
 * Bridges [CursorPositionTracker] with live viewport geometry, density, rotation, status/navigation
 * insets, IME visibility, and coordinate projection across resizes and scroll offsets.
 */
class PositionTrackingEngine(
    val tracker: CursorPositionTracker = CursorPositionTracker(),
) {
    @Volatile
    var density: Float = 1f
        private set

    @Volatile
    var rotation: Int = Surface.ROTATION_0
        private set

    @Volatile
    var insetTopPx: Int = 0
        private set

    @Volatile
    var insetBottomPx: Int = 0
        private set

    @Volatile
    var imeBottomPx: Int = 0
        private set

    fun updateEnvironment(
        viewportWidthPx: Int,
        viewportHeightPx: Int,
        density: Float = this.density,
        rotation: Int = this.rotation,
        insetTopPx: Int = this.insetTopPx,
        insetBottomPx: Int = this.insetBottomPx,
        imeBottomPx: Int = this.imeBottomPx,
    ) {
        tracker.updateViewport(viewportWidthPx, viewportHeightPx)
        if (density > 0f) this.density = density
        this.rotation = rotation
        this.insetTopPx = insetTopPx.coerceAtLeast(0)
        this.insetBottomPx = insetBottomPx.coerceAtLeast(0)
        this.imeBottomPx = imeBottomPx.coerceAtLeast(0)
    }

    /** Maps raw screen coordinates to overlay view bounds clamped cleanly inside the active viewport. */
    fun screenToOverlayPoint(screenX: Float, screenY: Float): Pair<Float, Float> {
        val maxW = (tracker.viewportWidth - 4).coerceAtLeast(1).toFloat()
        val maxH = (tracker.viewportHeight - 4).coerceAtLeast(1).toFloat()
        val clampedX = screenX.coerceIn(4f, maxW)
        val clampedY = screenY.coerceIn(4f, maxH)
        return clampedX to clampedY
    }

    /** Projects a target center point across viewport resize or split-screen bounds changes. */
    fun projectAcrossResize(
        pointX: Float,
        pointY: Float,
        oldWidth: Int,
        oldHeight: Int,
        newWidth: Int,
        newHeight: Int,
    ): Pair<Float, Float> {
        if (oldWidth <= 0 || oldHeight <= 0 || newWidth <= 0 || newHeight <= 0) {
            return pointX to pointY
        }
        val relX = (pointX / oldWidth).coerceIn(0f, 1f)
        val relY = (pointY / oldHeight).coerceIn(0f, 1f)
        return (relX * newWidth) to (relY * newHeight)
    }

    /** Shifts a rect or coordinate by observed scroll delta without exceeding viewport bounds. */
    fun applyScrollDelta(bounds: Rect, deltaX: Float, deltaY: Float): Rect = Rect(
        (bounds.left + deltaX.toInt()).coerceIn(0, tracker.viewportWidth.coerceAtLeast(1)),
        (bounds.top + deltaY.toInt()).coerceIn(0, tracker.viewportHeight.coerceAtLeast(1)),
        (bounds.right + deltaX.toInt()).coerceIn(0, tracker.viewportWidth.coerceAtLeast(1)),
        (bounds.bottom + deltaY.toInt()).coerceIn(0, tracker.viewportHeight.coerceAtLeast(1)),
    )

    fun isOccludedByKeyboard(bounds: Rect): Boolean {
        if (imeBottomPx <= 0 || tracker.viewportHeight <= 0) return false
        val imeTop = tracker.viewportHeight - imeBottomPx
        return bounds.bottom > imeTop
    }

    fun updateTrackedWord(wordBounds: CursorWordBounds?) {
        tracker.setActiveWordBounds(wordBounds)
        if (wordBounds != null) {
            tracker.updatePrimaryPosition(wordBounds.centerX, wordBounds.centerY)
        }
    }
}
