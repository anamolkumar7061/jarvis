package com.jarvis.assistant.hud.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.jarvis.assistant.R
import com.jarvis.assistant.hud.PersonalityMode

val HudDisplayFont = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal),
    Font(R.font.space_grotesk, FontWeight.Medium),
    Font(R.font.space_grotesk, FontWeight.Bold),
)

val HudBodyFont = FontFamily(
    Font(R.font.inter, FontWeight.Normal),
    Font(R.font.inter, FontWeight.Medium),
    Font(R.font.inter, FontWeight.SemiBold),
)

val HudMonoFont = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
)

private val HudTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = HudDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        letterSpacing = 1.4.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = HudDisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        letterSpacing = 0.8.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = HudBodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = HudBodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = HudMonoFont,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.8.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = HudMonoFont,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        letterSpacing = 0.6.sp,
    ),
)

private val HudShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
)

@Composable
fun JarvisHudTheme(
    mode: PersonalityMode,
    content: @Composable () -> Unit,
) {
    val scheme = darkColorScheme(
        primary = mode.primaryColor,
        onPrimary = Color(0xFF05080B),
        primaryContainer = mode.primaryColor.copy(alpha = 0.16f),
        onPrimaryContainer = mode.primaryColor,
        secondary = mode.secondaryColor,
        onSecondary = Color(0xFF05080B),
        background = mode.backgroundColor,
        onBackground = Color(0xFFEAF2F8),
        surface = mode.surfaceColor,
        onSurface = Color(0xFFEAF2F8),
        surfaceVariant = Color(0xFF161D24),
        onSurfaceVariant = Color(0xFF9EB0BE),
        outline = mode.primaryColor.copy(alpha = 0.28f),
        outlineVariant = Color(0xFF26313B),
        error = Color(0xFFFF5252),
        onError = Color(0xFF0A0202),
    )

    MaterialTheme(
        colorScheme = scheme,
        typography = HudTypography,
        shapes = HudShapes,
        content = content,
    )
}
