package com.jarvis.assistant.profiles

import android.content.Context
import android.net.Uri
import com.jarvis.assistant.Settings
import com.jarvis.assistant.orb.OrbConfig
import com.jarvis.assistant.orb.SavedOrbDesign
import com.jarvis.assistant.voice.VoiceCatalog
import com.jarvis.assistant.voice.VoiceEngineType
import com.jarvis.assistant.voice.VoiceStudioPrefs
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Local persistent store for custom AI assistant profiles, saved Orb designs,
 * active profile switching, private avatar image files, and JSON export/import.
 */
class AiProfileStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val settings = Settings(app)
    private val studio = VoiceStudioPrefs(app)

    val avatarDir: File
        get() = File(app.filesDir, "avatars").apply { mkdirs() }

    /** All saved AI profiles (seeds Jarvis, Ultron, and Friday on first access). */
    fun profiles(): List<AiProfile> {
        ensureSeeded()
        val raw = prefs.getString(KEY_PROFILES, "[]") ?: "[]"
        val list = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                runCatching { AiProfile.fromJson(arr.getJSONObject(i)) }.getOrNull()
            }
        }.getOrDefault(emptyList())
        return list.ifEmpty {
            AiProfile.defaultPresets().also(::writeProfiles)
        }
    }

    var activeId: String
        get() {
            val all = profiles()
            val saved = prefs.getString(KEY_ACTIVE_ID, null)
            return saved?.takeIf { id -> all.any { it.id == id } }
                ?: all.firstOrNull { it.isDefault }?.id
                ?: all.first().id
        }
        set(value) {
            prefs.edit().putString(KEY_ACTIVE_ID, value).apply()
        }

    fun activeProfile(): AiProfile {
        val all = profiles()
        val id = activeId
        return all.firstOrNull { it.id == id } ?: all.first()
    }

    fun findById(id: String?): AiProfile? =
        id?.let { key -> profiles().firstOrNull { it.id == key } }

    fun save(profile: AiProfile, setActive: Boolean = false) {
        val all = profiles().toMutableList()
        val cleaned = profile.copy(
            name = profile.name.trim().take(36).ifBlank { "Jarvis" },
            orbConfig = profile.orbConfig.normalized(),
        )
        val idx = all.indexOfFirst { it.id == cleaned.id }
        if (idx >= 0) all[idx] = cleaned else all.add(cleaned)
        val finalList = if (cleaned.isDefault) {
            all.map { it.copy(isDefault = it.id == cleaned.id) }
        } else if (all.none { it.isDefault }) {
            all.mapIndexed { i, p -> p.copy(isDefault = i == 0) }
        } else {
            all
        }
        writeProfiles(finalList)
        if (setActive || activeId == cleaned.id) {
            activate(cleaned.id)
        }
    }

    fun setDefault(id: String) {
        val all = profiles()
        if (all.none { it.id == id }) return
        writeProfiles(all.map { it.copy(isDefault = it.id == id) })
    }

    fun duplicate(id: String): AiProfile? {
        val source = findById(id) ?: return null
        val copy = source.copy(
            id = UUID.randomUUID().toString(),
            name = "${source.name} Copy".take(36),
            isDefault = false,
            logoImagePath = duplicateAvatarFile(source.logoImagePath),
        )
        save(copy, setActive = false)
        return copy
    }

    /** Deletes a profile unless it is the last remaining profile. Returns true if deleted. */
    fun delete(id: String): Boolean {
        val all = profiles()
        if (all.size <= 1) return false
        val target = all.firstOrNull { it.id == id } ?: return false
        val remaining = all.filterNot { it.id == id }.toMutableList()
        if (target.isDefault && remaining.isNotEmpty()) {
            remaining[0] = remaining[0].copy(isDefault = true)
        }
        deleteAvatarFile(target.logoImagePath)
        writeProfiles(remaining)
        if (prefs.getString(KEY_ACTIVE_ID, null) == id) {
            activate(remaining.first().id)
        }
        return true
    }

    /** Switches the active AI profile and syncs Personality, Voice Studio, and Model settings. */
    fun activate(id: String): Boolean {
        val target = findById(id) ?: return false
        activeId = target.id
        applyProfileToApp(target)
        return true
    }

    /** Updates just the OrbConfig of a specific (or active) profile immediately. */
    fun updateOrb(config: OrbConfig, profileId: String = activeId) {
        val target = findById(profileId) ?: activeProfile()
        save(target.copy(orbConfig = config.normalized()), setActive = (profileId == activeId))
    }

    /** Copies a user-picked photo URI into app-private storage (no broad storage permission needed). */
    fun importAvatar(uri: Uri, profileId: String): String? = runCatching {
        val dest = File(avatarDir, "avatar_${profileId}_${System.currentTimeMillis()}.jpg")
        app.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { output -> input.copyTo(output) }
        } ?: return null
        if (dest.length() == 0L) {
            dest.delete()
            return null
        }
        dest.name
    }.getOrNull()

    fun avatarFile(path: String): File? {
        if (path.isBlank() || path.contains("..") || path.contains("/") || path.contains("\\")) return null
        return File(avatarDir, path).takeIf { it.exists() && it.isFile }
    }

    // ---- Saved Orb Designs ----

    fun savedOrbDesigns(): List<SavedOrbDesign> =
        SavedOrbDesign.listFromJson(prefs.getString(KEY_SAVED_ORBS, null))

    fun saveOrbDesign(name: String, config: OrbConfig): SavedOrbDesign {
        val item = SavedOrbDesign(
            id = UUID.randomUUID().toString(),
            name = name.trim().take(40).ifBlank { "Custom Orb" },
            config = config.normalized(),
        )
        val updated = savedOrbDesigns() + item
        prefs.edit().putString(KEY_SAVED_ORBS, SavedOrbDesign.listToJson(updated)).apply()
        return item
    }

    fun deleteOrbDesign(id: String) {
        val updated = savedOrbDesigns().filterNot { it.id == id }
        prefs.edit().putString(KEY_SAVED_ORBS, SavedOrbDesign.listToJson(updated)).apply()
    }

    // ---- Export / Import JSON ----

    fun exportJson(): String = JSONObject()
        .put("version", 1)
        .put("activeId", activeId)
        .put("profiles", JSONArray(profiles().map { it.toJson() }))
        .put("savedOrbs", JSONArray(savedOrbDesigns().map { it.toJson() }))
        .toString(2)

    data class ImportResult(val profilesImported: Int, val orbsImported: Int)

    fun importJson(raw: String): ImportResult {
        val obj = JSONObject(raw)
        val importedProfiles = mutableListOf<AiProfile>()
        val existingIds = profiles().map { it.id }.toMutableSet()
        val pArr = obj.optJSONArray("profiles") ?: JSONArray()
        for (i in 0 until pArr.length()) {
            val pObj = pArr.optJSONObject(i) ?: continue
            val parsed = runCatching { AiProfile.fromJson(pObj) }.getOrNull() ?: continue
            val safeId = if (parsed.id in existingIds) UUID.randomUUID().toString() else parsed.id
            existingIds.add(safeId)
            // Never import external filesystem avatar paths from untrusted JSON.
            val clean = parsed.copy(
                id = safeId,
                logoType = if (parsed.logoType == LogoType.IMAGE) LogoType.BUILTIN else parsed.logoType,
                logoImagePath = "",
                isDefault = false,
            )
            importedProfiles.add(clean)
        }
        if (importedProfiles.isNotEmpty()) {
            writeProfiles(profiles() + importedProfiles)
        }

        val importedOrbs = mutableListOf<SavedOrbDesign>()
        val oArr = obj.optJSONArray("savedOrbs") ?: JSONArray()
        for (i in 0 until oArr.length()) {
            val oObj = oArr.optJSONObject(i) ?: continue
            val parsed = runCatching { SavedOrbDesign.fromJson(oObj) }.getOrNull() ?: continue
            importedOrbs.add(parsed.copy(id = UUID.randomUUID().toString()))
        }
        if (importedOrbs.isNotEmpty()) {
            prefs.edit().putString(KEY_SAVED_ORBS, SavedOrbDesign.listToJson(savedOrbDesigns() + importedOrbs)).apply()
        }
        return ImportResult(importedProfiles.size, importedOrbs.size)
    }

    // ---- Sync active profile into live subsystems ----

    fun applyProfileToApp(profile: AiProfile) {
        settings.assistantName = profile.name
        settings.responseLanguage = profile.language
        settings.responseStyle = profile.personalityStyle
        settings.customGreeting = profile.greeting
        settings.personalityInstructions = profile.systemInstructions

        if (profile.modelId.isNotBlank() && settings.profiles().any { it.id == profile.modelId }) {
            settings.primaryId = profile.modelId
        }

        if (profile.voiceId.isNotBlank()) {
            val entry = VoiceCatalog.findById(profile.voiceId)
            if (entry != null) {
                studio.defaultVoiceId = entry.id
                settings.voiceEngine = when (entry.engine) {
                    VoiceEngineType.PIPER_SHERPA -> "piper"
                    VoiceEngineType.KOKORO -> {
                        settings.kokoroSpeaker = entry.speakerId
                        "kokoro"
                    }
                    VoiceEngineType.CLOUD_OPENAI -> "openai"
                    VoiceEngineType.CLOUD_GEMINI -> "gemini"
                    VoiceEngineType.CLOUD_ELEVENLABS -> "elevenlabs"
                    VoiceEngineType.CLOUD_FISH -> "fish"
                    VoiceEngineType.CLOUD_CUSTOM -> "custom"
                    VoiceEngineType.SYSTEM -> "system"
                }
            }
        }
    }

    private fun ensureSeeded() {
        if (prefs.contains(KEY_PROFILES)) return
        val defaults = AiProfile.defaultPresets()
        writeProfiles(defaults)
        prefs.edit().putString(KEY_ACTIVE_ID, defaults.first().id).apply()
    }

    private fun writeProfiles(list: List<AiProfile>) {
        prefs.edit().putString(KEY_PROFILES, JSONArray(list.map { it.toJson() }).toString()).apply()
    }

    private fun duplicateAvatarFile(fileName: String): String {
        val src = avatarFile(fileName) ?: return ""
        val dest = File(avatarDir, "avatar_copy_${System.currentTimeMillis()}.jpg")
        return runCatching {
            src.copyTo(dest, overwrite = true)
            dest.name
        }.getOrDefault("")
    }

    private fun deleteAvatarFile(fileName: String) {
        avatarFile(fileName)?.delete()
    }

    companion object {
        const val PREFS_NAME = "ai_profiles"
        private const val KEY_PROFILES = "profiles"
        private const val KEY_ACTIVE_ID = "active_id"
        private const val KEY_SAVED_ORBS = "saved_orbs"
    }
}
