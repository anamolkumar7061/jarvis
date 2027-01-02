package com.jarvis.assistant.ui.future

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.jarvis.assistant.Settings
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.hud.HudOverlayService
import com.jarvis.assistant.persona.LanguagePreference
import com.jarvis.assistant.service.JarvisService
import com.jarvis.assistant.voice.WakeTriggerStore
import java.util.Locale

private data class TerminalLine(val text: String, val isCmd: Boolean = false)

/**
 * Real Monochrome Device Terminal & Self-Control CLI.
 * Every command mutates real Jarvis settings, Wake triggers, Custom Orbs/Models,
 * Accessibility Island/Cursors, or foreground service state.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JarvisTerminalSheet(
    state: FutureUiState,
    onSetTheme: (ThemeMode) -> Unit,
    onSetLang: (LanguagePreference) -> Unit,
    onSetOffline: (Boolean) -> Unit,
    onSetAutoSpeak: (Boolean) -> Unit,
    onSelectPersona: (AiPersona) -> Unit,
    onApplyCustomOrb: (CustomOrbDesign?) -> Unit,
    onApplyCustomModel: (CustomAiModel?) -> Unit,
    onSpeakText: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val g = GlassTheme.colors
    val context = LocalContext.current
    val settings = remember { Settings(context) }

    val lines = remember {
        mutableStateListOf(
            TerminalLine("JARVIS DEVICE TERMINAL · LIVE CONTROL"),
            TerminalLine("Type 'help' for all real commands."),
        )
    }
    var command by remember { mutableStateOf("") }

    fun exec(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        lines += TerminalLine("> $trimmed", isCmd = true)
        command = ""
        val lower = trimmed.lowercase(Locale.ROOT)
        val tokens = lower.split(Regex("\\s+"))
        val out = when {
            lower == "clear" -> {
                lines.clear()
                return
            }
            lower == "help" -> listOf(
                "status | perms | wake | models | orbs",
                "wake clap on|off | wake double on|off",
                "wake whistle on|off | wake shake on|off",
                "service start|stop",
                "theme auto|dark|light | lang hi|en|hinglish",
                "offline on|off | autospeak on|off",
                "island show|hide | cursor 1|2|3 | read screen",
                "persona <vision|ultron|friday|dune|venom|spider|maya|...>",
                "orb create <name> <dive|lattice|solid|hopf|liquid>",
                "model create <name> | <system prompt>",
                "speak <text> | clear",
            ).joinToString("\n")
            lower == "status" -> buildString {
                val wake = WakeTriggerStore.load(context)
                append("service: ${if (JarvisService.running) "RUNNING (24x7)" else "STOPPED"}\n")
                append("a11y: ${if (JarvisAccessibilityService.instance != null) "CONNECTED" else "OFF"}\n")
                append("overlay: ${if (HudOverlayService.canDraw(context)) "GRANTED" else "OFF"}\n")
                append("persona: ${state.persona.displayName} | engine: ${state.engine.id}\n")
                append("theme: ${state.themeMode.id} | lang: ${state.language.id} | offline: ${state.offlineOnly}\n")
                append("wake: clap=${wake.clapEnabled} whistle=${wake.whistleEnabled} shake=${wake.shakeEnabled}")
            }
            lower == "perms" -> {
                val mic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                val notif = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                val bat = context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true
                "MIC=$mic  NOTIF=$notif  BATTERY_24x7=$bat  OVERLAY=${HudOverlayService.canDraw(context)}  A11Y=${JarvisAccessibilityService.instance != null}"
            }
            lower == "wake" -> {
                val w = WakeTriggerStore.load(context)
                "clap=${w.clapEnabled} (double=${w.doubleClapOnly}), whistle=${w.whistleEnabled}, shake=${w.shakeEnabled}, phrase=\"${settings.customWakePhrase}\""
            }
            tokens.size >= 3 && tokens[0] == "wake" -> {
                val w = WakeTriggerStore.load(context)
                val enable = tokens[2] == "on" || tokens[2] == "true" || tokens[2] == "1"
                val next = when (tokens[1]) {
                    "clap" -> w.copy(clapEnabled = enable)
                    "double" -> w.copy(doubleClapOnly = enable)
                    "whistle" -> w.copy(whistleEnabled = enable)
                    "shake" -> w.copy(shakeEnabled = enable)
                    else -> null
                }
                if (next == null) "Unknown wake trigger '${tokens[1]}'. Use clap|double|whistle|shake."
                else {
                    WakeTriggerStore.save(context, next)
                    if (JarvisService.running) {
                        runCatching {
                            context.startService(
                                Intent(context, JarvisService::class.java).setAction(JarvisService.ACTION_WAKE_SETTINGS)
                            )
                        }
                    }
                    "Updated wake.${tokens[1]} = $enable"
                }
            }
            lower == "service start" -> {
                settings.switchedOn = true
                runCatching { JarvisService.startIfSwitchedOn(context) }
                    .fold({ "Started 24x7 Jarvis foreground service." }, { "Start failed: ${it.message}" })
            }
            lower == "service stop" -> {
                settings.switchedOn = false
                runCatching {
                    context.startService(Intent(context, JarvisService::class.java).setAction(JarvisService.ACTION_SHUTDOWN))
                }
                "Stopped background service."
            }
            lower.startsWith("theme ") -> when (tokens.getOrNull(1)) {
                "dark" -> { onSetTheme(ThemeMode.DARK); "Theme -> DARK" }
                "light" -> { onSetTheme(ThemeMode.LIGHT); "Theme -> LIGHT" }
                "auto" -> { onSetTheme(ThemeMode.AUTO); "Theme -> AUTO" }
                else -> "Use: theme auto|dark|light"
            }
            lower.startsWith("lang ") -> when (tokens.getOrNull(1)) {
                "hi", "hindi" -> { onSetLang(LanguagePreference.HINDI); "Language -> HINDI" }
                "en", "english" -> { onSetLang(LanguagePreference.ENGLISH); "Language -> ENGLISH" }
                "hinglish" -> { onSetLang(LanguagePreference.HINGLISH); "Language -> HINGLISH" }
                else -> "Use: lang hi|en|hinglish"
            }
            lower == "offline on" -> { onSetOffline(true); "Offline mode -> ON" }
            lower == "offline off" -> { onSetOffline(false); "Offline mode -> OFF" }
            lower == "autospeak on" -> { onSetAutoSpeak(true); "Auto-speak -> ON" }
            lower == "autospeak off" -> { onSetAutoSpeak(false); "Auto-speak -> OFF" }
            lower == "island show" -> {
                val svc = JarvisAccessibilityService.instance
                if (svc == null) "Accessibility service not enabled."
                else {
                    svc.island.showStandby(svc.cursorOverlay.manager.multi.activeCount().coerceAtLeast(1))
                    "Dynamic Island docked."
                }
            }
            lower == "island hide" -> {
                JarvisAccessibilityService.instance?.island?.hide()
                "Dynamic Island hidden."
            }
            lower.startsWith("cursor ") -> {
                val svc = JarvisAccessibilityService.instance
                val count = tokens.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 1000) ?: 12
                if (svc == null) "Accessibility service not enabled."
                else {
                    svc.cursorOverlay.demoMultiCursors(count)
                    svc.island.updateCursorBadge(count)
                    "Spawned $count-cursor swarm (dynamic up to 1000; 64 live sprites @ 60fps)."
                }
            }
            lower == "read screen" -> {
                val svc = JarvisAccessibilityService.instance
                if (svc == null) "Accessibility service not enabled."
                else {
                    val snap = runCatching { svc.readScreen(40) }.getOrNull()
                    if (snap == null) "Could not read screen."
                    else snap.elements.values.mapNotNull { (it.text ?: it.contentDescription)?.toString()?.trim()?.takeIf(String::isNotEmpty) }
                        .distinct().take(12).joinToString(" | ").ifBlank { "No text elements found." }
                }
            }
            lower == "models" -> {
                val builtIn = AiPersona.entries.joinToString(", ") { it.displayName }
                val custom = CustomStudioStore.loadModels(context).joinToString(", ") { it.name }.ifBlank { "none" }
                "Built-in (${AiPersona.entries.size}): $builtIn\nCustom: $custom"
            }
            lower.startsWith("persona ") -> {
                val id = tokens.getOrNull(1).orEmpty()
                val match = AiPersona.entries.firstOrNull { it.id == id || it.displayName.equals(id, true) }
                if (match == null) "Persona '$id' not found. Try: models"
                else {
                    onSelectPersona(match)
                    "Active persona -> ${match.displayName}"
                }
            }
            lower == "orbs" -> {
                val custom = CustomStudioStore.loadOrbs(context)
                if (custom.isEmpty()) "No custom orbs yet. Try: orb create Nova hopf"
                else custom.joinToString("\n") { "- ${it.name} (${it.engine.id}, ${"%.1f".format(it.speedMultiplier)}x)" }
            }
            lower.startsWith("orb create ") -> {
                val args = trimmed.substringAfter("orb create ").trim().split(Regex("\\s+"))
                val name = args.firstOrNull().orEmpty().ifBlank { "Orb" }
                val eng = OrbEngine.fromId(args.getOrNull(1)?.lowercase(Locale.ROOT))
                val orb = CustomOrbDesign(name = name, baseEngineId = eng.id, speedMultiplier = 1.25f)
                CustomStudioStore.saveOrb(context, orb)
                CustomStudioStore.setActiveOrbId(context, orb.id)
                onApplyCustomOrb(orb)
                "Created & activated custom orb '$name' (${eng.label})."
            }
            lower.startsWith("model create ") -> {
                val payload = trimmed.substringAfter("model create ").trim()
                val parts = payload.split("|")
                val name = parts.firstOrNull()?.trim().orEmpty()
                val prompt = parts.getOrNull(1)?.trim().orEmpty().ifBlank { "You are $name, a helpful personal AI." }
                if (name.isBlank()) "Use: model create <name> | <system prompt>"
                else {
                    val m = CustomAiModel(name = name, tagline = "Created via Terminal", systemPrompt = prompt)
                    CustomStudioStore.saveModel(context, m)
                    CustomStudioStore.setActiveModelId(context, m.id)
                    onApplyCustomModel(m)
                    "Created & activated AI model '$name'."
                }
            }
            lower.startsWith("speak ") -> {
                val phrase = trimmed.substringAfter("speak ").trim()
                if (phrase.isNotEmpty()) onSpeakText(phrase)
                "Speaking: \"$phrase\""
            }
            else -> "Unknown command '$trimmed'. Type 'help'."
        }
        lines += TerminalLine(out)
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
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Terminal, contentDescription = null, tint = g.textPrimary, modifier = Modifier.size(20.dp))
                Text(
                    text = if (state.isHindiUi) "जारविस टर्मिनल (सेटिंग कंट्रोल)" else "Jarvis Device Terminal",
                    style = MaterialTheme.typography.headlineMedium,
                    color = g.textPrimary,
                )
            }

            // Quick commands row
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("status", "perms", "wake", "models", "orbs", "island show", "cursor 3", "help").forEach { chip ->
                    FilterChip(
                        selected = false,
                        onClick = { exec(chip) },
                        label = { Text(chip, fontFamily = FutureMonoFont, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = g.chipUnselectedFill,
                            labelColor = g.textPrimary,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = false,
                            borderColor = g.glassHairline,
                        ),
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }

            // Terminal output viewport
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(g.glassFillBottom)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp)
                    .testTag("terminal_output"),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                lines.forEach { item ->
                    Text(
                        text = item.text,
                        fontFamily = FutureMonoFont,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = if (item.isCmd) g.textPrimary else g.textMuted,
                    )
                }
            }

            // Command prompt input
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    placeholder = { Text("status / wake clap on / orb create ...", fontFamily = FutureMonoFont, fontSize = 12.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { exec(command) }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = g.accent.copy(alpha = 0.55f),
                        unfocusedBorderColor = g.glassHairline,
                        focusedContainerColor = g.glassFillTop,
                        unfocusedContainerColor = g.glassFillBottom,
                        focusedTextColor = g.textPrimary,
                        unfocusedTextColor = g.textPrimary,
                        cursorColor = g.accent,
                    ),
                    modifier = Modifier.weight(1f).testTag("terminal_input"),
                )
                IconButton(
                    onClick = { exec(command) },
                    modifier = Modifier.size(48.dp).testTag("terminal_send_btn"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Run command", tint = g.textPrimary)
                }
            }
        }
    }
}
