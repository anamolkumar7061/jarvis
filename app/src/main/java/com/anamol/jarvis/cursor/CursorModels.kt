package com.anamol.jarvis.cursor

import com.anamol.jarvis.orb.OrbConfig
import org.json.JSONArray
import org.json.JSONObject

/** Eleven distinct visual cursor styles for the Jarvis Multi-Cursor Studio. */
enum class CursorStyle(val id: String, val displayName: String, val description: String) {
    CLASSIC("classic", "Classic", "Sharp minimalist vector pointer"),
    NEON("neon", "Neon", "High-contrast luminous edge"),
    GLASS("glass", "Glass", "Translucent frosted optics"),
    HOLOGRAPHIC("holographic", "Holographic", "Scanline prism reticle"),
    ENERGY("energy", "Energy", "Charged arc chevron"),
    PARTICLE("particle", "Particle", "Starlight drifting tip"),
    CIRCULAR("circular", "Circular", "Precision ring target"),
    MINIMAL("minimal", "Minimal", "Subtle micro-dot pointer"),
    CYBER("cyber", "Cyber", "Tactical corner bracket"),
    FUTURISTIC_AI("futuristic_ai", "Futuristic AI", "Dual-core diamond needle"),
    CUSTOM("custom", "Custom Image", "Your uploaded cursor image");

    companion object {
        fun fromId(id: String?): CursorStyle = entries.firstOrNull { it.id == id } ?: FUTURISTIC_AI
    }
}

/** Real-time visual state synchronized with authorized Jarvis actions. */
enum class CursorActionState(val label: String) {
    IDLE(""),
    MOVING("Moving…"),
    HOVERING("Focusing…"),
    CLICKING("Tapping…"),
    DOUBLE_CLICKING("Double-tapping…"),
    TYPING("Typing…"),
    SCROLLING("Scrolling…"),
    WAITING("Waiting…"),
    PROCESSING("Processing…"),
    COMPLETED("Task Completed"),
    ERROR("Action Failed"),
}

/** Visual rendering quality budget for Single/Multi-Cursor Engine (v0.5.0). */
enum class CursorQuality(val id: String, val label: String, val trailMultiplier: Float, val particleMultiplier: Float, val drawGlow: Boolean) {
    PERFORMANCE("performance", "Performance", 0.45f, 0.25f, false),
    BALANCED("balanced", "Balanced", 0.85f, 0.65f, true),
    CINEMATIC("cinematic", "Cinematic", 1.15f, 1.0f, true);

    companion object {
        fun fromId(id: String?): CursorQuality = entries.firstOrNull { it.id == id } ?: BALANCED
    }
}

/** Active task assigned to a specific visual cursor (zero fake/random idle cursors). */
data class CursorTaskDescriptor(
    val cursorId: String,
    val colorHex: String,
    val label: String,
    val taskId: String,
    val status: CursorActionState,
    /** Normalized target coordinate [0f..1f] inside the overlay/viewport. */
    val targetXNorm: Float = 0.5f,
    val targetYNorm: Float = 0.45f,
    val progressPct: Int = 0,
    val isPrimary: Boolean = false,
)

/** Performance budget presets shared across Cursor, Orb, and runtime services. */
enum class PerformanceMode(val id: String, val label: String, val maxParticles: Int, val targetFps: Int, val keepWarmMinutes: Int) {
    BATTERY_SAVER("battery_saver", "Battery Saver", 10, 30, 5),
    BALANCED("balanced", "Balanced", 24, 60, 15),
    PERFORMANCE("performance", "Performance", 48, 60, 30);

    companion object {
        fun fromId(id: String?): PerformanceMode = entries.firstOrNull { it.id == id } ?: BALANCED
    }
}

/** Original synthesized sound cues available in the Cursor Sound Studio. */
enum class CursorSoundEvent(val id: String, val label: String, val freqStartHz: Double, val freqEndHz: Double, val durationMs: Int) {
    MOVE("move", "Movement", 640.0, 720.0, 28),
    HOVER("hover", "Hover", 880.0, 960.0, 42),
    CLICK("click", "Click", 1320.0, 620.0, 36),
    DOUBLE_CLICK("double_click", "Double Click", 1480.0, 740.0, 95),
    TYPING("typing", "Typing", 980.0, 460.0, 22),
    SCROLL("scroll", "Scrolling", 520.0, 580.0, 24),
    TASK_START("task_start", "Task Start", 440.0, 880.0, 140),
    TASK_COMPLETE("task_complete", "Task Complete", 587.0, 1174.0, 190),
    ERROR("error", "Error", 340.0, 210.0, 160);

    companion object {
        fun fromId(id: String?): CursorSoundEvent = entries.firstOrNull { it.id == id } ?: CLICK
    }
}

/** Full Multi-Cursor visual & sound customization configuration. */
data class CursorConfig(
    val masterEnabled: Boolean = true,
    val style: CursorStyle = CursorStyle.FUTURISTIC_AI,
    val quality: CursorQuality = CursorQuality.BALANCED,
    val primaryHex: String = "#E4E4E7",
    val secondaryHex: String = "#3B82F6",
    val glowHex: String = "#06B6D4",
    val trailHex: String = "#8B5CF6",
    /** 0.6f .. 1.8f scale factor. */
    val sizeScale: Float = 1.0f,
    /** 0.0f .. 1.0f trail length ratio. */
    val trailLength: Float = 0.65f,
    /** 0.4f .. 2.2f movement/animation speed multiplier. */
    val animationSpeed: Float = 1.25f,
    /** 0.0f .. 1.0f particle density multiplier. */
    val particleDensity: Float = 0.6f,
    /** 0.0f .. 1.5f glow intensity multiplier. */
    val glowIntensity: Float = 0.75f,
    /** 0.35f .. 1.0f overall opacity. */
    val transparency: Float = 0.95f,
    /** Max concurrent task-assigned cursors allowed (1 = single cursor only; 2..5 = parallel task cursors). */
    val visualCursorCount: Int = 3,
    val showActionLabels: Boolean = true,
    val teleportTransitions: Boolean = false,
    val idleHideMs: Long = 2200L,
    val customImageFile: String = "",
    val externalOverlayEnabled: Boolean = true,
    val soundsEnabled: Boolean = true,
    val soundMasterVolume: Float = 0.45f,
    val soundVolumes: Map<String, Float> = CursorSoundEvent.entries.associate { it.id to 0.75f },
    val activeSoundProfileName: String = "Minimal Digital",
) {
    fun primaryColor(): Int = OrbConfig.safeParseColor(primaryHex, 0xFFE4E4E7.toInt())
    fun secondaryColor(): Int = OrbConfig.safeParseColor(secondaryHex, 0xFF3B82F6.toInt())
    fun glowColor(): Int = OrbConfig.safeParseColor(glowHex, 0xFF06B6D4.toInt())
    fun trailColor(): Int = OrbConfig.safeParseColor(trailHex, 0xFF8B5CF6.toInt())

    fun normalized(): CursorConfig = copy(
        primaryHex = OrbConfig.normalizeHex(primaryHex, "#E4E4E7"),
        secondaryHex = OrbConfig.normalizeHex(secondaryHex, "#3B82F6"),
        glowHex = OrbConfig.normalizeHex(glowHex, "#06B6D4"),
        trailHex = OrbConfig.normalizeHex(trailHex, "#8B5CF6"),
        sizeScale = sizeScale.coerceIn(0.6f, 1.8f),
        trailLength = trailLength.coerceIn(0f, 1f),
        animationSpeed = animationSpeed.coerceIn(0.4f, 2.2f),
        particleDensity = particleDensity.coerceIn(0f, 1f),
        glowIntensity = glowIntensity.coerceIn(0f, 1.5f),
        transparency = transparency.coerceIn(0.35f, 1f),
        visualCursorCount = visualCursorCount.coerceIn(1, 5),
        idleHideMs = idleHideMs.coerceIn(800L, 10000L),
        soundMasterVolume = soundMasterVolume.coerceIn(0f, 1f),
    )

    fun volumeFor(event: CursorSoundEvent): Float =
        (soundVolumes[event.id] ?: 0.75f).coerceIn(0f, 1f) * soundMasterVolume.coerceIn(0f, 1f)

    fun toJson(): JSONObject {
        val vols = JSONObject()
        soundVolumes.forEach { (k, v) -> vols.put(k, v.toDouble()) }
        return JSONObject()
            .put("master", masterEnabled)
            .put("style", style.id)
            .put("quality", quality.id)
            .put("primary", primaryHex)
            .put("secondary", secondaryHex)
            .put("glow", glowHex)
            .put("trail", trailHex)
            .put("size", sizeScale.toDouble())
            .put("trailLen", trailLength.toDouble())
            .put("speed", animationSpeed.toDouble())
            .put("particles", particleDensity.toDouble())
            .put("glowI", glowIntensity.toDouble())
            .put("alpha", transparency.toDouble())
            .put("count", visualCursorCount)
            .put("labels", showActionLabels)
            .put("teleport", teleportTransitions)
            .put("idleHideMs", idleHideMs)
            .put("customImg", customImageFile)
            .put("overlay", externalOverlayEnabled)
            .put("sounds", soundsEnabled)
            .put("soundVol", soundMasterVolume.toDouble())
            .put("vols", vols)
            .put("soundProfile", activeSoundProfileName)
    }

    companion object {
        /** Distinct non-red/non-pink/non-orange palette for parallel task cursors. */
        val MULTI_CURSOR_PALETTE = listOf(
            "#E4E4E7", // Primary Silver
            "#3B82F6", // Blue
            "#8B5CF6", // Purple
            "#06B6D4", // Cyan
            "#10B981", // Green
        )

        val COLOR_PRESETS = listOf(
            Triple("Silver Core", "#E4E4E7", "#71717A"),
            Triple("Electric Blue", "#3B82F6", "#1D4ED8"),
            Triple("Ice Cyan", "#06B6D4", "#0E7490"),
            Triple("Violet Pulse", "#8B5CF6", "#5B21B6"),
            Triple("Emerald Signal", "#10B981", "#047857"),
            Triple("Teal Focus", "#14B8A6", "#0F766E"),
        )

        fun fromJson(o: JSONObject?): CursorConfig {
            if (o == null) return CursorConfig()
            val volsJson = o.optJSONObject("vols")
            val vols = mutableMapOf<String, Float>()
            CursorSoundEvent.entries.forEach { ev ->
                vols[ev.id] = volsJson?.optDouble(ev.id, 0.75)?.toFloat() ?: 0.75f
            }
            return CursorConfig(
                masterEnabled = o.optBoolean("master", true),
                style = CursorStyle.fromId(o.optString("style")),
                quality = CursorQuality.fromId(o.optString("quality")),
                primaryHex = o.optString("primary", "#E4E4E7"),
                secondaryHex = o.optString("secondary", "#3B82F6"),
                glowHex = o.optString("glow", "#06B6D4"),
                trailHex = o.optString("trail", "#8B5CF6"),
                sizeScale = o.optDouble("size", 1.0).toFloat(),
                trailLength = o.optDouble("trailLen", 0.65).toFloat(),
                animationSpeed = o.optDouble("speed", 1.25).toFloat(),
                particleDensity = o.optDouble("particles", 0.6).toFloat(),
                glowIntensity = o.optDouble("glowI", 0.75).toFloat(),
                transparency = o.optDouble("alpha", 0.95).toFloat(),
                visualCursorCount = o.optInt("count", 3),
                showActionLabels = o.optBoolean("labels", true),
                teleportTransitions = o.optBoolean("teleport", false),
                idleHideMs = o.optLong("idleHideMs", 2200L),
                customImageFile = o.optString("customImg", ""),
                externalOverlayEnabled = o.optBoolean("overlay", true),
                soundsEnabled = o.optBoolean("sounds", true),
                soundMasterVolume = o.optDouble("soundVol", 0.45).toFloat(),
                soundVolumes = vols,
                activeSoundProfileName = o.optString("soundProfile", "Minimal Digital"),
            ).normalized()
        }
    }
}

/** Named sound profile saved inside the Cursor Sound Studio. */
data class CursorSoundProfile(
    val name: String,
    val masterVolume: Float,
    val volumes: Map<String, Float>,
) {
    fun toJson(): JSONObject {
        val vols = JSONObject()
        volumes.forEach { (k, v) -> vols.put(k, v.toDouble()) }
        return JSONObject()
            .put("name", name.trim().take(36).ifBlank { "Custom Profile" })
            .put("masterVolume", masterVolume.toDouble())
            .put("volumes", vols)
    }

    companion object {
        val BUILT_INS = listOf(
            CursorSoundProfile("Minimal Digital", 0.45f, CursorSoundEvent.entries.associate { it.id to 0.75f }),
            CursorSoundProfile("Silent Focus", 0.0f, CursorSoundEvent.entries.associate { it.id to 0f }),
            CursorSoundProfile("Soft Tactical", 0.35f, CursorSoundEvent.entries.associate {
                it.id to if (it == CursorSoundEvent.MOVE || it == CursorSoundEvent.SCROLL) 0.25f else 0.85f
            }),
        )

        fun listToJson(list: List<CursorSoundProfile>): String = JSONArray(list.map { it.toJson() }).toString()

        fun listFromJson(raw: String?): List<CursorSoundProfile> {
            if (raw.isNullOrBlank()) return BUILT_INS
            return runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { idx ->
                    val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                    val vObj = o.optJSONObject("volumes")
                    val map = CursorSoundEvent.entries.associate { ev ->
                        ev.id to (vObj?.optDouble(ev.id, 0.75)?.toFloat() ?: 0.75f)
                    }
                    CursorSoundProfile(
                        name = o.optString("name", "Profile"),
                        masterVolume = o.optDouble("masterVolume", 0.45).toFloat(),
                        volumes = map,
                    )
                }.ifEmpty { BUILT_INS }
            }.getOrDefault(BUILT_INS)
        }
    }
}
