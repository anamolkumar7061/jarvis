package com.jarvis.assistant.brain

import android.content.Context
import com.jarvis.assistant.Settings
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.agent.AgentPlan
import com.jarvis.assistant.agent.AgentRegistry
import com.jarvis.assistant.agent.MultiAgentOrchestrator
import com.jarvis.assistant.ai.Connectivity
import com.jarvis.assistant.connectors.ConnectorAccountStore
import com.jarvis.assistant.connectors.ConnectorCatalog
import com.jarvis.assistant.cursor.CursorStore
import com.jarvis.assistant.mcp.McpManager
import com.jarvis.assistant.memory.MemoryStore
import com.jarvis.assistant.persona.PersonalityConfig
import com.jarvis.assistant.profiles.AiProfileStore
import com.jarvis.assistant.routines.RoutineStore
import com.jarvis.assistant.skills.SkillStore
import com.jarvis.assistant.tasks.SmartTaskPlan
import com.jarvis.assistant.tasks.TaskPlanner
import com.jarvis.assistant.voice.VoiceCatalog
import com.jarvis.assistant.voice.VoiceStudioPrefs
import com.jarvis.assistant.workflows.WorkflowStore

/** Real readiness snapshot across every Jarvis Brain subsystem (zero fake metrics). */
data class BrainSnapshot(
    val activeAiName: String,
    val activeModelName: String,
    val activeVoiceName: String,
    val online: Boolean,
    val screenAccessActive: Boolean,
    val installedSkillsCount: Int,
    val routinesCount: Int,
    val memoriesCount: Int,
    val cursorEnabled: Boolean,
    val performanceModeLabel: String,
    val connectedConnectorsCount: Int = 0,
    val enabledWorkflowsCount: Int = 0,
    val approvedMcpToolsCount: Int = 0,
)

/** Coordinated decision produced by [JarvisBrain] for any natural-language user request. */
data class BrainDecision(
    val request: String,
    val agentPlan: AgentPlan,
    val taskPlan: SmartTaskPlan,
    val personality: PersonalityConfig,
    val matchingSkills: List<String>,
    val relevantMemories: List<String>,
    val matchingConnectors: List<String> = emptyList(),
)

/**
 * Central intelligence coordinator uniting models, memory, voice, automation, multi-agent
 * routing, skills, universal connectors, workflows, MCP tools, task planning, screen intelligence,
 * cursor settings, and AI profiles.
 */
class JarvisBrain(context: Context) {
    private val app = context.applicationContext
    val settings = Settings(app)
    val profiles = AiProfileStore(app)
    val voicePrefs = VoiceStudioPrefs(app)
    val agentRegistry = AgentRegistry(app)
    val planner = TaskPlanner(app)
    val skills = SkillStore(app)
    val routines = RoutineStore(app)
    val cursorStore = CursorStore(app)
    val connectorStore = ConnectorAccountStore(app)
    val connectorCatalog = ConnectorCatalog(app)
    val workflowStore = WorkflowStore(app)
    val mcpManager = McpManager(app)

    fun snapshot(): BrainSnapshot {
        val activeProfile = profiles.activeProfile()
        val voiceLabel = VoiceCatalog.findById(voicePrefs.defaultVoiceId)?.displayName ?: "Device TTS"
        val modelLabel = settings.primary()?.name ?: if (settings.aiMode.name == "OFFLINE") "On-device" else "None configured"
        val memCount = runCatching { MemoryStore.get(app).memories().size }.getOrDefault(0)
        val connectedConns = runCatching { connectorStore.connectedConnectorIds().size }.getOrDefault(0)
        val activeWorkflows = runCatching { workflowStore.all().count { it.enabled } }.getOrDefault(0)
        val approvedMcp = runCatching { mcpManager.servers().filter { it.enabled }.sumOf { s -> s.tools.count { it.approved } } }.getOrDefault(0)
        return BrainSnapshot(
            activeAiName = activeProfile.name,
            activeModelName = modelLabel,
            activeVoiceName = voiceLabel,
            online = Connectivity.isOnline(app),
            screenAccessActive = JarvisAccessibilityService.instance != null,
            installedSkillsCount = skills.installedEnabled().size,
            routinesCount = routines.all().size,
            memoriesCount = memCount,
            cursorEnabled = cursorStore.load().masterEnabled,
            performanceModeLabel = cursorStore.performanceMode.label,
            connectedConnectorsCount = connectedConns,
            enabledWorkflowsCount = activeWorkflows,
            approvedMcpToolsCount = approvedMcp,
        )
    }

    /** Understands intent, selects specialist agent(s), matches skills, connectors & memories, and creates a tracked plan. */
    fun planRequest(rawRequest: String, saveToPlanner: Boolean = true): BrainDecision {
        val clean = rawRequest.trim()
        val plan = MultiAgentOrchestrator.route(clean)
        val activeProfile = profiles.activeProfile()
        val q = clean.lowercase()
        val matchingSkills = skills.installedEnabled()
            .filter { s ->
                s.name.lowercase().split(" ").any { it.length > 3 && it in q } ||
                    s.category.lowercase() in q
            }
            .map { it.name }

        val matchingConnectors = runCatching {
            val connected = connectorStore.connectedConnectorIds()
            connectorCatalog.allManifests()
                .filter { m -> (m.id in connected || m.isCustom) && m.name.lowercase() in q }
                .map { it.name }
        }.getOrDefault(emptyList())

        val relevantMem = if (settings.shareMemoryWithCloud || settings.aiMode.name == "OFFLINE") {
            runCatching {
                MemoryStore.get(app).memories(query = clean.take(40)).take(3).map { it.title }
            }.getOrDefault(emptyList())
        } else emptyList()

        val taskPlan = if (saveToPlanner) {
            planner.createPlan(clean, plan.primary.title, plan.steps)
        } else {
            SmartTaskPlan(
                goal = clean,
                steps = plan.steps.mapIndexed { idx, s ->
                    com.jarvis.assistant.tasks.PlanStep(idx + 1, s, plan.primary.title)
                },
            )
        }
        agentRegistry.recordRun(plan.primary, clean, "PLANNED", plan.badge())

        return BrainDecision(
            request = clean,
            agentPlan = plan,
            taskPlan = taskPlan,
            personality = activeProfile.personalityConfig(),
            matchingSkills = matchingSkills,
            relevantMemories = relevantMem,
            matchingConnectors = matchingConnectors,
        )
    }
}
