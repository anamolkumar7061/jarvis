package com.jarvis.assistant.skills

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * A modular installable skill/plugin for Jarvis.
 * Only genuine, locally implemented or user-defined skills are listed — never fake external integrations.
 */
data class JarvisSkill(
    val id: String,
    val name: String,
    val description: String,
    val category: String,
    val version: String,
    val permissions: List<String>,
    val compatibility: String,
    val installed: Boolean,
    val enabled: Boolean,
    val isCustom: Boolean = false,
    val promptTemplate: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("desc", description)
        .put("cat", category)
        .put("ver", version)
        .put("perms", JSONArray(permissions))
        .put("compat", compatibility)
        .put("installed", installed)
        .put("enabled", enabled)
        .put("custom", isCustom)
        .put("prompt", promptTemplate)

    companion object {
        fun fromJson(o: JSONObject): JarvisSkill {
            val permsArr = o.optJSONArray("perms") ?: JSONArray()
            val perms = (0 until permsArr.length()).mapNotNull { permsArr.optString(it).takeIf(String::isNotBlank) }
            return JarvisSkill(
                id = o.optString("id", UUID.randomUUID().toString()),
                name = o.optString("name", "Skill"),
                description = o.optString("desc"),
                category = o.optString("cat", "General"),
                version = o.optString("ver", "1.0.0"),
                permissions = perms,
                compatibility = o.optString("compat", "Android 8.0+"),
                installed = o.optBoolean("installed", true),
                enabled = o.optBoolean("enabled", true),
                isCustom = o.optBoolean("custom", false),
                promptTemplate = o.optString("prompt"),
            )
        }

        fun builtIns(): List<JarvisSkill> = listOf(
            JarvisSkill(
                id = "skill_device_intel",
                name = "Device Diagnostics",
                description = "Inspect live battery, RAM, storage, and network status using Android telemetry.",
                category = "System",
                version = "1.2.0",
                permissions = listOf("Read-only system status"),
                compatibility = "Android 8.0+ · Offline",
                installed = true,
                enabled = true,
            ),
            JarvisSkill(
                id = "skill_file_intel",
                name = "Document & Code Reader",
                description = "Extract, search, and summarize TXT, DOCX, PDF, and code files selected via SAF.",
                category = "Productivity",
                version = "1.0.0",
                permissions = listOf("SAF Document Picker"),
                compatibility = "Android 8.0+ · Offline text parsing",
                installed = true,
                enabled = true,
            ),
            JarvisSkill(
                id = "skill_screen_intel",
                name = "Screen Intelligence",
                description = "Analyze visible interface controls, explain screens, and assist navigation.",
                category = "Automation",
                version = "1.1.0",
                permissions = listOf("Accessibility Service"),
                compatibility = "Android 8.0+",
                installed = true,
                enabled = true,
            ),
            JarvisSkill(
                id = "skill_browser_summary",
                name = "Web Page Summarizer",
                description = "Fetch public HTTPS pages safely and summarize key takeaways with your AI model.",
                category = "Research",
                version = "1.0.0",
                permissions = listOf("Internet (HTTPS only)"),
                compatibility = "Android 8.0+ · Online",
                installed = true,
                enabled = true,
            ),
            JarvisSkill(
                id = "skill_hindi_coach",
                name = "Hindi / Hinglish Writing Helper",
                description = "Refines replies, messages, and explanations cleanly in natural Hindi or Hinglish.",
                category = "Language",
                version = "1.0.0",
                permissions = listOf("Configured AI model"),
                compatibility = "All AI providers",
                installed = false,
                enabled = false,
                promptTemplate = "Reply in crisp, natural Hindi or Hinglish matching the user's tone.",
            ),
            JarvisSkill(
                id = "skill_code_reviewer",
                name = "Kotlin & Android Reviewer",
                description = "Checks snippets for null safety, lifecycle leaks, accessibility, and Play compliance.",
                category = "Developer",
                version = "1.0.0",
                permissions = listOf("Configured AI model"),
                compatibility = "All AI providers",
                installed = false,
                enabled = false,
                promptTemplate = "Review this Android/Kotlin code for bugs, security risks, and performance issues.",
            ),
            JarvisSkill(
                id = "skill_study_planner",
                name = "Smart Study Planner",
                description = "Breaks topics into focused study blocks, checklists, and revision prompts.",
                category = "Productivity",
                version = "1.0.0",
                permissions = listOf("Local memory (optional)"),
                compatibility = "All AI providers",
                installed = false,
                enabled = false,
                promptTemplate = "Create a clear step-by-step study plan with realistic milestones.",
            ),
        )
    }
}

class SkillStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun all(): List<JarvisSkill> {
        ensureSeeded()
        val raw = prefs.getString(KEY_SKILLS, "[]") ?: "[]"
        val list = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let(JarvisSkill::fromJson)
            }
        }.getOrDefault(emptyList())
        return list.ifEmpty { JarvisSkill.builtIns().also(::write) }
    }

    fun installedEnabled(): List<JarvisSkill> = all().filter { it.installed && it.enabled }

    fun setInstalled(id: String, installed: Boolean) {
        write(all().map { s ->
            if (s.id == id) s.copy(installed = installed, enabled = installed) else s
        })
    }

    fun setEnabled(id: String, enabled: Boolean) {
        write(all().map { s ->
            if (s.id == id && s.installed) s.copy(enabled = enabled) else s
        })
    }

    fun addCustomSkill(name: String, description: String, category: String, promptTemplate: String): JarvisSkill {
        val skill = JarvisSkill(
            id = "custom_${UUID.randomUUID()}",
            name = name.trim().take(48).ifBlank { "Custom Skill" },
            description = description.trim().take(200),
            category = category.trim().ifBlank { "Custom" },
            version = "1.0.0",
            permissions = listOf("Configured AI model"),
            compatibility = "User-defined · All providers",
            installed = true,
            enabled = true,
            isCustom = true,
            promptTemplate = promptTemplate.trim().take(800),
        )
        write(all() + skill)
        return skill
    }

    fun deleteCustomSkill(id: String): Boolean {
        val target = all().firstOrNull { it.id == id } ?: return false
        if (!target.isCustom) return false
        write(all().filterNot { it.id == id })
        return true
    }

    private fun ensureSeeded() {
        if (!prefs.contains(KEY_SKILLS)) write(JarvisSkill.builtIns())
    }

    private fun write(list: List<JarvisSkill>) {
        prefs.edit().putString(KEY_SKILLS, JSONArray(list.map { it.toJson() }).toString()).apply()
    }

    companion object {
        private const val PREFS = "jarvis_skills"
        private const val KEY_SKILLS = "skills"
    }
}
