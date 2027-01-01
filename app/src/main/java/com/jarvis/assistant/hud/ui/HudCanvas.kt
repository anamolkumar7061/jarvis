package com.jarvis.assistant.hud.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.jarvis.assistant.hud.HudPattern
import com.jarvis.assistant.hud.PersonalityMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt
import kotlin.math.sin

/**
 * Full-screen subtle mode-themed background texture (hex grid, web lines, iron grid,
 * lightning arcs, fracture pulses, mandala rings, tribal weave, or starfield).
 */
@Composable
fun HudPatternBackdrop(
    mode: PersonalityMode,
    modifier: Modifier = Modifier,
) {
    val accent = mode.primaryColor
    val secondary = mode.secondaryColor
    val bg = mode.backgroundColor

    Canvas(modifier = modifier) {
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(mode.glowColor.copy(alpha = 0.14f), bg),
                center = Offset(size.width * 0.5f, size.height * 0.34f),
                radius = maxOf(size.width, size.height) * 0.72f,
            ),
        )
        when (mode.pattern) {
            HudPattern.HEX_GRID -> drawHexGrid(accent.copy(alpha = 0.08f))
            HudPattern.WEB_LINES -> drawWebLines(accent.copy(alpha = 0.10f), secondary.copy(alpha = 0.06f))
            HudPattern.IRON_GRID -> drawIronGrid(accent.copy(alpha = 0.08f))
            HudPattern.LIGHTNING_ARC -> drawLightningArcs(accent.copy(alpha = 0.11f), secondary.copy(alpha = 0.09f))
            HudPattern.FRACTURE_PULSE -> drawFractureLines(accent.copy(alpha = 0.10f))
            HudPattern.MANDALA_RINGS -> drawMandalaBackdrop(accent.copy(alpha = 0.09f), secondary.copy(alpha = 0.07f))
            HudPattern.TRIBAL_WEAVE -> drawTribalWeave(accent.copy(alpha = 0.08f))
            HudPattern.STARFIELD -> drawStarfield(accent.copy(alpha = 0.18f), secondary.copy(alpha = 0.14f))
        }
    }
}

private fun DrawScope.drawHexGrid(color: Color) {
    val r = 42f
    val dx = r * 1.5f
    val dy = r * 1.732f
    val stroke = Stroke(width = 1f)
    var col = 0
    var x = 0f
    while (x < size.width + r) {
        var y = if (col % 2 == 0) 0f else dy / 2f
        while (y < size.height + r) {
            val path = Path()
            for (i in 0..5) {
                val angle = (PI / 3.0) * i
                val px = x + r * 0.78f * cos(angle).toFloat()
                val py = y + r * 0.78f * sin(angle).toFloat()
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            drawPath(path, color, style = stroke)
            y += dy
        }
        x += dx
        col++
    }
}

private fun DrawScope.drawWebLines(primary: Color, secondary: Color) {
    val center = Offset(size.width * 0.5f, size.height * 0.34f)
    val maxR = maxOf(size.width, size.height) * 0.7f
    val spokes = 14
    for (i in 0 until spokes) {
        val a = (2 * PI / spokes) * i
        drawLine(
            primary,
            center,
            Offset(center.x + cos(a).toFloat() * maxR, center.y + sin(a).toFloat() * maxR),
            strokeWidth = 1.2f,
        )
    }
    var r = 64f
    while (r < maxR) {
        drawCircle(secondary, radius = r, center = center, style = Stroke(width = 1f))
        r += 76f
    }
}

private fun DrawScope.drawIronGrid(color: Color) {
    val step = 56f
    var x = 0f
    while (x < size.width) {
        drawLine(color, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
        x += step
    }
    var y = 0f
    while (y < size.height) {
        drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        y += step
    }
}

private fun DrawScope.drawLightningArcs(primary: Color, secondary: Color) {
    val p1 = Path().apply {
        moveTo(size.width * 0.14f, 0f)
        lineTo(size.width * 0.24f, size.height * 0.18f)
        lineTo(size.width * 0.19f, size.height * 0.22f)
        lineTo(size.width * 0.30f, size.height * 0.42f)
    }
    val p2 = Path().apply {
        moveTo(size.width * 0.86f, size.height * 0.04f)
        lineTo(size.width * 0.76f, size.height * 0.20f)
        lineTo(size.width * 0.82f, size.height * 0.24f)
        lineTo(size.width * 0.70f, size.height * 0.45f)
    }
    drawPath(p1, primary, style = Stroke(width = 2.4f, cap = StrokeCap.Round))
    drawPath(p2, secondary, style = Stroke(width = 2.0f, cap = StrokeCap.Round))
    drawIronGrid(primary.copy(alpha = 0.04f))
}

private fun DrawScope.drawFractureLines(color: Color) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.34f
    val rays = 8
    for (i in 0 until rays) {
        val a = (2 * PI / rays) * i + 0.25
        val path = Path().apply {
            moveTo(cx + cos(a).toFloat() * 140f, cy + sin(a).toFloat() * 140f)
            lineTo(cx + cos(a + 0.08).toFloat() * 260f, cy + sin(a + 0.08).toFloat() * 260f)
            lineTo(cx + cos(a - 0.05).toFloat() * 410f, cy + sin(a - 0.05).toFloat() * 410f)
        }
        drawPath(path, color, style = Stroke(width = 1.6f))
    }
}

private fun DrawScope.drawMandalaBackdrop(primary: Color, secondary: Color) {
    val c = Offset(size.width * 0.5f, size.height * 0.34f)
    listOf(180f, 250f, 340f).forEachIndexed { idx, rad ->
        drawCircle(if (idx % 2 == 0) primary else secondary, radius = rad, center = c, style = Stroke(width = 1.2f))
    }
    for (i in 0..11) {
        val a = (PI / 6.0) * i
        drawLine(
            primary.copy(alpha = 0.05f),
            Offset(c.x + cos(a).toFloat() * 180f, c.y + sin(a).toFloat() * 180f),
            Offset(c.x + cos(a).toFloat() * 340f, c.y + sin(a).toFloat() * 340f),
            strokeWidth = 1f,
        )
    }
}

private fun DrawScope.drawTribalWeave(color: Color) {
    val step = 68f
    var y = 0f
    while (y < size.height + step) {
        var x = 0f
        while (x < size.width + step) {
            val path = Path().apply {
                moveTo(x, y + step / 2f)
                lineTo(x + step / 2f, y)
                lineTo(x + step, y + step / 2f)
                lineTo(x + step / 2f, y + step)
                close()
            }
            drawPath(path, color, style = Stroke(width = 1f))
            x += step
        }
        y += step
    }
}

private fun DrawScope.drawStarfield(primary: Color, secondary: Color) {
    val seeds = listOf(
        0.10f to 0.08f, 0.24f to 0.14f, 0.78f to 0.09f, 0.90f to 0.18f,
        0.12f to 0.42f, 0.85f to 0.36f, 0.32f to 0.56f, 0.68f to 0.52f,
        0.18f to 0.74f, 0.82f to 0.78f, 0.48f to 0.12f, 0.58f to 0.66f,
        0.06f to 0.28f, 0.94f to 0.58f, 0.38f to 0.84f, 0.72f to 0.26f,
    )
    seeds.forEachIndexed { idx, (fx, fy) ->
        drawCircle(
            color = if (idx % 3 == 0) secondary else primary,
            radius = if (idx % 4 == 0) 3.2f else 2f,
            center = Offset(size.width * fx, size.height * fy),
        )
    }
}

/**
 * Animated HUD / radar core ring reflecting the active personality mode,
 * listening/speaking activity, and optional 8-second Shake follow-up countdown arc.
 */
@Composable
fun AnimatedHudCore(
    mode: PersonalityMode,
    isListening: Boolean,
    isSpeaking: Boolean,
    followUpFraction: Float,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    val infinite = rememberInfiniteTransition(label = "hud_core")
    val spin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isListening || isSpeaking) 4500 else 11000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "hud_spin",
    )
    val pulse by infinite.animateFloat(
        initialValue = 0.88f,
        targetValue = if (isListening || isSpeaking) 1.08f else 0.98f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isListening) 650 else 1600),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "hud_pulse",
    )
    val surfaceTurn by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isListening || isSpeaking) 7200 else 18000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orb_surface_turn",
    )
    val activeSpin = if (animate) spin else 0f
    val activePulse = if (animate) pulse else 1f
    val primary = mode.primaryColor
    val secondary = mode.secondaryColor

    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val maxR = minOf(cx, cy) * 0.94f
        if (maxR <= 4f) return@Canvas

        // Ambient glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = if (isListening || isSpeaking) 0.34f else 0.18f), Color.Transparent),
                center = Offset(cx, cy),
                radius = maxR * 1.05f * activePulse,
            ),
            radius = maxR * 1.05f,
            center = Offset(cx, cy),
        )

        // Outer static tick ring
        val ticks = 36
        for (i in 0 until ticks) {
            val deg = i * (360f / ticks)
            val rad = Math.toRadians(deg.toDouble())
            val len = if (i % 3 == 0) 10f else 5f
            drawLine(
                color = primary.copy(alpha = if (i % 3 == 0) 0.65f else 0.25f),
                start = Offset(cx + cos(rad).toFloat() * (maxR - len), cy + sin(rad).toFloat() * (maxR - len)),
                end = Offset(cx + cos(rad).toFloat() * maxR, cy + sin(rad).toFloat() * maxR),
                strokeWidth = if (i % 3 == 0) 2.2f else 1.2f,
            )
        }

        // Rotating segmented radar ring
        rotate(degrees = activeSpin, pivot = Offset(cx, cy)) {
            val r1 = maxR * 0.84f
            val tl = Offset(cx - r1, cy - r1)
            val sz = Size(r1 * 2f, r1 * 2f)
            drawArc(primary, 0f, 80f, false, tl, sz, style = Stroke(width = 4f, cap = StrokeCap.Round))
            drawArc(secondary.copy(alpha = 0.85f), 120f, 80f, false, tl, sz, style = Stroke(width = 3.2f, cap = StrokeCap.Round))
            drawArc(primary.copy(alpha = 0.65f), 240f, 70f, false, tl, sz, style = Stroke(width = 2.8f, cap = StrokeCap.Round))
        }

        // Counter-rotating inner ring
        rotate(degrees = -activeSpin * 1.35f, pivot = Offset(cx, cy)) {
            val r2 = maxR * 0.68f
            val tl = Offset(cx - r2, cy - r2)
            val sz = Size(r2 * 2f, r2 * 2f)
            drawArc(secondary.copy(alpha = 0.8f), 30f, 120f, false, tl, sz, style = Stroke(width = 2.6f, cap = StrokeCap.Round))
            drawArc(primary.copy(alpha = 0.7f), 210f, 120f, false, tl, sz, style = Stroke(width = 2.6f, cap = StrokeCap.Round))
        }

        // 8-second SHAKE follow-up countdown arc
        if (followUpFraction > 0.01f) {
            val rf = maxR * 0.92f
            drawArc(
                color = secondary,
                startAngle = -90f,
                sweepAngle = 360f * followUpFraction.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(cx - rf, cy - rf),
                size = Size(rf * 2f, rf * 2f),
                style = Stroke(width = 5f, cap = StrokeCap.Round),
            )
        }

        // Central energized ring
        val coreR = maxR * 0.48f * activePulse
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF07121A),
                    mode.surfaceColor.copy(alpha = 0.94f),
                    primary.copy(alpha = 0.24f),
                    Color(0xFF020407),
                ),
                center = Offset(cx - coreR * 0.24f, cy - coreR * 0.30f),
                radius = coreR * 1.55f,
            ),
            radius = coreR * 1.12f,
            center = Offset(cx, cy),
        )
        drawCircle(
            color = primary.copy(alpha = 0.74f),
            radius = coreR * 1.12f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.5f),
        )

        // A compact 3D neural shell: Fibonacci-distributed nodes rotate over a glass core.
        // The two red/blue modes use different mesh geometry, like the supplied identity orbs.
        val turn = if (animate) Math.toRadians(surfaceTurn.toDouble()) else 0.0
        val tilt = if (mode == PersonalityMode.ULTRON) 0.48 else 0.30
        val surfaceR = coreR * 0.94f
        val nodeCount = 96
        val points = ArrayList<OrbPoint>(nodeCount)
        for (i in 0 until nodeCount) {
            val y = 1.0 - 2.0 * (i + 0.5) / nodeCount
            val ringR = sqrt((1.0 - y * y).coerceAtLeast(0.0))
            val angle = i * 2.399963229728653 + turn
            val x0 = cos(angle) * ringR
            val z0 = sin(angle) * ringR
            val y1 = y * cos(tilt) - z0 * sin(tilt)
            val z1 = y * sin(tilt) + z0 * cos(tilt)
            val x = x0 * cos(turn * 0.18) - z1 * sin(turn * 0.18)
            val z = x0 * sin(turn * 0.18) + z1 * cos(turn * 0.18)
            val wave = if (isListening || isSpeaking) {
                sin(angle * 3.0 + turn * 1.8) * 0.055
            } else sin(angle * 2.0 + turn) * 0.018
            val perspective = 1.0 / (1.0 - z * 0.16)
            points += OrbPoint(
                Offset(cx + (x * (1.0 + wave) * perspective * surfaceR).toFloat(), cy + (y1 * (1.0 + wave) * perspective * surfaceR).toFloat()),
                z.toFloat(),
            )
        }

        // Sparse triangulated filaments recall the neural and metallic WebGL references.
        for (i in points.indices) {
            val p = points[i]
            val neighborA = i + 1
            val neighborB = i + 8
            if (neighborA < points.size && (i % 2 == 0)) {
                val q = points[neighborA]
                val depth = ((p.depth + q.depth + 2f) / 4f).coerceIn(0.05f, 1f)
                drawLine(secondary.copy(alpha = 0.08f + depth * 0.18f), p.position, q.position, strokeWidth = 0.65f)
            }
            if (neighborB < points.size && (i % 3 == 0)) {
                val q = points[neighborB]
                val depth = ((p.depth + q.depth + 2f) / 4f).coerceIn(0.05f, 1f)
                val meshColor = if (mode == PersonalityMode.ULTRON && i % 2 == 0) primary else secondary
                drawLine(meshColor.copy(alpha = 0.06f + depth * 0.16f), p.position, q.position, strokeWidth = 0.55f)
            }
        }
        points.forEachIndexed { i, p ->
            val depth = ((p.depth + 1f) / 2f).coerceIn(0f, 1f)
            val listeningBoost = if (isListening || isSpeaking) 0.9f else 0f
            val dotColor = if (i % 5 == 0) Color.White else if (i % 3 == 0) secondary else primary
            val radius = (0.75f + depth * 1.15f + listeningBoost * (i % 4) / 4f).coerceAtMost(2.5f)
            drawCircle(dotColor.copy(alpha = 0.24f + depth * 0.66f), radius = radius, center = p.position)
        }

        // Soft specular glint gives the shell a glass/metal finish without a costly bitmap shader.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.32f), primary.copy(alpha = 0.08f), Color.Transparent),
                center = Offset(cx - surfaceR * 0.35f, cy - surfaceR * 0.42f),
                radius = surfaceR * 0.62f,
            ),
            radius = surfaceR * 0.62f,
            center = Offset(cx - surfaceR * 0.18f, cy - surfaceR * 0.25f),
        )
    }
}

private data class OrbPoint(val position: Offset, val depth: Float)
