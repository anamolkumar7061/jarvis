package com.jarvis.assistant.ui.future

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Translate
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.cursor.CursorStyle
import com.jarvis.assistant.memory.MemoryStore
import com.jarvis.assistant.persona.LanguagePreference
import com.jarvis.assistant.runtime.LocalModelCatalog
import com.jarvis.assistant.search.SearchResponse
import com.jarvis.assistant.skills.JarvisSkill
import com.jarvis.assistant.ui.BrowserAssistantActivity
import com.jarvis.assistant.ui.CallAssistantActivity
import com.jarvis.assistant.ui.CursorStudioActivity
import com.jarvis.assistant.ui.DeviceIntelligenceActivity
import com.jarvis.assistant.ui.LocalModelHubActivity
import com.jarvis.assistant.ui.NotificationCenterActivity
import com.jarvis.assistant.ui.RoutinesActivity
import com.jarvis.assistant.ui.SecurityActivity
import com.jarvis.assistant.ui.SettingsCategoryActivity
import com.jarvis.assistant.ui.UpdateActivity
import com.jarvis.assistant.ui.VoiceStudioActivity
import com.jarvis.assistant.ui.WorkflowsActivity
import com.jarvis.assistant.voice.FutureVoicePreset
import com.jarvis.assistant.voice.HindiVoiceGender
import com.jarvis.assistant.voice.HindiVoiceManager

private enum class LabSheet {
    NONE,
    VOICE,
    MEMORY,
    SEARCH,
    PLUGINS,
    PERSONA,
    ISLAND,
    CURSORS,
    OCR,
    WAKE,
    STUDIO,
    TERMINAL,
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FutureToolsScreen(
    state: FutureUiState,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onSelectLanguage: (LanguagePreference) -> Unit,
    onSelectVoice: (FutureVoicePreset) -> Unit,
    onVoiceSpeedChange: (Float) -> Unit,
    onVoicePitchChange: (Float) -> Unit,
    onAutoSpeakChange: (Boolean) -> Unit,
    onStopSpeak: () -> Unit,
    onToggleOffline: (Boolean) -> Unit,
    onPickDocument: () -> Unit,
    onPickImage: () -> Unit,
    onStartCoding: () -> Unit,
    onAddMemory: (String, Boolean) -> Unit,
    onDeleteMemory: (MemoryStore.Item) -> Unit,
    onClearMemories: () -> Unit,
    onRunSearch: (String, Boolean) -> Unit,
    onSummarizeSearch: (String) -> Unit,
    onToggleSkillInstall: (String, Boolean) -> Unit,
    onToggleSkillEnabled: (String, Boolean) -> Unit,
    onAddCustomSkill: (String, String, String) -> Unit,
    onSavePersonality: (String, String) -> Unit,
    onAddVoiceCommand: (String, String) -> Unit,
    onAskAi: (String) -> Unit = {},
    onSpeakText: (String) -> Unit = {},
    onSelectPersona: (AiPersona) -> Unit = {},
    onApplyCustomOrb: (CustomOrbDesign?) -> Unit = {},
    onApplyCustomModel: (CustomAiModel?) -> Unit = {},
) {
    val g = GlassTheme.colors
    val context = LocalContext.current
    val isHi = state.isHindiUi
    var activeSheet by remember { mutableStateOf(LabSheet.NONE) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 780.dp)
                .testTag("lab_screen_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (isHi) "लैब व सेटिंग्स" else "Lab & Preferences",
                        style = MaterialTheme.typography.headlineMedium,
                        color = g.textPrimary,
                    )
                    Text(
                        text = if (isHi) {
                            "थीम, हिंदी आवाज़, मेमोरी, डॉक्यूमेंट, सर्च और डिवाइस स्टूडियो"
                        } else {
                            "Appearance, Hindi voices, memory, tools & native studios"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = g.textMuted,
                    )
                }
            }

            // Appearance: Dark / Light / Auto Glass Selector
            item {
                GlassSurface(shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (isHi) "दिखावट (Appearance)" else "Appearance",
                            style = MaterialTheme.typography.titleMedium,
                            color = g.textPrimary,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                val selected = state.themeMode == mode
                                val icon = when (mode) {
                                    ThemeMode.DARK -> Icons.Rounded.DarkMode
                                    ThemeMode.LIGHT -> Icons.Rounded.LightMode
                                    ThemeMode.AUTO -> Icons.Rounded.BrightnessAuto
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) g.accent else g.accentSoft,
                                    border = BorderStroke(
                                        0.8.dp,
                                        if (selected) g.accent else g.glassHairline,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clickable { onSelectThemeMode(mode) }
                                        .testTag("theme_mode_${mode.id}"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            icon,
                                            contentDescription = mode.labelEn,
                                            tint = if (selected) g.onAccent else g.textMuted,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = if (isHi) mode.labelHi else mode.labelEn,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) g.onAccent else g.textPrimary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Language Switcher Card
            item {
                GlassSurface(shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Rounded.Translate, contentDescription = null, tint = g.textPrimary, modifier = Modifier.size(19.dp))
                            Text(
                                text = if (isHi) "भाषा" else "Language",
                                style = MaterialTheme.typography.titleMedium,
                                color = g.textPrimary,
                            )
                        }
                        val langOptions = listOf(
                            LanguagePreference.HINDI to "हिन्दी",
                            LanguagePreference.HINGLISH to "Hinglish",
                            LanguagePreference.ENGLISH to "English",
                            LanguagePreference.AUTO_DETECT to (if (isHi) "ऑटो" else "Auto"),
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            langOptions.forEach { (pref, label) ->
                                FilterChip(
                                    selected = state.language == pref,
                                    onClick = { onSelectLanguage(pref) },
                                    label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = g.chipSelectedFill,
                                        selectedLabelColor = g.textPrimary,
                                        containerColor = g.chipUnselectedFill,
                                        labelColor = g.textMuted,
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = state.language == pref,
                                        borderColor = g.glassHairline,
                                        selectedBorderColor = g.accent.copy(alpha = 0.5f),
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("lang_chip_${pref.id}"),
                                )
                            }
                        }
                    }
                }
            }

            // SkyDrive Control, Cute Cursors & Akshar Pahachan (OCR)
            item {
                SectionLabel(if (isHi) "स्क्रीन कंट्रोल, कर्सर व अक्षर पहचान" else "SkyDrive Control, Cursors & Vision")
            }
            item {
                val a11yActive = JarvisAccessibilityService.instance != null
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LabBentoTile(
                        title = if (isHi) "डायनामिक आइलैंड" else "Dynamic Island",
                        subtitle = if (a11yActive) {
                            if (isHi) "स्क्रीन टच व टाइप सक्रिय" else "Screen touch & type live"
                        } else {
                            if (isHi) "अनुमति चालू करें" else "Enable Accessibility"
                        },
                        badge = if (a11yActive) "On" else "Setup",
                        icon = Icons.Rounded.Layers,
                        statusDot = if (a11yActive) g.statusConnected else g.statusWarning,
                        modifier = Modifier.weight(1f).testTag("lab_island_tile"),
                        onClick = { activeSheet = LabSheet.ISLAND },
                    )
                    LabBentoTile(
                        title = if (isHi) "क्यूट कर्सर" else "Cute Cursors",
                        subtitle = if (isHi) "1 → 1000 ऑटो-स्वॉर्म" else "1 → 1000 auto-swarm",
                        badge = "${CursorStyle.entries.size} Styles",
                        icon = Icons.Rounded.TouchApp,
                        modifier = Modifier.weight(1f).testTag("lab_cursors_tile"),
                        onClick = { activeSheet = LabSheet.CURSORS },
                    )
                }
            }
            item {
                val wakeOn = com.jarvis.assistant.service.JarvisService.running
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LabBentoTile(
                        title = if (isHi) "24×7 वेक ट्रिगर" else "24×7 Wake & Perms",
                        subtitle = if (isHi) "ताली, सीटी, शेक, कमांड" else "Clap · Whistle · Shake",
                        badge = if (wakeOn) "Live" else "Off",
                        icon = Icons.Rounded.GraphicEq,
                        statusDot = if (wakeOn) g.statusConnected else g.statusWarning,
                        modifier = Modifier.weight(1f).testTag("lab_wake_tile"),
                        onClick = { activeSheet = LabSheet.WAKE },
                    )
                    LabBentoTile(
                        title = if (isHi) "डिवाइस टर्मिनल" else "Jarvis Terminal",
                        subtitle = if (isHi) "कमांड से सारी सेटिंग" else "CLI setting control",
                        badge = "CLI",
                        icon = Icons.Rounded.Terminal,
                        modifier = Modifier.weight(1f).testTag("lab_terminal_tile"),
                        onClick = { activeSheet = LabSheet.TERMINAL },
                    )
                }
            }
            item {
                GlassSurface(
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { activeSheet = LabSheet.STUDIO }
                        .testTag("lab_custom_studio_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(g.accentSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = g.textPrimary, modifier = Modifier.size(20.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (isHi) "कस्टम ऑर्ब व AI मॉडल स्टूडियो" else "Custom Orb & AI Model Studio",
                                style = MaterialTheme.typography.titleMedium,
                                color = g.textPrimary,
                            )
                            Text(
                                text = if (isHi) {
                                    "${AiPersona.entries.size} मॉडल (Vision, Ultron, Friday, Dune, Venom, Spider, Maya…) + अपना बनाएं"
                                } else {
                                    "${AiPersona.entries.size} models (Vision, Ultron, Friday, Dune, Venom, Spider, Maya…) + build yours"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = g.textMuted,
                            )
                        }
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = g.textDim, modifier = Modifier.size(18.dp))
                    }
                }
            }
            item {
                GlassSurface(
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { activeSheet = LabSheet.OCR }
                        .testTag("lab_ocr_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(g.accentSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.DocumentScanner, contentDescription = null, tint = g.textPrimary, modifier = Modifier.size(20.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (isHi) "अक्षर पहचान (Hindi + English OCR)" else "Akshar Pahachan (Devanagari OCR)",
                                style = MaterialTheme.typography.titleMedium,
                                color = g.textPrimary,
                            )
                            Text(
                                text = if (isHi) "फ़ोटो या स्क्रीन से हिंदी व अंग्रेज़ी अक्षर ऑफ़लाइन पढ़ें" else "Offline Devanagari & Latin text scanner via Photo Picker or Screen",
                                style = MaterialTheme.typography.bodySmall,
                                color = g.textMuted,
                            )
                        }
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = g.textDim, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Voice & Offline Row
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LabBentoTile(
                        title = if (isHi) "हिंदी आवाज़" else "Hindi Voices",
                        subtitle = "${if (isHi) state.selectedVoice.nameHi else state.selectedVoice.nameEn} · ${if (state.selectedVoice.gender == HindiVoiceGender.FEMALE) (if (isHi) "महिला" else "F") else (if (isHi) "पुरुष" else "M")}",
                        badge = "${state.installedHindiVoices} TTS",
                        icon = Icons.Rounded.RecordVoiceOver,
                        statusDot = if (state.installedHindiVoices > 0) g.statusConnected else null,
                        modifier = Modifier.weight(1f).testTag("lab_voice_tile"),
                        onClick = { activeSheet = LabSheet.VOICE },
                    )
                    LabBentoTile(
                        title = if (isHi) "ऑफ़लाइन मोड" else "Offline Mode",
                        subtitle = if (state.offlineOnly) (if (isHi) "केवल डिवाइस पर" else "On-device only") else (if (isHi) "स्मार्ट राउटिंग" else "Smart routing"),
                        badge = if (state.offlineOnly) "On" else "Auto",
                        icon = Icons.Rounded.WifiOff,
                        statusDot = if (state.offlineOnly) g.statusWarning else g.statusConnected,
                        modifier = Modifier.weight(1f).testTag("lab_offline_tile"),
                        onClick = { onToggleOffline(!state.offlineOnly) },
                    )
                }
            }

            // Intelligent Tools Grid
            item {
                SectionLabel(if (isHi) "टूल्स" else "Tools")
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LabBentoTile(
                        title = if (isHi) "PDF व डॉक्यूमेंट" else "PDF & Docs",
                        subtitle = if (isHi) "फ़ाइल पढ़कर सारांश लें" else "Analyze PDF, TXT, DOCX",
                        badge = "SAF",
                        icon = Icons.Rounded.Description,
                        modifier = Modifier.weight(1f).testTag("lab_doc_tile"),
                        onClick = onPickDocument,
                    )
                    LabBentoTile(
                        title = if (isHi) "इमेज समझ" else "Vision AI",
                        subtitle = if (isHi) "फ़ोटो से प्रश्न पूछें" else "Pick & inspect photos",
                        badge = "Img",
                        icon = Icons.Rounded.Image,
                        modifier = Modifier.weight(1f).testTag("lab_vision_tile"),
                        onClick = onPickImage,
                    )
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LabBentoTile(
                        title = if (isHi) "कोडिंग असिस्टेंट" else "Coding Studio",
                        subtitle = if (isHi) "कोड लिखें व डिबग करें" else "Code mode & debug",
                        badge = if (state.codingMode) "On" else "Dev",
                        icon = Icons.Rounded.Code,
                        statusDot = if (state.codingMode) g.statusConnected else null,
                        modifier = Modifier.weight(1f).testTag("lab_coding_tile"),
                        onClick = onStartCoding,
                    )
                    LabBentoTile(
                        title = if (isHi) "वेब सर्च" else "Web Search",
                        subtitle = if (isHi) "विकिपीडिया + DuckDuckGo" else "Live HTTPS research",
                        badge = "Web",
                        icon = Icons.Rounded.Search,
                        modifier = Modifier.weight(1f).testTag("lab_search_tile"),
                        onClick = { activeSheet = LabSheet.SEARCH },
                    )
                }
            }

            // Memory, Plugins, Personality
            item {
                SectionLabel(if (isHi) "मेमोरी व प्लगइन्स" else "Memory & Plugins")
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LabBentoTile(
                        title = if (isHi) "मेमोरी वॉल्ट" else "Memory Vault",
                        subtitle = if (isHi) "${state.memories.size} तथ्य याद हैं" else "${state.memories.size} saved facts",
                        badge = "${state.memories.size}",
                        icon = Icons.Rounded.Memory,
                        modifier = Modifier.weight(1f).testTag("lab_memory_tile"),
                        onClick = { activeSheet = LabSheet.MEMORY },
                    )
                    LabBentoTile(
                        title = if (isHi) "प्लगइन व स्किल्स" else "Plugins & Skills",
                        subtitle = if (isHi) "${state.skills.count { it.installed && it.enabled }} सक्रिय" else "${state.skills.count { it.installed && it.enabled }} active",
                        badge = "${state.skills.size}",
                        icon = Icons.Rounded.Extension,
                        modifier = Modifier.weight(1f).testTag("lab_plugins_tile"),
                        onClick = { activeSheet = LabSheet.PLUGINS },
                    )
                }
            }
            item {
                GlassSurface(
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { activeSheet = LabSheet.PERSONA }
                        .testTag("lab_persona_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(g.accentSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Psychology, contentDescription = null, tint = g.textPrimary, modifier = Modifier.size(20.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (isHi) "कस्टम पर्सनैलिटी व वॉयस कमांड" else "Custom Personality & Voice Commands",
                                style = MaterialTheme.typography.titleMedium,
                                color = g.textPrimary,
                            )
                            Text(
                                text = "${state.assistantName} · ${state.customVoiceCount} ${if (isHi) "कस्टम शॉर्टकट" else "voice aliases"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = g.textMuted,
                            )
                        }
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = g.textDim, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Offline Hindi AI Models Summary Card (with honest tok/s speeds)
            item {
                SectionLabel(if (isHi) "ऑफ़लाइन हिंदी AI मॉडल" else "Offline Hindi AI Models")
            }
            item {
                val featuredIds = remember {
                    listOf("qwen2.5-0.5b", "qwen2.5-1.5b", "sarvam-2b-v0.5", "qwen2.5-coder-1.5b")
                }
                val featured = remember {
                    featuredIds.mapNotNull { id -> LocalModelCatalog.ALL_MODELS.firstOrNull { it.id == id } }
                }
                GlassSurface(shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Rounded.SmartToy, contentDescription = null, tint = g.textPrimary, modifier = Modifier.size(18.dp))
                                Text(
                                    text = if (isHi) "${LocalModelCatalog.ALL_MODELS.size} डाउनलोड योग्य मॉडल" else "${LocalModelCatalog.ALL_MODELS.size} Downloadable Models",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = g.textPrimary,
                                )
                            }
                            Text(
                                text = "tok/s",
                                style = MaterialTheme.typography.labelSmall,
                                color = g.textDim,
                            )
                        }
                        featured.forEach { m ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(g.accentSoft)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = m.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = g.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${m.tokPerSecEstimate} (${m.speedLabel}) · Hindi: ${m.hindiRating.label}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = g.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = "${m.downloadSizeMb} MB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = g.textDim,
                                )
                            }
                        }
                        Button(
                            onClick = { context.startActivity(Intent(context, LocalModelHubActivity::class.java)) },
                            colors = ButtonDefaults.buttonColors(containerColor = g.accent, contentColor = g.onAccent),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("lab_browse_offline_models_btn"),
                        ) {
                            Text(if (isHi) "सभी ${LocalModelCatalog.ALL_MODELS.size} मॉडल देखें व डाउनलोड करें" else "Browse & Download All ${LocalModelCatalog.ALL_MODELS.size} Models")
                        }
                    }
                }
            }

            // Native Jarvis Studios
            item {
                SectionLabel(if (isHi) "डिवाइस स्टूडियो" else "Device Studios")
            }
            item {
                val studios = remember(isHi) {
                    listOf(
                        StudioLink(if (isHi) "रूटीन्स" else "Routines", Icons.Rounded.Route, RoutinesActivity::class.java),
                        StudioLink(if (isHi) "वर्कफ़्लो" else "Workflows", Icons.Rounded.AutoAwesome, WorkflowsActivity::class.java),
                        StudioLink(if (isHi) "कॉल AI" else "Call AI", Icons.Rounded.PhoneInTalk, CallAssistantActivity::class.java),
                        StudioLink(if (isHi) "अलर्ट्स" else "Smart Alerts", Icons.Rounded.NotificationsActive, NotificationCenterActivity::class.java),
                        StudioLink(if (isHi) "लोकल AI" else "Local AI Hub", Icons.Rounded.SmartToy, LocalModelHubActivity::class.java),
                        StudioLink(if (isHi) "वॉयस स्टूडियो" else "Voice Studio", Icons.Rounded.GraphicEq, VoiceStudioActivity::class.java),
                        StudioLink(if (isHi) "कर्सर लैब" else "Cursor Lab", Icons.Rounded.TouchApp, CursorStudioActivity::class.java),
                        StudioLink(if (isHi) "ब्राउज़र AI" else "Browser AI", Icons.Rounded.OpenInBrowser, BrowserAssistantActivity::class.java),
                        StudioLink(if (isHi) "डिवाइस" else "Device Intel", Icons.Rounded.Devices, DeviceIntelligenceActivity::class.java),
                        StudioLink(if (isHi) "सुरक्षा" else "Security", Icons.Rounded.Security, SecurityActivity::class.java),
                        StudioLink(if (isHi) "अपडेट्स" else "Updates", Icons.Rounded.SystemUpdate, UpdateActivity::class.java),
                        StudioLink(if (isHi) "सेटिंग्स" else "Settings", Icons.Rounded.Settings, SettingsCategoryActivity::class.java),
                    )
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = 3,
                ) {
                    studios.forEach { link ->
                        GlassSurface(
                            shape = RoundedCornerShape(16.dp),
                            shadowElevation = 2.dp,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 78.dp)
                                .clickable { context.startActivity(Intent(context, link.target)) },
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(link.icon, contentDescription = link.title, tint = g.textPrimary, modifier = Modifier.size(20.dp))
                                Text(
                                    text = link.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = g.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- Adaptive Glass Modal Sheets ----
    if (activeSheet == LabSheet.VOICE) {
        HindiVoiceSheet(
            state = state,
            onSelectVoice = onSelectVoice,
            onSpeedChange = onVoiceSpeedChange,
            onPitchChange = onVoicePitchChange,
            onAutoSpeakChange = onAutoSpeakChange,
            onStopSpeak = onStopSpeak,
            onDismiss = { activeSheet = LabSheet.NONE },
        )
    }
    if (activeSheet == LabSheet.MEMORY) {
        MemoryVaultSheet(
            isHi = isHi,
            memories = state.memories,
            onAdd = onAddMemory,
            onDelete = onDeleteMemory,
            onClearAll = onClearMemories,
            onDismiss = { activeSheet = LabSheet.NONE },
        )
    }
    if (activeSheet == LabSheet.SEARCH) {
        WebSearchSheet(
            isHi = isHi,
            offlineOnly = state.offlineOnly,
            isSearching = state.isSearching,
            response = state.searchResponse,
            onSearch = onRunSearch,
            onSummarize = { q ->
                activeSheet = LabSheet.NONE
                onSummarizeSearch(q)
            },
            onDismiss = { activeSheet = LabSheet.NONE },
        )
    }
    if (activeSheet == LabSheet.PLUGINS) {
        PluginsSheet(
            isHi = isHi,
            skills = state.skills,
            onToggleInstall = onToggleSkillInstall,
            onToggleEnabled = onToggleSkillEnabled,
            onAddCustom = onAddCustomSkill,
            onDismiss = { activeSheet = LabSheet.NONE },
        )
    }
    if (activeSheet == LabSheet.PERSONA) {
        CustomPersonaSheet(
            isHi = isHi,
            currentName = state.assistantName,
            currentInstructions = state.personalityNote,
            onSavePersona = onSavePersonality,
            onAddVoiceCommand = onAddVoiceCommand,
            onDismiss = { activeSheet = LabSheet.NONE },
        )
    }
    if (activeSheet == LabSheet.ISLAND) {
        ScreenIslandSheet(
            isHi = isHi,
            onOpenCursors = { activeSheet = LabSheet.CURSORS },
            onDismiss = { activeSheet = LabSheet.NONE },
        )
    }
    if (activeSheet == LabSheet.CURSORS) {
        CuteCursorSheet(
            isHi = isHi,
            onDismiss = { activeSheet = LabSheet.NONE },
        )
    }
    if (activeSheet == LabSheet.OCR) {
        AksharPahachanSheet(
            isHi = isHi,
            onAskAi = { text ->
                activeSheet = LabSheet.NONE
                onAskAi(text)
            },
            onSpeakText = onSpeakText,
            onDismiss = { activeSheet = LabSheet.NONE },
        )
    }
    if (activeSheet == LabSheet.WAKE) {
        WakeTriggersSheet(
            isHi = isHi,
            onDismiss = { activeSheet = LabSheet.NONE },
        )
    }
    if (activeSheet == LabSheet.STUDIO) {
        CustomStudioSheet(
            isHi = isHi,
            currentPersona = state.persona,
            onSelectPersona = onSelectPersona,
            onApplyCustomOrb = onApplyCustomOrb,
            onApplyCustomModel = onApplyCustomModel,
            onDismiss = { activeSheet = LabSheet.NONE },
        )
    }
    if (activeSheet == LabSheet.TERMINAL) {
        JarvisTerminalSheet(
            state = state,
            onSetTheme = onSelectThemeMode,
            onSetLang = onSelectLanguage,
            onSetOffline = onToggleOffline,
            onSetAutoSpeak = onAutoSpeakChange,
            onSelectPersona = onSelectPersona,
            onApplyCustomOrb = onApplyCustomOrb,
            onApplyCustomModel = onApplyCustomModel,
            onSpeakText = onSpeakText,
            onDismiss = { activeSheet = LabSheet.NONE },
        )
    }
}

private data class StudioLink(val title: String, val icon: ImageVector, val target: Class<*>)

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = GlassTheme.colors.textMuted,
        modifier = Modifier.padding(top = 6.dp, start = 2.dp),
    )
}

@Composable
private fun LabBentoTile(
    title: String,
    subtitle: String,
    badge: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    statusDot: androidx.compose.ui.graphics.Color? = null,
    onClick: () -> Unit,
) {
    val g = GlassTheme.colors
    GlassSurface(
        shape = RoundedCornerShape(18.dp),
        shadowElevation = 2.dp,
        modifier = modifier
            .heightIn(min = 104.dp)
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(g.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = g.textPrimary, modifier = Modifier.size(18.dp))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (statusDot != null) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(statusDot),
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = g.accentSoft,
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = g.textMuted,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = g.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = g.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun monochromeFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = GlassTheme.colors.accent.copy(alpha = 0.65f),
    unfocusedBorderColor = GlassTheme.colors.glassHairline,
    focusedTextColor = GlassTheme.colors.textPrimary,
    unfocusedTextColor = GlassTheme.colors.textPrimary,
    focusedLabelColor = GlassTheme.colors.textPrimary,
    unfocusedLabelColor = GlassTheme.colors.textMuted,
    cursorColor = GlassTheme.colors.accent,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HindiVoiceSheet(
    state: FutureUiState,
    onSelectVoice: (FutureVoicePreset) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onAutoSpeakChange: (Boolean) -> Unit,
    onStopSpeak: () -> Unit,
    onDismiss: () -> Unit,
) {
    val g = GlassTheme.colors
    val isHi = state.isHindiUi
    var genderFilter by remember { mutableStateOf<HindiVoiceGender?>(null) }
    val presets = remember(genderFilter) {
        if (genderFilter == null) HindiVoiceManager.PRESETS
        else HindiVoiceManager.PRESETS.filter { it.gender == genderFilter }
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
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (isHi) "हिंदी आवाज़ें" else "Hindi Voices",
                        style = MaterialTheme.typography.headlineMedium,
                        color = g.textPrimary,
                    )
                    Text(
                        text = if (isHi) {
                            "इंस्टॉल्ड हिंदी TTS: ${state.installedHindiVoices} · सुनने के लिए टैप करें"
                        } else {
                            "Installed Hindi TTS: ${state.installedHindiVoices} · Tap to preview"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = g.textMuted,
                    )
                }
                IconButton(onClick = onStopSpeak) {
                    Icon(Icons.Rounded.Stop, contentDescription = "Stop speaking", tint = g.textPrimary)
                }
            }

            GlassSurface(shape = RoundedCornerShape(14.dp), shadowElevation = 1.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (isHi) "जवाब अपने आप बोलकर सुनाएँ" else "Auto-speak AI replies",
                        style = MaterialTheme.typography.bodyMedium,
                        color = g.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = state.autoSpeak,
                        onCheckedChange = onAutoSpeakChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = g.onAccent,
                            checkedTrackColor = g.accent,
                        ),
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    null to (if (isHi) "सभी" else "All"),
                    HindiVoiceGender.FEMALE to (if (isHi) "महिला" else "Female"),
                    HindiVoiceGender.MALE to (if (isHi) "पुरुष" else "Male"),
                ).forEach { (gender, label) ->
                    FilterChip(
                        selected = genderFilter == gender,
                        onClick = { genderFilter = gender },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = g.chipSelectedFill,
                            selectedLabelColor = g.textPrimary,
                            containerColor = g.chipUnselectedFill,
                            labelColor = g.textMuted,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = genderFilter == gender,
                            borderColor = g.glassHairline,
                            selectedBorderColor = g.accent.copy(alpha = 0.5f),
                        ),
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }

            presets.forEach { preset ->
                val selected = preset.id == state.selectedVoice.id
                GlassSurface(
                    shape = RoundedCornerShape(16.dp),
                    elevated = selected,
                    borderStroke = if (selected) BorderStroke(1.1.dp, g.accent.copy(alpha = 0.55f)) else null,
                    modifier = Modifier.fillMaxWidth().clickable { onSelectVoice(preset) },
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(g.accentSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, tint = g.textPrimary, modifier = Modifier.size(18.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "${if (isHi) preset.nameHi else preset.nameEn} · ${if (isHi) preset.gender.labelHi else preset.gender.labelEn}",
                                style = MaterialTheme.typography.titleMedium,
                                color = g.textPrimary,
                            )
                            Text(
                                text = if (isHi) preset.descriptionHi else preset.descriptionEn,
                                style = MaterialTheme.typography.bodySmall,
                                color = g.textMuted,
                            )
                        }
                        IconButton(onClick = { onSelectVoice(preset) }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Preview voice", tint = g.textPrimary)
                        }
                    }
                }
            }

            Column {
                Text(
                    text = "${if (isHi) "बोलने की गति" else "Speech Speed"}: ${"%.2f".format(state.voiceSpeed)}x",
                    style = MaterialTheme.typography.labelMedium,
                    color = g.textMuted,
                )
                Slider(
                    value = state.voiceSpeed,
                    onValueChange = onSpeedChange,
                    valueRange = 0.7f..1.4f,
                    colors = SliderDefaults.colors(
                        thumbColor = g.accent,
                        activeTrackColor = g.accent,
                        inactiveTrackColor = g.glassHairline,
                    ),
                )
                Text(
                    text = "${if (isHi) "पिच ट्यूनिंग" else "Pitch Offset"}: ${"%.2f".format(state.voicePitchOffset)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = g.textMuted,
                )
                Slider(
                    value = state.voicePitchOffset,
                    onValueChange = onPitchChange,
                    valueRange = -0.25f..0.25f,
                    colors = SliderDefaults.colors(
                        thumbColor = g.accent,
                        activeTrackColor = g.accent,
                        inactiveTrackColor = g.glassHairline,
                    ),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MemoryVaultSheet(
    isHi: Boolean,
    memories: List<MemoryStore.Item>,
    onAdd: (String, Boolean) -> Unit,
    onDelete: (MemoryStore.Item) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val g = GlassTheme.colors
    var text by remember { mutableStateOf("") }
    var isStyle by remember { mutableStateOf(false) }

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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (isHi) "मेमोरी वॉल्ट" else "Memory Vault",
                style = MaterialTheme.typography.headlineMedium,
                color = g.textPrimary,
            )
            Text(
                text = if (isHi) {
                    "यहाँ सेव तथ्य ऑर्ब के हेक्सागन नोड्स पर भी दिखते हैं।"
                } else {
                    "Saved memories sync live to the Orb's hex nodes."
                },
                style = MaterialTheme.typography.bodySmall,
                color = g.textMuted,
            )
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(if (isHi) "याद रखने योग्य बात..." else "Add a memory or preference…") },
                shape = RoundedCornerShape(14.dp),
                colors = monochromeFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = isStyle,
                    onClick = { isStyle = !isStyle },
                    label = { Text(if (isHi) "बोलने की शैली" else "Style pref") },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = {
                        if (text.isNotBlank()) {
                            onAdd(text, isStyle)
                            text = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = g.accent, contentColor = g.onAccent),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text(if (isHi) "जोड़ें" else "Save")
                }
            }

            if (memories.isEmpty()) {
                Text(
                    text = if (isHi) "अभी कोई मेमोरी नहीं है।" else "No memories yet. Say 'remember ...' in chat.",
                    style = MaterialTheme.typography.bodySmall,
                    color = g.textDim,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                memories.forEach { item ->
                    GlassSurface(shape = RoundedCornerShape(14.dp), shadowElevation = 1.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.bodyMedium, color = g.textPrimary)
                                Text(item.detail, style = MaterialTheme.typography.labelSmall, color = g.textDim)
                            }
                            IconButton(onClick = { onDelete(item) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete memory", tint = g.textMuted)
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = onClearAll,
                    border = BorderStroke(0.8.dp, g.glassHairline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(if (isHi) "सारी मेमोरी साफ़ करें" else "Clear All Memories")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WebSearchSheet(
    isHi: Boolean,
    offlineOnly: Boolean,
    isSearching: Boolean,
    response: SearchResponse?,
    onSearch: (String, Boolean) -> Unit,
    onSummarize: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val g = GlassTheme.colors
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var offlineToggle by remember { mutableStateOf(offlineOnly) }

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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (isHi) "वेब सर्च" else "Web Search",
                style = MaterialTheme.typography.headlineMedium,
                color = g.textPrimary,
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(if (isHi) "क्या खोजना चाहते हैं?" else "Search Wikipedia, DuckDuckGo or memory…") },
                shape = RoundedCornerShape(14.dp),
                colors = monochromeFieldColors(),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = offlineToggle,
                    onClick = { offlineToggle = !offlineToggle },
                    label = { Text(if (isHi) "ऑफ़लाइन मेमोरी" else "Offline only") },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = { onSearch(query, offlineToggle) },
                    enabled = !isSearching && query.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = g.accent, contentColor = g.onAccent),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    if (isSearching) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 1.8.dp, color = g.onAccent)
                    } else {
                        Icon(Icons.Rounded.Search, contentDescription = null)
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(if (isHi) "खोजें" else "Search")
                }
            }
            if (response != null) {
                Text(response.statusNote, style = MaterialTheme.typography.labelSmall, color = g.textMuted)
                if (response.results.isNotEmpty() && !offlineToggle) {
                    OutlinedButton(
                        onClick = { onSummarize(response.query) },
                        border = BorderStroke(0.8.dp, g.glassHairline),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (isHi) "AI से सारांश बनवाएँ" else "Summarize with AI")
                    }
                }
                response.results.forEach { res ->
                    GlassSurface(
                        shape = RoundedCornerShape(14.dp),
                        shadowElevation = 1.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !res.url.isNullOrBlank()) {
                                val u = res.url
                                if (!u.isNullOrBlank() && u.startsWith("https://")) {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) }
                                }
                            },
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(res.title, style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                            Text(res.snippet, style = MaterialTheme.typography.bodySmall, color = g.textMuted)
                            Text(res.source, style = MaterialTheme.typography.labelSmall, color = g.textDim)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PluginsSheet(
    isHi: Boolean,
    skills: List<JarvisSkill>,
    onToggleInstall: (String, Boolean) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onAddCustom: (String, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val g = GlassTheme.colors
    var name by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }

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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (isHi) "प्लगइन व स्किल्स" else "Plugins & Skills",
                style = MaterialTheme.typography.headlineMedium,
                color = g.textPrimary,
            )
            skills.forEach { skill ->
                GlassSurface(shape = RoundedCornerShape(14.dp), shadowElevation = 1.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(skill.name, style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                            Text(skill.description, style = MaterialTheme.typography.bodySmall, color = g.textMuted)
                            Text("${skill.category} · v${skill.version}", style = MaterialTheme.typography.labelSmall, color = g.textDim)
                        }
                        if (!skill.installed) {
                            OutlinedButton(
                                onClick = { onToggleInstall(skill.id, true) },
                                border = BorderStroke(0.8.dp, g.glassHairline),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(if (isHi) "जोड़ें" else "Add")
                            }
                        } else {
                            Switch(
                                checked = skill.enabled,
                                onCheckedChange = { onToggleEnabled(skill.id, it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = g.onAccent,
                                    checkedTrackColor = g.accent,
                                ),
                            )
                        }
                    }
                }
            }

            SectionLabel(if (isHi) "कस्टम प्लगइन बनाएँ" else "Create Custom Plugin")
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(if (isHi) "प्लगइन का नाम" else "Plugin name") },
                shape = RoundedCornerShape(14.dp),
                colors = monochromeFieldColors(),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text(if (isHi) "सिस्टम निर्देश" else "System prompt instruction") },
                shape = RoundedCornerShape(14.dp),
                colors = monochromeFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onAddCustom(name, "User custom plugin", prompt)
                        name = ""
                        prompt = ""
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = g.accent, contentColor = g.onAccent),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(if (isHi) "सेव करें" else "Create Plugin")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomPersonaSheet(
    isHi: Boolean,
    currentName: String,
    currentInstructions: String,
    onSavePersona: (String, String) -> Unit,
    onAddVoiceCommand: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val g = GlassTheme.colors
    var name by remember(currentName) { mutableStateOf(currentName) }
    var note by remember(currentInstructions) { mutableStateOf(currentInstructions) }
    var heard by remember { mutableStateOf("") }
    var means by remember { mutableStateOf("") }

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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (isHi) "पर्सनैलिटी व वॉयस कमांड" else "Personality & Voice Commands",
                style = MaterialTheme.typography.headlineMedium,
                color = g.textPrimary,
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(if (isHi) "सहायक का नाम" else "Assistant Name") },
                shape = RoundedCornerShape(14.dp),
                colors = monochromeFieldColors(),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text(if (isHi) "व्यवहार निर्देश" else "Personality & tone instructions") },
                shape = RoundedCornerShape(14.dp),
                colors = monochromeFieldColors(),
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
            )
            Button(
                onClick = { onSavePersona(name, note) },
                colors = ButtonDefaults.buttonColors(containerColor = g.accent, contentColor = g.onAccent),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(if (isHi) "पर्सनैलिटी सेव करें" else "Save Personality")
            }

            SectionLabel(if (isHi) "कस्टम वॉयस शॉर्टकट" else "Custom Voice Alias")
            OutlinedTextField(
                value = heard,
                onValueChange = { heard = it },
                label = { Text(if (isHi) "जब आप बोलें…" else "When you say…") },
                shape = RoundedCornerShape(14.dp),
                colors = monochromeFieldColors(),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            OutlinedTextField(
                value = means,
                onValueChange = { means = it },
                label = { Text(if (isHi) "मतलब…" else "It means…") },
                shape = RoundedCornerShape(14.dp),
                colors = monochromeFieldColors(),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            OutlinedButton(
                onClick = {
                    if (heard.isNotBlank() && means.isNotBlank()) {
                        onAddVoiceCommand(heard, means)
                        heard = ""
                        means = ""
                    }
                },
                border = BorderStroke(0.8.dp, g.glassHairline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(if (isHi) "जोड़ें" else "Save Voice Command")
            }
        }
    }
}
