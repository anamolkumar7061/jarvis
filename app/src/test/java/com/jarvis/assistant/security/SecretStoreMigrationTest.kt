package com.jarvis.assistant.security

import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.ModelProfile
import com.jarvis.assistant.PROVIDERS
import com.jarvis.assistant.Settings
import com.jarvis.assistant.ai.Endpoints
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SecretStoreMigrationTest {

    private fun profile() = ModelProfile(
        name = "OpenAI", providerId = "openai", baseUrl = "https://api.openai.com/v1",
        apiKey = "sk-secret", model = "gpt-4o", latencyMs = 412L, toolCapable = true,
    )

    @Test
    fun storedModelJsonNeverContainsTheRawKey() {
        val json = profile().toStoredJson()
        assertEquals("", json.getString("key"))
        assertTrue(json.has("keyRef"))
        assertFalse(json.toString().contains("sk-secret"))
        assertEquals(412L, json.getLong("latencyMs"))
        assertTrue(json.getBoolean("toolCapable"))
    }

    @Test
    fun storedModelJsonResolvesKeyFromReference() {
        val json = profile().toStoredJson()
        val origin = Endpoints.credentialOrigin(PROVIDERS.first { it.id == "openai" }.defaultBaseUrl)
        val restored = ModelProfile.fromJson(json) { o ->
            if (o.getString("keyRef") == SecretStore.ref("openai", origin)) "sk-secret" else ""
        }
        assertEquals("sk-secret", restored.apiKey)
        assertEquals(412L, restored.latencyMs)
        assertEquals(true, restored.toolCapable)
    }

    @Test
    fun untestedModelHasNullToolCapability() {
        val json = JSONObject().put("id", "x").put("name", "X").put("provider", "custom")
            .put("base", "https://example.com/v1").put("key", "").put("model", "m")
        val restored = ModelProfile.fromJson(json)
        assertNull(restored.toolCapable)
        assertEquals(0L, restored.latencyMs)
    }

    @Test
    fun clearAllCredentialsRemovesPlaintextKeysAndKeepsModels() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val settings = Settings(ctx)
        settings.saveProfile(profile())
        val prefs = ctx.getSharedPreferences("jarvis", android.content.Context.MODE_PRIVATE)
        assertFalse(prefs.getString("profiles", "[]")!!.contains("sk-secret"))
        settings.clearAllCredentials()
        assertEquals("", settings.profiles().first().apiKey)
        assertEquals(1, settings.profiles().size)
    }

    @Test
    fun modelKeySurvivesSaveWhenKeystoreIsUnavailable() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        if (SecretStore.available(ctx)) return // real device / Keystore-capable environment
        val settings = Settings(ctx)
        settings.saveProfile(profile())
        assertEquals("sk-secret", settings.profiles().first().apiKey)
        assertEquals(0, SecretStore.encryptedCount(ctx))
        settings.clearAllCredentials()
        assertEquals("", settings.profiles().first().apiKey)
    }
}
