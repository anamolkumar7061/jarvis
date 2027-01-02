package com.jarvis.assistant.ui.future

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.hud.WhatsAppStep
import com.jarvis.assistant.persona.LanguagePreference

@Composable
fun FutureJarvisApp(
    state: FutureUiState,
    vm: FutureJarvisViewModel,
    onVoiceClick: () -> Unit,
    onPickDocument: () -> Unit,
    onPickImage: () -> Unit,
) {
    val g = GlassTheme.colors
    val snackHostState = remember { SnackbarHostState() }
    val isHi = state.isHindiUi

    LaunchedEffect(state.snackMessage) {
        val msg = state.snackMessage ?: return@LaunchedEffect
        snackHostState.showSnackbar(msg)
        vm.consumeSnack()
    }

    val bgBrush = remember(g.bgTop, g.bgMid, g.bgBottom) {
        Brush.verticalGradient(listOf(g.bgTop, g.bgMid, g.bgBottom))
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush),
    ) {
        val isWide = maxWidth >= 760.dp

        // Subtle monochrome ambient glass depth spheres (blur strictly on static backdrop, zero jank)
        val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(72.dp) else Modifier
        Box(
            modifier = Modifier
                .size(300.dp)
                .offset(x = (-70).dp, y = (-40).dp)
                .then(blurMod)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(listOf(g.ambientOrbA, Color.Transparent)),
                ),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(320.dp)
                .offset(x = 80.dp, y = 90.dp)
                .then(blurMod)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(listOf(g.ambientOrbB, Color.Transparent)),
                ),
        )

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackHostState) },
            bottomBar = {
                if (!isWide) {
                    FloatingGlassBottomBar(
                        current = state.tab,
                        isHi = isHi,
                        onSelect = vm::selectTab,
                    )
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (isWide) {
                    FrostedNavRail(
                        current = state.tab,
                        isHi = isHi,
                        onSelect = vm::selectTab,
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    AnimatedContent(
                        targetState = state.tab,
                        transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(180)) },
                        label = "tab_switch",
                    ) { tab ->
                        when (tab) {
                            FutureTab.CORE -> MinimalCoreScreen(
                                state = state,
                                onSelectPersona = { vm.selectPersona(it, announce = false) },
                                onNextPersona = vm::nextPersona,
                                onSelectEngine = vm::selectEngine,
                                onToggleAutoDive = vm::toggleAutoDive,
                                onZoom = vm::adjustZoom,
                                onCycleState = vm::cycleOrbState,
                                onCycleTheme = vm::cycleThemeMode,
                                onCycleLanguage = vm::cycleLanguage,
                                onSelectMemoryNode = vm::selectOrbMemory,
                                onInputChanged = vm::onInputChanged,
                                onSend = { vm.sendPrompt(openChatTab = true) },
                                onVoiceClick = onVoiceClick,
                                onPickDocument = onPickDocument,
                                onPickImage = onPickImage,
                            )

                            FutureTab.CHAT -> FutureChatScreen(
                                state = state,
                                onInputChanged = vm::onInputChanged,
                                onSend = { vm.sendPrompt(openChatTab = false) },
                                onStarterClick = { vm.sendPrompt(it, openChatTab = false) },
                                onVoiceClick = onVoiceClick,
                                onPickDocument = onPickDocument,
                                onPickImage = onPickImage,
                                onClearAttachment = vm::clearAttachment,
                                onToggleWeb = vm::toggleWebSearch,
                                onToggleCoding = vm::toggleCodingMode,
                                onToggleOffline = { vm.setOfflineOnly(!state.offlineOnly) },
                                onSpeak = vm::speakText,
                                onStopSpeak = vm::stopSpeaking,
                                onClearChat = vm::clearChat,
                                onOpenHub = { vm.selectTab(FutureTab.HUB) },
                                onConfirmWhatsApp = vm::confirmWhatsApp,
                                onCancelWhatsApp = vm::cancelWhatsApp,
                                onSelectPrimary = vm::setPrimaryProfile,
                            )

                            FutureTab.HUB -> ProviderHubScreen(
                                state = state,
                                onSaveProfile = { existingId, providerId, name, key, model, baseUrl, makePrimary ->
                                    vm.saveProviderProfile(
                                        existingId = existingId,
                                        providerId = providerId,
                                        displayName = name,
                                        apiKey = key,
                                        modelId = model,
                                        baseUrl = baseUrl,
                                        makePrimary = makePrimary,
                                        autoTest = true,
                                    )
                                },
                                onSetPrimary = vm::setPrimaryProfile,
                                onDeleteProfile = vm::deleteProviderProfile,
                                onTestProfile = vm::testProvider,
                                onProfilesChanged = vm::refreshAllData,
                            )

                            FutureTab.LAB -> FutureToolsScreen(
                                state = state,
                                onSelectThemeMode = vm::setThemeMode,
                                onSelectLanguage = vm::setLanguage,
                                onSelectVoice = { vm.selectVoicePreset(it, preview = true) },
                                onVoiceSpeedChange = vm::setVoiceSpeed,
                                onVoicePitchChange = vm::setVoicePitchOffset,
                                onAutoSpeakChange = vm::setAutoSpeak,
                                onStopSpeak = vm::stopSpeaking,
                                onToggleOffline = vm::setOfflineOnly,
                                onPickDocument = onPickDocument,
                                onPickImage = onPickImage,
                                onStartCoding = {
                                    if (!state.codingMode) vm.toggleCodingMode()
                                    vm.selectTab(FutureTab.CHAT)
                                },
                                onAddMemory = vm::addMemory,
                                onDeleteMemory = vm::deleteMemory,
                                onClearMemories = vm::clearMemories,
                                onRunSearch = vm::runWebSearch,
                                onSummarizeSearch = { q ->
                                    if (!state.useWebSearch) vm.toggleWebSearch()
                                    vm.sendPrompt(
                                        if (state.isHindiUi) "\"$q\" के बारे में खोजकर संक्षिप्त सारांश बताओ" else "Search and summarize \"$q\"",
                                        openChatTab = true,
                                    )
                                },
                                onToggleSkillInstall = vm::toggleSkillInstall,
                                onToggleSkillEnabled = vm::toggleSkillEnabled,
                                onAddCustomSkill = vm::addCustomSkill,
                                onSavePersonality = vm::savePersonality,
                                onAddVoiceCommand = vm::addCustomVoiceCommand,
                                onAskAi = { vm.sendPrompt(it, openChatTab = true) },
                                onSpeakText = vm::speakText,
                                onSelectPersona = { vm.selectPersona(it, announce = false) },
                                onApplyCustomOrb = vm::applyCustomOrb,
                                onApplyCustomModel = vm::applyCustomModel,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun tabIcon(tab: FutureTab): ImageVector = when (tab) {
    FutureTab.CORE -> Icons.Rounded.AutoAwesome
    FutureTab.CHAT -> Icons.Rounded.ChatBubbleOutline
    FutureTab.HUB -> Icons.Rounded.Hub
    FutureTab.LAB -> Icons.Rounded.Science
}

@Composable
private fun FloatingGlassBottomBar(
    current: FutureTab,
    isHi: Boolean,
    onSelect: (FutureTab) -> Unit,
) {
    val g = GlassTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            shape = CircleShape,
            elevated = true,
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FutureTab.entries.forEach { tab ->
                    val selected = tab == current
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .background(if (selected) g.chipSelectedFill else Color.Transparent)
                            .clickable { onSelect(tab) }
                            .padding(horizontal = if (selected) 16.dp else 14.dp, vertical = 10.dp)
                            .testTag("nav_${tab.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            tabIcon(tab),
                            contentDescription = if (isHi) tab.labelHi else tab.labelEn,
                            tint = if (selected) g.textPrimary else g.textMuted,
                            modifier = Modifier.size(20.dp),
                        )
                        if (selected) {
                            Text(
                                text = if (isHi) tab.labelHi else tab.labelEn,
                                style = MaterialTheme.typography.labelMedium,
                                color = g.textPrimary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FrostedNavRail(
    current: FutureTab,
    isHi: Boolean,
    onSelect: (FutureTab) -> Unit,
) {
    val g = GlassTheme.colors
    NavigationRail(
        containerColor = g.glassNav,
        modifier = Modifier.border(BorderStroke(0.5.dp, g.glassHairline)),
        header = {
            Icon(
                Icons.Rounded.AutoAwesome,
                contentDescription = "Jarvis",
                tint = g.textPrimary,
                modifier = Modifier.padding(top = 14.dp, bottom = 8.dp).size(24.dp),
            )
        },
    ) {
        FutureTab.entries.forEach { tab ->
            NavigationRailItem(
                selected = tab == current,
                onClick = { onSelect(tab) },
                icon = { Icon(tabIcon(tab), contentDescription = if (isHi) tab.labelHi else tab.labelEn) },
                label = { Text(if (isHi) tab.labelHi else tab.labelEn, style = MaterialTheme.typography.labelSmall) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = g.textPrimary,
                    selectedTextColor = g.textPrimary,
                    indicatorColor = g.chipSelectedFill,
                    unselectedIconColor = g.textMuted,
                    unselectedTextColor = g.textMuted,
                ),
                modifier = Modifier.testTag("rail_${tab.name.lowercase()}"),
            )
        }
    }
}

// =====================================================================
// MINIMAL CORE — Hero Monochrome Glass Orb + Floating Command Pill
// =====================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MinimalCoreScreen(
    state: FutureUiState,
    onSelectPersona: (AiPersona) -> Unit,
    onNextPersona: () -> Unit,
    onSelectEngine: (OrbEngine) -> Unit,
    onToggleAutoDive: () -> Unit,
    onZoom: (Float) -> Unit,
    onCycleState: () -> Unit,
    onCycleTheme: () -> Unit,
    onCycleLanguage: () -> Unit,
    onSelectMemoryNode: (OrbMemoryNode?) -> Unit,
    onInputChanged: (String) -> Unit,
    onSend: () -> Unit,
    onVoiceClick: () -> Unit,
    onPickDocument: () -> Unit,
    onPickImage: () -> Unit,
) {
    val g = GlassTheme.colors
    val isHi = state.isHindiUi
    var showPersonaSheet by remember { mutableStateOf(false) }

    val themeIcon = when (state.themeMode) {
        ThemeMode.AUTO -> Icons.Rounded.BrightnessAuto
        ThemeMode.DARK -> Icons.Rounded.DarkMode
        ThemeMode.LIGHT -> Icons.Rounded.LightMode
    }
    val statusDot = when {
        state.offlineOnly || !state.telemetry.online -> g.statusWarning
        state.primaryProfile != null -> g.statusConnected
        else -> g.textDim
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Minimal Header: Persona wordmark + quiet status dot | Theme + Language frosted buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 780.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { showPersonaSheet = true }
                    .testTag("core_persona_trigger"),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = state.activeCustomModel?.name?.uppercase() ?: state.persona.displayName,
                        style = MaterialTheme.typography.headlineLarge,
                        color = g.textPrimary,
                        maxLines = 1,
                    )
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusDot),
                    )
                }
                Text(
                    text = "${if (isHi) state.orbState.labelHi else state.orbState.labelEn} · ${if (isHi) state.persona.subHi else state.persona.subEn}",
                    style = MaterialTheme.typography.bodySmall,
                    color = g.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassSurface(shape = CircleShape, shadowElevation = 2.dp) {
                    IconButton(
                        onClick = onCycleTheme,
                        modifier = Modifier.testTag("core_theme_toggle"),
                    ) {
                        Icon(
                            themeIcon,
                            contentDescription = "Switch theme mode (${state.themeMode.labelEn})",
                            tint = g.textPrimary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                GlassSurface(
                    shape = CircleShape,
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onCycleLanguage)
                        .testTag("core_lang_toggle"),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = when (state.language) {
                                LanguagePreference.HINDI -> "हि"
                                LanguagePreference.HINGLISH -> "HIN"
                                LanguagePreference.ENGLISH -> "EN"
                                else -> "AUTO"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = g.textPrimary,
                        )
                    }
                }
            }
        }

        // Expansive Hero Interactive 5-Engine Monochrome Glass Orb
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            UnifiedOrbView(
                persona = state.persona,
                engine = state.engine,
                state = state.orbState,
                autoDive = state.autoDive,
                zoomRequest = state.zoomLevel,
                memories = state.orbMemoryNodes,
                onTapNextPersona = onNextPersona,
                onMemoryNodeClick = { onSelectMemoryNode(it) },
                customOrb = state.activeCustomOrb,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("unified_orb_canvas"),
            )

            // Whisper-quiet hint text
            Text(
                text = if (isHi) state.engine.hintHi else state.engine.hintEn,
                style = MaterialTheme.typography.labelSmall,
                color = g.textDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp),
            )

            // Minimal floating side controls (+, -, Auto-Dive)
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 2.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OrbSideButton(Icons.Rounded.Add, "Zoom in") { onZoom(0.28f) }
                OrbSideButton(Icons.Rounded.Remove, "Zoom out") { onZoom(-0.28f) }
                OrbSideButton(
                    icon = if (state.autoDive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    desc = "Toggle auto dive",
                    active = state.autoDive,
                    onClick = onToggleAutoDive,
                )
            }

            // Frosted Memory Node Card
            state.selectedOrbMemory?.let { node ->
                GlassSurface(
                    shape = RoundedCornerShape(18.dp),
                    elevated = true,
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 36.dp, start = 16.dp, end = 16.dp)
                        .widthIn(max = 360.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(node.title, style = MaterialTheme.typography.labelMedium, color = g.textPrimary)
                            Text(node.detail, style = MaterialTheme.typography.bodySmall, color = g.textMuted)
                        }
                        IconButton(onClick = { onSelectMemoryNode(null) }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close memory card", tint = g.textMuted)
                        }
                    }
                }
            }
        }

        // Sleek Single-Row 5-Engine Selector Capsule
        GlassSurface(
            shape = CircleShape,
            shadowElevation = 2.dp,
            modifier = Modifier
                .widthIn(max = 600.dp)
                .padding(bottom = 10.dp),
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                OrbEngine.entries.forEach { eng ->
                    val selected = eng == state.engine
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .background(if (selected) g.accent else Color.Transparent)
                            .clickable { onSelectEngine(eng) }
                            .padding(horizontal = 13.dp, vertical = 10.dp)
                            .testTag("engine_pill_${eng.id}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (isHi) eng.labelHi else eng.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) g.onAccent else g.textMuted,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Floating Frosted Command Pill
        FloatingCommandPill(
            value = state.inputText,
            isSending = state.isSending,
            isHi = isHi,
            onValueChange = onInputChanged,
            onSend = onSend,
            onVoiceClick = onVoiceClick,
            onPickDocument = onPickDocument,
            onPickImage = onPickImage,
            modifier = Modifier.widthIn(max = 680.dp),
        )
    }

    if (showPersonaSheet) {
        ModalBottomSheet(
            onDismissRequest = { showPersonaSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = g.glassSheet,
            contentColor = g.textPrimary,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (isHi) "AI पर्सोना चुनें" else "Select Persona",
                    style = MaterialTheme.typography.headlineMedium,
                    color = g.textPrimary,
                )
                Text(
                    text = if (isHi) "ऑर्ब की ज्यामिति व व्यवहार बदलने के लिए टैप करें" else "Changes Orb geometry & response character",
                    style = MaterialTheme.typography.bodySmall,
                    color = g.textMuted,
                )
                Spacer(Modifier.height(4.dp))
                AiPersona.entries.forEach { p ->
                    val selected = p == state.persona
                    GlassSurface(
                        shape = RoundedCornerShape(14.dp),
                        elevated = selected,
                        borderStroke = if (selected) BorderStroke(1.1.dp, g.accent.copy(alpha = 0.5f)) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectPersona(p)
                                showPersonaSheet = false
                            }
                            .testTag("persona_chip_${p.id}"),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(p.displayName, style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                                Text(if (isHi) p.subHi else p.subEn, style = MaterialTheme.typography.bodySmall, color = g.textMuted)
                            }
                            if (selected) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(g.accent))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrbSideButton(
    icon: ImageVector,
    desc: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val g = GlassTheme.colors
    GlassSurface(
        shape = CircleShape,
        elevated = active,
        shadowElevation = 2.dp,
        borderStroke = if (active) BorderStroke(1.dp, g.accent.copy(alpha = 0.55f)) else null,
    ) {
        IconButton(onClick = onClick) {
            Icon(
                icon,
                contentDescription = desc,
                tint = if (active) g.textPrimary else g.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

// =====================================================================
// EDITORIAL CHAT — Frosted Monochrome Bubbles + Multimodal Controls
// =====================================================================

@Composable
private fun FutureChatScreen(
    state: FutureUiState,
    onInputChanged: (String) -> Unit,
    onSend: () -> Unit,
    onStarterClick: (String) -> Unit,
    onVoiceClick: () -> Unit,
    onPickDocument: () -> Unit,
    onPickImage: () -> Unit,
    onClearAttachment: () -> Unit,
    onToggleWeb: () -> Unit,
    onToggleCoding: () -> Unit,
    onToggleOffline: () -> Unit,
    onSpeak: (String) -> Unit,
    onStopSpeak: () -> Unit,
    onClearChat: () -> Unit,
    onOpenHub: () -> Unit,
    onConfirmWhatsApp: () -> Unit,
    onCancelWhatsApp: () -> Unit,
    onSelectPrimary: (String) -> Unit,
) {
    val g = GlassTheme.colors
    val isHi = state.isHindiUi
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 780.dp)
                .statusBarsPadding()
                .imePadding()
                .padding(horizontal = 14.dp),
        ) {
            // Minimal Header: Active Model Switcher + Stop/Clear
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                GlassSurface(
                    shape = CircleShape,
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onOpenHub)
                        .testTag("chat_model_switcher"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (state.primaryProfile != null) g.statusConnected else g.statusWarning),
                        )
                        Text(
                            text = state.primaryProfile?.let { "${it.name} · ${it.model}" }
                                ?: (if (isHi) "कोई AI Key नहीं · AI Hub खोलें" else "No AI key · Open AI Hub"),
                            style = MaterialTheme.typography.labelMedium,
                            color = g.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (state.orbState == OrbState.SPEAKING) {
                    IconButton(onClick = onStopSpeak) {
                        Icon(Icons.Rounded.Stop, contentDescription = "Stop speaking", tint = g.textPrimary)
                    }
                }
                IconButton(onClick = onClearChat) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear chat", tint = g.textMuted)
                }
            }

            // Quiet Mode Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(
                    selected = state.useWebSearch,
                    onClick = onToggleWeb,
                    leadingIcon = { Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text(if (isHi) "वेब सर्च" else "Web") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = g.chipSelectedFill,
                        selectedLabelColor = g.textPrimary,
                        containerColor = g.chipUnselectedFill,
                        labelColor = g.textMuted,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = state.useWebSearch,
                        borderColor = g.glassHairline,
                        selectedBorderColor = g.accent.copy(alpha = 0.5f),
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                FilterChip(
                    selected = state.codingMode,
                    onClick = onToggleCoding,
                    leadingIcon = { Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text(if (isHi) "कोडिंग" else "Code") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = g.chipSelectedFill,
                        selectedLabelColor = g.textPrimary,
                        containerColor = g.chipUnselectedFill,
                        labelColor = g.textMuted,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = state.codingMode,
                        borderColor = g.glassHairline,
                        selectedBorderColor = g.accent.copy(alpha = 0.5f),
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                FilterChip(
                    selected = state.offlineOnly,
                    onClick = onToggleOffline,
                    leadingIcon = { Icon(Icons.Rounded.WifiOff, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text(if (isHi) "ऑफ़लाइन" else "Offline") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = g.chipSelectedFill,
                        selectedLabelColor = g.textPrimary,
                        containerColor = g.chipUnselectedFill,
                        labelColor = g.textMuted,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = state.offlineOnly,
                        borderColor = g.glassHairline,
                        selectedBorderColor = g.accent.copy(alpha = 0.5f),
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                state.savedProfiles.take(3).forEach { prof ->
                    val sel = prof.id == state.primaryProfile?.id
                    FilterChip(
                        selected = sel,
                        onClick = { onSelectPrimary(prof.id) },
                        label = { Text(prof.name.take(12)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = g.chipSelectedFill,
                            selectedLabelColor = g.textPrimary,
                            containerColor = g.chipUnselectedFill,
                            labelColor = g.textMuted,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = sel,
                            borderColor = g.glassHairline,
                            selectedBorderColor = g.accent.copy(alpha = 0.5f),
                        ),
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }

            // WhatsApp Confirmation Banner
            state.whatsAppFlow?.let { flow ->
                if (flow.step == WhatsAppStep.AWAITING_CONFIRMATION) {
                    GlassSurface(
                        elevated = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(g.statusConnected))
                                Text(
                                    text = if (isHi) "WhatsApp संदेश की पुष्टि करें" else "Confirm WhatsApp message",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = g.textPrimary,
                                )
                            }
                            Text(
                                text = "${flow.command.contactName}: ${flow.command.message}",
                                style = MaterialTheme.typography.bodySmall,
                                color = g.textMuted,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onConfirmWhatsApp,
                                    colors = ButtonDefaults.buttonColors(containerColor = g.accent, contentColor = g.onAccent),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) { Text(if (isHi) "भेजें" else "Open WhatsApp") }
                                OutlinedButton(
                                    onClick = onCancelWhatsApp,
                                    border = BorderStroke(0.8.dp, g.glassHairline),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) { Text(if (isHi) "रद्द करें" else "Cancel") }
                            }
                        }
                    }
                }
            }

            // Messages
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(state.messages, key = { it.id }) { msg ->
                    ChatBubble(
                        msg = msg,
                        onSpeak = { onSpeak(msg.text) },
                        onCopy = { clipboard.setText(AnnotatedString(msg.text)) },
                    )
                }

                if (state.messages.size <= 1) {
                    item {
                        val starters = if (isHi) {
                            listOf(
                                "आज की मुख्य टेक्नोलॉजी ख़बरें बताओ",
                                "मेरा नाम आरव है — याद रखो",
                                "Kotlin में एक clean countdown timer लिखो",
                                "मेरे फ़ोन की बैटरी और RAM स्थिति बताओ",
                            )
                        } else {
                            listOf(
                                "Explain quantum computing simply",
                                "Remember that I prefer concise replies",
                                "Write a Kotlin coroutines retry helper",
                                "Check my battery and RAM status",
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                            starters.forEach { s ->
                                GlassSurface(
                                    shape = RoundedCornerShape(14.dp),
                                    shadowElevation = 1.dp,
                                    modifier = Modifier.fillMaxWidth().clickable { onStarterClick(s) },
                                ) {
                                    Text(
                                        text = s,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = g.textMuted,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.isSending) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 1.6.dp, color = g.textPrimary)
                            Text(
                                text = if (isHi) "${state.persona.displayName} सोच रहा है…" else "${state.persona.displayName} is thinking…",
                                style = MaterialTheme.typography.bodySmall,
                                color = g.textMuted,
                            )
                        }
                    }
                }
            }

            // Attachment Preview
            AnimatedVisibility(visible = state.attachment != null) {
                state.attachment?.let { att ->
                    GlassSurface(
                        shape = RoundedCornerShape(14.dp),
                        shadowElevation = 2.dp,
                        modifier = Modifier.padding(bottom = 6.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (att.isImage) Icons.Rounded.Image else Icons.Rounded.AttachFile,
                                contentDescription = null,
                                tint = g.textPrimary,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = att.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = g.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            IconButton(onClick = onClearAttachment) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove attachment", tint = g.textMuted)
                            }
                        }
                    }
                }
            }

            FloatingCommandPill(
                value = state.inputText,
                isSending = state.isSending,
                isHi = isHi,
                onValueChange = onInputChanged,
                onSend = onSend,
                onVoiceClick = onVoiceClick,
                onPickDocument = onPickDocument,
                onPickImage = onPickImage,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
    }
}

@Composable
private fun ChatBubble(
    msg: FutureChatMessage,
    onSpeak: () -> Unit,
    onCopy: () -> Unit,
) {
    val g = GlassTheme.colors
    val align = if (msg.isUser) Alignment.CenterEnd else Alignment.CenterStart

    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = align) {
        if (msg.isUser) {
            Box(
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 4.dp))
                    .background(Brush.verticalGradient(listOf(g.userBubbleTop, g.userBubbleBottom)))
                    .border(0.7.dp, g.glassBorderTop, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 4.dp))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    msg.attachmentName?.let { att ->
                        Text(att, style = MaterialTheme.typography.labelSmall, color = Color(0xFFD0D5DD))
                    }
                    Text(
                        text = msg.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFF5F6F8),
                    )
                }
            }
        } else {
            GlassSurface(
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp),
                shadowElevation = 2.dp,
                modifier = Modifier.widthIn(max = 340.dp),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (msg.badge.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (msg.isOffline) g.statusWarning else g.statusConnected),
                            )
                            Text(
                                text = msg.badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = g.textPrimary,
                            )
                            if (msg.meta.isNotBlank()) {
                                Text(
                                    text = "· ${msg.meta}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = g.textDim,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Text(
                        text = msg.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = g.textPrimary,
                    )
                    if (msg.sources.isNotEmpty()) {
                        Text(
                            text = msg.sources.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = g.textMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(onClick = onSpeak) {
                            Icon(Icons.Rounded.VolumeUp, contentDescription = "Speak reply", tint = g.textMuted, modifier = Modifier.size(17.dp))
                        }
                        IconButton(onClick = onCopy) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy reply", tint = g.textMuted, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingCommandPill(
    value: String,
    isSending: Boolean,
    isHi: Boolean,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onVoiceClick: () -> Unit,
    onPickDocument: () -> Unit,
    onPickImage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val g = GlassTheme.colors
    GlassSurface(
        shape = CircleShape,
        elevated = true,
        shadowElevation = 8.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onPickDocument, modifier = Modifier.testTag("cmd_attach_doc")) {
                Icon(Icons.Rounded.AttachFile, contentDescription = "Attach PDF or document", tint = g.textMuted, modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = onPickImage, modifier = Modifier.testTag("cmd_attach_img")) {
                Icon(Icons.Rounded.Image, contentDescription = "Attach image", tint = g.textMuted, modifier = Modifier.size(19.dp))
            }
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                placeholder = {
                    Text(
                        text = if (isHi) "बोलें या लिखें…" else "Message Jarvis…",
                        style = MaterialTheme.typography.bodySmall,
                        color = g.textDim,
                    )
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedTextColor = g.textPrimary,
                    unfocusedTextColor = g.textPrimary,
                    cursorColor = g.accent,
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("cmd_input"),
            )
            IconButton(onClick = onVoiceClick, modifier = Modifier.testTag("cmd_mic")) {
                Icon(Icons.Rounded.Mic, contentDescription = "Voice command", tint = g.textPrimary, modifier = Modifier.size(20.dp))
            }
            IconButton(
                onClick = onSend,
                enabled = !isSending,
                modifier = Modifier
                    .padding(end = 2.dp)
                    .clip(CircleShape)
                    .background(g.accent)
                    .testTag("cmd_send"),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = g.onAccent, modifier = Modifier.size(18.dp))
            }
        }
    }
}
