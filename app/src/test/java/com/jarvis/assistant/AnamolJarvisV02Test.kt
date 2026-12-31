package com.jarvis.assistant

import android.content.Context
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.agent.AgentRole
import com.jarvis.assistant.agent.MultiAgentOrchestrator
import com.jarvis.assistant.memory.MemoryStore
import com.jarvis.assistant.notifications.NotificationLog
import com.jarvis.assistant.persona.PersonalityConfig
import com.jarvis.assistant.security.DiagnosticLog
import com.jarvis.assistant.ui.AppManagerActivity
import com.jarvis.assistant.ui.BrowserAssistantActivity
import com.jarvis.assistant.ui.DeviceIntelligenceActivity
import com.jarvis.assistant.ui.NotificationCenterActivity
import com.jarvis.assistant.ui.PersonalityActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnamolJarvisV02Test {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private lateinit var settings: Settings
    private lateinit var store: MemoryStore

    @Before
    fun setUp() {
        ctx.getSharedPreferences("jarvis", Context.MODE_PRIVATE).edit().clear().commit()
        settings = Settings(ctx)
        settings.onboarded = true
        store = MemoryStore.get(ctx)
        store.clearAll()
        DiagnosticLog.clear(ctx)
        NotificationLog.clear(ctx)
    }

    @Test
    fun packageIdentityIsUpdatedToAnamolJarvisV02() {
        assertEquals("com.jarvis.assistant", ctx.packageName)
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        assertEquals("0.6.2", info.versionName)
        assertEquals("Jarvis", ctx.getString(R.string.app_name))
    }

    @Test
    fun personalityEngineGeneratesConsistentPromptAndGreeting() {
        settings.assistantName = "Anamol AI"
        settings.responseLanguage = PersonalityConfig.LANG_HINGLISH
        settings.responseStyle = PersonalityConfig.STYLE_CONCISE
        settings.personalityInstructions = "Always give practical Android steps."

        val cfg = PersonalityConfig.fromSettings(settings)
        val prompt = cfg.buildPromptBlock()
        assertTrue(prompt.contains("Anamol AI"))
        assertTrue(prompt.contains("Hinglish"))
        assertTrue(prompt.contains("concise"))
        assertTrue(prompt.contains("practical Android steps"))
        assertTrue(cfg.greetingForHour(9).contains("Anamol AI"))
    }

    @Test
    fun multiAgentOrchestratorAvoidsOverheadForSimpleRequests() {
        val simple = MultiAgentOrchestrator.route("Open YouTube")
        assertFalse(simple.isMultiStep)
        assertEquals(listOf(AgentRole.SCREEN_ASSISTANT), simple.agents)

        val coding = MultiAgentOrchestrator.route("Debug this Kotlin error")
        assertFalse(coding.isMultiStep)
        assertEquals(listOf(AgentRole.CODING), coding.agents)

        val complex = MultiAgentOrchestrator.route("Research Kotlin coroutines, compare with threads, and then open Chrome to show the docs")
        assertTrue(complex.isMultiStep)
        assertTrue(AgentRole.PLANNER in complex.agents)
        assertTrue(AgentRole.RESEARCH in complex.agents)
        assertTrue(AgentRole.BROWSER in complex.agents)
        assertTrue(AgentRole.SCREEN_ASSISTANT in complex.agents)
        assertTrue(AgentRole.VERIFICATION in complex.agents)
    }

    @Test
    fun memoryStoreExportsAndImportsPortableJson() {
        store.addFact("Prefer short replies", style = true)
        store.addFact("Coffee preference is black", style = false)
        store.addAlias("yt", "com.google.android.youtube", "YouTube")
        store.addPhraseCorrection("watsapp", "WhatsApp")

        val json = store.exportJson()
        assertTrue(json.contains("Jarvis"))

        store.clearAll()
        assertEquals(0, store.memories().size)

        val imported = store.importJson(json)
        assertEquals(4, imported)
        assertEquals(4, store.memories().size)
    }

    @Test
    fun diagnosticLogAndNotificationCenterScrubSecrets() {
        DiagnosticLog.record(ctx, "ERROR", "LLM", "Auth failed with Bearer abcdef123456 and sk-secretkey999999")
        val entry = DiagnosticLog.all(ctx).single()
        assertFalse(entry.message.contains("abcdef123456"))
        assertFalse(entry.message.contains("sk-secretkey999999"))
        assertTrue(entry.message.contains("[REDACTED]"))

        NotificationLog.post(ctx, NotificationLog.Category.PROVIDER, "Model Error", "Key AIzaSyDummySecretKey123456789 rejected")
        val notif = NotificationLog.all(ctx).single()
        assertFalse(notif.detail.contains("AIzaSyDummySecretKey123456789"))
        assertEquals(1, NotificationLog.unreadCount(ctx))
        NotificationLog.markAllRead(ctx)
        assertEquals(0, NotificationLog.unreadCount(ctx))
    }

    @Test
    fun v02HubActivitiesLaunchCleanly() {
        for (cls in listOf(
            PersonalityActivity::class.java,
            DeviceIntelligenceActivity::class.java,
            AppManagerActivity::class.java,
            BrowserAssistantActivity::class.java,
            NotificationCenterActivity::class.java,
        )) {
            ActivityScenario.launch(cls).use { scenario ->
                scenario.onActivity { assertNotNull(it.findViewById(android.R.id.content)) }
            }
        }
    }
}
