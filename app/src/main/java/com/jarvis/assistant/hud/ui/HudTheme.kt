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
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
)

@Composable
fun JarvisHudTheme(
    mode: PersonalityMode,
    content: @Composable () -> Unit,
) {
    val scheme = darkColorScheme(
        primary = mode.primaryColor,
        onPrimary = Color(0xFF021019),
        primaryContainer = mode.primaryColor.copy(alpha = 0.18f),
        onPrimaryContainer = mode.primaryColor,
        secondary = mode.secondaryColor,
        onSecondary = Color(0xFF021019),
        background = mode.backgroundColor,
        onBackground = Color(0xFFE8F8FF),
        surface = mode.surfaceColor.copy(alpha = 0.76f),
        onSurface = Color(0xFFE8F8FF),
        surfaceVariant = mode.surfaceColor.copy(alpha = 0.56f),
        onSurfaceVariant = mode.secondaryColor.copy(alpha = 0.82f),
        outline = Color.White.copy(alpha = 0.32f),
        outlineVariant = mode.primaryColor.copy(alpha = 0.24f),
        error = Color(0xFFFF4D6D),
        onError = Color(0xFF0A0202),
    )

    MaterialTheme(
        colorScheme = scheme,
        typography = HudTypography,
        shapes = HudShapes,
        content = content,
    )
}
