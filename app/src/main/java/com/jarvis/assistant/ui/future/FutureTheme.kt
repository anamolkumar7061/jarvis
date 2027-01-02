package com.jarvis.assistant.ui.future

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.R
import com.jarvis.assistant.hud.PersonalityMode

/** Three appearance modes supported across the entire Jarvis Glassmorphism UI. */
enum class ThemeMode(val id: String, val labelEn: String, val labelHi: String) {
    AUTO("auto", "Auto", "ऑटो"),
    DARK("dark", "Dark", "डार्क"),
    LIGHT("light", "Light", "लाइट");

    fun next(): ThemeMode = when (this) {
        AUTO -> DARK
        DARK -> LIGHT
        LIGHT -> AUTO
    }

    companion object {
        fun fromId(id: String?): ThemeMode = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

/** Exact 5 rendering engines ported from J.A.R.V.I.S. Unified Orb & Neural Brain HTML. */
enum class OrbEngine(val id: String, val label: String, val labelHi: String, val hintHi: String, val hintEn: String) {
    DIVE(
        id = "dive",
        label = "Brain Dive",
        labelHi = "ब्रेन डाइव",
        hintHi = "खींचें: घुमाएँ · पिंच: ऑर्ब ↔ न्यूरल कोर · टैप: अगला पर्सोना",
        hintEn = "Drag to rotate · Pinch to dive · Tap to switch persona",
    ),
    LATTICE(
        id = "lattice",
        label = "Lattice",
        labelHi = "लैटिस",
        hintHi = "खींचें: घुमाएँ · शांत ज्यामितीय जाली",
        hintEn = "Drag to rotate · Precision geometric lattice",
    ),
    SOLID(
        id = "solid",
        label = "Armor",
        labelHi = "आर्मर",
        hintHi = "ज़ूम इन करें: प्लेट्स खुलेंगी और मेमोरी दिखेगी",
        hintEn = "Zoom in to open shell plates & reveal memory",
    ),
    HOPF(
        id = "hopf",
        label = "4D Hopf",
        labelHi = "4D हॉपफ़",
        hintHi = "4D फ़ाइबर · केंद्रीय आइरिस आपके स्पर्श को ट्रैक करेगा",
        hintEn = "4D Hopf fibers · Central iris tracks your touch",
    ),
    LIQUID(
        id = "liquid",
        label = "Liquid",
        labelHi = "लिक्विड",
        hintHi = "हिलाएँ या खींचें: तरल काँच तरंग · ज़ूम: न्यूरल कोर",
        hintEn = "Drag for fluid wave ripples · Zoom for neural core",
    );

    companion object {
        fun fromId(id: String?): OrbEngine = entries.firstOrNull { it.id == id } ?: DIVE
    }
}

/** Exact 5 AI states from the HTML spec. */
enum class OrbState(val id: String, val labelHi: String, val labelEn: String) {
    IDLE("idle", "शांत", "Idle"),
    LISTENING("listening", "सुन रहा", "Listening"),
    UNDERSTANDING("understanding", "समझ रहा", "Processing"),
    THINKING("thinking", "सोच रहा", "Reasoning"),
    SPEAKING("speaking", "बोल रहा", "Speaking");

    fun next(): OrbState = entries[(ordinal + 1) % entries.size]
}

/** All 8 AI Personas retained with pure monochrome shades; differentiated by geometry & cadence. */
enum class AiPersona(
    val id: String,
    val displayName: String,
    val subHi: String,
    val subEn: String,
    val primaryColor: Color,
    val secondaryColor: Color,
    val spike: Float,
    val twist: Int,
    val solidSides: Int,
    val solidSpike: Float,
    val linkedHudMode: PersonalityMode,
) {
    JARVIS(
        id = "jarvis",
        displayName = "JARVIS",
        subHi = "शांत, सटीक · मुख्य निजी सहायक",
        subEn = "Calm, precise · Core personal AI",
        primaryColor = Color(0xFFE4E7EC),
        secondaryColor = Color(0xFF98A0AC),
        spike = 0f,
        twist = 1,
        solidSides = 4,
        solidSpike = 0.45f,
        linkedHudMode = PersonalityMode.JARVIS,
    ),
    FRIDAY(
        id = "friday",
        displayName = "FRIDAY",
        subHi = "चुस्त, सौम्य · सहयोगी साथी",
        subEn = "Agile, composed · Companion AI",
        primaryColor = Color(0xFFDDE1E7),
        secondaryColor = Color(0xFF8C94A1),
        spike = 0f,
        twist = 5,
        solidSides = 3,
        solidSpike = 0.30f,
        linkedHudMode = PersonalityMode.COSMIC,
    ),
    ULTRON(
        id = "ultron",
        displayName = "ULTRON",
        subHi = "तीव्र, रणनीतिक · हाई-प्रिसिज़न मोड",
        subEn = "Sharp, tactical · High-precision mode",
        primaryColor = Color(0xFFF2F4F7),
        secondaryColor = Color(0xFF6B7280),
        spike = 0.24f,
        twist = 11,
        solidSides = 3,
        solidSpike = 1.4f,
        linkedHudMode = PersonalityMode.ULTRON,
    ),
    VISION(
        id = "vision",
        displayName = "VISION",
        subHi = "गहरा, तार्किक · विश्लेषण कोर",
        subEn = "Analytical, lucid · Reasoning core",
        primaryColor = Color(0xFFCBD2DC),
        secondaryColor = Color(0xFF7B8390),
        spike = 0.10f,
        twist = 3,
        solidSides = 4,
        solidSpike = 0.9f,
        linkedHudMode = PersonalityMode.MYSTIC,
    ),
    EDITH(
        id = "edith",
        displayName = "EDITH",
        subHi = "सतर्क, संरचित · प्रणाली निगरानी",
        subEn = "Vigilant, structured · Systems oversight",
        primaryColor = Color(0xFFD4D8DF),
        secondaryColor = Color(0xFF818894),
        spike = 0f,
        twist = 2,
        solidSides = 4,
        solidSpike = 0.7f,
        linkedHudMode = PersonalityMode.DOOM,
    ),
    KAREN(
        id = "karen",
        displayName = "KAREN",
        subHi = "सहज, मददगार · दैनिक सहायक",
        subEn = "Helpful, clear · Everyday assistant",
        primaryColor = Color(0xFFE0E3E8),
        secondaryColor = Color(0xFF949BA6),
        spike = 0.05f,
        twist = 7,
        solidSides = 5,
        solidSpike = 0.5f,
        linkedHudMode = PersonalityMode.SPIDER,
    ),
    VERONICA(
        id = "veronica",
        displayName = "VERONICA",
        subHi = "मज़बूत, स्थिर · उच्च-क्षमता समर्थन",
        subEn = "Steady, capable · Heavy support core",
        primaryColor = Color(0xFFC5CBD4),
        secondaryColor = Color(0xFF6F7682),
        spike = 0.12f,
        twist = 4,
        solidSides = 6,
        solidSpike = 0.25f,
        linkedHudMode = PersonalityMode.THUNDER,
    ),
    DUME(
        id = "dume",
        displayName = "DUM-E",
        subHi = "रचनात्मक, सरल · वर्कशॉप सहायक",
        subEn = "Practical, inventive · Workshop unit",
        primaryColor = Color(0xFFD8DCE3),
        secondaryColor = Color(0xFF88909C),
        spike = 0f,
        twist = 8,
        solidSides = 8,
        solidSpike = 0.35f,
        linkedHudMode = PersonalityMode.PANTHER,
    ),
    DUNE(
        id = "dune",
        displayName = "DUNE",
        subHi = "गंभीर, दूरदर्शी · रेगिस्तानी रणनीतिक कोर",
        subEn = "Stoic, vast · Strategic dune core",
        primaryColor = Color(0xFFEAECEF),
        secondaryColor = Color(0xFF7D8590),
        spike = 0.08f,
        twist = 3,
        solidSides = 6,
        solidSpike = 0.55f,
        linkedHudMode = PersonalityMode.COSMIC,
    ),
    VENOM(
        id = "venom",
        displayName = "VENOM",
        subHi = "गहरा, शक्तिशाली · सिम्बायोट लिक्विड कोर",
        subEn = "Fierce, fluid · Symbiote dark core",
        primaryColor = Color(0xFFF4F5F7),
        secondaryColor = Color(0xFF4B525C),
        spike = 0.32f,
        twist = 13,
        solidSides = 5,
        solidSpike = 1.35f,
        linkedHudMode = PersonalityMode.ULTRON,
    ),
    SPIDER(
        id = "spider",
        displayName = "SPIDER",
        subHi = "फुर्तीला, चतुर · वेब-मैट्रिक्स असिस्टेंट",
        subEn = "Agile, clever · Web-matrix assistant",
        primaryColor = Color(0xFFDFE3E8),
        secondaryColor = Color(0xFF858E99),
        spike = 0.16f,
        twist = 8,
        solidSides = 8,
        solidSpike = 0.65f,
        linkedHudMode = PersonalityMode.SPIDER,
    ),
    MAYA(
        id = "maya",
        displayName = "MAYA",
        subHi = "सौम्य, बुद्धिमान · हिंदी-प्रथम साथी AI",
        subEn = "Warm, wise · Hindi-first companion AI",
        primaryColor = Color(0xFFF0F2F5),
        secondaryColor = Color(0xFFA0A7B2),
        spike = 0.02f,
        twist = 4,
        solidSides = 7,
        solidSpike = 0.28f,
        linkedHudMode = PersonalityMode.MYSTIC,
    );

    companion object {
        fun fromId(id: String?): AiPersona = entries.firstOrNull { it.id == id } ?: JARVIS
    }
}

val FutureDisplayFont = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal),
    Font(R.font.space_grotesk, FontWeight.Medium),
    Font(R.font.space_grotesk, FontWeight.Bold),
)

val FutureBodyFont = FontFamily(
    Font(R.font.inter, FontWeight.Normal),
    Font(R.font.inter, FontWeight.Medium),
    Font(R.font.inter, FontWeight.SemiBold),
)

val FutureMonoFont = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
)

private val FutureTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FutureDisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        letterSpacing = 2.6.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FutureDisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        letterSpacing = 0.3.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FutureDisplayFont,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FutureBodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FutureBodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FutureMonoFont,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.3.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FutureMonoFont,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        letterSpacing = 0.25.sp,
    ),
)

private val FutureShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp),
)

/** Complete semantic Glassmorphism token bundle supporting Dark obsidian & Light frosted-silver modes. */
@Immutable
data class GlassPalette(
    val isDark: Boolean,
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val ambientOrbA: Color,
    val ambientOrbB: Color,
    val glassFillTop: Color,
    val glassFillBottom: Color,
    val glassElevatedTop: Color,
    val glassElevatedBottom: Color,
    val glassSheet: Color,
    val glassNav: Color,
    val glassBorderTop: Color,
    val glassBorderBottom: Color,
    val glassHairline: Color,
    val glassShadow: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val textDim: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val userBubbleTop: Color,
    val userBubbleBottom: Color,
    val chipSelectedFill: Color,
    val chipUnselectedFill: Color,
    // Monochrome Orb tokens
    val orbPrimary: Color,
    val orbSecondary: Color,
    val orbHighlight: Color,
    val orbRingMuted: Color,
    val orbPlateBase: Float,
    val orbEyeCore: Color,
    val orbHexFill: Color,
    val orbLabelArgb: Int,
    // Subtle semantic status dots ONLY
    val statusConnected: Color,
    val statusWarning: Color,
    val statusError: Color,
)

val DarkGlassPalette = GlassPalette(
    isDark = true,
    bgTop = Color(0xFF07080A),
    bgMid = Color(0xFF0E1014),
    bgBottom = Color(0xFF090A0D),
    ambientOrbA = Color(0x18FFFFFF),
    ambientOrbB = Color(0x12B4BBC6),
    glassFillTop = Color(0xA820232A),
    glassFillBottom = Color(0x9414161B),
    glassElevatedTop = Color(0xC92A2E37),
    glassElevatedBottom = Color(0xB8191C22),
    glassSheet = Color(0xF0121419),
    glassNav = Color(0xD8111318),
    glassBorderTop = Color(0x36FFFFFF),
    glassBorderBottom = Color(0x14FFFFFF),
    glassHairline = Color(0x1FFFFFFF),
    glassShadow = Color(0x66000000),
    textPrimary = Color(0xFFF2F4F7),
    textMuted = Color(0xFFA0A7B3),
    textDim = Color(0xFF6E7582),
    accent = Color(0xFFEBEEF2),
    onAccent = Color(0xFF0C0D10),
    accentSoft = Color(0x1EFFFFFF),
    userBubbleTop = Color(0xCC2C3039),
    userBubbleBottom = Color(0xB821242B),
    chipSelectedFill = Color(0x28FFFFFF),
    chipUnselectedFill = Color(0x66191C22),
    orbPrimary = Color(0xFFE5E8ED),
    orbSecondary = Color(0xFF8C939F),
    orbHighlight = Color(0xFFFFFFFF),
    orbRingMuted = Color(0xFF474E59),
    orbPlateBase = 0.08f,
    orbEyeCore = Color(0xFF08090C),
    orbHexFill = Color(0xE8101217),
    orbLabelArgb = android.graphics.Color.argb(235, 240, 243, 247),
    statusConnected = Color(0xFF22C55E),
    statusWarning = Color(0xFFD97706),
    statusError = Color(0xFFEF4444),
)

val LightGlassPalette = GlassPalette(
    isDark = false,
    bgTop = Color(0xFFF4F5F7),
    bgMid = Color(0xFFECEEF2),
    bgBottom = Color(0xFFE4E7EC),
    ambientOrbA = Color(0xFFFFFFFF),
    ambientOrbB = Color(0x161E222A),
    glassFillTop = Color(0xCEFFFFFF),
    glassFillBottom = Color(0xA6F7F8FA),
    glassElevatedTop = Color(0xEBFFFFFF),
    glassElevatedBottom = Color(0xCEF4F5F8),
    glassSheet = Color(0xF5F7F8FA),
    glassNav = Color(0xDCF7F8FA),
    glassBorderTop = Color(0xF0FFFFFF),
    glassBorderBottom = Color(0x1F12151C),
    glassHairline = Color(0x1A12151C),
    glassShadow = Color(0x24141820),
    textPrimary = Color(0xFF111318),
    textMuted = Color(0xFF565D68),
    textDim = Color(0xFF7A818D),
    accent = Color(0xFF171A21),
    onAccent = Color(0xFFF5F6F8),
    accentSoft = Color(0x12171A21),
    userBubbleTop = Color(0xEB1D2129),
    userBubbleBottom = Color(0xDE14171D),
    chipSelectedFill = Color(0x1A171A21),
    chipUnselectedFill = Color(0x88FFFFFF),
    orbPrimary = Color(0xFF232730),
    orbSecondary = Color(0xFF6B7280),
    orbHighlight = Color(0xFF0E1015),
    orbRingMuted = Color(0xFFB5BBC5),
    orbPlateBase = 0.72f,
    orbEyeCore = Color(0xFFF2F4F7),
    orbHexFill = Color(0xF0FFFFFF),
    orbLabelArgb = android.graphics.Color.argb(235, 22, 25, 31),
    statusConnected = Color(0xFF16A34A),
    statusWarning = Color(0xFFB45309),
    statusError = Color(0xFFDC2626),
)

val LocalGlassPalette = staticCompositionLocalOf { DarkGlassPalette }

object GlassTheme {
    val colors: GlassPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalGlassPalette.current
}

/** Legacy compatibility constants restricted to muted neutral/status dots. */
object FutureColors {
    val OkGreen = Color(0xFF22C55E)
    val WarnAmber = Color(0xFFD97706)
    val ErrorRose = Color(0xFFEF4444)
}

/** Subtle frosted Glassmorphism container with specular top-lit hairline border and soft depth shadow. */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    elevated: Boolean = false,
    shadowElevation: Dp = if (elevated) 10.dp else 4.dp,
    borderStroke: BorderStroke? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val g = GlassTheme.colors
    val fillBrush = Brush.verticalGradient(
        if (elevated) listOf(g.glassElevatedTop, g.glassElevatedBottom)
        else listOf(g.glassFillTop, g.glassFillBottom),
    )
    val stroke = borderStroke ?: BorderStroke(
        width = 0.9.dp,
        brush = Brush.verticalGradient(listOf(g.glassBorderTop, g.glassBorderBottom)),
    )
    Box(
        modifier = modifier
            .shadow(
                elevation = shadowElevation,
                shape = shape,
                ambientColor = g.glassShadow,
                spotColor = g.glassShadow,
                clip = false,
            )
            .clip(shape)
            .background(fillBrush)
            .border(stroke, shape),
        content = content,
    )
}

@Composable
fun FutureJarvisTheme(
    themeMode: ThemeMode = ThemeMode.AUTO,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        ThemeMode.AUTO -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val glass = if (isDark) DarkGlassPalette else LightGlassPalette

    val scheme = if (isDark) {
        darkColorScheme(
            primary = glass.accent,
            onPrimary = glass.onAccent,
            primaryContainer = glass.accentSoft,
            onPrimaryContainer = glass.textPrimary,
            secondary = glass.textMuted,
            onSecondary = glass.onAccent,
            background = glass.bgTop,
            onBackground = glass.textPrimary,
            surface = glass.glassSheet,
            onSurface = glass.textPrimary,
            surfaceVariant = glass.glassElevatedTop,
            onSurfaceVariant = glass.textMuted,
            outline = glass.glassBorderTop,
            outlineVariant = glass.glassHairline,
            error = glass.statusError,
            onError = Color.White,
        )
    } else {
        lightColorScheme(
            primary = glass.accent,
            onPrimary = glass.onAccent,
            primaryContainer = glass.accentSoft,
            onPrimaryContainer = glass.textPrimary,
            secondary = glass.textMuted,
            onSecondary = Color.White,
            background = glass.bgTop,
            onBackground = glass.textPrimary,
            surface = glass.glassSheet,
            onSurface = glass.textPrimary,
            surfaceVariant = glass.glassElevatedTop,
            onSurfaceVariant = glass.textMuted,
            outline = glass.glassBorderBottom,
            outlineVariant = glass.glassHairline,
            error = glass.statusError,
            onError = Color.White,
        )
    }

    CompositionLocalProvider(LocalGlassPalette provides glass) {
        MaterialTheme(
            colorScheme = scheme,
            typography = FutureTypography,
            shapes = FutureShapes,
            content = content,
        )
    }
}
