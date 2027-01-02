package com.jarvis.assistant.ui.future

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.jarvis.assistant.Settings
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.hud.HudOverlayService
import com.jarvis.assistant.service.JarvisService
import com.jarvis.assistant.voice.WakeTriggerConfig
import com.jarvis.assistant.voice.WakeTriggerStore

/**
 * Multi-Trigger Wake & 24x7 Always-On Permissions Hub.
 * Supports Clap / Double-Clap, Whistle, Shake, Hey Jarvis / custom wake phrases,
 * Boot Auto-Start, Battery Exemption, and 1-tap permission grants.
 */
@SuppressLint("BatteryLife")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WakeTriggersSheet(
    isHi: Boolean,
    onDismiss: () -> Unit,
) {
    val g = GlassTheme.colors
    val context = LocalContext.current
    val settings = remember { Settings(context) }

    var cfg by remember { mutableStateOf(WakeTriggerStore.load(context)) }
    var primaryPhrase by remember { mutableStateOf(settings.customWakePhrase) }
    var newAlias by remember { mutableStateOf("") }
    var startOnBoot by remember { mutableStateOf(settings.startOnBoot) }
    var serviceRunning by remember { mutableStateOf(JarvisService.running) }
    var permTick by remember { mutableStateOf(0) }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permTick++
        if (serviceRunning) {
            runCatching { JarvisService.startIfSwitchedOn(context) }
        }
    }

    fun applyCfg(next: WakeTriggerConfig) {
        cfg = next
        WakeTriggerStore.save(context, next)
        if (JarvisService.running) {
            runCatching {
                context.startService(
                    Intent(context, JarvisService::class.java).setAction(JarvisService.ACTION_WAKE_SETTINGS)
                )
            }
        }
    }

    val hasMic = remember(permTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    val hasNotif = remember(permTick) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val hasPhone = remember(permTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    }
    val hasBatteryExempt = remember(permTick) {
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true
    }
    val hasOverlay = remember(permTick) { HudOverlayService.canDraw(context) }
    val hasA11y = JarvisAccessibilityService.instance != null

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
                text = if (isHi) "24×7 जगाने के ट्रिगर व अनुमतियाँ" else "24×7 Wake Triggers & Permissions",
                style = MaterialTheme.typography.headlineMedium,
                color = g.textPrimary,
            )
            Text(
                text = if (isHi) {
                    "ताली, सीटी, शेक, Hey Jarvis या अपने कस्टम कमांड से जगाएं। Android बैटरी रोक से बचने के लिए नीचे अनुमतियाँ दें।"
                } else {
                    "Wake via Clap, Whistle, Shake, Hey Jarvis, or custom phrases. Grant permissions below for reliable 24×7 foreground listening."
                },
                style = MaterialTheme.typography.bodySmall,
                color = g.textMuted,
            )

            // 24x7 Always-On Service Control
            GlassSurface(shape = RoundedCornerShape(18.dp), elevated = true) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier.size(8.dp).clip(CircleShape)
                                    .background(if (serviceRunning) g.statusConnected else g.statusWarning)
                            )
                            Column {
                                Text(
                                    text = if (isHi) "24 घंटे बैकग्राउंड सेवा" else "24×7 Always-On Service",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = g.textPrimary,
                                )
                                Text(
                                    text = if (serviceRunning) (if (isHi) "सक्रिय (सुन रहा है)" else "Running in foreground") else (if (isHi) "बंद है" else "Stopped"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = g.textMuted,
                                )
                            }
                        }
                        Switch(
                            checked = serviceRunning,
                            onCheckedChange = { enable ->
                                settings.switchedOn = enable
                                if (enable) {
                                    if (!hasMic) {
                                        val req = buildList {
                                            add(Manifest.permission.RECORD_AUDIO)
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                add(Manifest.permission.POST_NOTIFICATIONS)
                                            }
                                        }.toTypedArray()
                                        micPermLauncher.launch(req)
                                    }
                                    runCatching { JarvisService.startIfSwitchedOn(context) }
                                } else {
                                    runCatching {
                                        context.startService(
                                            Intent(context, JarvisService::class.java).setAction(JarvisService.ACTION_SHUTDOWN)
                                        )
                                    }
                                }
                                serviceRunning = enable
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = g.onAccent, checkedTrackColor = g.accent),
                            modifier = Modifier.testTag("wake_service_switch"),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (isHi) "फ़ोन चालू होते ही शुरू करें (Boot)" else "Auto-start after reboot",
                            style = MaterialTheme.typography.bodyMedium,
                            color = g.textPrimary,
                        )
                        Switch(
                            checked = startOnBoot,
                            onCheckedChange = {
                                startOnBoot = it
                                settings.startOnBoot = it
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = g.onAccent, checkedTrackColor = g.accent),
                        )
                    }
                }
            }

            // Clap, Whistle, Shake Controls
            GlassSurface(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Clap
                    TriggerToggleRow(
                        icon = Icons.Rounded.GraphicEq,
                        title = if (isHi) "ताली बजाकर जगाएं (Clap)" else "Clap Wake",
                        subtitle = if (cfg.doubleClapOnly) (if (isHi) "2 बार ताली (गलत ट्रिगर से बचाव)" else "Double-clap mode") else (if (isHi) "1 बार ताली" else "Single-clap mode"),
                        checked = cfg.clapEnabled,
                        onCheckedChange = { applyCfg(cfg.copy(clapEnabled = it)) },
                    )
                    if (cfg.clapEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(if (isHi) "केवल डबल-क्लैप" else "Double-clap only", style = MaterialTheme.typography.bodySmall, color = g.textMuted)
                            Switch(
                                checked = cfg.doubleClapOnly,
                                onCheckedChange = { applyCfg(cfg.copy(doubleClapOnly = it)) },
                                colors = SwitchDefaults.colors(checkedThumbColor = g.onAccent, checkedTrackColor = g.accent),
                            )
                        }
                        SensitivitySlider(
                            label = if (isHi) "क्लैप संवेदनशीलता" else "Clap sensitivity",
                            value = cfg.clapSensitivity,
                            onChange = { applyCfg(cfg.copy(clapSensitivity = it)) },
                        )
                    }

                    // Whistle
                    TriggerToggleRow(
                        icon = Icons.Rounded.Mic,
                        title = if (isHi) "सीटी बजाकर जगाएं (Whistle)" else "Whistle Wake",
                        subtitle = if (isHi) "1.3–3.2 kHz टोनल पहचान" else "1.3–3.2 kHz tonal detector",
                        checked = cfg.whistleEnabled,
                        onCheckedChange = { applyCfg(cfg.copy(whistleEnabled = it)) },
                    )
                    if (cfg.whistleEnabled) {
                        SensitivitySlider(
                            label = if (isHi) "सीटी संवेदनशीलता" else "Whistle sensitivity",
                            value = cfg.whistleSensitivity,
                            onChange = { applyCfg(cfg.copy(whistleSensitivity = it)) },
                        )
                    }

                    // Shake
                    TriggerToggleRow(
                        icon = Icons.Rounded.Vibration,
                        title = if (isHi) "फ़ोन शेक करके जगाएं (Shake)" else "Shake Wake",
                        subtitle = if (isHi) "2 बार तेज़ हिलाने पर चालू (बिना माइक)" else "Double-shake accelerometer trigger",
                        checked = cfg.shakeEnabled,
                        onCheckedChange = { applyCfg(cfg.copy(shakeEnabled = it)) },
                    )
                    if (cfg.shakeEnabled) {
                        SensitivitySlider(
                            label = if (isHi) "शेक संवेदनशीलता" else "Shake sensitivity",
                            value = cfg.shakeSensitivity,
                            onChange = { applyCfg(cfg.copy(shakeSensitivity = it)) },
                        )
                    }
                }
            }

            // Custom Wake Phrase + Aliases
            GlassSurface(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isHi) "मुख्य वेक शब्द व कस्टम कमांड" else "Wake Phrase & Custom Aliases",
                        style = MaterialTheme.typography.titleMedium,
                        color = g.textPrimary,
                    )
                    OutlinedTextField(
                        value = primaryPhrase,
                        onValueChange = { primaryPhrase = it },
                        label = { Text(if (isHi) "मुख्य शब्द (उदा. Hey Jarvis / सुनो माया)" else "Primary phrase (e.g. Hey Jarvis)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = glassFieldColors(),
                        modifier = Modifier.fillMaxWidth().testTag("wake_primary_phrase_input"),
                    )
                    Button(
                        onClick = {
                            settings.customWakePhrase = primaryPhrase.trim()
                            if (JarvisService.running) {
                                runCatching {
                                    context.startService(
                                        Intent(context, JarvisService::class.java).setAction(JarvisService.ACTION_WAKE_SETTINGS)
                                    )
                                }
                            }
                            Toast.makeText(context, if (isHi) "वेक शब्द सेव हो गया" else "Wake phrase saved", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = g.accent, contentColor = g.onAccent),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(if (isHi) "वेक शब्द सेव करें" else "Save Wake Phrase")
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = newAlias,
                            onValueChange = { newAlias = it },
                            placeholder = { Text(if (isHi) "नया कस्टम वेक..." else "Add custom trigger phrase…") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = glassFieldColors(),
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = {
                                val clean = newAlias.trim()
                                if (clean.isNotEmpty()) {
                                    applyCfg(cfg.copy(customPhrases = (cfg.customPhrases + clean).distinct()))
                                    newAlias = ""
                                }
                            },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Add alias", tint = g.textPrimary)
                        }
                    }

                    cfg.customPhrases.forEach { phrase ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(g.accentSoft)
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(phrase, style = MaterialTheme.typography.bodyMedium, color = g.textPrimary)
                            IconButton(
                                onClick = { applyCfg(cfg.copy(customPhrases = cfg.customPhrases - phrase)) },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = g.textMuted)
                            }
                        }
                    }
                }
            }

            // Full Permissions Checklist
            GlassSurface(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = g.textPrimary, modifier = Modifier.size(18.dp))
                        Text(
                            text = if (isHi) "सभी सिस्टम अनुमतियाँ" else "All System Permissions",
                            style = MaterialTheme.typography.titleMedium,
                            color = g.textPrimary,
                        )
                    }
                    PermissionActionRow(
                        label = if (isHi) "माइक्रोफ़ोन व नोटिफ़िकेशन" else "Microphone & Notifications",
                        granted = hasMic && hasNotif,
                        buttonLabel = if (isHi) "अनुमति दें" else "Grant",
                        onClick = {
                            val list = buildList {
                                add(Manifest.permission.RECORD_AUDIO)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
                            }.toTypedArray()
                            micPermLauncher.launch(list)
                        },
                    )
                    PermissionActionRow(
                        label = if (isHi) "बैटरी ऑप्टिमाइज़ेशन बंद (24×7)" else "Ignore Battery Optimization (24×7)",
                        granted = hasBatteryExempt,
                        buttonLabel = if (isHi) "चालू करें" else "Allow",
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                        Uri.parse("package:${context.packageName}"),
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }.onFailure {
                                context.startActivity(
                                    Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                            permTick++
                        },
                    )
                    PermissionActionRow(
                        label = if (isHi) "Accessibility (स्क्रीन टच/टाइप)" else "Accessibility (Touch & Type)",
                        granted = hasA11y,
                        buttonLabel = if (isHi) "खोलें" else "Open",
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        },
                    )
                    PermissionActionRow(
                        label = if (isHi) "Overlay (डायनामिक आइलैंड/HUD)" else "Overlay (Island & HUD)",
                        granted = hasOverlay,
                        buttonLabel = if (isHi) "खोलें" else "Open",
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${context.packageName}"),
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        },
                    )
                    PermissionActionRow(
                        label = if (isHi) "फ़ोन कॉल व कॉन्टैक्ट्स (वैकल्पिक)" else "Phone & Contacts (Optional)",
                        granted = hasPhone,
                        buttonLabel = if (isHi) "अनुमति दें" else "Grant",
                        onClick = {
                            micPermLauncher.launch(
                                arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS)
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TriggerToggleRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val g = GlassTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = g.textPrimary, modifier = Modifier.size(18.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = g.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = g.textMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = g.onAccent, checkedTrackColor = g.accent),
        )
    }
}

@Composable
private fun SensitivitySlider(label: String, value: Float, onChange: (Float) -> Unit) {
    val g = GlassTheme.colors
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = g.textMuted)
            Text("${(value * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = g.textDim)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0.1f..1f,
            colors = SliderDefaults.colors(
                thumbColor = g.accent,
                activeTrackColor = g.accent,
                inactiveTrackColor = g.accentSoft,
            ),
        )
    }
}

@Composable
private fun PermissionActionRow(
    label: String,
    granted: Boolean,
    buttonLabel: String,
    onClick: () -> Unit,
) {
    val g = GlassTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (granted) g.statusConnected else g.statusWarning),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = g.textPrimary,
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(
            onClick = onClick,
            border = BorderStroke(0.8.dp, g.glassHairline),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text(if (granted) "✓" else buttonLabel, color = g.textPrimary)
        }
    }
}

@Composable
private fun glassFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = GlassTheme.colors.accent.copy(alpha = 0.55f),
    unfocusedBorderColor = GlassTheme.colors.glassHairline,
    focusedContainerColor = GlassTheme.colors.glassFillTop,
    unfocusedContainerColor = GlassTheme.colors.glassFillBottom,
    focusedTextColor = GlassTheme.colors.textPrimary,
    unfocusedTextColor = GlassTheme.colors.textPrimary,
    cursorColor = GlassTheme.colors.accent,
)
