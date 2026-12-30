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
    LONG_PRESSING("Long-pressing…"),
    TYPING("Typing…"),
    WORD_NAV("Word Nav…"),
    SELECTING("Selecting…"),
    DRAGGING("Dragging…"),
    SCROLLING("Scrolling…"),
    WAITING("Waiting…"),
    PROCESSING("Processing…"),
    COMPLETED("Task Completed"),
    CANCELLED("Cancelled"),
    ERROR("Action Failed"),
}

/**
 * Authoritative 13-state FSM for the Cursor Engine (v0.6.1).
 * The visual overlay follows this state machine; animations never dictate device actions.
 */
enum class CursorLifecycleState(val id: String, val isTerminal: Boolean = false) {
    IDLE("idle"),
    INITIALIZING("initializing"),
    ACTIVE("active"),
    MOVING("moving"),
    INTERACTING("interacting"),
    VERIFYING("verifying"),
    PAUSED("paused"),
    COMPLETED("completed", isTerminal = true),
    HIDING("hiding"),
    CANCELLED("cancelled", isTerminal = true),
    FAILED("failed", isTerminal = true),
    RECOVERING("recovering"),
    WAITING_FOR_PERMISSION("waiting_for_permission");
}

/** Movement interpolation & curve style for the Cursor Movement Engine. */
enum class CursorMovementMode(val id: String, val label: String) {
    INSTANT("instant", "Instant"),
    FAST_EASE("fast_ease", "Fast Ease"),
    SMOOTH_BEZIER("smooth_bezier", "Smooth"),
    PRECISION("precision", "Precision"),
    ADAPTIVE("adaptive", "Adaptive"),
    LINEAR("linear", "Linear"),
    WORD_STEP("word_step", "Word Step");

    companion object {
        fun fromId(id: String?): CursorMovementMode = entries.firstOrNull { it.id == id } ?: ADAPTIVE
    }
}

/** Word/text navigation granularity. */
enum class TextNavMode(val id: String, val label: String) {
    CHARACTER("char", "Char"),
    WORD("word", "Word"),
    SENTENCE("sentence", "Sentence"),
    PARAGRAPH("paragraph", "Paragraph");

    companion object {
        fun fromId(id: String?): TextNavMode = entries.firstOrNull { it.id == id } ?: WORD
    }
}

/** Speed Controller presets mapping to default move duration & word-nav interval. */
enum class CursorSpeedPreset(
    val id: String,
    val label: String,
    val moveDurationMs: Long,
    val wordNavMs: Long,
) {
    VERY_SLOW("very_slow", "Very Slow", 520L, 420L),
    SLOW("slow", "Slow", 340L, 280L),
    NORMAL("normal", "Normal", 200L, 170L),
    FAST("fast", "Fast", 120L, 100L),
    ULTRA_FAST("ultra_fast", "Ultra Fast", 65L, 55L),
    INSTANT("instant", "Instant", 16L, 16L),
    CUSTOM("custom", "Custom", 180L, 150L);

    companion object {
        fun fromId(id: String?): CursorSpeedPreset = entries.firstOrNull { it.id == id } ?: NORMAL
    }
}

/** Three distinct synthesized sound palettes across all 20 cursor events. */
enum class CursorSoundStyle(val id: String, val label: String, val pitchMul: Double, val harmonicGain: Double) {
    MINIMAL("minimal", "Minimal", 1.0, 0.08),
    DIGITAL("digital", "Digital", 1.28, 0.28),
    MECHANICAL("mechanical", "Mechanical", 0.72, 0.45);

    companion object {
        fun fromId(id: String?): CursorSoundStyle = entries.firstOrNull { it.id == id } ?: MINIMAL
    }
}

/** Visual rendering quality budget for Single/Multi-Cursor Engine. */
enum class CursorQuality(
    val id: String,
    val label: String,
    val trailMultiplier: Float,
    val particleMultiplier: Float,
    val drawGlow: Boolean,
) {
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

/** Resolved screen bounding box for a word/span inside a text field or view. */
data class CursorWordBounds(
    val word: String,
    val startIndex: Int,
    val endIndex: Int,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    /** True only when resolved via Accessibility character locations (API 26+). */
    val isExact: Boolean,
) {
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}

/** Privacy-safe structured diagnostic log entry (never stores typed passwords/messages). */
data class CursorDiagnosticEntry(
    val timestampMs: Long,
    val level: String,
    val component: String,
    val message: String,
)

/** Live snapshot rendered in Cursor Diagnostics screen. */
data class CursorDiagnosticsSnapshot(
    val lifecycle: CursorLifecycleState,
    val actionState: CursorActionState,
    val activeCursorCount: Int,
    val queuedMoves: Int,
    val overlayAttached: Boolean,
    val lastError: String,
    val recoveryCount: Int,
    val avgMoveLatencyMs: Float,
    val droppedFramesHint: Int,
    val soundMuted: Boolean,
    val soundStyle: CursorSoundStyle,
    val speedPreset: CursorSpeedPreset,
    val movementMode: CursorMovementMode,
    val viewportWidth: Int,
    val viewportHeight: Int,
    val primaryX: Float,
    val primaryY: Float,
    val selfCheckSummary: String,
    val logs: List<CursorDiagnosticEntry>,
)

/** Performance budget presets shared across Cursor, Orb, and runtime services. */
enum class PerformanceMode(
    val id: String,
    val label: String,
    val maxParticles: Int,
    val targetFps: Int,
    val keepWarmMinutes: Int,
) {
    BATTERY_SAVER("battery_saver", "Battery Saver", 10, 30, 5),
    BALANCED("balanced", "Balanced", 24, 60, 15),
    PERFORMANCE("performance", "Performance", 48, 60, 30);

    companion object {
        fun fromId(id: String?): PerformanceMode = entries.firstOrNull { it.id == id } ?: BALANCED
    }
}

/** All 20 original synthesized sound cues for the Cursor Sound Engine (v0.6.1). */
enum class CursorSoundEvent(
    val id: String,
    val label: String,
    val freqStartHz: Double,
    val freqEndHz: Double,
    val durationMs: Int,
) {
    SPAWN("spawn", "Cursor Spawn", 420.0, 920.0, 72),
    MOVE("move", "Movement", 640.0, 720.0, 26),
    HOVER("hover", "Hover / Focus", 880.0, 960.0, 38),
    CLICK("click", "Click / Tap", 1320.0, 620.0, 34),
    DOUBLE_CLICK("double_click", "Double Click", 1480.0, 740.0, 92),
    LONG_PRESS("long_press", "Long Press", 520.0, 380.0, 110),
    RIGHT_CLICK("right_click", "Context / Right Click", 1040.0, 520.0, 44),
    TYPING("typing", "Typing Key", 980.0, 460.0, 20),
    WORD_NAV("word_nav", "Word Step", 760.0, 840.0, 24),
    TEXT_SELECTION("text_selection", "Text Selection", 680.0, 1120.0, 58),
    SCROLL("scroll", "Scrolling", 520.0, 580.0, 22),
    DRAG_START("drag_start", "Drag Start", 460.0, 680.0, 52),
    DRAG_MOVE("drag_move", "Drag Move", 600.0, 640.0, 20),
    DRAG_RELEASE("drag_release", "Drag Release", 720.0, 440.0, 58),
    TASK_START("task_start", "Task Start", 440.0, 880.0, 130),
    TASK_COMPLETE("task_complete", "Task Complete", 587.0, 1174.0, 180),
    ERROR("error", "Error", 340.0, 210.0, 150),
    HIDE("hide", "Cursor Hide", 780.0, 360.0, 68),
    CANCELLED("cancelled", "Task Cancelled", 520.0, 290.0, 96),
    PERMISSION_REQUIRED("permission_required", "Permission Needed", 660.0, 440.0, 125);

    companion object {
        fun fromId(id: String?): CursorSoundEvent = entries.firstOrNull { it.id == id } ?: CLICK
    }
}

/** Full Multi-Cursor visual, motion, lifecycle & sound customization configuration. */
data class CursorConfig(
    val masterEnabled: Boolean = true,
    val style: CursorStyle = CursorStyle.FUTURISTIC_AI,
    val quality: CursorQuality = CursorQuality.BALANCED,
    val movementMode: CursorMovementMode = CursorMovementMode.ADAPTIVE,
    val speedPreset: CursorSpeedPreset = CursorSpeedPreset.NORMAL,
    val textNavMode: TextNavMode = TextNavMode.WORD,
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
    val showRipple: Boolean = true,
    val showShadow: Boolean = true,
    val showFocusRing: Boolean = true,
    val showPulseOnActive: Boolean = false,
    val teleportTransitions: Boolean = false,
    val moveDurationMs: Long = 200L,
    val wordNavDurationMs: Long = 170L,
    val completionHoldMs: Long = 400L,
    val fadeOutMs: Long = 200L,
    val idleHideMs: Long = 2200L,
    val customImageFile: String = "",
    val externalOverlayEnabled: Boolean = true,
    val soundsEnabled: Boolean = true,
    val soundMuted: Boolean = false,
    val soundStyle: CursorSoundStyle = CursorSoundStyle.MINIMAL,
    val soundMasterVolume: Float = 0.45f,
    val soundVolumes: Map<String, Float> = CursorSoundEvent.entries.associate { it.id to 0.75f },
    val activeSoundProfileName: String = "Minimal Digital",
    val diagnosticMode: Boolean = false,
) {
    fun primaryColor(): Int = OrbConfig.safeParseColor(primaryHex, 0xFFE4E4E7.toInt())
    fun secondaryColor(): Int = OrbConfig.safeParseColor(secondaryHex, 0xFF3B82F6.toInt())
    fun glowColor(): Int = OrbConfig.safeParseColor(glowHex, 0xFF06B6D4.toInt())
    fun trailColor(): Int = OrbConfig.safeParseColor(trailHex, 0xFF8B5CF6.toInt())

    fun effectiveMoveDurationMs(): Long =
        if (speedPreset == CursorSpeedPreset.CUSTOM) moveDurationMs.coerceIn(16L, 1200L)
        else speedPreset.moveDurationMs

    fun effectiveWordNavMs(): Long =
        if (speedPreset == CursorSpeedPreset.CUSTOM) wordNavDurationMs.coerceIn(16L, 1000L)
        else speedPreset.wordNavMs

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
        moveDurationMs = moveDurationMs.coerceIn(16L, 1200L),
        wordNavDurationMs = wordNavDurationMs.coerceIn(16L, 1000L),
        completionHoldMs = completionHoldMs.coerceIn(0L, 3000L),
        fadeOutMs = fadeOutMs.coerceIn(50L, 1200L),
        idleHideMs = idleHideMs.coerceIn(600L, 10000L),
        soundMasterVolume = soundMasterVolume.coerceIn(0f, 1f),
    )

    fun volumeFor(event: CursorSoundEvent): Float {
        if (!soundsEnabled || soundMuted) return 0f
        return (soundVolumes[event.id] ?: 0.75f).coerceIn(0f, 1f) * soundMasterVolume.coerceIn(0f, 1f)
    }

    fun toJson(): JSONObject {
        val vols = JSONObject()
        soundVolumes.forEach { (k, v) -> vols.put(k, v.toDouble()) }
        return JSONObject()
            .put("master", masterEnabled)
            .put("style", style.id)
            .put("quality", quality.id)
            .put("moveMode", movementMode.id)
            .put("speedPreset", speedPreset.id)
            .put("textNavMode", textNavMode.id)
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
            .put("ripple", showRipple)
            .put("shadow", showShadow)
            .put("focusRing", showFocusRing)
            .put("pulseActive", showPulseOnActive)
            .put("teleport", teleportTransitions)
            .put("moveDurMs", moveDurationMs)
            .put("wordNavMs", wordNavDurationMs)
            .put("holdMs", completionHoldMs)
            .put("fadeMs", fadeOutMs)
            .put("idleHideMs", idleHideMs)
            .put("customImg", customImageFile)
            .put("overlay", externalOverlayEnabled)
            .put("sounds", soundsEnabled)
            .put("soundMuted", soundMuted)
            .put("soundStyle", soundStyle.id)
            .put("soundVol", soundMasterVolume.toDouble())
            .put("vols", vols)
            .put("soundProfile", activeSoundProfileName)
            .put("diagMode", diagnosticMode)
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
                movementMode = CursorMovementMode.fromId(o.optString("moveMode")),
                speedPreset = CursorSpeedPreset.fromId(o.optString("speedPreset")),
                textNavMode = TextNavMode.fromId(o.optString("textNavMode")),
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
                showRipple = o.optBoolean("ripple", true),
                showShadow = o.optBoolean("shadow", true),
                showFocusRing = o.optBoolean("focusRing", true),
                showPulseOnActive = o.optBoolean("pulseActive", false),
                teleportTransitions = o.optBoolean("teleport", false),
                moveDurationMs = o.optLong("moveDurMs", 200L),
                wordNavDurationMs = o.optLong("wordNavMs", 170L),
                completionHoldMs = o.optLong("holdMs", 400L),
                fadeOutMs = o.optLong("fadeMs", 200L),
                idleHideMs = o.optLong("idleHideMs", 2200L),
                customImageFile = o.optString("customImg", ""),
                externalOverlayEnabled = o.optBoolean("overlay", true),
                soundsEnabled = o.optBoolean("sounds", true),
                soundMuted = o.optBoolean("soundMuted", false),
                soundStyle = CursorSoundStyle.fromId(o.optString("soundStyle")),
                soundMasterVolume = o.optDouble("soundVol", 0.45).toFloat(),
                soundVolumes = vols,
                activeSoundProfileName = o.optString("soundProfile", "Minimal Digital"),
                diagnosticMode = o.optBoolean("diagMode", false),
            ).normalized()
        }
    }
}

/** Named sound profile saved inside the Cursor Sound Studio. */
data class CursorSoundProfile(
    val name: String,
    val masterVolume: Float,
    val volumes: Map<String, Float>,
    val style: CursorSoundStyle = CursorSoundStyle.MINIMAL,
) {
    fun toJson(): JSONObject {
        val vols = JSONObject()
        volumes.forEach { (k, v) -> vols.put(k, v.toDouble()) }
        return JSONObject()
            .put("name", name.trim().take(36).ifBlank { "Custom Profile" })
            .put("masterVolume", masterVolume.toDouble())
            .put("style", style.id)
            .put("volumes", vols)
    }

    companion object {
        val BUILT_INS = listOf(
            CursorSoundProfile("Minimal Digital", 0.45f, CursorSoundEvent.entries.associate { it.id to 0.75f }, CursorSoundStyle.MINIMAL),
            CursorSoundProfile("Silent Focus", 0.0f, CursorSoundEvent.entries.associate { it.id to 0f }, CursorSoundStyle.MINIMAL),
            CursorSoundProfile("Digital Crisp", 0.40f, CursorSoundEvent.entries.associate {
                it.id to if (it == CursorSoundEvent.MOVE || it == CursorSoundEvent.SCROLL || it == CursorSoundEvent.DRAG_MOVE) 0.25f else 0.85f
            }, CursorSoundStyle.DIGITAL),
            CursorSoundProfile("Soft Mechanical", 0.40f, CursorSoundEvent.entries.associate {
                it.id to if (it == CursorSoundEvent.MOVE || it == CursorSoundEvent.SCROLL) 0.22f else 0.9f
            }, CursorSoundStyle.MECHANICAL),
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
                        style = CursorSoundStyle.fromId(o.optString("style")),
                    )
                }.ifEmpty { BUILT_INS }
            }.getOrDefault(BUILT_INS)
        }
    }
}
