package com.jarvis.assistant.cursor

import com.jarvis.assistant.orb.OrbConfig
import org.json.JSONArray
import org.json.JSONObject

/** Twenty-one visual cursor styles (11 sleek + 10 cute designs) for the Jarvis Multi-Cursor Studio. */
enum class CursorStyle(
    val id: String,
    val displayName: String,
    val description: String,
    val isCute: Boolean = false,
) {
    // Cute SkyDrive-inspired companion designs
    SPARKLE_CAT("sparkle_cat", "Sparkle Cat", "Cute kitty ears & winking face", isCute = true),
    MINI_ROBOT("mini_robot", "Mini Bot", "Friendly micro robot with antenna", isCute = true),
    PAPER_PLANE("paper_plane", "Paper Plane", "Crisp origami glider pointer", isCute = true),
    STAR_WAND("star_wand", "Star Wand", "Twinkle four-point magic tip", isCute = true),
    HEART_ARROW("heart_arrow", "Heart Tip", "Minimal sweet heart pointer", isCute = true),
    PIXEL_GHOST("pixel_ghost", "Mini Ghost", "Floating cute ghostie companion", isCute = true),
    GLASS_DROP("glass_drop", "Glass Drop", "Smooth liquid frosted teardrop", isCute = true),
    CLOUD_PUFF("cloud_puff", "Cloud Puff", "Soft floating puff cursor", isCute = true),
    BUNNY_PAW("bunny_paw", "Bunny Paw", "Tiny playful paw print", isCute = true),
    DIAMOND_ORB("diamond_orb", "Gem Orb", "Faceted crystal diamond dot", isCute = true),

    // Classic & precision designs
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
        val CUTE_STYLES: List<CursorStyle> get() = entries.filter { it.isCute }
        fun fromId(id: String?): CursorStyle = entries.firstOrNull { it.id == id } ?: SPARKLE_CAT
    }
}

/** Canonical PART B cursor shapes in the Appearance Studio. */
enum class CursorShape(val id: String, val label: String, val defaultStyle: CursorStyle) {
    CLASSIC_POINTER("classic_pointer", "Classic Pointer", CursorStyle.CLASSIC),
    MINIMAL_DOT("minimal_dot", "Minimal Dot", CursorStyle.MINIMAL),
    RING("ring", "Ring", CursorStyle.CIRCULAR),
    CROSSHAIR("crosshair", "Crosshair", CursorStyle.HOLOGRAPHIC),
    SOFT_CIRCLE("soft_circle", "Soft Circle", CursorStyle.PARTICLE),
    CUSTOM_IMAGE("custom_image", "Custom Image", CursorStyle.CUSTOM);

    companion object {
        fun fromId(id: String?): CursorShape = entries.firstOrNull { it.id == id } ?: CLASSIC_POINTER
    }
}

/** Canonical PART B size presets in the Appearance Studio. */
enum class CursorSizePreset(val id: String, val label: String, val scale: Float) {
    EXTRA_SMALL("xs", "Extra Small", 0.65f),
    SMALL("small", "Small", 0.82f),
    MEDIUM("medium", "Medium", 1.0f),
    LARGE("large", "Large", 1.35f),
    CUSTOM("custom", "Custom", 1.0f);

    companion object {
        fun fromId(id: String?): CursorSizePreset = entries.firstOrNull { it.id == id } ?: MEDIUM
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
 * Authoritative 13-state FSM for the Cursor Engine (v0.6.1 + Part B).
 * The visual overlay follows this state machine; animations never dictate device actions.
 */
enum class CursorLifecycleState(val id: String, val isTerminal: Boolean = false) {
    IDLE("idle"),
    INITIALIZING("initializing"),
    ACTIVE("active"),
    DETECTING("detecting"),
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

/**
 * All 8 PART B smart pathfinding movement behaviors mapping cleanly onto [CursorMovementMode]
 * plus acceleration, deceleration, and Bezier arc parameters.
 */
enum class CursorPathStyle(
    val id: String,
    val label: String,
    val baseMode: CursorMovementMode,
    val durationMultiplier: Float,
    val arcFactor: Float,
) {
    INSTANT("instant", "Instant Move", CursorMovementMode.INSTANT, 0.08f, 0f),
    SMOOTH("smooth", "Smooth Move", CursorMovementMode.SMOOTH_BEZIER, 1.0f, 0.06f),
    FAST("fast", "Fast Move", CursorMovementMode.FAST_EASE, 0.65f, 0.03f),
    VERY_FAST("very_fast", "Very Fast Move", CursorMovementMode.FAST_EASE, 0.35f, 0.01f),
    PRECISION("precision", "Precision Move", CursorMovementMode.PRECISION, 1.25f, 0f),
    WORD_BY_WORD("word_by_word", "Word-by-Word Move", CursorMovementMode.WORD_STEP, 0.85f, 0f),
    NATURAL_HUMAN("natural_human", "Natural Human-like Move", CursorMovementMode.ADAPTIVE, 1.05f, 0.14f),
    DIRECT_TARGET("direct_target", "Direct Target Move", CursorMovementMode.LINEAR, 0.75f, 0f);

    companion object {
        fun fromId(id: String?): CursorPathStyle = entries.firstOrNull { it.id == id } ?: NATURAL_HUMAN
    }
}

/** Word/text navigation granularity (PART A + PART B). */
enum class TextNavMode(val id: String, val label: String, val defaultSpeedMs: Long) {
    CHARACTER("char", "Char", 85L),
    WORD("word", "Word", 170L),
    SENTENCE("sentence", "Sentence", 310L),
    PARAGRAPH("paragraph", "Paragraph", 420L),
    DIRECT("direct", "Direct", 45L);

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

/** PART B Sound Profile Categories: Minimal, Digital, Mechanical, and Custom. */
enum class CursorSoundCategory(val id: String, val label: String, val synthStyle: CursorSoundStyle) {
    MINIMAL("minimal", "Minimal", CursorSoundStyle.MINIMAL),
    DIGITAL("digital", "Digital", CursorSoundStyle.DIGITAL),
    MECHANICAL("mechanical", "Mechanical", CursorSoundStyle.MECHANICAL),
    CUSTOM("custom", "Custom", CursorSoundStyle.DIGITAL);

    companion object {
        fun fromId(id: String?): CursorSoundCategory = entries.firstOrNull { it.id == id } ?: MINIMAL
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

/** All 7 PART B Movement Profiles (plus custom user-saved profiles). */
enum class CursorMovementProfileType(val id: String, val label: String) {
    PROFESSIONAL("professional", "Professional"),
    FAST("fast", "Fast"),
    PRECISION("precision", "Precision"),
    NATURAL("natural", "Natural"),
    DEVELOPER("developer", "Developer"),
    SILENT("silent", "Silent"),
    CUSTOM("custom", "Custom");

    companion object {
        fun fromId(id: String?): CursorMovementProfileType = entries.firstOrNull { it.id == id } ?: PROFESSIONAL
    }
}

data class CursorMovementProfile(
    val name: String,
    val type: CursorMovementProfileType = CursorMovementProfileType.PROFESSIONAL,
    val pathStyle: CursorPathStyle = CursorPathStyle.SMOOTH,
    val speedPreset: CursorSpeedPreset = CursorSpeedPreset.NORMAL,
    val moveSpeedMultiplier: Float = 1.0f,
    val acceleration: Float = 0.8f,
    val deceleration: Float = 0.85f,
    val animationIntensity: Float = 0.85f,
    val clickFeedbackEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val soundStyle: CursorSoundStyle = CursorSoundStyle.MINIMAL,
    val trailLength: Float = 0.65f,
    val hoverEffectsEnabled: Boolean = true,
) {
    fun normalized(): CursorMovementProfile = copy(
        name = name.trim().take(36).ifBlank { "Custom Profile" },
        moveSpeedMultiplier = moveSpeedMultiplier.coerceIn(0.25f, 3.0f),
        acceleration = acceleration.coerceIn(0.1f, 2.0f),
        deceleration = deceleration.coerceIn(0.1f, 2.0f),
        animationIntensity = animationIntensity.coerceIn(0f, 1.5f),
        trailLength = trailLength.coerceIn(0f, 1f),
    )

    fun toJson(): JSONObject = JSONObject()
        .put("name", name)
        .put("type", type.id)
        .put("pathStyle", pathStyle.id)
        .put("speedPreset", speedPreset.id)
        .put("speedMul", moveSpeedMultiplier.toDouble())
        .put("accel", acceleration.toDouble())
        .put("decel", deceleration.toDouble())
        .put("animI", animationIntensity.toDouble())
        .put("clickFb", clickFeedbackEnabled)
        .put("sound", soundEnabled)
        .put("soundStyle", soundStyle.id)
        .put("trail", trailLength.toDouble())
        .put("hover", hoverEffectsEnabled)

    companion object {
        val BUILT_INS: List<CursorMovementProfile> = listOf(
            CursorMovementProfile("Professional", CursorMovementProfileType.PROFESSIONAL, CursorPathStyle.SMOOTH, CursorSpeedPreset.NORMAL, 1.0f, 0.85f, 0.9f, 0.8f, true, true, CursorSoundStyle.MINIMAL, 0.55f, true),
            CursorMovementProfile("Fast", CursorMovementProfileType.FAST, CursorPathStyle.VERY_FAST, CursorSpeedPreset.ULTRA_FAST, 1.85f, 1.35f, 1.15f, 0.7f, true, true, CursorSoundStyle.DIGITAL, 0.45f, false),
            CursorMovementProfile("Precision", CursorMovementProfileType.PRECISION, CursorPathStyle.PRECISION, CursorSpeedPreset.SLOW, 0.8f, 0.55f, 1.35f, 0.95f, true, true, CursorSoundStyle.MECHANICAL, 0.35f, true),
            CursorMovementProfile("Natural", CursorMovementProfileType.NATURAL, CursorPathStyle.NATURAL_HUMAN, CursorSpeedPreset.NORMAL, 1.0f, 0.75f, 0.85f, 0.9f, true, true, CursorSoundStyle.MINIMAL, 0.65f, true),
            CursorMovementProfile("Developer", CursorMovementProfileType.DEVELOPER, CursorPathStyle.DIRECT_TARGET, CursorSpeedPreset.FAST, 1.35f, 1.1f, 1.0f, 1.0f, true, true, CursorSoundStyle.DIGITAL, 0.75f, true),
            CursorMovementProfile("Silent", CursorMovementProfileType.SILENT, CursorPathStyle.FAST, CursorSpeedPreset.FAST, 1.25f, 1.0f, 1.0f, 0.45f, false, false, CursorSoundStyle.MINIMAL, 0.25f, false),
            CursorMovementProfile("Custom", CursorMovementProfileType.CUSTOM, CursorPathStyle.SMOOTH, CursorSpeedPreset.CUSTOM, 1.0f, 0.8f, 0.85f, 0.85f, true, true, CursorSoundStyle.MINIMAL, 0.65f, true),
        )

        fun listToJson(list: List<CursorMovementProfile>): String = JSONArray(list.map { it.toJson() }).toString()

        fun listFromJson(raw: String?): List<CursorMovementProfile> {
            if (raw.isNullOrBlank()) return BUILT_INS
            return runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { idx ->
                    val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                    CursorMovementProfile(
                        name = o.optString("name", "Profile"),
                        type = CursorMovementProfileType.fromId(o.optString("type")),
                        pathStyle = CursorPathStyle.fromId(o.optString("pathStyle")),
                        speedPreset = CursorSpeedPreset.fromId(o.optString("speedPreset")),
                        moveSpeedMultiplier = o.optDouble("speedMul", 1.0).toFloat(),
                        acceleration = o.optDouble("accel", 0.8).toFloat(),
                        deceleration = o.optDouble("decel", 0.85).toFloat(),
                        animationIntensity = o.optDouble("animI", 0.85).toFloat(),
                        clickFeedbackEnabled = o.optBoolean("clickFb", true),
                        soundEnabled = o.optBoolean("sound", true),
                        soundStyle = CursorSoundStyle.fromId(o.optString("soundStyle")),
                        trailLength = o.optDouble("trail", 0.65).toFloat(),
                        hoverEffectsEnabled = o.optBoolean("hover", true),
                    ).normalized()
                }.ifEmpty { BUILT_INS }
            }.getOrDefault(BUILT_INS)
        }
    }
}

/** All 14 Smart Error Recovery scenarios handled by PART C. */
enum class RecoveryScenario(val id: String, val label: String) {
    TARGET_NOT_FOUND("target_not_found", "Target Not Found"),
    TARGET_MOVED("target_moved", "Target Moved"),
    TARGET_DISAPPEARED("target_disappeared", "Target Disappeared"),
    APP_CHANGED("app_changed", "Application Changed"),
    APP_NOT_RESPONDING("app_not_responding", "App Not Responding"),
    SCREEN_ROTATED("screen_rotated", "Screen Rotated"),
    KEYBOARD_OPENED("keyboard_opened", "Keyboard Opened"),
    DIALOG_APPEARED("dialog_appeared", "Dialog Appeared"),
    ACCESSIBILITY_DISCONNECTED("accessibility_disconnected", "Accessibility Disconnected"),
    OVERLAY_PERMISSION_UNAVAILABLE("overlay_unavailable", "Overlay Unavailable"),
    ACTION_FAILED("action_failed", "Action Failed"),
    TASK_CANCELLED("task_cancelled", "Task Cancelled"),
    NETWORK_INTERRUPTION("network_interruption", "Network Interrupted"),
    RESOURCE_SHORTAGE("resource_shortage", "Resource Shortage");
}

/** Replay playback speed presets for PART C Cursor Replay Engine. */
enum class ReplaySpeedMode(val id: String, val label: String, val delayScale: Float) {
    SLOW("slow", "Slow (0.6×)", 1.6f),
    NORMAL("normal", "Normal (1×)", 1.0f),
    FAST("fast", "Fast (1.8×)", 0.55f),
    INSTANT("instant", "Instant", 0.15f);

    companion object {
        fun fromId(id: String?): ReplaySpeedMode = entries.firstOrNull { it.id == id } ?: NORMAL
    }
}

/**
 * Active task assigned to a specific visual cursor (zero fake/random idle cursors).
 * Carries PART B & PART C per-cursor identity, shape, priority, and dependency fields.
 */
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
    val style: CursorStyle? = null,
    val shape: CursorShape? = null,
    val agentName: String = "",
    val sizeScale: Float = 1.0f,
    val soundProfileName: String = "",
    val movementProfileName: String = "",
    val animationIntensity: Float = 1.0f,
    val visible: Boolean = true,
    val priority: Int = 1,
    val dependsOnTaskId: String = "",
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

/** All 20 original synthesized sound cues for the Cursor Sound Engine (v0.6.1 + Part B). */
enum class CursorSoundEvent(
    val id: String,
    val label: String,
    val freqStartHz: Double,
    val freqEndHz: Double,
    val durationMs: Int,
    val priority: Int = 2,
) {
    SPAWN("spawn", "Cursor Spawn", 420.0, 920.0, 72, 2),
    MOVE("move", "Movement", 640.0, 720.0, 26, 0),
    HOVER("hover", "Hover / Focus", 880.0, 960.0, 38, 1),
    CLICK("click", "Click / Tap", 1320.0, 620.0, 34, 3),
    DOUBLE_CLICK("double_click", "Double Click", 1480.0, 740.0, 92, 3),
    LONG_PRESS("long_press", "Long Press", 520.0, 380.0, 110, 3),
    RIGHT_CLICK("right_click", "Context / Right Click", 1040.0, 520.0, 44, 3),
    TYPING("typing", "Typing Key", 980.0, 460.0, 20, 1),
    WORD_NAV("word_nav", "Word Step", 760.0, 840.0, 24, 1),
    TEXT_SELECTION("text_selection", "Text Selection", 680.0, 1120.0, 58, 2),
    SCROLL("scroll", "Scrolling", 520.0, 580.0, 22, 0),
    DRAG_START("drag_start", "Drag Start", 460.0, 680.0, 52, 2),
    DRAG_MOVE("drag_move", "Drag Move", 600.0, 640.0, 20, 0),
    DRAG_RELEASE("drag_release", "Drag Release", 720.0, 440.0, 58, 2),
    TASK_START("task_start", "Task Start", 440.0, 880.0, 130, 4),
    TASK_COMPLETE("task_complete", "Task Complete", 587.0, 1174.0, 180, 5),
    ERROR("error", "Error", 340.0, 210.0, 150, 5),
    HIDE("hide", "Cursor Hide", 780.0, 360.0, 68, 2),
    CANCELLED("cancelled", "Task Cancelled", 520.0, 290.0, 96, 5),
    PERMISSION_REQUIRED("permission_required", "Permission Needed", 660.0, 440.0, 125, 5);

    companion object {
        fun fromId(id: String?): CursorSoundEvent = entries.firstOrNull { it.id == id } ?: CLICK

        val ASSIGNMENT_VARIANTS = listOf("01 (Default)", "02 (Crisp)", "03 (Warm)")
    }
}

/** Full Multi-Cursor visual, motion, lifecycle & sound customization configuration. */
data class CursorConfig(
    val masterEnabled: Boolean = true,
    val style: CursorStyle = CursorStyle.FUTURISTIC_AI,
    val shape: CursorShape = CursorShape.CLASSIC_POINTER,
    val sizePreset: CursorSizePreset = CursorSizePreset.MEDIUM,
    val quality: CursorQuality = CursorQuality.BALANCED,
    val movementMode: CursorMovementMode = CursorMovementMode.ADAPTIVE,
    val pathStyle: CursorPathStyle = CursorPathStyle.NATURAL_HUMAN,
    val speedPreset: CursorSpeedPreset = CursorSpeedPreset.NORMAL,
    val textNavMode: TextNavMode = TextNavMode.WORD,
    val activeMovementProfileName: String = "Professional",
    val primaryHex: String = "#E4E4E7",
    val secondaryHex: String = "#3B82F6",
    val glowHex: String = "#06B6D4",
    val trailHex: String = "#8B5CF6",
    /** 0.55f .. 1.8f scale factor. */
    val sizeScale: Float = 1.0f,
    /** 0.0f .. 1.0f trail length ratio. */
    val trailLength: Float = 0.65f,
    /** 0.4f .. 2.2f movement/animation speed multiplier. */
    val animationSpeed: Float = 1.25f,
    /** 0.0f .. 1.0f particle density multiplier. */
    val particleDensity: Float = 0.6f,
    /** 0.0f .. 1.5f glow intensity multiplier. */
    val glowIntensity: Float = 0.75f,
    /** 0.0f .. 1.5f overall effect intensity multiplier. */
    val effectIntensity: Float = 1.0f,
    /** 0.35f .. 1.0f overall opacity. */
    val transparency: Float = 0.95f,
    /** Max concurrent task-assigned cursors allowed (1 = single cursor only; 2..5 = parallel task cursors). */
    val visualCursorCount: Int = 3,
    /** Auto-scales visible companion cursors: 1 normal -> 2 busy -> 3 heavy workload. */
    val autoScaleCursors: Boolean = true,
    val showActionLabels: Boolean = true,
    val showRipple: Boolean = true,
    val showShadow: Boolean = true,
    val showFocusRing: Boolean = true,
    val showClickPulse: Boolean = true,
    val showFadeTransition: Boolean = true,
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
    val soundCategory: CursorSoundCategory = CursorSoundCategory.MINIMAL,
    val soundMasterVolume: Float = 0.45f,
    val soundVolumes: Map<String, Float> = CursorSoundEvent.entries.associate { it.id to 0.75f },
    val soundAssignments: Map<String, String> = CursorSoundEvent.entries.associate { it.id to "01 (Default)" },
    val textModeSpeedsMs: Map<String, Long> = TextNavMode.entries.associate { it.id to it.defaultSpeedMs },
    val activeSoundProfileName: String = "Minimal Digital",
    val diagnosticMode: Boolean = false,
    // PART C Settings
    val autoRecoveryEnabled: Boolean = true,
    val maxRecoveryRetries: Int = 2,
    val conflictDetectionEnabled: Boolean = true,
    val recordingPrivacyStrict: Boolean = true,
    val replaySpeed: ReplaySpeedMode = ReplaySpeedMode.NORMAL,
) {
    fun primaryColor(): Int = OrbConfig.safeParseColor(primaryHex, 0xFFE4E4E7.toInt())
    fun secondaryColor(): Int = OrbConfig.safeParseColor(secondaryHex, 0xFF3B82F6.toInt())
    fun glowColor(): Int = OrbConfig.safeParseColor(glowHex, 0xFF06B6D4.toInt())
    fun trailColor(): Int = OrbConfig.safeParseColor(trailHex, 0xFF8B5CF6.toInt())

    fun effectiveMoveDurationMs(): Long =
        if (speedPreset == CursorSpeedPreset.CUSTOM) moveDurationMs.coerceIn(16L, 1200L)
        else speedPreset.moveDurationMs

    fun effectiveWordNavMs(mode: TextNavMode = textNavMode): Long {
        if (speedPreset == CursorSpeedPreset.CUSTOM) return wordNavDurationMs.coerceIn(16L, 1000L)
        return (textModeSpeedsMs[mode.id] ?: mode.defaultSpeedMs).coerceIn(16L, 1000L)
    }

    fun assignmentVariantIndex(event: CursorSoundEvent): Int {
        val raw = soundAssignments[event.id] ?: return 0
        return when {
            raw.startsWith("02") -> 1
            raw.startsWith("03") -> 2
            else -> 0
        }
    }

    fun normalized(): CursorConfig = copy(
        primaryHex = OrbConfig.normalizeHex(primaryHex, "#E4E4E7"),
        secondaryHex = OrbConfig.normalizeHex(secondaryHex, "#3B82F6"),
        glowHex = OrbConfig.normalizeHex(glowHex, "#06B6D4"),
        trailHex = OrbConfig.normalizeHex(trailHex, "#8B5CF6"),
        sizeScale = sizeScale.coerceIn(0.55f, 1.8f),
        trailLength = trailLength.coerceIn(0f, 1f),
        animationSpeed = animationSpeed.coerceIn(0.4f, 2.2f),
        particleDensity = particleDensity.coerceIn(0f, 1f),
        glowIntensity = glowIntensity.coerceIn(0f, 1.5f),
        effectIntensity = effectIntensity.coerceIn(0f, 1.5f),
        transparency = transparency.coerceIn(0.35f, 1f),
        visualCursorCount = visualCursorCount.coerceIn(1, 5),
        moveDurationMs = moveDurationMs.coerceIn(16L, 1200L),
        wordNavDurationMs = wordNavDurationMs.coerceIn(16L, 1000L),
        completionHoldMs = completionHoldMs.coerceIn(0L, 3000L),
        fadeOutMs = fadeOutMs.coerceIn(50L, 1200L),
        idleHideMs = idleHideMs.coerceIn(600L, 10000L),
        soundMasterVolume = soundMasterVolume.coerceIn(0f, 1f),
        maxRecoveryRetries = maxRecoveryRetries.coerceIn(0, 4),
    )

    fun volumeFor(event: CursorSoundEvent): Float {
        if (!soundsEnabled || soundMuted) return 0f
        return (soundVolumes[event.id] ?: 0.75f).coerceIn(0f, 1f) * soundMasterVolume.coerceIn(0f, 1f)
    }

    fun toJson(): JSONObject {
        val vols = JSONObject()
        soundVolumes.forEach { (k, v) -> vols.put(k, v.toDouble()) }
        val assigns = JSONObject()
        soundAssignments.forEach { (k, v) -> assigns.put(k, v) }
        val textSpeeds = JSONObject()
        textModeSpeedsMs.forEach { (k, v) -> textSpeeds.put(k, v) }
        return JSONObject()
            .put("master", masterEnabled)
            .put("style", style.id)
            .put("shape", shape.id)
            .put("sizePreset", sizePreset.id)
            .put("quality", quality.id)
            .put("moveMode", movementMode.id)
            .put("pathStyle", pathStyle.id)
            .put("speedPreset", speedPreset.id)
            .put("textNavMode", textNavMode.id)
            .put("moveProfile", activeMovementProfileName)
            .put("primary", primaryHex)
            .put("secondary", secondaryHex)
            .put("glow", glowHex)
            .put("trail", trailHex)
            .put("size", sizeScale.toDouble())
            .put("trailLen", trailLength.toDouble())
            .put("speed", animationSpeed.toDouble())
            .put("particles", particleDensity.toDouble())
            .put("glowI", glowIntensity.toDouble())
            .put("effectI", effectIntensity.toDouble())
            .put("alpha", transparency.toDouble())
            .put("count", visualCursorCount)
            .put("autoScale", autoScaleCursors)
            .put("labels", showActionLabels)
            .put("ripple", showRipple)
            .put("shadow", showShadow)
            .put("focusRing", showFocusRing)
            .put("clickPulse", showClickPulse)
            .put("fadeTrans", showFadeTransition)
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
            .put("soundCat", soundCategory.id)
            .put("soundVol", soundMasterVolume.toDouble())
            .put("vols", vols)
            .put("assigns", assigns)
            .put("textSpeeds", textSpeeds)
            .put("soundProfile", activeSoundProfileName)
            .put("diagMode", diagnosticMode)
            .put("autoRec", autoRecoveryEnabled)
            .put("maxRetries", maxRecoveryRetries)
            .put("conflictDet", conflictDetectionEnabled)
            .put("recStrict", recordingPrivacyStrict)
            .put("replaySpeed", replaySpeed.id)
    }

    companion object {
        /** Monochrome glass palette by default for coordinated parallel companion cursors. */
        val MULTI_CURSOR_PALETTE = listOf(
            "#F4F4F5", // Primary Frost White
            "#A1A1AA", // Companion 2 Silver
            "#D4D4D8", // Companion 3 Pearl
            "#71717A", // Companion 4 Slate
            "#E4E4E7", // Companion 5 Mist
        )

        val COLOR_PRESETS = listOf(
            Triple("Pure White", "#FFFFFF", "#A1A1AA"),
            Triple("Silver Core", "#E4E4E7", "#71717A"),
            Triple("Obsidian Ink", "#27272A", "#D4D4D8"),
            Triple("Neutral Grey", "#9CA3AF", "#52525B"),
            Triple("Electric Blue", "#3B82F6", "#1D4ED8"),
            Triple("Emerald Signal", "#10B981", "#047857"),
            Triple("Violet Pulse", "#8B5CF6", "#5B21B6"),
        )

        fun fromJson(o: JSONObject?): CursorConfig {
            if (o == null) return CursorConfig()
            val volsJson = o.optJSONObject("vols")
            val vols = mutableMapOf<String, Float>()
            CursorSoundEvent.entries.forEach { ev ->
                vols[ev.id] = volsJson?.optDouble(ev.id, 0.75)?.toFloat() ?: 0.75f
            }
            val assignJson = o.optJSONObject("assigns")
            val assigns = mutableMapOf<String, String>()
            CursorSoundEvent.entries.forEach { ev ->
                assigns[ev.id] = assignJson?.optString(ev.id, "01 (Default)") ?: "01 (Default)"
            }
            val tsJson = o.optJSONObject("textSpeeds")
            val textSpeeds = mutableMapOf<String, Long>()
            TextNavMode.entries.forEach { mode ->
                textSpeeds[mode.id] = tsJson?.optLong(mode.id, mode.defaultSpeedMs) ?: mode.defaultSpeedMs
            }
            return CursorConfig(
                masterEnabled = o.optBoolean("master", true),
                style = CursorStyle.fromId(o.optString("style")),
                shape = CursorShape.fromId(o.optString("shape")),
                sizePreset = CursorSizePreset.fromId(o.optString("sizePreset")),
                quality = CursorQuality.fromId(o.optString("quality")),
                movementMode = CursorMovementMode.fromId(o.optString("moveMode")),
                pathStyle = CursorPathStyle.fromId(o.optString("pathStyle")),
                speedPreset = CursorSpeedPreset.fromId(o.optString("speedPreset")),
                textNavMode = TextNavMode.fromId(o.optString("textNavMode")),
                activeMovementProfileName = o.optString("moveProfile", "Professional"),
                primaryHex = o.optString("primary", "#E4E4E7"),
                secondaryHex = o.optString("secondary", "#3B82F6"),
                glowHex = o.optString("glow", "#06B6D4"),
                trailHex = o.optString("trail", "#8B5CF6"),
                sizeScale = o.optDouble("size", 1.0).toFloat(),
                trailLength = o.optDouble("trailLen", 0.65).toFloat(),
                animationSpeed = o.optDouble("speed", 1.25).toFloat(),
                particleDensity = o.optDouble("particles", 0.6).toFloat(),
                glowIntensity = o.optDouble("glowI", 0.75).toFloat(),
                effectIntensity = o.optDouble("effectI", 1.0).toFloat(),
                transparency = o.optDouble("alpha", 0.95).toFloat(),
                visualCursorCount = o.optInt("count", 3),
                autoScaleCursors = o.optBoolean("autoScale", true),
                showActionLabels = o.optBoolean("labels", true),
                showRipple = o.optBoolean("ripple", true),
                showShadow = o.optBoolean("shadow", true),
                showFocusRing = o.optBoolean("focusRing", true),
                showClickPulse = o.optBoolean("clickPulse", true),
                showFadeTransition = o.optBoolean("fadeTrans", true),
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
                soundCategory = CursorSoundCategory.fromId(o.optString("soundCat")),
                soundMasterVolume = o.optDouble("soundVol", 0.45).toFloat(),
                soundVolumes = vols,
                soundAssignments = assigns,
                textModeSpeedsMs = textSpeeds,
                activeSoundProfileName = o.optString("soundProfile", "Minimal Digital"),
                diagnosticMode = o.optBoolean("diagMode", false),
                autoRecoveryEnabled = o.optBoolean("autoRec", true),
                maxRecoveryRetries = o.optInt("maxRetries", 2),
                conflictDetectionEnabled = o.optBoolean("conflictDet", true),
                recordingPrivacyStrict = o.optBoolean("recStrict", true),
                replaySpeed = ReplaySpeedMode.fromId(o.optString("replaySpeed")),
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
    val category: CursorSoundCategory = CursorSoundCategory.MINIMAL,
    val assignments: Map<String, String> = CursorSoundEvent.entries.associate { it.id to "01 (Default)" },
) {
    fun toJson(): JSONObject {
        val vols = JSONObject()
        volumes.forEach { (k, v) -> vols.put(k, v.toDouble()) }
        val assigns = JSONObject()
        assignments.forEach { (k, v) -> assigns.put(k, v) }
        return JSONObject()
            .put("name", name.trim().take(36).ifBlank { "Custom Profile" })
            .put("masterVolume", masterVolume.toDouble())
            .put("style", style.id)
            .put("category", category.id)
            .put("volumes", vols)
            .put("assignments", assigns)
    }

    companion object {
        val BUILT_INS = listOf(
            CursorSoundProfile(
                name = "Minimal Digital",
                masterVolume = 0.45f,
                volumes = CursorSoundEvent.entries.associate { it.id to 0.75f },
                style = CursorSoundStyle.MINIMAL,
                category = CursorSoundCategory.MINIMAL,
            ),
            CursorSoundProfile(
                name = "Silent Focus",
                masterVolume = 0.0f,
                volumes = CursorSoundEvent.entries.associate { it.id to 0f },
                style = CursorSoundStyle.MINIMAL,
                category = CursorSoundCategory.MINIMAL,
            ),
            CursorSoundProfile(
                name = "Digital Crisp",
                masterVolume = 0.40f,
                volumes = CursorSoundEvent.entries.associate {
                    it.id to if (it == CursorSoundEvent.MOVE || it == CursorSoundEvent.SCROLL || it == CursorSoundEvent.DRAG_MOVE) 0.25f else 0.85f
                },
                style = CursorSoundStyle.DIGITAL,
                category = CursorSoundCategory.DIGITAL,
            ),
            CursorSoundProfile(
                name = "Soft Mechanical",
                masterVolume = 0.40f,
                volumes = CursorSoundEvent.entries.associate {
                    it.id to if (it == CursorSoundEvent.MOVE || it == CursorSoundEvent.SCROLL) 0.22f else 0.9f
                },
                style = CursorSoundStyle.MECHANICAL,
                category = CursorSoundCategory.MECHANICAL,
            ),
            CursorSoundProfile(
                name = "Custom Studio",
                masterVolume = 0.50f,
                volumes = CursorSoundEvent.entries.associate { it.id to 0.8f },
                style = CursorSoundStyle.DIGITAL,
                category = CursorSoundCategory.CUSTOM,
                assignments = CursorSoundEvent.entries.associate {
                    it.id to if (it == CursorSoundEvent.DOUBLE_CLICK) "02 (Crisp)" else "01 (Default)"
                },
            ),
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
                    val aObj = o.optJSONObject("assignments")
                    val assigns = CursorSoundEvent.entries.associate { ev ->
                        ev.id to (aObj?.optString(ev.id, "01 (Default)") ?: "01 (Default)")
                    }
                    CursorSoundProfile(
                        name = o.optString("name", "Profile"),
                        masterVolume = o.optDouble("masterVolume", 0.45).toFloat(),
                        volumes = map,
                        style = CursorSoundStyle.fromId(o.optString("style")),
                        category = CursorSoundCategory.fromId(o.optString("category")),
                        assignments = assigns,
                    )
                }.ifEmpty { BUILT_INS }
            }.getOrDefault(BUILT_INS)
        }
    }
}
