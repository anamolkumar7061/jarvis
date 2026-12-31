package com.jarvis.assistant.runtime

import android.content.Context
import com.jarvis.assistant.ModelProfile
import com.jarvis.assistant.Settings
import com.jarvis.assistant.agent.AgentRole
import com.jarvis.assistant.agent.Llm
import com.jarvis.assistant.agent.RateLimited
import com.jarvis.assistant.agent.ToolSpec
import com.jarvis.assistant.agent.obj
import com.jarvis.assistant.agent.str
import com.jarvis.assistant.brain.JarvisBrain
import org.json.JSONObject

data class AgentExecutionReport(
    val sessionId: String,
    val agentRole: AgentRole,
    val modelUsed: String,
    val reply: String,
    val toolsExecuted: List<ToolExecutionResult>,
    val pendingConfirmation: ToolExecutionResult?,
    val planId: String,
    val error: String? = null,
)

/**
 * End-to-end online task execution engine:
 * User Request -> Jarvis Brain -> Task Planner -> Local Agent Server / Tool Registry
 * -> Selected AI Model -> Tool Selection -> Permission Check -> Execution -> Verification -> Response
 */
class AgentExecutionEngine(context: Context) {
    private val app = context.applicationContext
    private val settings = Settings(app)
    private val brain = JarvisBrain(app)
    private val server = LocalAgentServer.get(app)

    /** Resolves the model for [role], honoring per-agent overrides and optional fallback chain. */
    fun orderedModelsFor(role: AgentRole): List<ModelProfile> {
        val overrideId = settings.agentModelId(role.name)
        val all = settings.modelsInOrder()
        if (overrideId.isNullOrBlank()) return if (settings.fallbackEnabled) all else all.take(1)
        val preferred = all.firstOrNull { it.id == overrideId } ?: return all
        return if (settings.fallbackEnabled) listOf(preferred) + all.filterNot { it.id == preferred.id }
        else listOf(preferred)
    }

    fun execute(
        request: String,
        confirmedTool: Boolean = false,
        onStatus: (String) -> Unit = {},
    ): AgentExecutionReport {
        val decision = brain.planRequest(request, saveToPlanner = true)
        val role = decision.agentPlan.primary
        val session = server.createSession(request, role.title)
        server.activeAgent = role.title
        server.appendLog("Session ${session.id}: ${role.title} handling '${request.take(60)}'")

        val candidates = orderedModelsFor(role)
        if (candidates.isEmpty()) {
            val msg = "No AI model configured yet. Open Online Model Hub to pick a provider (no Jarvis account required; bring your provider key or use a local server)."
            session.status = "NEEDS_MODEL"
            return AgentExecutionReport(
                sessionId = session.id,
                agentRole = role,
                modelUsed = "None",
                reply = msg,
                toolsExecuted = emptyList(),
                pendingConfirmation = null,
                planId = decision.taskPlan.id,
                error = msg,
            )
        }

        val toolSpecs = server.toolRegistry.tools.map { t ->
            ToolSpec(
                name = t.name,
                description = "${t.purpose} Risk: ${t.riskLevel.label}.",
                parameters = t.inputSchema.optJSONObject("properties")?.let { props ->
                    val pairs = props.keys().asSequence().map { k ->
                        k to str(props.optJSONObject(k)?.optString("description").orEmpty())
                    }.toList().toTypedArray()
                    obj(*pairs)
                } ?: obj(),
            )
        }

        val systemPrompt = buildString {
            append(decision.personality.buildPromptBlock())
            append("\n\nYou are executing inside the Jarvis Agent Runtime.\n")
            append(decision.agentPlan.promptGuidance())
            append("\nAlways use tools conservatively. Never assume unrestricted device access.")
        }

        var lastError: String? = null
        for ((idx, profile) in candidates.withIndex()) {
            onStatus(if (idx == 0) "Running with ${profile.name}…" else "Falling back to ${profile.name}…")
            try {
                val llmSession = Llm.newSession(profile.toConfig(), systemPrompt, toolSpecs)
                val firstTurn = llmSession.send(request, emptyList())
                val executed = mutableListOf<ToolExecutionResult>()
                var pendingConfirm: ToolExecutionResult? = null
                val toolOutputs = mutableListOf<com.jarvis.assistant.agent.ToolOutput>()

                for (call in firstTurn.toolCalls.take(5)) {
                    onStatus("Tool: ${call.name}…")
                    val res = server.toolRegistry.execute(call.name, call.arguments, confirmed = confirmedTool)
                    executed += res
                    if (res.needsConfirmation) {
                        pendingConfirm = res
                        toolOutputs += com.jarvis.assistant.agent.ToolOutput(
                            callId = call.id,
                            text = "Action paused pending explicit user confirmation: ${res.confirmationPrompt ?: res.output}",
                            isError = true,
                        )
                    } else {
                        toolOutputs += com.jarvis.assistant.agent.ToolOutput(
                            callId = call.id,
                            text = res.output,
                            isError = !res.ok,
                        )
                    }
                }

                val finalReply = if (toolOutputs.isNotEmpty()) {
                    llmSession.send(null, toolOutputs).text.ifBlank {
                        executed.joinToString("\n") { "• ${it.toolName}: ${it.output.take(240)}" }
                    }
                } else {
                    firstTurn.text.ifBlank { firstTurn.stopNote ?: "Completed." }
                }

                session.status = if (pendingConfirm != null) "AWAITING_CONFIRM" else "DONE"
                return AgentExecutionReport(
                    sessionId = session.id,
                    agentRole = role,
                    modelUsed = "${profile.name} (${profile.model})",
                    reply = finalReply,
                    toolsExecuted = executed,
                    pendingConfirmation = pendingConfirm,
                    planId = decision.taskPlan.id,
                )
            } catch (e: Throwable) {
                lastError = classifyProviderError(profile.name, e)
                server.appendLog("Model ${profile.name} failed: $lastError")
            }
        }

        session.status = "FAILED"
        return AgentExecutionReport(
            sessionId = session.id,
            agentRole = role,
            modelUsed = candidates.last().name,
            reply = lastError ?: "Model connection failed.",
            toolsExecuted = emptyList(),
            pendingConfirmation = null,
            planId = decision.taskPlan.id,
            error = lastError,
        )
    }

    companion object {
        /** Translates raw network/HTTP/SDK failures into actionable plain-English messages. */
        fun classifyProviderError(providerName: String, error: Throwable): String {
            val raw = error.message.orEmpty()
            val lower = raw.lowercase()
            return when {
                error is RateLimited || "429" in lower || "rate limit" in lower || "quota" in lower ->
                    "$providerName hit a rate limit or quota. Wait briefly or switch to a fallback model."
                "401" in lower || "403" in lower || "invalid api key" in lower || "unauthorized" in lower ->
                    "$providerName rejected the API key. Check your key in Online Model Hub."
                "502" in lower || "503" in lower || "504" in lower || "overloaded" in lower ->
                    "$providerName appears temporarily down. Try a fallback provider."
                "unknownhost" in lower || "failed to connect" in lower || "timeout" in lower ->
                    "Could not reach $providerName. Check internet connectivity or endpoint URL."
                "tool" in lower && "support" in lower ->
                    "$providerName model does not support tool calling. Choose a tool-capable model."
                else -> "$providerName error: ${raw.take(160).ifBlank { error.javaClass.simpleName }}"
            }
        }
    }
}
