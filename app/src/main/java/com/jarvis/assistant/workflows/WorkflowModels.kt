package com.jarvis.assistant.workflows

import com.jarvis.assistant.connectors.jsonToMap
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class TriggerType(val label: String) {
    MANUAL("Manual trigger"),
    VOICE_PHRASE("Voice / Command phrase"),
    SCHEDULED("Scheduled (JobScheduler)"),
    LOCAL_WEBHOOK("Local Webhook / Event"),
}

enum class ConditionType(val label: String) {
    ALWAYS("Always run"),
    NOT_EMPTY("Previous output not empty"),
    CONTAINS("Output contains text"),
    EQUALS("Output equals text"),
    REGEX("Matches regex pattern"),
}

enum class StepKind(val label: String) {
    CONNECTOR_ACTION("Connector Action"),
    AI_SUMMARIZE("AI Summarize / Transform"),
    MCP_TOOL("MCP Server Tool"),
    NOTIFICATION("Post Jarvis Alert"),
}

data class WorkflowCondition(
    val type: ConditionType = ConditionType.ALWAYS,
    val expected: String = "",
) {
    fun matches(input: String): Boolean = when (type) {
        ConditionType.ALWAYS -> true
        ConditionType.NOT_EMPTY -> input.isNotBlank()
        ConditionType.CONTAINS -> expected.isBlank() || input.contains(expected, ignoreCase = true)
        ConditionType.EQUALS -> input.trim().equals(expected.trim(), ignoreCase = true)
        ConditionType.REGEX -> expected.isBlank() || runCatching { Regex(expected, RegexOption.IGNORE_CASE).containsMatchIn(input) }.getOrDefault(false)
    }

    fun toJson(): JSONObject = JSONObject()
        .put("type", type.name)
        .put("expected", expected)

    companion object {
        fun fromJson(o: JSONObject?) = if (o == null) WorkflowCondition() else WorkflowCondition(
            type = runCatching { ConditionType.valueOf(o.optString("type")) }.getOrDefault(ConditionType.ALWAYS),
            expected = o.optString("expected"),
        )
    }
}

data class WorkflowStep(
    val id: String = UUID.randomUUID().toString(),
    val kind: StepKind,
    val title: String,
    val connectorId: String = "",
    val actionId: String = "",
    val accountLabel: String = "",
    val params: Map<String, String> = emptyMap(),
    val aiInstruction: String = "",
    val mcpServerId: String = "",
    val mcpToolName: String = "",
    val condition: WorkflowCondition = WorkflowCondition(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("kind", kind.name)
        .put("title", title)
        .put("cid", connectorId)
        .put("aid", actionId)
        .put("acct", accountLabel)
        .put("params", JSONObject(params))
        .put("ai", aiInstruction)
        .put("mcpSrv", mcpServerId)
        .put("mcpTool", mcpToolName)
        .put("cond", condition.toJson())

    companion object {
        fun fromJson(o: JSONObject) = WorkflowStep(
            id = o.optString("id", UUID.randomUUID().toString()),
            kind = runCatching { StepKind.valueOf(o.optString("kind")) }.getOrDefault(StepKind.CONNECTOR_ACTION),
            title = o.optString("title", "Step"),
            connectorId = o.optString("cid"),
            actionId = o.optString("aid"),
            accountLabel = o.optString("acct"),
            params = jsonToMap(o.optJSONObject("params")),
            aiInstruction = o.optString("ai"),
            mcpServerId = o.optString("mcpSrv"),
            mcpToolName = o.optString("mcpTool"),
            condition = WorkflowCondition.fromJson(o.optJSONObject("cond")),
        )
    }
}

data class ConnectorWorkflow(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val triggerType: TriggerType = TriggerType.MANUAL,
    val triggerPhrase: String = "",
    val intervalMinutes: Int = 60,
    val requireWifi: Boolean = true,
    val enabled: Boolean = false,
    val steps: List<WorkflowStep> = emptyList(),
    val lastRunAtMs: Long = 0L,
    val lastRunStatus: String = "Never run",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("desc", description)
        .put("trig", triggerType.name)
        .put("phrase", triggerPhrase)
        .put("interval", intervalMinutes)
        .put("wifi", requireWifi)
        .put("enabled", enabled)
        .put("steps", JSONArray(steps.map { it.toJson() }))
        .put("lastTs", lastRunAtMs)
        .put("lastStatus", lastRunStatus)

    companion object {
        fun fromJson(o: JSONObject): ConnectorWorkflow {
            val stepsArr = o.optJSONArray("steps") ?: JSONArray()
            val steps = (0 until stepsArr.length()).mapNotNull { i -> stepsArr.optJSONObject(i)?.let(WorkflowStep::fromJson) }
            return ConnectorWorkflow(
                id = o.optString("id", UUID.randomUUID().toString()),
                name = o.optString("name", "Workflow"),
                description = o.optString("desc"),
                triggerType = runCatching { TriggerType.valueOf(o.optString("trig")) }.getOrDefault(TriggerType.MANUAL),
                triggerPhrase = o.optString("phrase"),
                intervalMinutes = o.optInt("interval", 60).coerceAtLeast(15),
                requireWifi = o.optBoolean("wifi", true),
                enabled = o.optBoolean("enabled", false),
                steps = steps,
                lastRunAtMs = o.optLong("lastTs", 0L),
                lastRunStatus = o.optString("lastStatus", "Never run"),
            )
        }

        fun starterTemplates(): List<ConnectorWorkflow> = listOf(
            ConnectorWorkflow(
                id = "wf_rss_digest",
                name = "Tech Feed -> AI Digest",
                description = "Fetch Hacker News front page, summarize headlines with AI, and post alert.",
                triggerType = TriggerType.MANUAL,
                triggerPhrase = "tech digest",
                enabled = false,
                steps = listOf(
                    WorkflowStep(
                        kind = StepKind.CONNECTOR_ACTION,
                        title = "Fetch Hacker News Front Page",
                        connectorId = "hacker_news",
                        actionId = "front_page",
                    ),
                    WorkflowStep(
                        kind = StepKind.AI_SUMMARIZE,
                        title = "Summarize Top Stories",
                        aiInstruction = "Summarize these top headlines into 3 crisp bullet takeaways.",
                        condition = WorkflowCondition(ConditionType.NOT_EMPTY),
                    ),
                    WorkflowStep(
                        kind = StepKind.NOTIFICATION,
                        title = "Post Digest Notification",
                    ),
                ),
            ),
            ConnectorWorkflow(
                id = "wf_github_trello",
                name = "GitHub Issues -> Trello Card",
                description = "Fetch repository issues and create a summary card on Trello (requires accounts).",
                triggerType = TriggerType.MANUAL,
                triggerPhrase = "sync github to trello",
                enabled = false,
                steps = listOf(
                    WorkflowStep(
                        kind = StepKind.CONNECTOR_ACTION,
                        title = "Fetch GitHub Repos",
                        connectorId = "github",
                        actionId = "list_repos",
                    ),
                    WorkflowStep(
                        kind = StepKind.AI_SUMMARIZE,
                        title = "Highlight Priority Updates",
                        aiInstruction = "Pick the top 2 active repositories and create a brief 2-line status.",
                        condition = WorkflowCondition(ConditionType.NOT_EMPTY),
                    ),
                    WorkflowStep(
                        kind = StepKind.NOTIFICATION,
                        title = "Notify Completion",
                    ),
                ),
            ),
            ConnectorWorkflow(
                id = "wf_calendar_telegram",
                name = "Calendar -> Telegram Reminder",
                description = "Check upcoming Google Calendar events and send a daily reminder to Telegram.",
                triggerType = TriggerType.SCHEDULED,
                intervalMinutes = 1440,
                requireWifi = false,
                enabled = false,
                steps = listOf(
                    WorkflowStep(
                        kind = StepKind.CONNECTOR_ACTION,
                        title = "Fetch Google Calendar Events",
                        connectorId = "google_calendar",
                        actionId = "upcoming",
                    ),
                    WorkflowStep(
                        kind = StepKind.CONNECTOR_ACTION,
                        title = "Send Telegram Reminder",
                        connectorId = "telegram_bot",
                        actionId = "send_message",
                        params = mapOf("chatId" to "", "text" to "{{prev_output}}"),
                        condition = WorkflowCondition(ConditionType.NOT_EMPTY),
                    ),
                ),
            ),
        )
    }
}

data class WorkflowRunRecord(
    val timestampMs: Long,
    val workflowId: String,
    val workflowName: String,
    val success: Boolean,
    val summary: String,
    val stepsExecuted: Int,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("ts", timestampMs)
        .put("wid", workflowId)
        .put("wname", workflowName)
        .put("ok", success)
        .put("sum", summary)
        .put("steps", stepsExecuted)

    companion object {
        fun fromJson(o: JSONObject) = WorkflowRunRecord(
            timestampMs = o.optLong("ts"),
            workflowId = o.optString("wid"),
            workflowName = o.optString("wname"),
            success = o.optBoolean("ok", false),
            summary = o.optString("sum"),
            stepsExecuted = o.optInt("steps", 0),
        )
    }
}
