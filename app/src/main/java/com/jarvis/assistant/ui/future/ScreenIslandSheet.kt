package com.jarvis.assistant.ui.future

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.cursor.CursorStore
import com.jarvis.assistant.hud.HudOverlayService

/**
 * SkyDrive-style Camera-Cutout Dynamic Island & Screen Control hub.
 * Gives honest permission toggles (Accessibility & Overlay), standby Island docking,
 * quick screen reading, scrolling, and keyboard typing test.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenIslandSheet(
    isHi: Boolean,
    onOpenCursors: () -> Unit,
    onDismiss: () -> Unit,
) {
    val g = GlassTheme.colors
    val context = LocalContext.current
    val svc = JarvisAccessibilityService.instance
    val a11yReady = svc != null
    val overlayReady = HudOverlayService.canDraw(context)
    var islandVisible by remember { mutableStateOf(svc?.island?.isShowing == true) }
    var textToType by remember { mutableStateOf("") }
    var lastScreenInfo by remember { mutableStateOf("") }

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
                    text = if (isHi) "आइलैंड व स्क्रीन कंट्रोल" else "Dynamic Island & Screen Control",
                    style = MaterialTheme.typography.headlineMedium,
                    color = g.textPrimary,
                )
                Text(
                    text = if (isHi) {
                        "कैमरा के पास स्मार्ट पिल, स्क्रीन पढ़ना, टच और कीबोर्ड टाइपिंग।"
                    } else {
                        "Camera-cutout Dynamic Island with screen read, touch & keyboard typing."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = g.textMuted,
                )
            }

            // Live Service Status Card
            GlassSurface(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatusLine(
                        label = if (isHi) "स्क्रीन टच व रीडिंग (Accessibility)" else "Accessibility (Touch / Read / Type)",
                        ready = a11yReady,
                        readyText = if (isHi) "चालू" else "Active",
                        offText = if (isHi) "बंद" else "Off",
                    )
                    StatusLine(
                        label = if (isHi) "फ्लोटिंग ओवरले (HUD Overlay)" else "Display Over Other Apps",
                        ready = overlayReady,
                        readyText = if (isHi) "अनुमति है" else "Granted",
                        offText = if (isHi) "अनुमति बाकी" else "Required",
                    )
                    StatusLine(
                        label = if (isHi) "कैमरा डायनामिक आइलैंड" else "Camera-Cutout Dynamic Island",
                        ready = islandVisible,
                        readyText = if (isHi) "स्क्रीन पर है" else "Pinned",
                        offText = if (isHi) "छुपा हुआ" else "Hidden",
                    )
                }
            }

            // Permission Action Buttons
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                    border = BorderStroke(0.8.dp, g.glassHairline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("open_a11y_settings_btn"),
                ) {
                    Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(if (isHi) "Accessibility" else "Accessibility")
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}"),
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                    border = BorderStroke(0.8.dp, g.glassHairline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("open_overlay_settings_btn"),
                ) {
                    Icon(Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(if (isHi) "ओवरले" else "Overlay")
                }
            }

            // Toggle Camera-Cutout Dynamic Island
            Button(
                onClick = {
                    val activeSvc = JarvisAccessibilityService.instance
                    if (activeSvc == null) {
                        Toast.makeText(
                            context,
                            if (isHi) "आइलैंड के लिए पहले Accessibility चालू करें" else "Enable Accessibility first to dock the Dynamic Island",
                            Toast.LENGTH_LONG,
                        ).show()
                        return@Button
                    }
                    if (activeSvc.island.isShowing) {
                        activeSvc.island.hide()
                        islandVisible = false
                    } else {
                        val cursorCount = if (CursorStore(context).load().autoScaleCursors) {
                            activeSvc.cursorOverlay.manager.multi.activeCount().coerceAtLeast(1)
                        } else 1
                        activeSvc.island.showStandby(cursorCount)
                        islandVisible = true
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = g.accent, contentColor = g.onAccent),
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("toggle_dynamic_island_btn"),
            ) {
                Icon(
                    if (islandVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    if (islandVisible) (if (isHi) "डायनामिक आइलैंड छुपाएँ" else "Hide Dynamic Island")
                    else (if (isHi) "कैमरा के पास आइलैंड दिखाएँ" else "Dock Camera-Cutout Island"),
                )
            }

            // Screen Actions & Keyboard Typing
            GlassSurface(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isHi) "त्वरित स्क्रीन कंट्रोल" else "Quick Screen Actions",
                        style = MaterialTheme.typography.titleMedium,
                        color = g.textPrimary,
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val s = JarvisAccessibilityService.instance
                                if (s == null) {
                                    lastScreenInfo = if (isHi) "Accessibility बंद है" else "Accessibility is off."
                                } else {
                                    runCatching {
                                        val snap = s.readScreen(40)
                                        val preview = snap.elements.values
                                            .mapNotNull { (it.text ?: it.contentDescription)?.toString()?.trim()?.takeIf(String::isNotEmpty) }
                                            .distinct()
                                            .take(6)
                                            .joinToString(" · ")
                                        lastScreenInfo = "${snap.elements.size} items: $preview"
                                    }.onFailure { lastScreenInfo = it.message ?: "Read failed" }
                                }
                            },
                            border = BorderStroke(0.7.dp, g.glassHairline),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Text(if (isHi) "स्क्रीन पढ़ो" else "Read")
                        }
                        OutlinedButton(
                            onClick = {
                                val msg = JarvisAccessibilityService.instance?.scroll(null, "up")
                                    ?: (if (isHi) "Accessibility बंद है" else "Enable Accessibility")
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            },
                            border = BorderStroke(0.7.dp, g.glassHairline),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Scroll up", modifier = Modifier.size(16.dp))
                        }
                        OutlinedButton(
                            onClick = {
                                val msg = JarvisAccessibilityService.instance?.scroll(null, "down")
                                    ?: (if (isHi) "Accessibility बंद है" else "Enable Accessibility")
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            },
                            border = BorderStroke(0.7.dp, g.glassHairline),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Scroll down", modifier = Modifier.size(16.dp))
                        }
                    }

                    if (lastScreenInfo.isNotBlank()) {
                        Text(lastScreenInfo, style = MaterialTheme.typography.bodySmall, color = g.textMuted)
                    }

                    OutlinedTextField(
                        value = textToType,
                        onValueChange = { textToType = it },
                        placeholder = { Text(if (isHi) "सक्रिय बॉक्स में टाइप करने वाला टेक्स्ट…" else "Text to type into active field…", color = g.textDim) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = g.accent.copy(alpha = 0.6f),
                            unfocusedBorderColor = g.glassHairline,
                            focusedTextColor = g.textPrimary,
                            unfocusedTextColor = g.textPrimary,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val s = JarvisAccessibilityService.instance
                                val res = if (s == null) {
                                    if (isHi) "Accessibility चालू करें" else "Enable Accessibility"
                                } else if (textToType.isBlank()) {
                                    if (isHi) "पहले कुछ लिखें" else "Enter text first"
                                } else {
                                    runCatching { s.typeText(null, textToType, false, false) }
                                        .getOrElse { it.message ?: "Type failed" }
                                }
                                Toast.makeText(context, res, Toast.LENGTH_SHORT).show()
                            },
                            border = BorderStroke(0.7.dp, g.glassHairline),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Rounded.Keyboard, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(if (isHi) "टाइप करें" else "Type Now")
                        }
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onOpenCursors()
                            },
                            border = BorderStroke(0.7.dp, g.glassHairline),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Text(if (isHi) "क्यूट कर्सर" else "Cursors")
                        }
                    }
                }
            }

            Text(
                text = if (isHi) {
                    "सुरक्षा गाइड: Send, Call, Pay या Delete जैसे संवेदनशील बटन जर्विस आपकी अनुमति के बिना नहीं दबाता।"
                } else {
                    "Safety Guard: Jarvis never taps Send, Call, Pay, or Delete without your explicit confirmation."
                },
                style = MaterialTheme.typography.labelSmall,
                color = g.textDim,
            )
        }
    }
}

@Composable
private fun StatusLine(
    label: String,
    ready: Boolean,
    readyText: String,
    offText: String,
) {
    val g = GlassTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = g.textPrimary, modifier = Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (ready) g.statusConnected else g.statusWarning),
            )
            Text(
                text = if (ready) readyText else offText,
                style = MaterialTheme.typography.labelSmall,
                color = g.textMuted,
            )
        }
    }
}
