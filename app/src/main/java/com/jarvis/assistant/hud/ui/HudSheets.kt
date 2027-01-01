package com.jarvis.assistant.hud.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.hud.FileActionService
import com.jarvis.assistant.hud.FileDetailsReport
import com.jarvis.assistant.hud.HudTelemetry
import com.jarvis.assistant.hud.ListeningMode
import com.jarvis.assistant.hud.ManagedFileInfo
import com.jarvis.assistant.hud.PersonalityMode
import com.jarvis.assistant.hud.TrashedFileMeta

/**
 * 9 Personality Mode selector with live accent ring preview, greeting line,
 * TTS pitch/rate profile, "HEAR VOICE" button, and "ACTIVATE" persistence button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModesBottomSheet(
    activeMode: PersonalityMode,
    onHearVoice: (PersonalityMode) -> Unit,
    onActivate: (PersonalityMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            Text("PERSONALITY MODES", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(4.dp))
            Text(
                PersonalityMode.AFFILIATION_DISCLAIMER,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(PersonalityMode.entries) { mode ->
                    val isActive = mode == activeMode
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = mode.surfaceColor.copy(alpha = 0.72f),
                        border = BorderStroke(
                            width = if (isActive) 2.dp else 1.dp,
                            color = if (isActive) mode.primaryColor else mode.primaryColor.copy(alpha = 0.25f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mode_card_${mode.id}"),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(mode.primaryColor.copy(alpha = 0.16f))
                                        .border(2.dp, mode.primaryColor, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        mode.shortCode,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = mode.primaryColor,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            mode.displayName,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = mode.primaryColor,
                                        )
                                        if (isActive) {
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                "ACTIVE",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color(0xFF05080B),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(mode.primaryColor)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    Text(mode.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "“${mode.greeting}”",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                mode.voiceProfileLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = mode.secondaryColor,
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = { onHearVoice(mode) },
                                    border = BorderStroke(1.dp, mode.primaryColor.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("hear_voice_${mode.id}"),
                                ) {
                                    Icon(Icons.Rounded.RecordVoiceOver, contentDescription = "Hear voice", tint = mode.primaryColor, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("HEAR VOICE", color = mode.primaryColor, style = MaterialTheme.typography.labelMedium)
                                }
                                Button(
                                    onClick = { onActivate(mode) },
                                    colors = ButtonDefaults.buttonColors(containerColor = mode.primaryColor, contentColor = Color(0xFF05080B)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("activate_mode_${mode.id}"),
                                ) {
                                    Text(if (isActive) "ACTIVATED" else "ACTIVATE", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * TOOLS panel showing live SYSTEM REPORT (POWER %, MEMORY %, LINK, LANGUAGE),
 * 3 Listening Modes (ON / QUIET / SHAKE), privacy/overlay toggles, Clear Data,
 * and quick navigation into existing Jarvis modules (Offline Hub, Updates, Security, Settings).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsBottomSheet(
    state: HudUiState,
    onSelectListeningMode: (ListeningMode) -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
    onToggleOfflineFirst: (Boolean) -> Unit,
    onToggleHideRecents: (Boolean) -> Unit,
    onToggleAutoClearClipboard: (Boolean) -> Unit,
    onOpenFiles: () -> Unit,
    onRequestClearData: () -> Unit,
    onOpenOfflineHub: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val tele: HudTelemetry = state.telemetry
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("TOOLS · SYSTEM REPORT", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)

            // SYSTEM REPORT Grid
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        ReportMetric("POWER", "${tele.batteryPercent}%${if (tele.isCharging) " ⚡" else ""}", Modifier.weight(1f))
                        ReportMetric("MEMORY", "${tele.memoryUsedPercent}%", Modifier.weight(1f))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        ReportMetric("LINK", if (tele.online) "ONLINE" else "OFFLINE", Modifier.weight(1f))
                        ReportMetric("LANGUAGE", tele.languageLabel, Modifier.weight(1f))
                    }
                    Text(
                        "RAM Free: ${tele.availableRamMb} MB / ${tele.totalRamMb} MB · Offline QA Cache: ${state.qaCacheCount} item(s)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 3 Listening Modes
            Text("LISTENING MODE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ListeningMode.entries.forEach { lm ->
                    val selected = state.prefs.listeningMode == lm
                    Surface(
                        onClick = { onSelectListeningMode(lm) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("listening_mode_${lm.id}"),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                            Text(
                                lm.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
            Text(
                "${state.prefs.listeningMode.shortDescription} (${state.prefs.listeningMode.batteryPolicy})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Quick Toggles (Privacy & Overlay)
            Text("PRIVACY & OVERLAY", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ToggleRow("Pass-Through Overlay", "HUD ring & transcript over any app", state.prefs.overlayEnabled, "toggle_overlay", onToggleOverlay)
            ToggleRow("Offline-First Engine", "Prefer local tasks, notes, math & QA cache", state.prefs.offlineFirst, "toggle_offline_first", onToggleOfflineFirst)
            ToggleRow("Hide Recents Preview (FLAG_SECURE)", "Mask screenshots & app switcher thumbnail", state.prefs.hideRecentsSecure, "toggle_flag_secure", onToggleHideRecents)
            ToggleRow("Auto-Clear Clipboard", "Wipe clipboard shortly after pasting", state.prefs.autoClearClipboard, "toggle_auto_clipboard", onToggleAutoClearClipboard)

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Existing Modules & Files
            Text("MODULES & ACTIONS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickNavButton("Files & Trash", Icons.Rounded.FolderOpen, onOpenFiles, "nav_files_sheet", Modifier.weight(1f))
                QuickNavButton("Model Hub", Icons.Rounded.Tune, onOpenOfflineHub, "nav_model_hub", Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickNavButton("Updates", Icons.Rounded.SystemUpdateAlt, onOpenUpdates, "nav_updates", Modifier.weight(1f))
                QuickNavButton("Security", Icons.Rounded.Security, onOpenSecurity, "nav_security", Modifier.weight(1f))
            }
            OutlinedButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("nav_all_settings"),
            ) {
                Icon(Icons.Rounded.Settings, contentDescription = "All settings", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open Full Jarvis Settings & Studios")
            }

            // Secure wipe
            Button(
                onClick = onRequestClearData,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("clear_my_data_button"),
            ) {
                Icon(Icons.Rounded.DeleteForever, contentDescription = "Clear my data", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("CLEAR MY DATA")
            }
        }
    }
}

@Composable
private fun ReportMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange, modifier = Modifier.testTag(tag))
    }
}

@Composable
private fun QuickNavButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(tag),
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

/**
 * FileActionService sheet: Open (FileProvider), File details, Compress (.zip / SAF),
 * Undo delete (moves to app-scoped trash), and Trash restore tab.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesBottomSheet(
    files: List<ManagedFileInfo>,
    trash: List<TrashedFileMeta>,
    onImportSaf: () -> Unit,
    onCreateNoteFile: () -> Unit,
    onCompressViaSaf: () -> Unit,
    onOpen: (ManagedFileInfo) -> Unit,
    onDetails: (ManagedFileInfo) -> Unit,
    onCompress: (ManagedFileInfo) -> Unit,
    onDeleteToTrash: (ManagedFileInfo) -> Unit,
    onRestore: (TrashedFileMeta) -> Unit,
    onEmptyTrash: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var tab by remember { mutableIntStateOf(0) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            Text("FILES & UNDO DELETE", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onImportSaf,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("import_saf_button"),
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = "Import file", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Import", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onCreateNoteFile,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("export_notes_file_button"),
                ) {
                    Icon(Icons.Rounded.NoteAdd, contentDescription = "Save note file", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Note File", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onCompressViaSaf,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("saf_zip_button"),
                ) {
                    Icon(Icons.Rounded.Archive, contentDescription = "SAF zip", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("SAF Zip", style = MaterialTheme.typography.labelMedium)
                }
            }
            Spacer(Modifier.height(10.dp))
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Files (${files.size})") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Trash (${trash.size})") })
            }
            Spacer(Modifier.height(10.dp))

            if (tab == 0) {
                if (files.isEmpty()) {
                    Text(
                        "No files yet. Tap Import (SAF) or Note File to create one.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(files, key = { it.file.absolutePath }) { f ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.background,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(f.displayName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                                        Text("${f.formattedSize} · ${f.mimeType}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { onOpen(f) }) {
                                        Icon(Icons.Rounded.OpenInNew, contentDescription = "Open file", tint = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(onClick = { onDetails(f) }) {
                                        Icon(Icons.Rounded.Info, contentDescription = "File details", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { onCompress(f) }) {
                                        Icon(Icons.Rounded.Archive, contentDescription = "Compress to zip", tint = MaterialTheme.colorScheme.secondary)
                                    }
                                    IconButton(onClick = { onDeleteToTrash(f) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Move to trash", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (trash.isNotEmpty()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onEmptyTrash) {
                            Text("Empty Trash", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                if (trash.isEmpty()) {
                    Text(
                        "Trash is empty. Deleted files stay here so you can undo delete.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(trash, key = { it.trashName }) { item ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.background,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.displayName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                                        Text("${FileActionService.formatSize(item.sizeBytes)} · ${item.mimeType}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Button(
                                        onClick = { onRestore(item) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Icon(Icons.Rounded.RestoreFromTrash, contentDescription = "Restore file", modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Restore", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FileDetailsDialog(report: FileDetailsReport, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("File Details") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Name: ${report.displayName}", style = MaterialTheme.typography.bodyMedium)
                Text("Size: ${report.formattedSize} (${report.sizeBytes} bytes)", style = MaterialTheme.typography.bodySmall)
                Text("Type: ${report.mimeType}", style = MaterialTheme.typography.bodySmall)
                Text("Modified: ${report.lastModified}", style = MaterialTheme.typography.bodySmall)
                Text("Scope: ${report.location} (app-private)", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
fun ClearDataConfirmDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Clear all local data?") },
        text = {
            Text(
                "This securely wipes DataStore preferences, offline QA cache, notes, app-scoped files/trash, MemoryStore, clipboard, diagnostic logs, and stored API keys.",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
            ) { Text("Wipe Data") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
