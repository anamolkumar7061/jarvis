package com.jarvis.assistant.cursor.intelligence

import kotlin.math.hypot

/**
 * Component #11 — Target Re-identification Engine.
 * Relocates moved, scrolled, or refreshed targets using resource IDs, labels, types,
 * package/parent signatures, and spatial proximity, and re-validates visibility & bounds.
 */
class TargetReidentificationEngine {

    fun reidentify(
        previous: CursorTargetNode,
        currentNodes: List<CursorTargetNode>,
    ): ReidentificationResult {
        val candidates = currentNodes.filter { !it.isSensitive && it.isVisible && !it.bounds.isEmpty }
        if (candidates.isEmpty()) {
            return ReidentificationResult(false, null, "no_candidates", 0f)
        }

        // 1. Exact resourceId + package + label match
        if (previous.resourceId.isNotBlank()) {
            val byIdAndLabel = candidates.firstOrNull {
                it.packageName == previous.packageName &&
                    it.resourceId == previous.resourceId &&
                    it.primaryText.equals(previous.primaryText, ignoreCase = true)
            }
            if (byIdAndLabel != null) {
                return ReidentificationResult(
                    found = true,
                    target = byIdAndLabel.copy(detectionMethod = DetectionMethod.REIDENTIFIED),
                    matchStrategy = "resourceId+label",
                    confidence = 0.96f,
                )
            }

            // 2. Same resourceId + type (for dynamic labels)
            val byId = candidates.filter {
                it.packageName == previous.packageName &&
                    it.resourceId == previous.resourceId &&
                    it.targetType == previous.targetType
            }.minByOrNull { hypot(it.centerX - previous.centerX, it.centerY - previous.centerY) }
            if (byId != null) {
                return ReidentificationResult(
                    found = true,
                    target = byId.copy(detectionMethod = DetectionMethod.REIDENTIFIED),
                    matchStrategy = "resourceId+proximity",
                    confidence = 0.86f,
                )
            }
        }

        // 3. Same text/contentDescription + type + parent signature
        val prevText = previous.primaryText
        if (prevText.isNotBlank()) {
            val byText = candidates.filter {
                it.packageName == previous.packageName &&
                    it.targetType == previous.targetType &&
                    it.primaryText.equals(prevText, ignoreCase = true)
            }.minByOrNull { hypot(it.centerX - previous.centerX, it.centerY - previous.centerY) }
            if (byText != null) {
                return ReidentificationResult(
                    found = true,
                    target = byText.copy(detectionMethod = DetectionMethod.REIDENTIFIED),
                    matchStrategy = "label+type+proximity",
                    confidence = 0.82f,
                )
            }
        }

        // 4. Close spatial neighbor of same class & type
        val neighbor = candidates.filter {
            it.packageName == previous.packageName &&
                it.targetType == previous.targetType &&
                it.className == previous.className
        }.minByOrNull { hypot(it.centerX - previous.centerX, it.centerY - previous.centerY) }

        if (neighbor != null && hypot(neighbor.centerX - previous.centerX, neighbor.centerY - previous.centerY) < 280f) {
            return ReidentificationResult(
                found = true,
                target = neighbor.copy(detectionMethod = DetectionMethod.REIDENTIFIED),
                matchStrategy = "class+spatial_proximity",
                confidence = 0.65f,
            )
        }

        return ReidentificationResult(false, null, "not_found", 0f)
    }
}
