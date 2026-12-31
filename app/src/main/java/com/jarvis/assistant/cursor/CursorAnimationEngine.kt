package com.jarvis.assistant.cursor

/**
 * Component #6 — Cursor Animation Engine.
 * Tracks spawn scale-in, smooth fade-out tied strictly to `HIDING`, word highlight box,
 * and drag anchor. Guarantees zero endless idle animation loops: `needsFrame()` returns
 * false once every transition completes.
 */
class CursorAnimationEngine {

    var alpha: Float = 0f
        private set

    var scale: Float = 0.72f
        private set

    private var targetAlpha: Float = 0f
    private var targetScale: Float = 1f
    private var fadingOut: Boolean = false
    private var fadeDurationMs: Long = 200L
    private var fadeElapsedMs: Long = 0L
    private var fadeStartAlpha: Float = 1f

    var highlightBox: CursorWordBounds? = null
        private set

    var dragAnchorX: Float? = null
        private set

    var dragAnchorY: Float? = null
        private set

    fun onSpawn() {
        fadingOut = false
        fadeElapsedMs = 0L
        alpha = 1f
        targetAlpha = 1f
        scale = 0.72f
        targetScale = 1f
    }

    fun onKeepVisible() {
        fadingOut = false
        fadeElapsedMs = 0L
        alpha = 1f
        targetAlpha = 1f
        targetScale = 1f
    }

    fun startFadeOut(durationMs: Long) {
        fadingOut = true
        fadeDurationMs = durationMs.coerceIn(50L, 1200L)
        fadeElapsedMs = 0L
        fadeStartAlpha = alpha.coerceIn(0f, 1f)
        targetAlpha = 0f
        targetScale = 0.84f
        if (fadeStartAlpha <= 0.01f) {
            alpha = 0f
            fadingOut = false
        }
    }

    fun resetImmediate() {
        fadingOut = false
        fadeElapsedMs = 0L
        alpha = 0f
        targetAlpha = 0f
        scale = 0.72f
        targetScale = 1f
        highlightBox = null
        dragAnchorX = null
        dragAnchorY = null
    }

    fun setHighlight(bounds: CursorWordBounds?) {
        highlightBox = bounds
    }

    fun setDragAnchor(x: Float?, y: Float?) {
        dragAnchorX = x
        dragAnchorY = y
    }

    /** Advances animation state by [dtMs]. Returns true while visual state is still settling. */
    fun step(dtMs: Long): Boolean {
        val dt = dtMs.coerceIn(1L, 80L)
        var active = false

        // Smooth scale settle (spawn & hide)
        val scaleDiff = targetScale - scale
        if (kotlin.math.abs(scaleDiff) > 0.005f) {
            val k = (dt / 90f).coerceIn(0.05f, 1f)
            scale += scaleDiff * k
            active = true
        } else {
            scale = targetScale
        }

        if (fadingOut) {
            fadeElapsedMs += dt
            val t = (fadeElapsedMs.toFloat() / fadeDurationMs.toFloat()).coerceIn(0f, 1f)
            alpha = fadeStartAlpha * (1f - t * t)
            if (t >= 1f || alpha <= 0.005f) {
                alpha = 0f
                fadingOut = false
            } else {
                active = true
            }
        } else if (kotlin.math.abs(targetAlpha - alpha) > 0.005f) {
            val k = (dt / 100f).coerceIn(0.05f, 1f)
            alpha += (targetAlpha - alpha) * k
            active = true
        } else {
            alpha = targetAlpha
        }
        return active
    }

    fun isFadeComplete(): Boolean = !fadingOut && targetAlpha == 0f && alpha <= 0.005f

    fun needsFrame(): Boolean =
        fadingOut || kotlin.math.abs(targetScale - scale) > 0.005f || kotlin.math.abs(targetAlpha - alpha) > 0.005f
}
