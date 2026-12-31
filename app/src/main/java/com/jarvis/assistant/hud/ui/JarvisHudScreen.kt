package com.jarvis.assistant.hud.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.hud.ListeningMode
import com.jarvis.assistant.hud.WhatsAppFlowState
import com.jarvis.assistant.hud.WhatsAppStep
import com.jarvis.assistant.router.AppEntry

/**
 * Clean, high-contrast J.A.R.V.I.S HUD Main Screen:
 * - Top telemetry bar (LINK ONLINE/OFFLINE, BAT %, MEM %) + MODES / TOOLS triggers
 * - Central animated HUD core with TALK button & 8s shake follow-up ring
 * - Chat bubbles (user + assistant, OFFLINE CACHE badge, fuzzy "Did you mean ...?" chip)
 * - Inline WhatsApp step-progress confirmation card
 * - Bottom "Type a command..." bar with auto-clear clipboard paste + voice mic + send
 */
@Composable
fun JarvisHudScreen(
    state: HudUiState,
    onInputChange: (String) -> Unit,
    onSendCommand: () -> Unit,
    onTalkClick: () -> Unit,
    onPasteClick: () -> Unit,
    onOpenModes: () -> Unit,
    onOpenTools: () -> Unit,
    onAcceptSuggestion: (AppEntry) -> Unit,
    onConfirmWhatsApp: () -> Unit,
    onCancelWhatsApp: () -> Unit,
    onUndoLastDelete: () -> Unit,
    onConsumeSnack: () -> Unit,
) {
    val mode = state.prefs.personalityMode
    val listState = rememberLazyListState()
    val snackHost = remember { SnackbarHostState() }

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    LaunchedEffect(state.snackMessage, state.lastTrashed) {
        val msg = state.snackMessage ?: return@LaunchedEffect
        val actionLabel = if (state.lastTrashed != null && msg.contains("trash", ignoreCase = true)) "UNDO" else null
        val res = snackHost.showSnackbar(
            message = msg,
            actionLabel = actionLabel,
            duration = SnackbarDuration.Short,
        )
        if (res == SnackbarResult.ActionPerformed && actionLabel == "UNDO") {
            onUndoLastDelete()
        }
        onConsumeSnack()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        HudPatternBackdrop(mode = mode, modifier = Modifier.fillMaxSize())

        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackHost) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .imePadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 640.dp),
                ) {
                    // 1. Top Telemetry Bar
                    TopTelemetryBar(
                        state = state,
                        onOpenModes = onOpenModes,
                        onOpenTools = onOpenTools,
                    )

                    // 2. Central Animated HUD Core + TALK button
                    val followFraction = if (state.followUpRemainingMs > 0L) {
                        state.followUpRemainingMs.toFloat() / ListeningMode.SHAKE_FOLLOW_UP_WINDOW_MS.toFloat()
                    } else 0f

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        AnimatedHudCore(
                            mode = mode,
                            isListening = state.isListening,
                            isSpeaking = state.isSpeaking,
                            followUpFraction = followFraction,
                            animate = true,
                            modifier = Modifier.size(168.dp),
                        )
                        Surface(
                            onClick = onTalkClick,
                            shape = CircleShape,
                            color = if (state.isListening) mode.primaryColor else mode.surfaceColor.copy(alpha = 0.88f),
                            border = BorderStroke(1.5.dp, mode.primaryColor),
                            modifier = Modifier
                                .size(76.dp)
                                .testTag("talk_button"),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.Mic,
                                    contentDescription = "Talk to Jarvis",
                                    tint = if (state.isListening) Color(0xFF05080B) else mode.primaryColor,
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(
                                    text = if (state.isListening) "LIVE" else "TALK",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (state.isListening) Color(0xFF05080B) else mode.primaryColor,
                                )
                            }
                        }
                    }

                    // Active listening mode / 8s shake follow-up badge
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val badgeText = when {
                            state.followUpRemainingMs > 0L -> "SHAKE WAKE · ${(state.followUpRemainingMs / 1000L) + 1}s FOLLOW-UP"
                            state.isSpeaking -> "${mode.displayName} SPEAKING"
                            state.isListening -> "LISTENING..."
                            else -> "${mode.displayName} · MIC: ${state.prefs.listeningMode.label}"
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = mode.primaryColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, mode.primaryColor.copy(alpha = 0.4f)),
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = mode.primaryColor,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }
                    }

                    // 3. Inline WhatsApp Step Progress Confirmation Card
                    AnimatedVisibility(visible = state.whatsAppFlow != null) {
                        state.whatsAppFlow?.let { wa ->
                            WhatsAppConfirmationCard(
                                flow = wa,
                                onConfirm = onConfirmWhatsApp,
                                onCancel = onCancelWhatsApp,
                            )
                        }
                    }

                    // 4. Chat Messages
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(state.messages, key = { it.id }) { msg ->
                            ChatBubble(
                                msg = msg,
                                onAcceptSuggestion = onAcceptSuggestion,
                            )
                        }
                    }

                    // 5. Bottom "Type a command..." Bar
                    CommandInputBar(
                        value = state.inputText,
                        onValueChange = onInputChange,
                        onPasteClick = onPasteClick,
                        onMicClick = onTalkClick,
                        onSendClick = onSendCommand,
                    )
                }
            }
        }
    }
}

@Composable
private fun TopTelemetryBar(
    state: HudUiState,
    onOpenModes: () -> Unit,
    onOpenTools: () -> Unit,
) {
    val tele = state.telemetry
    val mode = state.prefs.personalityMode
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "J.A.R.V.I.S",
                style = MaterialTheme.typography.headlineMedium,
                color = mode.primaryColor,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    onClick = onOpenModes,
                    shape = RoundedCornerShape(10.dp),
                    color = mode.primaryColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, mode.primaryColor.copy(alpha = 0.45f)),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("open_modes_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Palette, contentDescription = "Modes", tint = mode.primaryColor, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("MODES", style = MaterialTheme.typography.labelMedium, color = mode.primaryColor)
                    }
                }
                Surface(
                    onClick = onOpenTools,
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("open_tools_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = "Tools", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("TOOLS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }

        // Compact Telemetry Readout: LINK ONLINE/OFFLINE | BAT % | MEM %
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth().testTag("telemetry_bar"),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val linkColor = if (tele.online) Color(0xFF00E676) else Color(0xFFFFB74D)
                Text(
                    text = if (tele.online) "● LINK ONLINE" else "○ LINK OFFLINE",
                    style = MaterialTheme.typography.labelSmall,
                    color = linkColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "BAT ${tele.batteryPercent}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "MEM ${tele.memoryUsedPercent}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun ChatBubble(
    msg: HudChatMessage,
    onAcceptSuggestion: (AppEntry) -> Unit,
) {
    val alignment = if (msg.isUser) Alignment.CenterEnd else Alignment.CenterStart
    val bubbleBg = if (msg.isUser) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
    }
    val borderColor = if (msg.isUser) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = alignment) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (msg.isUser) 16.dp else 4.dp,
                bottomEnd = if (msg.isUser) 4.dp else 16.dp,
            ),
            color = bubbleBg,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.widthIn(max = 310.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                if (!msg.isUser && msg.tag.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (msg.fromCache) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = "Offline cache",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                        Text(
                            msg.tag,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (msg.fromCache) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                }
                Text(
                    text = msg.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                msg.suggestionApp?.let { app ->
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { onAcceptSuggestion(app) },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("fuzzy_suggestion_button"),
                    ) {
                        Text("Open ${app.label}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun WhatsAppConfirmationCard(
    flow: WhatsAppFlowState,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF0A1D13),
        border = BorderStroke(1.5.dp, Color(0xFF00E676)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .testTag("whatsapp_confirmation_card"),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "WHATSAPP ACTION · ${flow.step.label.uppercase()}",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF00E676),
            )
            flow.completedSteps.forEach { step ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color(0xFF00E676), modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(step, style = MaterialTheme.typography.bodySmall, color = Color(0xFFEAF2F8))
                }
            }
            if (flow.step == WhatsAppStep.AWAITING_CONFIRMATION) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                    TextButton(
                        onClick = onCancel,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("whatsapp_cancel_button"),
                    ) {
                        Text("CANCEL", color = Color(0xFFFF8A80))
                    }
                    Button(
                        onClick = onConfirm,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E676), contentColor = Color(0xFF041008)),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("whatsapp_confirm_button"),
                    ) {
                        Text("CONFIRM & OPEN")
                    }
                }
            } else {
                TextButton(onClick = onCancel, modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp)) {
                    Text("DISMISS", color = Color(0xFF00E676))
                }
            }
        }
    }
}

@Composable
private fun CommandInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    onPasteClick: () -> Unit,
    onMicClick: () -> Unit,
    onSendClick: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onPasteClick, modifier = Modifier.testTag("paste_button")) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste (auto-clear)", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                placeholder = { Text("Type a command...", style = MaterialTheme.typography.bodyMedium) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSendClick() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                ),
                modifier = Modifier.weight(1f).testTag("command_input"),
            )
            IconButton(onClick = onMicClick, modifier = Modifier.testTag("input_mic_button")) {
                Icon(Icons.Rounded.Mic, contentDescription = "Voice command", tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(
                onClick = onSendClick,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .testTag("send_command_button"),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send command", tint = Color(0xFF05080B))
            }
        }
    }
}
