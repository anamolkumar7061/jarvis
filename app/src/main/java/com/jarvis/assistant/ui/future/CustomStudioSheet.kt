package com.jarvis.assistant.ui.future

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

private enum class StudioTab { ORB, MODEL }

/**
 * Creator Studio: Build your own Custom Orb designs (with live interactive 3D preview)
 * and your own Custom AI Models / Personas alongside all 12 built-in personas
 * (JARVIS, FRIDAY, ULTRON, VISION, DUNE, VENOM, SPIDER, MAYA, EDITH, KAREN, VERONICA, DUM-E).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CustomStudioSheet(
    isHi: Boolean,
    currentPersona: AiPersona,
    onSelectPersona: (AiPersona) -> Unit,
    onApplyCustomOrb: (CustomOrbDesign?) -> Unit,
    onApplyCustomModel: (CustomAiModel?) -> Unit,
    onDismiss: () -> Unit,
) {
    val g = GlassTheme.colors
    val context = LocalContext.current

    var tab by remember { mutableStateOf(StudioTab.ORB) }
    var savedOrbs by remember { mutableStateOf(CustomStudioStore.loadOrbs(context)) }
    var savedModels by remember { mutableStateOf(CustomStudioStore.loadModels(context)) }
    var activeOrbId by remember { mutableStateOf(CustomStudioStore.activeOrbId(context)) }
    var activeModelId by remember { mutableStateOf(CustomStudioStore.activeModelId(context)) }

    // Orb builder fields
    var orbName by remember { mutableStateOf("") }
    var orbEngine by remember { mutableStateOf(OrbEngine.DIVE) }
    var orbSpeed by remember { mutableFloatStateOf(1.1f) }
    var orbScale by remember { mutableFloatStateOf(1.0f) }
    var orbSpike by remember { mutableFloatStateOf(0.14f) }

    // Model builder fields
    var modelName by remember { mutableStateOf("") }
    var modelTagline by remember { mutableStateOf("") }
    var modelPrompt by remember { mutableStateOf("") }
    var modelBasePersona by remember { mutableStateOf(currentPersona) }
    var modelVoiceSpeed by remember { mutableFloatStateOf(1.0f) }

    val previewOrb = remember(orbName, orbEngine, orbSpeed, orbScale, orbSpike) {
        CustomOrbDesign(
            id = "preview",
            name = orbName.ifBlank { "Preview" },
            baseEngineId = orbEngine.id,
            speedMultiplier = orbSpeed,
            ringScale = orbScale,
            spike = orbSpike,
        )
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
            Text(
                text = if (isHi) "क्रिएटर स्टूडियो — ऑर्ब व AI मॉडल" else "Creator Studio — Orbs & AI Models",
                style = MaterialTheme.typography.headlineMedium,
                color = g.textPrimary,
            )

            // Tab Switch
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Triple(StudioTab.ORB, if (isHi) "अपना ऑर्ब बनाएं" else "Build Orb", Icons.Rounded.AutoAwesome),
                    Triple(StudioTab.MODEL, if (isHi) "अपना मॉडल बनाएं" else "Build AI Model", Icons.Rounded.Psychology),
                ).forEach { (item, label, icon) ->
                    val selected = tab == item
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) g.accent else g.accentSoft,
                        border = BorderStroke(0.8.dp, if (selected) g.accent else g.glassHairline),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clickable { tab = item }
                            .testTag("studio_tab_${item.name.lowercase()}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(icon, contentDescription = null, tint = if (selected) g.onAccent else g.textMuted, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(label, style = MaterialTheme.typography.labelMedium, color = if (selected) g.onAccent else g.textPrimary)
                        }
                    }
                }
            }

            if (tab == StudioTab.ORB) {
                // Live interactive preview
                GlassSurface(shape = RoundedCornerShape(22.dp)) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(210.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        UnifiedOrbView(
                            persona = currentPersona,
                            engine = orbEngine,
                            state = OrbState.IDLE,
                            autoDive = false,
                            zoomRequest = 0.25f,
                            memories = emptyList(),
                            onTapNextPersona = {
                                val list = AiPersona.entries
                                onSelectPersona(list[(list.indexOf(currentPersona) + 1) % list.size])
                            },
                            onMemoryNodeClick = {},
                            customOrb = previewOrb,
                        )
                    }
                }

                OutlinedTextField(
                    value = orbName,
                    onValueChange = { orbName = it },
                    label = { Text(if (isHi) "नए ऑर्ब का नाम (उदा. Nova Core)" else "Custom Orb Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = studioFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("custom_orb_name_input"),
                )

                Text(if (isHi) "बेस इंजन चुनें" else "Base Engine", style = MaterialTheme.typography.labelMedium, color = g.textMuted)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OrbEngine.entries.forEach { eng ->
                        FilterChip(
                            selected = orbEngine == eng,
                            onClick = { orbEngine = eng },
                            label = { Text(if (isHi) eng.labelHi else eng.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = g.chipSelectedFill,
                                selectedLabelColor = g.textPrimary,
                                containerColor = g.chipUnselectedFill,
                                labelColor = g.textMuted,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = orbEngine == eng,
                                borderColor = g.glassHairline,
                                selectedBorderColor = g.accent.copy(alpha = 0.5f),
                            ),
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }

                StudioSlider(if (isHi) "गति (Speed)" else "Spin Speed", orbSpeed, 0.4f..2.2f, "${"%.1f".format(orbSpeed)}×") { orbSpeed = it }
                StudioSlider(if (isHi) "आकार (Scale)" else "Ring Scale", orbScale, 0.72f..1.3f, "${(orbScale * 100).toInt()}%") { orbScale = it }
                StudioSlider(if (isHi) "ज्यामितीय तीव्रता (Spike)" else "Geometric Spike", orbSpike, 0f..0.4f, "${(orbSpike * 100).toInt()}%") { orbSpike = it }

                Button(
                    onClick = {
                        val clean = orbName.trim().ifBlank { "${orbEngine.label} Custom" }
                        val created = CustomOrbDesign(
                            name = clean,
                            baseEngineId = orbEngine.id,
                            speedMultiplier = orbSpeed,
                            ringScale = orbScale,
                            spike = orbSpike,
                        )
                        CustomStudioStore.saveOrb(context, created)
                        CustomStudioStore.setActiveOrbId(context, created.id)
                        savedOrbs = CustomStudioStore.loadOrbs(context)
                        activeOrbId = created.id
                        orbName = ""
                        onApplyCustomOrb(created)
                        Toast.makeText(context, if (isHi) "ऑर्ब '$clean' सक्रिय!" else "Orb '$clean' activated!", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = g.accent, contentColor = g.onAccent),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_custom_orb_btn"),
                ) {
                    Text(if (isHi) "ऑर्ब सेव व सक्रिय करें" else "Save & Activate Orb")
                }

                if (savedOrbs.isNotEmpty()) {
                    Text(if (isHi) "आपके बनाए ऑर्ब (${savedOrbs.size})" else "Your Custom Orbs (${savedOrbs.size})", style = MaterialTheme.typography.labelMedium, color = g.textMuted)
                    savedOrbs.forEach { orb ->
                        val active = orb.id == activeOrbId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) g.chipSelectedFill else g.accentSoft)
                                .clickable {
                                    CustomStudioStore.setActiveOrbId(context, orb.id)
                                    activeOrbId = orb.id
                                    onApplyCustomOrb(orb)
                                }
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(orb.name, style = MaterialTheme.typography.titleSmall, color = g.textPrimary)
                                Text(
                                    "${orb.engine.label} · ${"%.1f".format(orb.speedMultiplier)}× · ${(orb.ringScale * 100).toInt()}%",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = g.textMuted,
                                )
                            }
                            IconButton(
                                onClick = {
                                    CustomStudioStore.deleteOrb(context, orb.id)
                                    savedOrbs = CustomStudioStore.loadOrbs(context)
                                    if (active) {
                                        activeOrbId = null
                                        onApplyCustomOrb(null)
                                    }
                                },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete orb", tint = g.textMuted)
                            }
                        }
                    }
                }
            } else {
                // Built-in 12 AI Models Showcase
                Text(
                    text = if (isHi) "12 इनबिल्ट AI मॉडल (टैप करके बदलें)" else "12 Built-in AI Models (Tap to activate)",
                    style = MaterialTheme.typography.labelMedium,
                    color = g.textMuted,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AiPersona.entries.forEach { p ->
                        FilterChip(
                            selected = p == currentPersona,
                            onClick = { onSelectPersona(p) },
                            label = { Text(p.displayName) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = g.chipSelectedFill,
                                selectedLabelColor = g.textPrimary,
                                containerColor = g.chipUnselectedFill,
                                labelColor = g.textMuted,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = p == currentPersona,
                                borderColor = g.glassHairline,
                                selectedBorderColor = g.accent.copy(alpha = 0.5f),
                            ),
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }

                // Create custom model form
                OutlinedTextField(
                    value = modelName,
                    onValueChange = { modelName = it },
                    label = { Text(if (isHi) "नए AI मॉडल का नाम (उदा. SHAKTI / ARIA)" else "Custom AI Model Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = studioFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("custom_model_name_input"),
                )
                OutlinedTextField(
                    value = modelTagline,
                    onValueChange = { modelTagline = it },
                    label = { Text(if (isHi) "संक्षिप्त परिचय (उदा. मेरा कोडिंग गुरु)" else "Short tagline") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = studioFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = modelPrompt,
                    onValueChange = { modelPrompt = it },
                    label = { Text(if (isHi) "सिस्टम निर्देश (यह AI कैसा बोले व काम करे)" else "System prompt & behavior") },
                    minLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    colors = studioFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("custom_model_prompt_input"),
                )
                Text(if (isHi) "बेस ऑर्ब ज्यामिति" else "Linked Orb Style", style = MaterialTheme.typography.labelMedium, color = g.textMuted)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AiPersona.entries.forEach { p ->
                        FilterChip(
                            selected = modelBasePersona == p,
                            onClick = { modelBasePersona = p },
                            label = { Text(p.displayName) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = g.chipSelectedFill,
                                selectedLabelColor = g.textPrimary,
                                containerColor = g.chipUnselectedFill,
                                labelColor = g.textMuted,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = modelBasePersona == p,
                                borderColor = g.glassHairline,
                                selectedBorderColor = g.accent.copy(alpha = 0.5f),
                            ),
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
                StudioSlider(if (isHi) "आवाज़ की गति" else "Voice Speed", modelVoiceSpeed, 0.75f..1.35f, "${"%.2f".format(modelVoiceSpeed)}×") { modelVoiceSpeed = it }

                Button(
                    onClick = {
                        val cleanName = modelName.trim()
                        if (cleanName.isBlank()) {
                            Toast.makeText(context, if (isHi) "कृपया मॉडल का नाम लिखें" else "Enter a model name", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        val created = CustomAiModel(
                            name = cleanName,
                            tagline = modelTagline.trim().ifBlank { "Custom personal AI" },
                            systemPrompt = modelPrompt.trim().ifBlank { "You are $cleanName, a sharp helpful personal AI assistant." },
                            basePersonaId = modelBasePersona.id,
                            voiceSpeed = modelVoiceSpeed,
                        )
                        CustomStudioStore.saveModel(context, created)
                        CustomStudioStore.setActiveModelId(context, created.id)
                        savedModels = CustomStudioStore.loadModels(context)
                        activeModelId = created.id
                        modelName = ""
                        modelTagline = ""
                        modelPrompt = ""
                        onApplyCustomModel(created)
                        Toast.makeText(context, if (isHi) "'$cleanName' सक्रिय हो गया!" else "'$cleanName' activated!", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = g.accent, contentColor = g.onAccent),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_custom_model_btn"),
                ) {
                    Text(if (isHi) "मॉडल सेव व सक्रिय करें" else "Save & Activate Model")
                }

                if (savedModels.isNotEmpty()) {
                    Text(if (isHi) "आपके बनाए AI मॉडल (${savedModels.size})" else "Your Custom Models (${savedModels.size})", style = MaterialTheme.typography.labelMedium, color = g.textMuted)
                    savedModels.forEach { m ->
                        val active = m.id == activeModelId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) g.chipSelectedFill else g.accentSoft)
                                .clickable {
                                    CustomStudioStore.setActiveModelId(context, m.id)
                                    activeModelId = m.id
                                    onApplyCustomModel(m)
                                }
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(m.name, style = MaterialTheme.typography.titleSmall, color = g.textPrimary)
                                Text(m.tagline, style = MaterialTheme.typography.bodySmall, color = g.textMuted)
                            }
                            IconButton(
                                onClick = {
                                    CustomStudioStore.deleteModel(context, m.id)
                                    savedModels = CustomStudioStore.loadModels(context)
                                    if (active) {
                                        activeModelId = null
                                        onApplyCustomModel(null)
                                    }
                                },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete model", tint = g.textMuted)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    readout: String,
    onChange: (Float) -> Unit,
) {
    val g = GlassTheme.colors
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = g.textMuted)
            Text(readout, style = MaterialTheme.typography.labelSmall, color = g.textDim)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = g.accent, activeTrackColor = g.accent, inactiveTrackColor = g.accentSoft),
        )
    }
}

@Composable
private fun studioFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = GlassTheme.colors.accent.copy(alpha = 0.55f),
    unfocusedBorderColor = GlassTheme.colors.glassHairline,
    focusedContainerColor = GlassTheme.colors.glassFillTop,
    unfocusedContainerColor = GlassTheme.colors.glassFillBottom,
    focusedTextColor = GlassTheme.colors.textPrimary,
    unfocusedTextColor = GlassTheme.colors.textPrimary,
    cursorColor = GlassTheme.colors.accent,
)
