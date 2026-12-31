package com.jarvis.assistant.cursor.intelligence

import android.graphics.Rect

enum class OcrAvailability(val label: String) {
    AVAILABLE("Available"),
    NOT_CONFIGURED("Not configured (accessibility-only mode)"),
    PERMISSION_REQUIRED("Screen capture consent required"),
    UNAVAILABLE("Unavailable on this device"),
}

data class OcrTargetCandidate(
    val text: String,
    val bounds: Rect,
    val confidence: Float,
)

/**
 * Contract for optional OCR-based visual target detection when Accessibility nodes are missing
 * (e.g., canvas games or custom-drawn WebViews). Never fabricates fake detections.
 */
interface OcrFallbackProvider {
    val availability: OcrAvailability
    val providerName: String
    fun detectTargets(query: String, viewportWidth: Int, viewportHeight: Int): List<OcrTargetCandidate>
}

/**
 * Honest default implementation used when no bundled OCR engine (e.g., ML Kit) is configured.
 * Reports [OcrAvailability.NOT_CONFIGURED] and returns an empty list rather than simulating hits.
 */
class NoOpOcrFallbackProvider : OcrFallbackProvider {
    override val availability: OcrAvailability = OcrAvailability.NOT_CONFIGURED
    override val providerName: String = "None (Accessibility node tree active)"
    override fun detectTargets(query: String, viewportWidth: Int, viewportHeight: Int): List<OcrTargetCandidate> =
        emptyList()
}
