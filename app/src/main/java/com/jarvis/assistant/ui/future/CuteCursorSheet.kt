package com.jarvis.assistant.ui.future

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.cursor.CursorConfig
import com.jarvis.assistant.cursor.CursorStore
import com.jarvis.assistant.cursor.CursorStyle
import com.jarvis.assistant.ui.CursorStudioActivity
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CuteCursorSheet(
    isHi: Boolean,
    onDismiss: () -> Unit,
) {
    val g = GlassTheme.colors
    val context = LocalContext.current
    val store = remember { CursorStore(context) }
    var config by remember { mutableStateOf(store.load()) }
    var previewCount by remember { mutableIntStateOf(2) }
    var filterCuteOnly by remember { mutableStateOf(true) }

    fun updateConfig(next: CursorConfig) {
        val clean = next.normalized()
        config = clean
        store.save(clean)
    }

    val styles = remember(filterCuteOnly) {
        if (filterCuteOnly) CursorStyle.CUTE_STYLES else CursorStyle.entries
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = g.glassSheet,
        contentColor = g.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (isHi) "क्यूट कर्सर व मल्टी-कर्सर" else "Cute Cursors & Multi-Cursor",
                    style = MaterialTheme.typography.headlineMedium,
                    color = g.textPrimary,
                )
                Text(
                    text = if (isHi) {
                        "काम के हिसाब से 1 → 2 → 3 कर्सर अपने आप बढ़ेंगे।"
                    } else {
                        "Automatically scales 1 → 2 → 3 companion cursors with workload."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = g.textMuted,
                )
            }

            // Live Interactive Multi-Cursor Playground
            GlassSurface(shape = RoundedCornerShape(20.dp), shadowElevation = 2.dp) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LiveCursorPlayground(
                        style = config.style,
                        count = previewCount,
                        scale = config.sizeScale,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(130.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(g.accentSoft),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        listOf(1, 3, 12, 100, 1000).forEach { n ->
                            val selected = previewCount == n
                            Surface(
                                shape = CircleShape,
                                color = if (selected) g.accent else g.chipUnselectedFill,
                                border = BorderStroke(0.7.dp, if (selected) g.accent else g.glassHairline),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clickable { previewCount = n }
                                    .testTag("cursor_preview_${n}"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = if (n == 1) "1" else "${n}×",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) g.onAccent else g.textPrimary,
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = if (isHi) {
                            "स्वॉर्म क्षमता: 1 से 1000 भाग (काम के अनुसार ऑटो-बंटवारा · स्मूद 60fps के लिए स्क्रीन पर एक साथ अधिकतम 64 कर्सर दिखते हैं)"
                        } else {
                            "Dynamic Swarm: splits 1 → 1000 tasks automatically (up to 64 live sprites drawn smoothly at 60fps)"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textDim,
                    )
                    OutlinedButton(
                        onClick = {
                            val svc = JarvisAccessibilityService.instance
                            if (svc != null) {
                                svc.cursorOverlay.demoMultiCursors(previewCount)
                                Toast.makeText(
                                    context,
                                    if (isHi) "स्क्रीन पर $previewCount कर्सर लाइव!" else "Testing $previewCount cursor(s) on screen",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            } else {
                                Toast.makeText(
                                    context,
                                    if (isHi) "लाइव टेस्ट के लिए Accessibility चालू करें" else "Enable Accessibility for live overlay test",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                        border = BorderStroke(0.8.dp, g.glassHairline),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("cursor_test_overlay_btn"),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isHi) "स्क्रीन पर $previewCount कर्सर टेस्ट करें" else "Test $previewCount on Screen")
                    }
                }
            }

            // Auto 1 -> 2 -> 3 Workload Scaling Switch
            GlassSurface(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (isHi) "ऑटो 1 → 2 → 3 स्केलिंग" else "Auto 1 → 2 → 3 Scaling",
                                style = MaterialTheme.typography.bodyMedium,
                                color = g.textPrimary,
                            )
                            Text(
                                text = if (isHi) "ज़्यादा काम होने पर 2 और भारी काम पर 3 कर्सर" else "Spawns 2 on busy tasks, 3 on heavy load",
                                style = MaterialTheme.typography.labelSmall,
                                color = g.textMuted,
                            )
                        }
                        Switch(
                            checked = config.autoScaleCursors,
                            onCheckedChange = {
                                updateConfig(config.copy(autoScaleCursors = it, visualCursorCount = if (it) maxOf(config.visualCursorCount, 3) else config.visualCursorCount))
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = g.onAccent, checkedTrackColor = g.accent),
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (isHi) "कर्सर साउंड इफेक्ट" else "Cursor Sound Effects",
                            style = MaterialTheme.typography.bodyMedium,
                            color = g.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = config.soundsEnabled,
                            onCheckedChange = { updateConfig(config.copy(soundsEnabled = it)) },
                            colors = SwitchDefaults.colors(checkedThumbColor = g.onAccent, checkedTrackColor = g.accent),
                        )
                    }
                    Column {
                        Text(
                            text = "${if (isHi) "कर्सर साइज" else "Size"}: ${"%.2f".format(config.sizeScale)}x",
                            style = MaterialTheme.typography.labelSmall,
                            color = g.textMuted,
                        )
                        Slider(
                            value = config.sizeScale,
                            onValueChange = { updateConfig(config.copy(sizeScale = it)) },
                            valueRange = 0.65f..1.65f,
                            colors = SliderDefaults.colors(
                                thumbColor = g.accent,
                                activeTrackColor = g.accent,
                                inactiveTrackColor = g.glassHairline,
                            ),
                        )
                    }
                }
            }

            // Style Filter Chips
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = filterCuteOnly,
                    onClick = { filterCuteOnly = true },
                    label = { Text(if (isHi) "क्यूट डिज़ाइन (${CursorStyle.CUTE_STYLES.size})" else "Cute (${CursorStyle.CUTE_STYLES.size})") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = g.chipSelectedFill,
                        selectedLabelColor = g.textPrimary,
                        containerColor = g.chipUnselectedFill,
                        labelColor = g.textMuted,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                FilterChip(
                    selected = !filterCuteOnly,
                    onClick = { filterCuteOnly = false },
                    label = { Text(if (isHi) "सभी डिज़ाइन (${CursorStyle.entries.size})" else "All (${CursorStyle.entries.size})") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = g.chipSelectedFill,
                        selectedLabelColor = g.textPrimary,
                        containerColor = g.chipUnselectedFill,
                        labelColor = g.textMuted,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }

            // Cursor Design Grid
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                maxItemsInEachRow = 3,
            ) {
                styles.forEach { style ->
                    val selected = config.style == style
                    GlassSurface(
                        shape = RoundedCornerShape(16.dp),
                        elevated = selected,
                        borderStroke = if (selected) BorderStroke(1.2.dp, g.accent) else null,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 90.dp)
                            .clickable { updateConfig(config.copy(style = style)) }
                            .testTag("cursor_style_${style.id}"),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Canvas(modifier = Modifier.size(34.dp)) {
                                drawCuteCursorGlyph(
                                    style = style,
                                    origin = Offset(size.width * 0.16f, size.height * 0.16f),
                                    cursorSize = size.minDimension * 0.72f,
                                    ink = g.textPrimary,
                                    bgInk = g.bgMid,
                                )
                            }
                            Text(
                                text = style.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) g.textPrimary else g.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    onDismiss()
                    context.startActivity(Intent(context, CursorStudioActivity::class.java))
                },
                colors = ButtonDefaults.buttonColors(containerColor = g.accent, contentColor = g.onAccent),
                contentPadding = PaddingValues(vertical = 12.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(if (isHi) "पूरा कर्सर स्टूडियो खोलें" else "Open Full Cursor Studio")
                Spacer(Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun LiveCursorPlayground(
    style: CursorStyle,
    count: Int,
    scale: Float,
    modifier: Modifier = Modifier,
) {
    val g = GlassTheme.colors
    val infinite = rememberInfiniteTransition(label = "cursor_play")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cSize = (26.dp.toPx() * scale.coerceIn(0.75f, 1.35f))

        // Subtle grid dots
        val step = 28.dp.toPx()
        var gx = step
        while (gx < w) {
            var gy = step
            while (gy < h) {
                drawCircle(g.textDim.copy(alpha = 0.25f), radius = 1.5f, center = Offset(gx, gy))
                gy += step
            }
            gx += step
        }

        // Draw dynamic 1 → 1000 swarm (rendered smoothly up to 64 live sprites in a golden-angle spiral)
        val drawCount = count.coerceIn(1, 64)
        val sizeFactor = when {
            drawCount <= 3 -> 1.0f
            drawCount <= 12 -> 0.72f
            drawCount <= 32 -> 0.50f
            else -> 0.36f
        }
        val effectiveSize = cSize * sizeFactor
        val goldenAngle = 2.3999632f
        for (i in 0 until drawCount) {
            val cx: Float
            val cy: Float
            if (drawCount <= 3) {
                val t = phase + i * 2.1f
                cx = w * (0.24f + 0.26f * i) + cos(t) * (w * 0.11f)
                cy = h * 0.45f + sin(t * 1.4f + i) * (h * 0.20f)
            } else {
                val frac = (i + 0.5f) / drawCount.toFloat()
                val rad = kotlin.math.sqrt(frac) * minOf(w, h) * 0.44f
                val theta = i * goldenAngle + phase * 0.55f
                cx = w * 0.5f + cos(theta) * rad
                cy = h * 0.5f + sin(theta) * rad * 0.85f
            }
            val alpha = (0.95f - (i.toFloat() / drawCount.toFloat()) * 0.45f).coerceIn(0.45f, 1f)
            drawCuteCursorGlyph(
                style = style,
                origin = Offset(cx, cy),
                cursorSize = effectiveSize,
                ink = g.textPrimary.copy(alpha = alpha),
                bgInk = g.bgMid,
            )
        }
    }
}

private fun DrawScope.drawCuteCursorGlyph(
    style: CursorStyle,
    origin: Offset,
    cursorSize: Float,
    ink: Color,
    bgInk: Color,
) {
    val x = origin.x
    val y = origin.y
    val s = cursorSize
    when (style) {
        CursorStyle.SPARKLE_CAT -> {
            val cx = x + s * 0.44f
            val cy = y + s * 0.48f
            val r = s * 0.36f
            val earL = Path().apply {
                moveTo(cx - r * 0.85f, cy - r * 0.15f)
                lineTo(cx - r * 0.65f, cy - r * 1.15f)
                lineTo(cx - r * 0.12f, cy - r * 0.70f)
                close()
            }
            val earR = Path().apply {
                moveTo(cx + r * 0.85f, cy - r * 0.15f)
                lineTo(cx + r * 0.65f, cy - r * 1.15f)
                lineTo(cx + r * 0.12f, cy - r * 0.70f)
                close()
            }
            drawPath(earL, ink)
            drawPath(earR, ink)
            drawCircle(ink, radius = r, center = Offset(cx, cy))
            drawCircle(bgInk, radius = r * 0.14f, center = Offset(cx - r * 0.34f, cy - r * 0.05f))
            drawCircle(bgInk, radius = r * 0.14f, center = Offset(cx + r * 0.34f, cy - r * 0.05f))
            drawCircle(bgInk, radius = r * 0.09f, center = Offset(cx, cy + r * 0.18f))
            drawCircle(ink, radius = s * 0.09f, center = Offset(x, y))
        }
        CursorStyle.MINI_ROBOT -> {
            val cx = x + s * 0.46f
            val cy = y + s * 0.52f
            val hw = s * 0.40f
            val hh = s * 0.31f
            drawLine(ink, Offset(cx, cy - hh), Offset(cx, cy - hh - s * 0.22f), strokeWidth = s * 0.07f)
            drawCircle(ink, radius = s * 0.09f, center = Offset(cx, cy - hh - s * 0.26f))
            drawRoundRect(ink, Offset(cx - hw, cy - hh), Size(hw * 2, hh * 2), CornerRadius(s * 0.16f))
            drawRoundRect(bgInk, Offset(cx - hw * 0.72f, cy - hh * 0.55f), Size(hw * 1.44f, hh * 1.1f), CornerRadius(s * 0.1f))
            drawCircle(ink, radius = s * 0.075f, center = Offset(cx - hw * 0.3f, cy))
            drawCircle(ink, radius = s * 0.075f, center = Offset(cx + hw * 0.3f, cy))
        }
        CursorStyle.PAPER_PLANE -> {
            val p = Path().apply {
                moveTo(x, y)
                lineTo(x + s * 0.96f, y + s * 0.36f)
                lineTo(x + s * 0.48f, y + s * 0.54f)
                lineTo(x + s * 0.34f, y + s * 0.96f)
                close()
            }
            drawPath(p, ink)
            drawLine(bgInk, Offset(x, y), Offset(x + s * 0.48f, y + s * 0.54f), strokeWidth = s * 0.06f)
        }
        CursorStyle.STAR_WAND -> {
            drawLine(ink.copy(alpha = 0.7f), Offset(x + s * 0.22f, y + s * 0.22f), Offset(x + s * 0.88f, y + s * 0.88f), strokeWidth = s * 0.09f)
            val r = s * 0.36f
            val inner = r * 0.30f
            val star = Path().apply {
                moveTo(x, y - r)
                lineTo(x + inner, y - inner)
                lineTo(x + r, y)
                lineTo(x + inner, y + inner)
                lineTo(x, y + r)
                lineTo(x - inner, y + inner)
                lineTo(x - r, y)
                lineTo(x - inner, y - inner)
                close()
            }
            drawPath(star, ink)
        }
        CursorStyle.HEART_ARROW -> {
            val cx = x + s * 0.36f
            val cy = y + s * 0.40f
            val r = s * 0.35f
            val p = Path().apply {
                moveTo(x, y)
                cubicTo(cx - r * 1.15f, cy - r * 0.75f, cx - r * 1.1f, cy + r * 0.55f, cx, cy + r * 1.05f)
                cubicTo(cx + r * 1.1f, cy + r * 0.55f, cx + r * 1.15f, cy - r * 0.75f, x, y)
                close()
            }
            drawPath(p, ink)
        }
        CursorStyle.PIXEL_GHOST -> {
            val cx = x + s * 0.44f
            val top = y + s * 0.08f
            val w = s * 0.36f
            val h = s * 0.78f
            val p = Path().apply {
                moveTo(cx - w, top + h * 0.46f)
                cubicTo(cx - w, top, cx + w, top, cx + w, top + h * 0.46f)
                lineTo(cx + w, top + h)
                lineTo(cx + w * 0.45f, top + h * 0.80f)
                lineTo(cx, top + h)
                lineTo(cx - w * 0.45f, top + h * 0.80f)
                lineTo(cx - w, top + h)
                close()
            }
            drawPath(p, ink)
            drawCircle(bgInk, radius = w * 0.16f, center = Offset(cx - w * 0.35f, top + h * 0.42f))
            drawCircle(bgInk, radius = w * 0.16f, center = Offset(cx + w * 0.35f, top + h * 0.42f))
        }
        CursorStyle.GLASS_DROP -> {
            val r = s * 0.38f
            val cx = x + s * 0.34f
            val cy = y + s * 0.48f
            val p = Path().apply {
                moveTo(x, y)
                cubicTo(cx - r * 1.1f, cy - r * 0.1f, cx - r * 0.9f, cy + r * 1.15f, cx, cy + r * 1.15f)
                cubicTo(cx + r * 0.95f, cy + r * 1.15f, cx + r * 1.15f, cy - r * 0.05f, x, y)
                close()
            }
            drawPath(p, ink.copy(alpha = 0.65f))
            drawPath(p, ink, style = Stroke(width = s * 0.06f))
            drawCircle(Color.White.copy(alpha = 0.85f), radius = r * 0.16f, center = Offset(cx - r * 0.25f, cy + r * 0.20f))
        }
        CursorStyle.CLOUD_PUFF -> {
            val cx = x + s * 0.44f
            val cy = y + s * 0.50f
            val r = s * 0.25f
            drawCircle(ink, radius = r * 0.82f, center = Offset(cx - r * 0.85f, cy + r * 0.18f))
            drawCircle(ink, radius = r * 0.82f, center = Offset(cx + r * 0.85f, cy + r * 0.18f))
            drawCircle(ink, radius = r * 1.05f, center = Offset(cx, cy - r * 0.35f))
            drawRoundRect(ink, Offset(cx - r * 1.45f, cy), Size(r * 2.9f, r * 1.0f), CornerRadius(r * 0.5f))
            drawCircle(bgInk, radius = r * 0.17f, center = Offset(cx - r * 0.38f, cy + r * 0.12f))
            drawCircle(bgInk, radius = r * 0.17f, center = Offset(cx + r * 0.38f, cy + r * 0.12f))
        }
        CursorStyle.BUNNY_PAW -> {
            val cx = x + s * 0.44f
            val cy = y + s * 0.54f
            val r = s * 0.23f
            drawCircle(ink, radius = r * 1.02f, center = Offset(cx, cy))
            drawCircle(ink, radius = r * 0.48f, center = Offset(cx - r * 1.1f, cy - r * 0.9f))
            drawCircle(ink, radius = r * 0.48f, center = Offset(cx - r * 0.35f, cy - r * 1.45f))
            drawCircle(ink, radius = r * 0.48f, center = Offset(cx + r * 0.45f, cy - r * 1.42f))
            drawCircle(ink, radius = r * 0.45f, center = Offset(cx + r * 1.12f, cy - r * 0.82f))
        }
        CursorStyle.DIAMOND_ORB -> {
            val cx = x + s * 0.42f
            val cy = y + s * 0.46f
            val rx = s * 0.36f
            val ry = s * 0.44f
            val p = Path().apply {
                moveTo(cx, cy - ry)
                lineTo(cx + rx, cy)
                lineTo(cx, cy + ry)
                lineTo(cx - rx, cy)
                close()
            }
            drawPath(p, ink.copy(alpha = 0.72f))
            drawPath(p, ink, style = Stroke(width = s * 0.06f))
            drawLine(ink, Offset(cx - rx, cy), Offset(cx + rx, cy), strokeWidth = s * 0.05f)
            drawLine(ink, Offset(cx, cy - ry), Offset(cx, cy + ry), strokeWidth = s * 0.05f)
        }
        else -> {
            val arrow = Path().apply {
                moveTo(x, y)
                lineTo(x + s * 0.20f, y + s * 0.94f)
                lineTo(x + s * 0.42f, y + s * 0.66f)
                lineTo(x + s * 0.86f, y + s * 0.60f)
                close()
            }
            if (style == CursorStyle.CIRCULAR || style == CursorStyle.HOLOGRAPHIC) {
                drawCircle(ink, radius = s * 0.40f, center = Offset(x + s * 0.42f, y + s * 0.42f), style = Stroke(width = s * 0.09f))
                drawCircle(ink, radius = s * 0.14f, center = Offset(x + s * 0.42f, y + s * 0.42f))
            } else if (style == CursorStyle.MINIMAL) {
                drawCircle(ink, radius = s * 0.26f, center = Offset(x + s * 0.42f, y + s * 0.42f))
            } else {
                drawPath(arrow, ink)
                drawPath(arrow, bgInk.copy(alpha = 0.5f), style = Stroke(width = s * 0.05f))
            }
        }
    }
}
