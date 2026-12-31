package com.jarvis.assistant.agent

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Specialized AI agent roles coordinated by the central Jarvis Brain.
 * Preserves all earlier roles while adding File Management, Screen Assistant,
 * Voice, Automation, Knowledge, and System Information specialists.
 */
enum class AgentRole(
    val title: String,
    val focus: String,
    val permissions: List<String>,
    val category: String,
) {
    PLANNER(
        "Planner",
        "Break complex goals into ordered, verifiable steps",
        listOf("Internal routing"),
        "Core",
    ),
    RESEARCH(
        "Research Agent",
        "Gather, compare, and synthesize structured facts",
        listOf("AI model access"),
        "Intelligence",
    ),
    CODING(
        "Coding Agent",
        "Analyze, explain, debug, and generate clean code",
        listOf("AI model access", "Selected SAF files"),
        "Developer",
    ),
    BROWSER(
        "Browser Agent",
        "Search the web, inspect pages, and summarize URLs safely",
        listOf("Internet (HTTPS only)"),
        "Intelligence",
    ),
    FILE_MANAGEMENT(
        "File Management Agent",
        "Read, search, summarize, and organize user-picked files",
        listOf("Android SAF Picker (zero broad storage)"),
        "Productivity",
    ),
    SCREEN_ASSISTANT(
        "Screen Assistant",
        "Read visible controls and explain or assist navigation",
        listOf("Accessibility Service (optional)"),
        "Automation",
    ),
    VOICE(
        "Voice Agent",
        "Handle Hindi, Hinglish, and English speech & TTS",
        listOf("Microphone", "Voice Studio TTS"),
        "Interaction",
    ),
    AUTOMATION(
        "Automation Agent",
        "Run routines, triggers, alarms, and multi-step workflows",
        listOf("Routine Alarms", "App Intents"),
        "Automation",
    ),
    KNOWLEDGE(
        "Knowledge Agent",
        "Answer domain questions with clear step-by-step clarity",
        listOf("AI model access", "Local memory (approved)"),
        "Intelligence",
    ),
    SYSTEM_INFO(
        "System Info Agent",
        "Monitor real battery, RAM, storage, and network status",
        listOf("Read-only device telemetry"),
        "System",
    ),
    MEMORY(
        "Memory Agent",
        "Retrieve, categorize, and update approved local memories",
        listOf("Local SQLite memory store"),
        "Core",
    ),
    VERIFICATION(
        "Verification",
        "Check that actions completed accurately before finishing",
        listOf("Screen state / step output"),
        "Core",
    ),
}

data class AgentPlan(
    val primary: AgentRole,
    val agents: List<AgentRole>,
    val steps: List<String>,
    val isMultiStep: Boolean,
    val verifyResult: Boolean,
) {
    fun badge(): String = agents.joinToString(" → ") { it.title }

    fun promptGuidance(): String = if (!isMultiStep && agents.size == 1) {
        "Active agent: ${primary.title} (${primary.focus}). Complete this directly without unnecessary steps."
    } else {
        buildString {
            append("Active agents: ${badge()}.\n")
            append("Suggested plan:\n")
            steps.forEachIndexed { idx, s -> append("${idx + 1}. $s\n") }
            if (verifyResult) append("Before finishing, verify on the screen or output that the user's goal actually succeeded.\n")
        }
    }
}

/** One persisted execution log record for an agent invocation. */
data class AgentRunRecord(
    val agent: AgentRole,
    val request: String,
    val status: String,
    val timestamp: Long,
    val detail: String = "",
)

/** Manages per-agent enable/disable state and bounded execution history. */
class AgentRegistry(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(role: AgentRole): Boolean = prefs.getBoolean("enabled_${role.name}", true)

    fun setEnabled(role: AgentRole, enabled: Boolean) {
        prefs.edit().putBoolean("enabled_${role.name}", enabled).apply()
    }

    fun recordRun(role: AgentRole, request: String, status: String, detail: String = "") {
        val current = history().toMutableList()
        current.add(0, AgentRunRecord(role, request.take(120), status, System.currentTimeMillis(), detail.take(180)))
        val trimmed = current.take(MAX_HISTORY)
        val arr = JSONArray(trimmed.map { r ->
            JSONObject()
                .put("role", r.agent.name)
                .put("req", r.request)
                .put("status", r.status)
                .put("ts", r.timestamp)
                .put("detail", r.detail)
        })
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    fun history(filterRole: AgentRole? = null): List<AgentRunRecord> {
        val raw = prefs.getString(KEY_HISTORY, "[]") ?: "[]"
        val all = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val role = runCatching { AgentRole.valueOf(o.optString("role")) }.getOrNull() ?: return@mapNotNull null
                AgentRunRecord(
                    agent = role,
                    request = o.optString("req"),
                    status = o.optString("status", "DONE"),
                    timestamp = o.optLong("ts"),
                    detail = o.optString("detail"),
                )
            }
        }.getOrDefault(emptyList())
        return if (filterRole == null) all else all.filter { it.agent == filterRole }
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    companion object {
        private const val PREFS = "agent_registry"
        private const val KEY_HISTORY = "history"
        private const val MAX_HISTORY = 60
    }
}

/**
 * Lightweight central orchestrator selecting the best specialist agent(s) for any request.
 * Simple single-intent requests invoke one agent directly with zero extra overhead.
 */
object MultiAgentOrchestrator {
    private val codingWords = listOf(
        "code", "kotlin", "java", "python", "javascript", "typescript", "sql", "gradle", "git ",
        "github", "bug", "debug", "compile", "error", "stacktrace", "api", "regex", "script",
        "refactor", "function", "terminal", "project",
    )
    private val fileWords = listOf(
        "file", "pdf", "docx", "document", "summarise pdf", "summarize pdf", "csv", "folder",
        "organise", "organize", "extract text", "report",
    )
    private val screenWords = listOf(
        "on my screen", "this screen", "what is displayed", "read screen", "explain screen",
        "find button", "tap ", "click ", "scroll", "swipe", "type ", "open ",
    )
    private val voiceWords = listOf(
        "voice", "speak", "pronounce", "hindi voice", "tts", "read aloud", "accent",
    )
    private val automationWords = listOf(
        "routine", "workflow", "automate", "automation", "every day", "daily ", "schedule",
        "alarm", "timer", "trigger",
    )
    private val systemWords = listOf(
        "battery", "ram", "memory usage", "storage", "wifi status", "network status",
        "device info", "charging", "temperature", "performance",
    )
    private val browserWords = listOf(
        "http://", "https://", "www.", "website", "webpage", "browse", "browser", "chrome",
        "search the web", "google ", "summarize this page", "documentation", "docs", "article", "url",
    )
    private val researchWords = listOf(
        "research", "difference between", "pros and cons", "history of", "how does",
        "why does", "compare", "latest", "best way", "guide", "tutorial",
    )
    private val knowledgeWords = listOf(
        "explain", "what is ", "who is ", "define ", "meaning of", "tell me about", "formula",
    )
    private val memoryWords = listOf(
        "remember", "forget", "my preference", "what did i tell you", "save note",
        "you know about me", "memory",
    )
    private val multiStepMarkers = listOf(
        " and then ", " then ", " after that ", " first ", " step by step", " aur phir ", " uske baad ",
    )

    fun route(rawRequest: String): AgentPlan {
        val text = rawRequest.trim()
        val lower = text.lowercase()

        val matched = mutableListOf<AgentRole>()
        if (memoryWords.any { it in lower }) matched += AgentRole.MEMORY
        if (fileWords.any { it in lower }) matched += AgentRole.FILE_MANAGEMENT
        if (browserWords.any { it in lower }) matched += AgentRole.BROWSER
        if (researchWords.any { it in lower }) matched += AgentRole.RESEARCH
        if (codingWords.any { it in lower }) matched += AgentRole.CODING
        if (automationWords.any { it in lower }) matched += AgentRole.AUTOMATION
        if (systemWords.any { it in lower }) matched += AgentRole.SYSTEM_INFO
        if (voiceWords.any { it in lower }) matched += AgentRole.VOICE
        if (screenWords.any { it in lower }) matched += AgentRole.SCREEN_ASSISTANT
        if (matched.isEmpty() && knowledgeWords.any { it in lower }) matched += AgentRole.KNOWLEDGE

        val hasSequence = multiStepMarkers.any { it in lower } || lower.count { it == ',' } >= 2 || text.length > 140

        if (matched.size <= 1 && !hasSequence) {
            val primary = matched.firstOrNull() ?: AgentRole.SCREEN_ASSISTANT
            val needsVerify = primary in setOf(AgentRole.SCREEN_ASSISTANT, AgentRole.FILE_MANAGEMENT, AgentRole.AUTOMATION) &&
                (lower.contains("send") || lower.contains("call") || lower.contains("delete") || lower.contains("organise") || lower.contains("organize"))
            val agents = if (needsVerify) listOf(primary, AgentRole.VERIFICATION) else listOf(primary)
            return AgentPlan(
                primary = primary,
                agents = agents,
                steps = listOf(primary.focus),
                isMultiStep = false,
                verifyResult = needsVerify,
            )
        }

        val ordered = LinkedHashSet<AgentRole>()
        ordered += AgentRole.PLANNER
        ordered.addAll(if (matched.isEmpty()) listOf(AgentRole.KNOWLEDGE) else matched)
        ordered += AgentRole.VERIFICATION

        val steps = buildList {
            add("Break the instruction into ordered, verifiable steps.")
            ordered.filterNot { it == AgentRole.PLANNER || it == AgentRole.VERIFICATION }.forEach { role ->
                add("${role.title}: ${role.focus}.")
            }
            add("Verify every completed step before reporting the result.")
        }

        return AgentPlan(
            primary = matched.firstOrNull() ?: AgentRole.PLANNER,
            agents = ordered.toList(),
            steps = steps,
            isMultiStep = true,
            verifyResult = true,
        )
    }
}
