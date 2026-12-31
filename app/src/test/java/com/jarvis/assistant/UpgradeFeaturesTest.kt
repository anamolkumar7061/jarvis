package com.jarvis.assistant

import android.content.Context
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.memory.MemoryActivity
import com.jarvis.assistant.memory.MemoryStore
import com.jarvis.assistant.security.CredentialCipher
import com.jarvis.assistant.tasks.TaskBoard
import com.jarvis.assistant.tasks.TaskState
import com.jarvis.assistant.tasks.TaskType
import com.jarvis.assistant.ui.ActivityFragment
import com.jarvis.assistant.ui.MainActivity
import com.jarvis.assistant.ui.OfflineActivity
import com.jarvis.assistant.ui.SecurityActivity
import com.jarvis.assistant.ui.SettingsCategoryActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpgradeFeaturesTest {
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
    }

    @Test
    fun credentialCipherMasksSecretsSafely() {
        assertEquals("Not set", CredentialCipher.mask(""))
        assertEquals("••••••••", CredentialCipher.mask("short123"))
        assertEquals("•••• 9xyz", CredentialCipher.mask("sk-live-secret-key-9xyz"))
        assertFalse(CredentialCipher.mask("sk-live-secret-key-9xyz").contains("secret"))
    }

    @Test
    fun settingsClearAllApiKeysWipesStoredKeys() {
        settings.saveProfile(
            ModelProfile(
                name = "Claude",
                providerId = "anthropic",
                baseUrl = "https://api.anthropic.com",
                apiKey = "sk-ant-test-1234",
                model = "claude-sonnet-4",
            )
        )
        assertEquals(1, settings.savedKeyCount())
        settings.clearAllApiKeys()
        assertEquals(0, settings.savedKeyCount())
        assertTrue(settings.profiles().single().apiKey.isEmpty())
    }

    @Test
    fun taskBoardSupportsPauseResumeAndCancel() {
        var now = 1000L
        val board = TaskBoard(now = { now })
        val task = board.start(1, "Open Maps and search coffee", TaskType.PHONE)
        assertTrue(task.running)
        assertFalse(task.paused)

        assertTrue(board.pause(1))
        assertEquals(TaskState.PAUSED, board.get(1)?.state)
        assertTrue(task.running)
        assertTrue(task.paused)
        assertFalse(board.pause(1)) // already paused
        assertNotNull(board.foreground())

        assertTrue(board.resume(1))
        assertEquals(TaskState.RUNNING, board.get(1)?.state)
        assertFalse(task.paused)
        assertFalse(board.resume(1)) // already running

        assertTrue(board.pause(1))
        val cancelled = board.cancel(1)
        assertTrue(cancelled?.wasRunning == true)
        assertEquals(TaskState.CANCELLED, board.get(1)?.state)
        assertFalse(task.running)
    }

    @Test
    fun memoryStoreV4TracksMetadataAndFilters() {
        val okId = store.startTask("Open Calculator", forContext = true)!!
        store.appendStep(okId, "Launched Calculator.")
        store.finishTask(okId, "Completed", modelName = "Gemini 2.5 Flash", durationMs = 1420L)

        val failId = store.startTask("Check weather", forContext = true)!!
        store.finishTask(failId, "Failed", modelName = "Groq Llama", durationMs = 810L, errorText = "Network timeout")

        val all = store.historyDetails()
        assertEquals(2, all.size)
        val failed = store.historyDetails(stateFilter = "Failed")
        assertEquals(1, failed.size)
        assertEquals("Groq Llama", failed.single().modelName)
        assertEquals(810L, failed.single().durationMs)
        assertEquals("Network timeout", failed.single().errorText)

        val completed = store.historyDetails(stateFilter = "Completed")
        assertEquals(1, completed.size)
        assertEquals("Gemini 2.5 Flash", completed.single().modelName)
        assertEquals(1420L, completed.single().durationMs)
        assertTrue(completed.single().stepCount >= 2)
    }

    @Test
    fun memoryStoreSearchesByQueryAndCategory() {
        store.addFact("Keep answers short and clear", style = true)
        store.addFact("Favorite coffee shop is Blue Bottle", style = false)
        store.addAlias("yt", "com.google.android.youtube", "YouTube")
        store.addPhraseCorrection("watsapp", "WhatsApp")

        assertEquals(4, store.memories().size)
        assertEquals(1, store.memories(category = "Preferences").size)
        assertEquals(1, store.memories(category = "Notes").size)
        assertEquals(2, store.memories(category = "Apps & Commands").size)
        assertEquals(1, store.memories(query = "blue bottle").size)
        assertEquals(1, store.memories(query = "watsapp", category = "Apps & Commands").size)
    }

    @Test
    fun upgradedScreensLaunchCleanly() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.goTo(R.id.nav_activity)
                ShadowLooper.idleMainLooper()
                val frag = activity.supportFragmentManager.findFragmentById(R.id.pages)
                assertTrue(frag is ActivityFragment)
            }
        }
        ActivityScenario.launch(SecurityActivity::class.java).use { scenario ->
            scenario.onActivity { assertNotNull(it.findViewById(android.R.id.content)) }
        }
        ActivityScenario.launch(OfflineActivity::class.java).use { scenario ->
            scenario.onActivity { assertNotNull(it.findViewById(android.R.id.content)) }
        }
        ActivityScenario.launch(MemoryActivity::class.java).use { scenario ->
            scenario.onActivity { assertNotNull(it.findViewById(android.R.id.content)) }
        }
        for (cat in listOf(
            SettingsCategoryActivity.CAT_VOICE,
            SettingsCategoryActivity.CAT_WAKE,
            SettingsCategoryActivity.CAT_AUTOMATION,
            SettingsCategoryActivity.CAT_BUBBLE,
            SettingsCategoryActivity.CAT_ISLAND,
            SettingsCategoryActivity.CAT_MEMORY,
            SettingsCategoryActivity.CAT_NOTIFICATIONS,
            SettingsCategoryActivity.CAT_PERFORMANCE,
            SettingsCategoryActivity.CAT_APPEARANCE,
            SettingsCategoryActivity.CAT_ABOUT,
        )) {
            ActivityScenario.launch<SettingsCategoryActivity>(SettingsCategoryActivity.intent(ctx, cat)).use { scenario ->
                scenario.onActivity { assertNotNull(it.findViewById(android.R.id.content)) }
            }
        }
    }
}
