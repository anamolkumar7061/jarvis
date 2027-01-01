package com.jarvis.assistant.hud

import androidx.compose.ui.graphics.Color

/**
 * 9 HUD personality modes with distinct neon accent palettes,
 * animated radar/background geometry, custom greetings, and TTS voice profiles.
 * Not affiliated with, endorsed by, or sponsored by Marvel.
 */
enum class HudPattern {
    HEX_GRID,
    WEB_LINES,
    IRON_GRID,
    LIGHTNING_ARC,
    FRACTURE_PULSE,
    MANDALA_RINGS,
    TRIBAL_WEAVE,
    STARFIELD,
}

enum class PersonalityMode(
    val id: String,
    val displayName: String,
    val shortCode: String,
    val subtitle: String,
    val greeting: String,
    val acknowledgeOpen: String,
    val primaryHex: Long,
    val secondaryHex: Long,
    val glowHex: Long,
    val surfaceHex: Long,
    val backgroundHex: Long,
    val pattern: HudPattern,
    val ttsPitch: Float,
    val ttsRate: Float,
    val ttsLocaleTag: String,
    val voiceProfileLabel: String,
    val aliases: List<String>,
) {
    JARVIS(
        id = "jarvis",
        displayName = "JARVIS",
        shortCode = "JRV",
        subtitle = "Precision AI · Cyan Arc HUD",
        greeting = "All systems nominal, sir.",
        acknowledgeOpen = "Right away, sir.",
        primaryHex = 0xFF00E5FF,
        secondaryHex = 0xFF53A8FF,
        glowHex = 0xFF00B8D4,
        surfaceHex = 0xFF0A141A,
        backgroundHex = 0xFF04080B,
        pattern = HudPattern.HEX_GRID,
        ttsPitch = 0.96f,
        ttsRate = 1.02f,
        ttsLocaleTag = "en-GB",
        voiceProfileLabel = "Composed British · 0.96p / 1.02x",
        aliases = listOf("jarvis", "default", "classic", "iron"),
    ),
    ULTRON(
        id = "ultron",
        displayName = "ULTRON",
        shortCode = "ULT",
        subtitle = "Sentinel Protocol · Red Arc Reactor",
        greeting = "Ultron systems online. State your objective.",
        acknowledgeOpen = "Executing now.",
        primaryHex = 0xFFFF334F,
        secondaryHex = 0xFF27D9FF,
        glowHex = 0xFFE11D48,
        surfaceHex = 0xFF17080D,
        backgroundHex = 0xFF070306,
        pattern = HudPattern.FRACTURE_PULSE,
        ttsPitch = 0.78f,
        ttsRate = 0.94f,
        ttsLocaleTag = "en-US",
        voiceProfileLabel = "Direct Synthetic · 0.78p / 0.94x",
        aliases = listOf("ultron", "sentinel", "red mode"),
    ),
    SPIDER(
        id = "spider",
        displayName = "SPIDER",
        shortCode = "SPD",
        subtitle = "Agile Reflex · Crimson Web",
        greeting = "Spider mode on, bud.",
        acknowledgeOpen = "On it, bud!",
        primaryHex = 0xFFFF2D55,
        secondaryHex = 0xFF2979FF,
        glowHex = 0xFFE6003A,
        surfaceHex = 0xFF160B10,
        backgroundHex = 0xFF080406,
        pattern = HudPattern.WEB_LINES,
        ttsPitch = 1.16f,
        ttsRate = 1.12f,
        ttsLocaleTag = "en-US",
        voiceProfileLabel = "Upbeat Agile · 1.16p / 1.12x",
        aliases = listOf("spider", "spidey", "web", "peter"),
    ),
    DOOM(
        id = "doom",
        displayName = "DOOM",
        shortCode = "DOM",
        subtitle = "Sovereign Core · Emerald Iron",
        greeting = "Greetings, subject.",
        acknowledgeOpen = "It is done. As expected.",
        primaryHex = 0xFF00E676,
        secondaryHex = 0xFF90A4AE,
        glowHex = 0xFF00C853,
        surfaceHex = 0xFF09140E,
        backgroundHex = 0xFF030704,
        pattern = HudPattern.IRON_GRID,
        ttsPitch = 0.72f,
        ttsRate = 0.88f,
        ttsLocaleTag = "en-GB",
        voiceProfileLabel = "Commanding Bass · 0.72p / 0.88x",
        aliases = listOf("doom", "victor", "emerald", "latveria"),
    ),
    THUNDER(
        id = "thunder",
        displayName = "THUNDER",
        shortCode = "THN",
        subtitle = "Storm Protocol · Electric Sky",
        greeting = "The storm answers your call.",
        acknowledgeOpen = "By thunder, opening now.",
        primaryHex = 0xFF40C4FF,
        secondaryHex = 0xFFFFD54F,
        glowHex = 0xFF00B0FF,
        surfaceHex = 0xFF0A131C,
        backgroundHex = 0xFF04070B,
        pattern = HudPattern.LIGHTNING_ARC,
        ttsPitch = 0.82f,
        ttsRate = 0.94f,
        ttsLocaleTag = "en-GB",
        voiceProfileLabel = "Resonant Storm · 0.82p / 0.94x",
        aliases = listOf("thunder", "storm", "lightning", "asgard"),
    ),
    RAGE(
        id = "rage",
        displayName = "RAGE",
        shortCode = "RGE",
        subtitle = "Gamma Overdrive · Toxic Pulse",
        greeting = "Power levels critical. Ready.",
        acknowledgeOpen = "Smash. Opening it.",
        primaryHex = 0xFF76FF03,
        secondaryHex = 0xFFAB47BC,
        glowHex = 0xFF64DD17,
        surfaceHex = 0xFF0D1407,
        backgroundHex = 0xFF050803,
        pattern = HudPattern.FRACTURE_PULSE,
        ttsPitch = 0.68f,
        ttsRate = 0.86f,
        ttsLocaleTag = "en-US",
        voiceProfileLabel = "Heavy Impact · 0.68p / 0.86x",
        aliases = listOf("rage", "gamma", "beast", "green"),
    ),
    MYSTIC(
        id = "mystic",
        displayName = "MYSTIC",
        shortCode = "MYS",
        subtitle = "Arcane Sigil · Amber Gold",
        greeting = "The sanctum is open.",
        acknowledgeOpen = "Opening the gateway now.",
        primaryHex = 0xFFFFAB00,
        secondaryHex = 0xFFFF5722,
        glowHex = 0xFFFF8F00,
        surfaceHex = 0xFF171005,
        backgroundHex = 0xFF090602,
        pattern = HudPattern.MANDALA_RINGS,
        ttsPitch = 0.88f,
        ttsRate = 0.95f,
        ttsLocaleTag = "en-GB",
        voiceProfileLabel = "Measured Arcane · 0.88p / 0.95x",
        aliases = listOf("mystic", "arcane", "magic", "sanctum", "gold"),
    ),
    PANTHER(
        id = "panther",
        displayName = "PANTHER",
        shortCode = "PNT",
        subtitle = "Kinetic Stealth · Violet Pulse",
        greeting = "Stealth systems online, leader.",
        acknowledgeOpen = "Moving in silence.",
        primaryHex = 0xFFB388FF,
        secondaryHex = 0xFF7C4DFF,
        glowHex = 0xFF651FFF,
        surfaceHex = 0xFF110B1C,
        backgroundHex = 0xFF06040A,
        pattern = HudPattern.TRIBAL_WEAVE,
        ttsPitch = 0.84f,
        ttsRate = 0.96f,
        ttsLocaleTag = "en-GB",
        voiceProfileLabel = "Calm Kinetic · 0.84p / 0.96x",
        aliases = listOf("panther", "stealth", "kinetic", "violet"),
    ),
    COSMIC(
        id = "cosmic",
        displayName = "COSMIC",
        shortCode = "CSM",
        subtitle = "Deep Orbit · Nebula Indigo",
        greeting = "Stellar link established.",
        acknowledgeOpen = "Charting course now.",
        primaryHex = 0xFF80D8FF,
        secondaryHex = 0xFFFF4081,
        glowHex = 0xFF536DFE,
        surfaceHex = 0xFF0C0E1B,
        backgroundHex = 0xFF04050B,
        pattern = HudPattern.STARFIELD,
        ttsPitch = 1.04f,
        ttsRate = 1.04f,
        ttsLocaleTag = "en-US",
        voiceProfileLabel = "Ethereal Crisp · 1.04p / 1.04x",
        aliases = listOf("cosmic", "stellar", "space", "nebula"),
    );

    val primaryColor: Color get() = Color(primaryHex)
    val secondaryColor: Color get() = Color(secondaryHex)
    val glowColor: Color get() = Color(glowHex)
    val surfaceColor: Color get() = Color(surfaceHex)
    val backgroundColor: Color get() = Color(backgroundHex)

    companion object {
        const val AFFILIATION_DISCLAIMER =
            "Fan-inspired UI presets only. Not affiliated with, endorsed by, or sponsored by Marvel."

        fun fromId(id: String?): PersonalityMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) || it.name.equals(id, ignoreCase = true) }
                ?: JARVIS

        /**
         * Parses voice/text mode switching commands such as:
         * "switch to Spider mode", "Spider mode", "activate Doom", "change voice to Mystic mode", "back to Jarvis".
         */
        fun parseSwitchCommand(raw: String): PersonalityMode? {
            val clean = raw.lowercase().replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim()
            if (clean.isEmpty()) return null
            val hasTrigger = clean.contains("mode") ||
                clean.startsWith("switch to ") ||
                clean.startsWith("change to ") ||
                clean.startsWith("activate ") ||
                clean.startsWith("back to ") ||
                clean.startsWith("set ") ||
                clean.startsWith("use ") ||
                clean.endsWith(" karo") ||
                clean.endsWith(" kar do") ||
                clean.contains("mode on")
            if (!hasTrigger) return null
            return entries.firstOrNull { mode ->
                mode.aliases.any { alias ->
                    Regex("""\b${Regex.escape(alias)}\b""").containsMatchIn(clean)
                }
            }
        }
    }
}
