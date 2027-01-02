package com.jarvis.assistant.ui.future

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * User-created custom Orb geometry & animation design.
 * Renders directly in UnifiedOrbEngine on pure monochrome glass tones.
 */
data class CustomOrbDesign(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val baseEngineId: String = OrbEngine.DIVE.id,
    val spike: Float = 0.14f,           // 0..0.45
    val twist: Int = 5,                 // 1..14
    val solidSides: Int = 6,            // 3..10
    val solidSpike: Float = 0.65f,      // 0..1.6
    val speedMultiplier: Float = 1.0f,  // 0.4..2.4
    val ringScale: Float = 1.0f,        // 0.7..1.35
    val shadePreset: String = "silver", // silver, frost, graphite, pearl, obsidian
) {
    val engine: OrbEngine get() = OrbEngine.fromId(baseEngineId)

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("baseEngineId", baseEngineId)
        .put("spike", spike.toDouble())
        .put("twist", twist)
        .put("solidSides", solidSides)
        .put("solidSpike", solidSpike.toDouble())
        .put("speedMultiplier", speedMultiplier.toDouble())
        .put("ringScale", ringScale.toDouble())
        .put("shadePreset", shadePreset)

    companion object {
        fun fromJson(o: JSONObject): CustomOrbDesign = CustomOrbDesign(
            id = o.optString("id", UUID.randomUUID().toString()),
            name = o.optString("name", "Custom Orb").ifBlank { "Custom Orb" },
            baseEngineId = o.optString("baseEngineId", OrbEngine.DIVE.id),
            spike = o.optDouble("spike", 0.14).toFloat().coerceIn(0f, 0.45f),
            twist = o.optInt("twist", 5).coerceIn(1, 14),
            solidSides = o.optInt("solidSides", 6).coerceIn(3, 10),
            solidSpike = o.optDouble("solidSpike", 0.65).toFloat().coerceIn(0f, 1.6f),
            speedMultiplier = o.optDouble("speedMultiplier", 1.0).toFloat().coerceIn(0.4f, 2.4f),
            ringScale = o.optDouble("ringScale", 1.0).toFloat().coerceIn(0.7f, 1.35f),
            shadePreset = o.optString("shadePreset", "silver"),
        )
    }
}

/**
 * User-created custom AI Model / Persona combining custom system prompt,
 * preferred provider/model ID, custom Orb link, and voice cadence.
 */
data class CustomAiModel(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val tagline: String,
    val systemPrompt: String,
    val linkedOrbId: String? = null,
    val basePersonaId: String = AiPersona.JARVIS.id,
    val voiceSpeed: Float = 1.0f,
    val voicePitch: Float = 0.0f,
    val primaryModelId: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("tagline", tagline)
        .put("systemPrompt", systemPrompt)
        .put("linkedOrbId", linkedOrbId ?: "")
        .put("basePersonaId", basePersonaId)
        .put("voiceSpeed", voiceSpeed.toDouble())
        .put("voicePitch", voicePitch.toDouble())
        .put("primaryModelId", primaryModelId)

    companion object {
        fun fromJson(o: JSONObject): CustomAiModel = CustomAiModel(
            id = o.optString("id", UUID.randomUUID().toString()),
            name = o.optString("name", "My AI").ifBlank { "My AI" },
            tagline = o.optString("tagline", "Custom personal AI"),
            systemPrompt = o.optString("systemPrompt", "You are a sharp, helpful personal AI assistant."),
            linkedOrbId = o.optString("linkedOrbId").takeIf { it.isNotBlank() },
            basePersonaId = o.optString("basePersonaId", AiPersona.JARVIS.id),
            voiceSpeed = o.optDouble("voiceSpeed", 1.0).toFloat().coerceIn(0.7f, 1.4f),
            voicePitch = o.optDouble("voicePitch", 0.0).toFloat().coerceIn(-0.35f, 0.35f),
            primaryModelId = o.optString("primaryModelId", ""),
        )
    }
}

object CustomStudioStore {
    private const val PREFS = "jarvis_custom_studio"
    private const val K_ORBS = "custom_orbs_json"
    private const val K_MODELS = "custom_models_json"
    private const val K_ACTIVE_ORB = "active_custom_orb_id"
    private const val K_ACTIVE_MODEL = "active_custom_model_id"

    fun loadOrbs(context: Context): List<CustomOrbDesign> {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(K_ORBS, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { CustomOrbDesign.fromJson(it) }
            }
        }.getOrDefault(emptyList())
    }

    fun saveOrb(context: Context, orb: CustomOrbDesign) {
        val list = loadOrbs(context).toMutableList()
        val idx = list.indexOfFirst { it.id == orb.id }
        if (idx >= 0) list[idx] = orb else list.add(0, orb)
        val arr = JSONArray()
        list.take(30).forEach { arr.put(it.toJson()) }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(K_ORBS, arr.toString()).apply()
    }

    fun deleteOrb(context: Context, id: String) {
        val list = loadOrbs(context).filterNot { it.id == id }
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val edit = prefs.edit().putString(K_ORBS, arr.toString())
        if (prefs.getString(K_ACTIVE_ORB, null) == id) edit.remove(K_ACTIVE_ORB)
        edit.apply()
    }

    fun loadModels(context: Context): List<CustomAiModel> {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(K_MODELS, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { CustomAiModel.fromJson(it) }
            }
        }.getOrDefault(emptyList())
    }

    fun saveModel(context: Context, model: CustomAiModel) {
        val list = loadModels(context).toMutableList()
        val idx = list.indexOfFirst { it.id == model.id }
        if (idx >= 0) list[idx] = model else list.add(0, model)
        val arr = JSONArray()
        list.take(30).forEach { arr.put(it.toJson()) }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(K_MODELS, arr.toString()).apply()
    }

    fun deleteModel(context: Context, id: String) {
        val list = loadModels(context).filterNot { it.id == id }
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val edit = prefs.edit().putString(K_MODELS, arr.toString())
        if (prefs.getString(K_ACTIVE_MODEL, null) == id) edit.remove(K_ACTIVE_MODEL)
        edit.apply()
    }

    fun activeOrbId(context: Context): String? =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_ACTIVE_ORB, null)

    fun setActiveOrbId(context: Context, id: String?) {
        val e = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (id.isNullOrBlank()) e.remove(K_ACTIVE_ORB) else e.putString(K_ACTIVE_ORB, id)
        e.apply()
    }

    fun activeModelId(context: Context): String? =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_ACTIVE_MODEL, null)

    fun setActiveModelId(context: Context, id: String?) {
        val e = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (id.isNullOrBlank()) e.remove(K_ACTIVE_MODEL) else e.putString(K_ACTIVE_MODEL, id)
        e.apply()
    }
}
