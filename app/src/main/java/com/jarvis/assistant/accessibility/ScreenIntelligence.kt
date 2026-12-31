package com.jarvis.assistant.accessibility

/** Summarized snapshot of visible screen elements for Screen Intelligence explanations & previews. */
data class ScreenSummary(
    val packageName: String,
    val totalLines: Int,
    val buttons: List<String>,
    val inputs: List<String>,
    val textSnippet: String,
    val rawSnapshot: String,
) {
    fun explainText(): String = buildString {
        append("App: ${packageName.ifBlank { "Unknown" }}\n")
        if (buttons.isNotEmpty()) append("Interactive controls (${buttons.size}): ${buttons.take(8).joinToString(", ")}\n")
        if (inputs.isNotEmpty()) append("Input fields (${inputs.size}): ${inputs.take(5).joinToString(", ")}\n")
        if (textSnippet.isNotBlank()) append("\nVisible text:\n$textSnippet")
    }
}

/**
 * Inspects the active Android Accessibility tree safely and transparently.
 * Never bypasses FLAG_SECURE or restricted screens.
 */
object ScreenIntelligence {
    fun captureCurrent(): ScreenSummary? {
        val svc = JarvisAccessibilityService.instance ?: return null
        val snap = runCatching { svc.readScreen(maxElements = 200) }.getOrNull() ?: return null
        return summarizeText(snap.foregroundPackage.orEmpty(), snap.text)
    }

    fun summarizeText(pkg: String, raw: String): ScreenSummary {
        val lines = raw.lines().filter { it.isNotBlank() }
        val buttons = mutableListOf<String>()
        val inputs = mutableListOf<String>()
        val snippets = mutableListOf<String>()

        for (line in lines) {
            val lower = line.lowercase()
            val cleaned = line.substringAfter("] ").substringAfter(": ").take(48).trim()
            if (cleaned.isBlank()) continue
            when {
                "button" in lower || "clickable" in lower -> if (buttons.size < 20) buttons += cleaned
                "edittext" in lower || "editable" in lower -> if (inputs.size < 10) inputs += cleaned
                else -> if (snippets.size < 10) snippets += cleaned
            }
        }
        return ScreenSummary(
            packageName = pkg,
            totalLines = lines.size,
            buttons = buttons.distinct(),
            inputs = inputs.distinct(),
            textSnippet = snippets.distinct().joinToString(" · ").take(500),
            rawSnapshot = raw.take(4000),
        )
    }
}
