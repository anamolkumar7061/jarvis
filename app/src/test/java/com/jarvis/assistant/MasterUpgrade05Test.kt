package com.jarvis.assistant

import com.jarvis.assistant.accessibility.ScreenIntelligence
import com.jarvis.assistant.agent.AgentRegistry
import com.jarvis.assistant.agent.AgentRole
import com.jarvis.assistant.agent.MultiAgentOrchestrator
import com.jarvis.assistant.brain.JarvisBrain
import com.jarvis.assistant.cursor.CursorConfig
import com.jarvis.assistant.cursor.CursorSoundEngine
import com.jarvis.assistant.cursor.CursorSoundEvent
import com.jarvis.assistant.cursor.CursorSoundProfile
import com.jarvis.assistant.cursor.CursorStore
import com.jarvis.assistant.cursor.CursorStyle
import com.jarvis.assistant.cursor.PerformanceMode
import com.jarvis.assistant.files.FileIntelligence
import com.jarvis.assistant.skills.SkillStore
import com.jarvis.assistant.tasks.PlanStepState
import com.jarvis.assistant.tasks.TaskPlanner
import com.jarvis.assistant.ui.AgentsHubActivity
import com.jarvis.assistant.ui.CursorStudioActivity
import com.jarvis.assistant.ui.DeveloperWorkspaceActivity
import com.jarvis.assistant.ui.FileIntelligenceActivity
import com.jarvis.assistant.ui.PerformanceCenterActivity
import com.jarvis.assistant.ui.ScreenIntelActivity
import com.jarvis.assistant.ui.SkillsStoreActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MasterUpgrade05Test {

    @Test
    fun cursorConfigRoundTripsAll11StylesAndValidatesBounds() {
        assertEquals(11, CursorStyle.entries.size)
        assertEquals(20, CursorSoundEvent.entries.size)
        assertEquals(3, PerformanceMode.entries.size)

        CursorStyle.entries.forEach { style ->
            val cfg = CursorConfig(
                style = style,
                visualCursorCount = 99,
                sizeScale = 9.0f,
                transparency = 0.01f,
                soundMasterVolume = 2.0f,
                primaryHex = "#38BDF8",
            ).normalized()
            assertEquals(5, cfg.visualCursorCount)
            assertEquals(1.8f, cfg.sizeScale, 0.001f)
            assertEquals(0.35f, cfg.transparency, 0.001f)
            assertEquals(1.0f, cfg.soundMasterVolume, 0.001f)

            val restored = CursorConfig.fromJson(cfg.toJson())
            assertEquals(style, restored.style)
            assertEquals("#38BDF8", restored.primaryHex)
            assertEquals(5, restored.visualCursorCount)
        }

        val ctx = RuntimeEnvironment.getApplication()
        val store = CursorStore(ctx)
        val profile = CursorSoundProfile(
            name = "Sci-Fi Soft",
            masterVolume = 0.7f,
            volumes = CursorSoundEvent.entries.associate { it.id to 0.7f },
        )
        store.saveSoundProfile(profile)
        assertTrue(store.soundProfiles().any { it.name == "Sci-Fi Soft" })
    }

    @Test
    fun cursorSoundEngineSynthesizesNonEmptyPcmForEveryEvent() {
        CursorSoundEvent.entries.forEach { ev ->
            val pcm = CursorSoundEngine.synthesizePcm(ev, sampleRate = 22050, volume = 0.8f)
            assertTrue("PCM for $ev should be non-empty", pcm.isNotEmpty())
            assertTrue("PCM for $ev should contain signal", pcm.any { it.toInt() != 0 })
        }
        val silent = CursorSoundEngine.synthesizePcm(CursorSoundEvent.CLICK, sampleRate = 22050, volume = 0f)
        assertTrue(silent.all { it.toInt() == 0 })
    }

    @Test
    fun multiAgentOrchestratorAndBrainCoordinateRequests() {
        assertTrue(AgentRole.entries.size >= 12)
        val codingPlan = MultiAgentOrchestrator.route("Debug my Kotlin code error and review architecture")
        assertEquals(AgentRole.CODING, codingPlan.primary)

        val ctx = RuntimeEnvironment.getApplication()
        val brain = JarvisBrain(ctx)
        val snap = brain.snapshot()
        assertTrue(snap.activeAiName.isNotBlank())
        assertTrue(snap.installedSkillsCount >= 1)

        val decision = brain.planRequest("Research Android Accessibility best practices", saveToPlanner = true)
        assertNotNull(decision.taskPlan.id)
        assertTrue(decision.taskPlan.steps.isNotEmpty())

        val reg = AgentRegistry(ctx)
        reg.setEnabled(AgentRole.AUTOMATION, false)
        assertFalse(reg.isEnabled(AgentRole.AUTOMATION))
        assertTrue(reg.history().isNotEmpty())
    }

    @Test
    fun taskPlannerSupportsCreatePauseResumeCancelRetryAndSensitiveFlags() {
        val ctx = RuntimeEnvironment.getApplication()
        val planner = TaskPlanner(ctx)
        val plan = planner.createPlan(
            goal = "Send payment email and archive notes",
            agentName = "Planner",
            stepTitles = listOf("Draft message", "Send email to team", "Delete old draft"),
        )
        assertTrue(plan.steps[1].sensitive)
        assertTrue(plan.steps[2].sensitive)
        assertEquals(PlanStepState.NEEDS_CONFIRMATION, plan.steps[1].state)

        val paused = planner.togglePause(plan.id, pause = true)
        assertTrue(paused?.paused == true)

        val resumed = planner.togglePause(plan.id, pause = false)
        assertFalse(resumed?.paused == true)

        val failed = planner.updateStep(plan.id, 1, PlanStepState.FAILED, "Network offline")
        assertEquals(PlanStepState.FAILED, failed?.steps?.first()?.state)

        val retried = planner.retryFailed(plan.id)
        assertEquals(PlanStepState.PENDING, retried?.steps?.first()?.state)

        val cancelled = planner.cancelPlan(plan.id)
        assertTrue(cancelled?.cancelled == true)
    }

    @Test
    fun skillStoreSupportsInstallToggleAndCustomSkills() {
        val ctx = RuntimeEnvironment.getApplication()
        val store = SkillStore(ctx)
        val initial = store.all()
        assertTrue(initial.size >= 5)

        val first = initial.first { it.installed }
        store.setEnabled(first.id, false)
        assertFalse(store.all().first { it.id == first.id }.enabled)

        val custom = store.addCustomSkill(
            name = "Standup Summary",
            description = "Creates a crisp daily standup update.",
            category = "Productivity",
            promptTemplate = "Summarize yesterday, today, blockers.",
        )
        assertTrue(store.all().any { it.id == custom.id })
        assertTrue(store.deleteCustomSkill(custom.id))
        assertFalse(store.all().any { it.id == custom.id })
    }

    @Test
    fun fileIntelligenceExtractsDocxSearchesAndAnalyzesCode() {
        val docxBytes = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("word/document.xml"))
                zip.write("<w:document><w:body><w:p><w:r><w:t>Hello Jarvis DOCX</w:t></w:r></w:p></w:body></w:document>".toByteArray())
                zip.closeEntry()
            }
            out.toByteArray()
        }
        val extracted = FileIntelligence.extractDocxText(docxBytes)
        assertTrue(extracted.contains("Hello Jarvis DOCX"))

        val code = """
            class DemoAgent {
                // TODO: handle timeout
                fun execute() { println("run") }
            }
        """.trimIndent()
        val hits = FileIntelligence.searchLines(code, "execute")
        assertEquals(1, hits.size)
        val analysis = FileIntelligence.analyzeCode(code)
        assertTrue(analysis.declarations.contains("DemoAgent"))
        assertTrue(analysis.declarations.contains("execute"))
        assertEquals(1, analysis.todoCount)

        val screen = ScreenIntelligence.summarizeText(
            "com.example.demo",
            "[1] Button: Send Message\n[2] EditText: Type reply\nWelcome back",
        )
        assertEquals("com.example.demo", screen.packageName)
        assertTrue(screen.buttons.any { it.contains("Send Message") })
        assertTrue(screen.inputs.any { it.contains("Type reply") })
    }

    @Test
    fun allMasterUpgrade05ActivitiesLaunchCleanly() {
        listOf(
            CursorStudioActivity::class.java,
            AgentsHubActivity::class.java,
            SkillsStoreActivity::class.java,
            FileIntelligenceActivity::class.java,
            ScreenIntelActivity::class.java,
            DeveloperWorkspaceActivity::class.java,
            PerformanceCenterActivity::class.java,
        ).forEach { cls ->
            val ctrl = Robolectric.buildActivity(cls).setup()
            assertNotNull("${cls.simpleName} should launch", ctrl.get())
            ctrl.pause().stop().destroy()
        }
    }
}
