package com.jarvis.assistant

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.brain.CommandBrain
import com.jarvis.assistant.brain.RoutingPath
import com.jarvis.assistant.memory.MemoryStore
import com.jarvis.assistant.persona.LanguageManager
import com.jarvis.assistant.persona.LanguagePreference
import com.jarvis.assistant.persona.ReplyLanguage
import com.jarvis.assistant.runtime.LocalModelCatalog
import com.jarvis.assistant.runtime.LocalModelTier
import com.jarvis.assistant.search.SearchEngine
import com.jarvis.assistant.ui.AgentTaskConsoleActivity
import com.jarvis.assistant.ui.LocalModelHubActivity
import com.jarvis.assistant.ui.PersonalityActivity
import com.jarvis.assistant.ui.SearchHubActivity
import com.jarvis.assistant.voice.VoiceTypingHelper
import com.jarvis.assistant.voice.WakePhrase
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class JarvisV06Test {

    private lateinit var ctx: Context

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        ctx.getSharedPreferences("jarvis_language_v06", Context.MODE_PRIVATE).edit().clear().commit()
        ctx.getSharedPreferences(LocalModelCatalog.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        MemoryStore.get(ctx).clearAll()
        CommandBrain.get(ctx).clearAll()
    }

    @Test
    fun versionIsBumpedToV060() {
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        assertEquals("0.6.2", info.versionName)
    }

    @Test
    fun languageManagerDefaultsToHindiAndSwitchesNaturally() {
        assertEquals(LanguagePreference.HINDI, LanguageManager.getPreference(ctx))

        // Hindi-mixed query stays Hindi
        val hiResolved = LanguageManager.resolveReplyLanguage(
            LanguagePreference.HINDI,
            "Hello Jarvis, आज मौसम कैसा है?",
        )
        assertEquals(LanguagePreference.HINDI, hiResolved)

        // Pure English technical question switches naturally to English
        val enResolved = LanguageManager.resolveReplyLanguage(
            LanguagePreference.HINDI,
            "Explain how an API works.",
        )
        assertEquals(LanguagePreference.ENGLISH, enResolved)

        // Hinglish detection
        assertEquals(LanguagePreference.HINGLISH, LanguageManager.detectInputLanguage("aaj mausam kaisa hai"))

        // Auto-detect sticky behavior on short follow-up
        assertEquals(
            LanguagePreference.ENGLISH,
            LanguageManager.resolveReplyLanguage(LanguagePreference.AUTO_DETECT, "ok", LanguagePreference.ENGLISH),
        )

        // Devanagari instruction preserves technical terms
        val sysPrompt = LanguageManager.buildSystemInstruction(LanguagePreference.HINDI, "आज मौसम कैसा है?")
        assertTrue(sysPrompt.contains("Devanagari"))
        assertTrue(sysPrompt.contains("API"))
        assertTrue(sysPrompt.contains("GitHub"))
        assertTrue(sysPrompt.contains("Android"))
        assertTrue(sysPrompt.contains("RAM"))
        assertTrue(ReplyLanguage.instruction("hi").contains("Devanagari"))

        // Persistence across modes
        LanguageManager.setPreference(ctx, LanguagePreference.CUSTOM, "Marathi polite tone")
        assertEquals(LanguagePreference.CUSTOM, LanguageManager.getPreference(ctx))
        assertEquals("Marathi polite tone", LanguageManager.getCustomNote(ctx))
    }

    @Test
    fun wakePhraseDefaultsToHelloJarvisAndAllPresetsTokenize() {
        assertEquals("Hello Jarvis", WakePhrase.DEFAULT)
        assertTrue(WakePhrase.PRESETS.contains("Hello Jarvis"))
        WakePhrase.PRESETS.forEach { preset ->
            assertTrue("Expected valid preset: $preset", WakePhrase.isValid(preset))
            val kw = WakePhrase.keyword(ctx, preset)
            assertTrue("Expected non-empty keyword for $preset", kw.contains("@CUSTOM"))
        }
    }

    @Test
    fun voiceTypingIntentUsesConfiguredSpeechLanguage() {
        val intent = VoiceTypingHelper.buildIntent(ctx, "Test prompt")
        assertEquals(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH, intent.action)
        assertEquals("hi-IN", intent.getStringExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE))
    }

    @Test
    fun localModelCatalogEvaluatesExactly20ModelsWithHonestWarnings() {
        assertEquals(20, LocalModelCatalog.ALL_MODELS.size)
        val ids = LocalModelCatalog.ALL_MODELS.map { it.id }.toSet()
        assertEquals(20, ids.size)

        LocalModelCatalog.ALL_MODELS.forEach { m ->
            assertTrue("Missing repoUrl for ${m.id}", m.repoUrl.startsWith("https://huggingface.co/"))
            assertTrue("Missing license for ${m.id}", m.license.isNotBlank())
            assertTrue("Invalid size for ${m.id}", m.downloadSizeMb > 0)
            assertTrue("Invalid RAM for ${m.id}", m.estimatedRamMb > 0)
            assertTrue("Invalid context for ${m.id}", m.contextLength >= 2048)
        }

        // Low-RAM recommendation & Snapdragon 4 Gen 2 / 4B warning
        assertEquals(LocalModelTier.LOW_RESOURCE, LocalModelCatalog.recommendTier(4096))
        assertEquals(LocalModelTier.BALANCED, LocalModelCatalog.recommendTier(8000))
        assertEquals(LocalModelTier.ADVANCED, LocalModelCatalog.recommendTier(12000))

        val qwen4b = LocalModelCatalog.ALL_MODELS.first { it.id == "qwen3-4b" }
        val compat = LocalModelCatalog.checkDeviceCompatibility(qwen4b, totalRamMb = 4096, freeStorageMb = 1000)
        assertFalse(compat.canRunComfortably)
        assertNotNull(compat.warning)
        assertTrue(compat.warning!!.contains("RAM") || compat.warning!!.contains("Snapdragon"))
    }

    @Test
    fun hybridSearchOfflineAndOnlineParsingWorkAccurately() {
        MemoryStore.get(ctx).addFact("Project deadline is Friday", style = false)
        CommandBrain.get(ctx).recordExecution(
            rawCommand = "open telegram for team chat",
            path = RoutingPath.LOCAL_FAST,
            durationMs = 42,
            success = true,
            resultSummary = "Launched Telegram",
        )

        val offline = SearchEngine.searchOffline(ctx, "Friday")
        assertFalse(offline.isOnlineModeUsed)
        assertTrue(offline.results.any { it.title.contains("Friday") && !it.isOnline })

        val offlineCmd = SearchEngine.searchOffline(ctx, "telegram")
        assertTrue(offlineCmd.results.any { it.source == "Command History" })

        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse().setBody(
                    """{"Heading":"Android","AbstractText":"Android is a mobile OS.","AbstractURL":"https://en.wikipedia.org/wiki/Android","AbstractSource":"Wikipedia"}"""
                )
            )
            server.enqueue(
                MockResponse().setBody(
                    """{"query":{"search":[{"title":"Android (operating system)","snippet":"<b>Android</b> is an OS."}]}}"""
                )
            )
            val rewriteClient = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val target = server.url(chain.request().url.encodedPath)
                    chain.proceed(chain.request().newBuilder().url(target).build())
                }
                .build()
            val online = SearchEngine.searchOnline("Android", httpClient = rewriteClient)
            assertTrue(online.isOnlineModeUsed)
            assertTrue(online.results.any { it.source == "Wikipedia" && it.url?.startsWith("https://") == true })
            assertTrue(online.results.any { it.title == "Android (operating system)" && !it.snippet.contains("<b>") })
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun agentTaskConsolePlansAllowlistedToolsOnly() {
        val projSteps = AgentTaskConsoleActivity.planSteps("Create a new project named JarvisDemo with README.md")
        assertTrue(projSteps.any { it.toolName == "create_project_folder" })
        assertEquals("JarvisDemo", AgentTaskConsoleActivity.extractProjectName("Create a new project named JarvisDemo with README.md"))

        val hiSteps = AgentTaskConsoleActivity.planSteps("मेरी बैटरी और सेटिंग दिखाओ")
        assertTrue(hiSteps.any { it.toolName == "device_info" })
        assertTrue(hiSteps.any { it.toolName == "open_settings" })
        assertTrue(hiSteps.all { it.toolName in AgentTaskConsoleActivity.ALLOWLISTED_TOOLS })
    }

    @Test
    fun newV06ActivitiesLaunchCleanly() {
        listOf(
            LocalModelHubActivity::class.java,
            SearchHubActivity::class.java,
            AgentTaskConsoleActivity::class.java,
            PersonalityActivity::class.java,
        ).forEach { cls ->
            val ctrl = Robolectric.buildActivity(cls, Intent(ctx, cls)).setup()
            assertNotNull(ctrl.get())
            ctrl.pause().stop().destroy()
        }
    }
}
