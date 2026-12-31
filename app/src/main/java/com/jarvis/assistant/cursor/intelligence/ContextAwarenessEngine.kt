package com.jarvis.assistant.cursor.intelligence

/**
 * Component #4 — Context Awareness Engine.
 * Tracks live app, screen, window, layout, scroll, dialog, keyboard/IME, orientation, and inset changes
 * so stale cursor coordinates are immediately invalidated whenever the UI mutates.
 */
class ContextAwarenessEngine {

    @Volatile
    var currentContext: ScreenContextState = ScreenContextState()
        private set

    @Volatile
    var lastReport: ContextChangeReport = ContextChangeReport(
        changed = false,
        changes = emptySet(),
        coordinatesInvalidated = false,
    )
        private set

    @Volatile
    var coordinatesValid: Boolean = false
        private set

    fun update(newContext: ScreenContextState): ContextChangeReport {
        val prev = currentContext
        val changes = linkedSetOf<ContextChangeType>()

        if (prev.packageName.isNotEmpty() && prev.packageName != newContext.packageName) {
            changes.add(ContextChangeType.APP_CHANGED)
        }
        if (prev.screenSignature.isNotEmpty() && prev.screenSignature != newContext.screenSignature) {
            changes.add(ContextChangeType.SCREEN_CHANGED)
        }
        if (prev.windowId != -1 && (prev.windowId != newContext.windowId || prev.windowCount != newContext.windowCount)) {
            changes.add(ContextChangeType.WINDOW_CHANGED)
        }
        if (prev.layoutHash != 0 && prev.layoutHash != newContext.layoutHash) {
            changes.add(ContextChangeType.LAYOUT_CHANGED)
        }
        if (prev.scrollSignature.isNotEmpty() && prev.scrollSignature != newContext.scrollSignature) {
            changes.add(ContextChangeType.SCROLL_CHANGED)
        }
        if (prev.hasDialogOrPopup != newContext.hasDialogOrPopup) {
            changes.add(ContextChangeType.DIALOG_CHANGED)
        }
        if (prev.isKeyboardVisible != newContext.isKeyboardVisible ||
            kotlin.math.abs(prev.imeBottomPx - newContext.imeBottomPx) > 12
        ) {
            changes.add(ContextChangeType.KEYBOARD_VISIBILITY_CHANGED)
        }
        if (prev.viewportWidthPx > 0 && prev.rotation != newContext.rotation) {
            changes.add(ContextChangeType.ORIENTATION_CHANGED)
        }
        if (prev.viewportWidthPx > 0 && (
                prev.viewportWidthPx != newContext.viewportWidthPx ||
                    prev.viewportHeightPx != newContext.viewportHeightPx ||
                    prev.insetTopPx != newContext.insetTopPx ||
                    prev.insetBottomPx != newContext.insetBottomPx
                )
        ) {
            changes.add(ContextChangeType.INSETS_OR_SIZE_CHANGED)
        }

        val invalidated = changes.any {
            it == ContextChangeType.APP_CHANGED ||
                it == ContextChangeType.SCREEN_CHANGED ||
                it == ContextChangeType.WINDOW_CHANGED ||
                it == ContextChangeType.LAYOUT_CHANGED ||
                it == ContextChangeType.SCROLL_CHANGED ||
                it == ContextChangeType.DIALOG_CHANGED ||
                it == ContextChangeType.ORIENTATION_CHANGED ||
                it == ContextChangeType.INSETS_OR_SIZE_CHANGED ||
                it == ContextChangeType.KEYBOARD_VISIBILITY_CHANGED
        }

        currentContext = newContext
        coordinatesValid = newContext.viewportWidthPx > 0 && newContext.viewportHeightPx > 0 && !invalidated
        if (prev.packageName.isEmpty() && newContext.packageName.isNotEmpty()) {
            coordinatesValid = true
        }

        val summary = if (changes.isEmpty()) {
            "Context stable (${newContext.packageName.ifBlank { "none" }})"
        } else {
            "Detected ${changes.joinToString(", ") { it.name }}"
        }

        val report = ContextChangeReport(
            changed = changes.isNotEmpty(),
            changes = changes,
            coordinatesInvalidated = invalidated,
            summary = summary,
        )
        lastReport = report
        return report
    }

    fun invalidateCoordinates(reason: String = "Explicit invalidation") {
        coordinatesValid = false
        lastReport = ContextChangeReport(
            changed = true,
            changes = setOf(ContextChangeType.LAYOUT_CHANGED),
            coordinatesInvalidated = true,
            summary = reason,
        )
    }

    fun markCoordinatesFresh() {
        coordinatesValid = true
    }
}
