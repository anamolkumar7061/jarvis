package com.jarvis.assistant.orb

import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

/**
 * Fifteen distinct procedural Orb visual styles rendered by [com.jarvis.assistant.ui.ArcReactorView].
 * Every design renders differently on Canvas with zero per-frame allocations.
 */
enum class OrbDesign(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val primaryDefault: String,
    val secondaryDefault: String,
    val glowDefault: String,
) {
    CLASSIC_SPHERE("classic", "Classic Sphere", "Balanced precision sphere & halo", "#E4E4E7", "#71717A", "#D4D4D8"),
    GLASS_SPHERE("glass", "Glass Sphere", "Frosted optics with specular glare", "#F4F4F5", "#52525B", "#A1A1AA"),
    LIQUID_SPHERE("liquid", "Liquid Sphere", "Organic morphing fluid lobes", "#C4B5FD", "#60A5FA", "#818CF8"),
    HOLOGRAPHIC("holographic", "Holographic Orb", "Interference rings & scanlines", "#E4E4E7", "#94A3B8", "#CBD5E1"),
    ENERGY_CORE("energy", "Energy Core", "Segmented reactor core & arc coils", "#F4F4F5", "#A1A1AA", "#E4E4E7"),
    GALAXY("galaxy", "Galaxy Orb", "Spiral star arms & nebula glow", "#A78BFA", "#38BDF8", "#6366F1"),
    PARTICLE_SPHERE("particle", "Particle Sphere", "Fibonacci orbiting point cloud", "#E2E8F0", "#64748B", "#94A3B8"),
    WAVEFORM("waveform", "Waveform Orb", "Radial acoustic equalizer field", "#F4F4F5", "#71717A", "#D4D4D8"),
    PLASMA("plasma", "Plasma Orb", "Dynamic filament tendrils", "#EF4444", "#7F1D1D", "#DC2626"),
    MINIMAL_GLOW("minimal", "Minimal Glow", "Calm architectural breathing light", "#F4F4F5", "#3F3F46", "#D4D4D8"),
    METALLIC("metallic", "Metallic Orb", "Brushed titanium sheen & bevel", "#D4D4D8", "#27272A", "#A1A1AA"),
    AURORA("aurora", "Aurora Orb", "Flowing layered spectral ribbons", "#6EE7B7", "#60A5FA", "#34D399"),
    NEURAL_NETWORK("neural", "Neural Network", "Connected nodes & pulse edges", "#93C5FD", "#6366F1", "#818CF8"),
    CRYSTAL("crystal", "Crystal Orb", "Faceted prism refraction geometry", "#E0F2FE", "#64748B", "#7DD3FC"),
    FUTURISTIC_3D("futuristic_3d", "Futuristic 3D", "Tilted latitude/longitude gyro", "#F4F4F5", "#71717A", "#E4E4E7"),
    NEBULA("nebula", "Nebula Orb", "Cosmic gas clouds & star clusters", "#C084FC", "#38BDF8", "#A855F7");

    companion object {
        fun fromId(id: String?): OrbDesign = entries.firstOrNull { it.id == id } ?: CLASSIC_SPHERE
    }
}

/** Seven distinct structural geometries applied to any [OrbDesign]. */
enum class OrbShape(val id: String, val displayName: String) {
    CIRCLE("circle", "Circle"),
    SOFT_ORGANIC("organic", "Organic"),
    MULTI_LAYER("multi_layer", "Multi-Layer"),
    RING_BASED("ring", "Ring"),
    PARTICLE_BASED("particle", "Particle"),
    WAVE_BASED("wave", "Wave"),
    GEOMETRIC("geometric", "Geometric");

    companion object {
        fun fromId(id: String?): OrbShape = entries.firstOrNull { it.id == id } ?: CIRCLE
    }
}

/** Border styling around the Orb's outer rim. */
enum class OrbBorderStyle(val id: String, val displayName: String) {
    NONE("none", "None"),
    HAIRLINE("hairline", "Hairline"),
    DOUBLE("double", "Double"),
    SEGMENTED("segmented", "Segmented"),
    GLOW_RIM("glow", "Glow Rim");

    companion object {
        fun fromId(id: String?): OrbBorderStyle = entries.firstOrNull { it.id == id } ?: HAIRLINE
    }
}

/** Complete customizable visual specification for an AI Orb (inside app and floating bubble). */
data class OrbConfig(
    val design: OrbDesign = OrbDesign.HOLOGRAPHIC,
    val shape: OrbShape = OrbShape.MULTI_LAYER,
    val primaryHex: String = "#E4E4E7",
    val secondaryHex: String = "#52525B",
    val backgroundHex: String = "#050505",
    val glowHex: String = "#A1A1AA",
    val gradientHex: String = "#1B1B1B",
    val borderStyle: OrbBorderStyle = OrbBorderStyle.HAIRLINE,
    /** 0.55f .. 1.0f relative scale inside the View bounds. */
    val sizeScale: Float = 0.90f,
    /** 0.25f .. 1.0f overall opacity. */
    val transparency: Float = 1.0f,
    /** 0.0f .. 1.5f outer glow multiplier. */
    val glowIntensity: Float = 0.70f,
    /** 0.0f .. 1.0f particle count factor. */
    val particleDensity: Float = 0.65f,
    /** 0.0f .. 1.5f specular highlight strength. */
    val lightIntensity: Float = 0.80f,
    /** 0.0f .. 1.0f inner/drop shadow strength. */
    val shadowIntensity: Float = 0.50f,
    /** 0.2f .. 2.5f global animation speed multiplier. */
    val animationSpeed: Float = 1.0f,
    /** 0.0f .. 2.5f orbital rotation speed multiplier. */
    val rotationSpeed: Float = 1.0f,
    /** 0.0f .. 2.0f breathing/speaking pulse multiplier. */
    val pulseIntensity: Float = 1.0f,
    /** 0.0f .. 2.0f particle drift speed. */
    val particleMovement: Float = 1.0f,
    /** 0.0f .. 2.0f live voice/audio waveform sensitivity. */
    val waveformResponse: Float = 1.2f,
    /** Disable continuous animations for battery saving or motion sensitivity. */
    val disableAnimations: Boolean = false,
) {
    fun primaryColor(): Int = safeParseColor(primaryHex, Color.rgb(228, 228, 231))
    fun secondaryColor(): Int = safeParseColor(secondaryHex, Color.rgb(82, 82, 91))
    fun backgroundColor(): Int = safeParseColor(backgroundHex, Color.rgb(5, 5, 5))
    fun glowColor(): Int = safeParseColor(glowHex, Color.rgb(161, 161, 170))
    fun gradientColor(): Int = safeParseColor(gradientHex, Color.rgb(27, 27, 27))

    fun normalized(): OrbConfig = copy(
        primaryHex = normalizeHex(primaryHex, "#E4E4E7"),
        secondaryHex = normalizeHex(secondaryHex, "#52525B"),
        backgroundHex = normalizeHex(backgroundHex, "#050505"),
        glowHex = normalizeHex(glowHex, "#A1A1AA"),
        gradientHex = normalizeHex(gradientHex, "#1B1B1B"),
        sizeScale = sizeScale.coerceIn(0.55f, 1.0f),
        transparency = transparency.coerceIn(0.25f, 1.0f),
        glowIntensity = glowIntensity.coerceIn(0f, 1.5f),
        particleDensity = particleDensity.coerceIn(0f, 1f),
        lightIntensity = lightIntensity.coerceIn(0f, 1.5f),
        shadowIntensity = shadowIntensity.coerceIn(0f, 1f),
        animationSpeed = animationSpeed.coerceIn(0.2f, 2.5f),
        rotationSpeed = rotationSpeed.coerceIn(0f, 2.5f),
        pulseIntensity = pulseIntensity.coerceIn(0f, 2.0f),
        particleMovement = particleMovement.coerceIn(0f, 2.0f),
        waveformResponse = waveformResponse.coerceIn(0f, 2.0f),
        disableAnimations = disableAnimations,
    )

    fun toJson(): JSONObject = JSONObject()
        .put("design", design.id)
        .put("shape", shape.id)
        .put("primary", normalizeHex(primaryHex, "#E4E4E7"))
        .put("secondary", normalizeHex(secondaryHex, "#52525B"))
        .put("background", normalizeHex(backgroundHex, "#050505"))
        .put("glow", normalizeHex(glowHex, "#A1A1AA"))
        .put("gradient", normalizeHex(gradientHex, "#1B1B1B"))
        .put("border", borderStyle.id)
        .put("size", sizeScale.toDouble())
        .put("alpha", transparency.toDouble())
        .put("glowI", glowIntensity.toDouble())
        .put("particles", particleDensity.toDouble())
        .put("light", lightIntensity.toDouble())
        .put("shadow", shadowIntensity.toDouble())
        .put("animSpeed", animationSpeed.toDouble())
        .put("rotSpeed", rotationSpeed.toDouble())
        .put("pulse", pulseIntensity.toDouble())
        .put("partMove", particleMovement.toDouble())
        .put("waveResp", waveformResponse.toDouble())
        .put("still", disableAnimations)

    companion object {
        val SILVER_BLACK = OrbConfig(
            design = OrbDesign.HOLOGRAPHIC,
            shape = OrbShape.MULTI_LAYER,
            primaryHex = "#E4E4E7",
            secondaryHex = "#52525B",
            backgroundHex = "#050505",
            glowHex = "#A1A1AA",
            gradientHex = "#1B1B1B",
            borderStyle = OrbBorderStyle.HAIRLINE,
        )

        val CRIMSON_GRAPHITE = OrbConfig(
            design = OrbDesign.ENERGY_CORE,
            shape = OrbShape.GEOMETRIC,
            primaryHex = "#DC2626",
            secondaryHex = "#27272A",
            backgroundHex = "#050505",
            glowHex = "#991B1B",
            gradientHex = "#18181B",
            borderStyle = OrbBorderStyle.SEGMENTED,
            glowIntensity = 0.85f,
            rotationSpeed = 1.25f,
        )

        val VIOLET_BLUE = OrbConfig(
            design = OrbDesign.LIQUID_SPHERE,
            shape = OrbShape.SOFT_ORGANIC,
            primaryHex = "#A78BFA",
            secondaryHex = "#3B82F6",
            backgroundHex = "#050505",
            glowHex = "#6366F1",
            gradientHex = "#1E1B4B",
            borderStyle = OrbBorderStyle.GLOW_RIM,
            glowIntensity = 0.90f,
            pulseIntensity = 1.15f,
        )

        val AURORA_TEAL = OrbConfig(
            design = OrbDesign.AURORA,
            shape = OrbShape.WAVE_BASED,
            primaryHex = "#6EE7B7",
            secondaryHex = "#38BDF8",
            backgroundHex = "#050505",
            glowHex = "#34D399",
            gradientHex = "#0F172A",
            borderStyle = OrbBorderStyle.HAIRLINE,
        )

        val OBSIDIAN_GOLD = OrbConfig(
            design = OrbDesign.METALLIC,
            shape = OrbShape.RING_BASED,
            primaryHex = "#E5E7EB",
            secondaryHex = "#6B7280",
            backgroundHex = "#050505",
            glowHex = "#9CA3AF",
            gradientHex = "#18181B",
            borderStyle = OrbBorderStyle.DOUBLE,
        )

        val DEEP_NEURAL = OrbConfig(
            design = OrbDesign.NEURAL_NETWORK,
            shape = OrbShape.PARTICLE_BASED,
            primaryHex = "#93C5FD",
            secondaryHex = "#4F46E5",
            backgroundHex = "#050505",
            glowHex = "#60A5FA",
            gradientHex = "#0B1120",
            borderStyle = OrbBorderStyle.HAIRLINE,
            particleDensity = 0.85f,
        )

        val COLOR_PRESETS: List<Triple<String, String, String>> = listOf(
            // Label, Primary HEX, Secondary HEX
            Triple("Silver & Black", "#E4E4E7", "#52525B"),
            Triple("Platinum Glow", "#F4F4F5", "#A1A1AA"),
            Triple("Red & Black", "#DC2626", "#27272A"),
            Triple("Purple & Blue", "#A78BFA", "#3B82F6"),
            Triple("Ice Cyan", "#7DD3FC", "#0EA5E9"),
            Triple("Emerald Mist", "#6EE7B7", "#059669"),
            Triple("Indigo Deep", "#818CF8", "#1E1B4B"),
            Triple("Steel Slate", "#CBD5E1", "#334155"),
        )

        fun fromJson(o: JSONObject?): OrbConfig {
            if (o == null) return SILVER_BLACK
            return OrbConfig(
                design = OrbDesign.fromId(o.optString("design")),
                shape = OrbShape.fromId(o.optString("shape")),
                primaryHex = o.optString("primary", "#E4E4E7"),
                secondaryHex = o.optString("secondary", "#52525B"),
                backgroundHex = o.optString("background", "#050505"),
                glowHex = o.optString("glow", "#A1A1AA"),
                gradientHex = o.optString("gradient", "#1B1B1B"),
                borderStyle = OrbBorderStyle.fromId(o.optString("border")),
                sizeScale = o.optDouble("size", 0.90).toFloat(),
                transparency = o.optDouble("alpha", 1.0).toFloat(),
                glowIntensity = o.optDouble("glowI", 0.70).toFloat(),
                particleDensity = o.optDouble("particles", 0.65).toFloat(),
                lightIntensity = o.optDouble("light", 0.80).toFloat(),
                shadowIntensity = o.optDouble("shadow", 0.50).toFloat(),
                animationSpeed = o.optDouble("animSpeed", 1.0).toFloat(),
                rotationSpeed = o.optDouble("rotSpeed", 1.0).toFloat(),
                pulseIntensity = o.optDouble("pulse", 1.0).toFloat(),
                particleMovement = o.optDouble("partMove", 1.0).toFloat(),
                waveformResponse = o.optDouble("waveResp", 1.2).toFloat(),
                disableAnimations = o.optBoolean("still", false),
            ).normalized()
        }

        fun normalizeHex(raw: String?, fallback: String): String {
            val cleaned = raw.orEmpty().trim().removePrefix("#").uppercase()
            val valid = when (cleaned.length) {
                6 -> cleaned.all { it in "0123456789ABCDEF" }
                8 -> cleaned.all { it in "0123456789ABCDEF" }
                3 -> cleaned.all { it in "0123456789ABCDEF" }
                else -> false
            }
            if (!valid) return fallback
            return when (cleaned.length) {
                3 -> "#${cleaned[0]}${cleaned[0]}${cleaned[1]}${cleaned[1]}${cleaned[2]}${cleaned[2]}"
                else -> "#$cleaned"
            }
        }

        /** Safe JVM/Android color parser that never throws and works cleanly in Robolectric tests. */
        fun safeParseColor(hex: String?, fallback: Int): Int {
            val normalized = normalizeHex(hex, "")
            if (normalized.isEmpty()) return fallback
            val body = normalized.removePrefix("#")
            val argb = when (body.length) {
                6 -> (0xFFL shl 24) or (body.toLongOrNull(16) ?: return fallback)
                8 -> body.toLongOrNull(16) ?: return fallback
                else -> return fallback
            }
            return argb.toInt()
        }
    }
}

/** A user-saved reusable Orb preset inside the Orb Studio. */
data class SavedOrbDesign(
    val id: String,
    val name: String,
    val config: OrbConfig,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name.trim().take(40).ifBlank { "Custom Orb" })
        .put("config", config.toJson())

    companion object {
        fun fromJson(o: JSONObject): SavedOrbDesign = SavedOrbDesign(
            id = o.getString("id"),
            name = o.optString("name", "Custom Orb"),
            config = OrbConfig.fromJson(o.optJSONObject("config")),
        )

        fun listToJson(list: List<SavedOrbDesign>): String =
            JSONArray(list.map { it.toJson() }).toString()

        fun listFromJson(raw: String?): List<SavedOrbDesign> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { i ->
                    runCatching { fromJson(arr.getJSONObject(i)) }.getOrNull()
                }
            }.getOrDefault(emptyList())
        }
    }
}
