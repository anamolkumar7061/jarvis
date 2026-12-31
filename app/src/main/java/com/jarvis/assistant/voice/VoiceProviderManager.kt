package com.jarvis.assistant.voice

import android.content.Context
import com.jarvis.assistant.CloudVoiceConfig
import com.jarvis.assistant.ai.Endpoints
import com.jarvis.assistant.security.CredentialCipher
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class VoiceApiAdapter(
    val id: String,
    val label: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val defaultVoice: String,
    val needsKey: Boolean = true,
) {
    OPENAI_COMPATIBLE("openai", "OpenAI / Compatible", "https://api.openai.com/v1", "gpt-4o-mini-tts", "onyx", true),
    ELEVENLABS("elevenlabs", "ElevenLabs", "https://api.elevenlabs.io/v1", "eleven_flash_v2_5", "JBFqnCBsd6RMkjVDRZzb", true),
    GOOGLE_CLOUD_TTS("google_cloud", "Google Cloud TTS", "https://texttospeech.googleapis.com/v1", "standard", "hi-IN-Standard-B", true),
    FISH_AUDIO("fish", "Fish Audio", "https://api.fish.audio/v1", "s2.1-pro", "", true),
    CUSTOM_OPENAI("custom", "Custom Endpoint", "https://localhost:8880/v1", "tts-1", "alloy", false);

    companion object {
        fun fromId(id: String?): VoiceApiAdapter = entries.firstOrNull { it.id == id } ?: CUSTOM_OPENAI
    }
}

/**
 * User-configured external TTS API profile stored with Android Keystore encryption.
 * Never logs or exposes full API keys through [maskedKey].
 */
data class CustomVoiceApiProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val adapter: VoiceApiAdapter,
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val voiceId: String,
    val languageCode: String = "hi-IN",
    val enabled: Boolean = true,
    val isDefault: Boolean = false,
) {
    fun maskedKey(): String = when {
        apiKey.isBlank() -> "No key"
        apiKey.length <= 6 -> "••••••"
        else -> "••••" + apiKey.takeLast(4)
    }

    fun toCloudConfig(): CloudVoiceConfig = CloudVoiceConfig(
        id = adapter.id,
        apiKey = apiKey,
        model = model.ifBlank { adapter.defaultModel },
        voice = voiceId.ifBlank { adapter.defaultVoice },
        baseUrl = baseUrl.ifBlank { adapter.defaultBaseUrl }.trimEnd('/'),
    )

    fun isSecureEndpoint(): Boolean = Endpoints.secure(baseUrl.ifBlank { adapter.defaultBaseUrl })
}

/**
 * Multi-profile Keystore-encrypted Custom Voice API manager (v0.5.0).
 * Supports create, edit, delete, set default, enable/disable, and safe masked inspection.
 */
class VoiceProviderManager private constructor(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun allProfiles(): List<CustomVoiceApiProfile> = runCatching {
        val raw = prefs.getString(KEY_PROFILES, "[]") ?: "[]"
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            val decryptedKey = o.optString("key").let { if (it.isNotEmpty()) CredentialCipher.decrypt(it) else "" }
            CustomVoiceApiProfile(
                id = o.optString("id", UUID.randomUUID().toString()),
                name = o.optString("name", "Custom Voice"),
                adapter = VoiceApiAdapter.fromId(o.optString("adapter")),
                baseUrl = o.optString("baseUrl"),
                apiKey = decryptedKey,
                model = o.optString("model"),
                voiceId = o.optString("voiceId"),
                languageCode = o.optString("languageCode", "hi-IN"),
                enabled = o.optBoolean("enabled", true),
                isDefault = o.optBoolean("isDefault", false),
            )
        }
    }.getOrDefault(emptyList())

    @Synchronized
    fun defaultProfile(): CustomVoiceApiProfile? =
        allProfiles().firstOrNull { it.enabled && it.isDefault } ?: allProfiles().firstOrNull { it.enabled }

    @Synchronized
    fun saveProfile(profile: CustomVoiceApiProfile) {
        val existing = allProfiles().toMutableList()
        val idx = existing.indexOfFirst { it.id == profile.id }
        val clean = profile.copy(
            name = profile.name.trim().ifBlank { profile.adapter.label },
            baseUrl = profile.baseUrl.trim().trimEnd('/').ifBlank { profile.adapter.defaultBaseUrl },
            model = profile.model.trim().ifBlank { profile.adapter.defaultModel },
            voiceId = profile.voiceId.trim().ifBlank { profile.adapter.defaultVoice },
        )
        if (idx >= 0) existing[idx] = clean else existing.add(clean)
        val finalList = if (clean.isDefault || existing.none { it.isDefault }) {
            val targetId = if (clean.isDefault) clean.id else existing.first().id
            existing.map { it.copy(isDefault = it.id == targetId) }
        } else existing
        writeAll(finalList)
    }

    @Synchronized
    fun setDefault(profileId: String) {
        val updated = allProfiles().map { it.copy(isDefault = it.id == profileId) }
        writeAll(updated)
    }

    @Synchronized
    fun setEnabled(profileId: String, enabled: Boolean) {
        val updated = allProfiles().map { if (it.id == profileId) it.copy(enabled = enabled) else it }
        writeAll(updated)
    }

    @Synchronized
    fun deleteProfile(profileId: String) {
        val remaining = allProfiles().filterNot { it.id == profileId }
        val normalized = if (remaining.isNotEmpty() && remaining.none { it.isDefault }) {
            remaining.mapIndexed { i, p -> p.copy(isDefault = i == 0) }
        } else remaining
        writeAll(normalized)
    }

    @Synchronized
    fun clearAll() {
        prefs.edit().remove(KEY_PROFILES).apply()
    }

    private fun writeAll(list: List<CustomVoiceApiProfile>) {
        val arr = JSONArray(list.map { p ->
            JSONObject()
                .put("id", p.id)
                .put("name", p.name)
                .put("adapter", p.adapter.id)
                .put("baseUrl", p.baseUrl)
                .put("key", if (p.apiKey.isNotEmpty()) CredentialCipher.encrypt(p.apiKey) else "")
                .put("model", p.model)
                .put("voiceId", p.voiceId)
                .put("languageCode", p.languageCode)
                .put("enabled", p.enabled)
                .put("isDefault", p.isDefault)
        })
        prefs.edit().putString(KEY_PROFILES, arr.toString()).apply()
    }

    companion object {
        private const val PREFS = "jarvis_custom_voice_apis"
        private const val KEY_PROFILES = "profiles"

        @Volatile private var instance: VoiceProviderManager? = null

        fun get(context: Context): VoiceProviderManager =
            instance ?: synchronized(this) {
                instance ?: VoiceProviderManager(context).also { instance = it }
            }

        internal fun resetForTest() {
            instance = null
        }
    }
}
