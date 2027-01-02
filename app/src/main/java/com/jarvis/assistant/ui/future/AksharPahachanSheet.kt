package com.jarvis.assistant.ui.future

import android.graphics.BitmapFactory
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.cursor.intelligence.MlKitOcrProvider
import com.jarvis.assistant.cursor.intelligence.OcrRecognitionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Akshar Pahachan (अक्षर पहचान) — real offline Devanagari (Hindi) + Latin (English) OCR sheet.
 * Uses zero-permission Android Photo Picker or consented Accessibility screenshot capture.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AksharPahachanSheet(
    isHi: Boolean,
    onAskAi: (String) -> Unit,
    onSpeakText: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val g = GlassTheme.colors
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val ocr = remember { MlKitOcrProvider() }

    var isScanning by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<OcrRecognitionResult?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { ocr.close() }
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isScanning = true
        errorMsg = null
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { ocr.recognizeUri(context, uri) } }
                .onSuccess { result = it }
                .onFailure { errorMsg = it.message ?: "OCR scan failed." }
            isScanning = false
        }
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.DocumentScanner, contentDescription = null, tint = g.textPrimary, modifier = Modifier.size(24.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (isHi) "अक्षर पहचान (OCR)" else "Akshar Pahachan (OCR)",
                        style = MaterialTheme.typography.headlineMedium,
                        color = g.textPrimary,
                    )
                    Text(
                        text = if (isHi) "ऑफ़लाइन हिंदी (देवनागरी) और English अक्षर पहचान" else "Offline Devanagari Hindi & English text reader",
                        style = MaterialTheme.typography.bodySmall,
                        color = g.textMuted,
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    enabled = !isScanning,
                    colors = ButtonDefaults.buttonColors(containerColor = g.accent, contentColor = g.onAccent),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ocr_pick_photo_btn"),
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isHi) "फ़ोटो चुनें" else "Pick Photo")
                }

                OutlinedButton(
                    onClick = {
                        val svc = JarvisAccessibilityService.instance
                        if (svc == null) {
                            Toast.makeText(
                                context,
                                if (isHi) "स्क्रीन स्कैन के लिए Accessibility चालू करें" else "Enable Accessibility to scan the screen",
                                Toast.LENGTH_SHORT,
                            ).show()
                            return@OutlinedButton
                        }
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                            Toast.makeText(context, "Screen OCR requires Android 11+", Toast.LENGTH_SHORT).show()
                            return@OutlinedButton
                        }
                        isScanning = true
                        errorMsg = null
                        scope.launch {
                            runCatching {
                                val (bytes, _) = withContext(Dispatchers.IO) { svc.screenshot(1080) }
                                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                    ?: error("Could not decode screenshot")
                                try {
                                    ocr.recognizeBitmap(bmp)
                                } finally {
                                    bmp.recycle()
                                }
                            }.onSuccess { result = it }
                                .onFailure { errorMsg = it.message ?: "Screen OCR failed." }
                            isScanning = false
                        }
                    },
                    enabled = !isScanning,
                    border = BorderStroke(0.8.dp, g.glassHairline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ocr_scan_screen_btn"),
                ) {
                    Icon(Icons.Rounded.Screenshot, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isHi) "स्क्रीन पढ़ें" else "Scan Screen")
                }
            }

            if (isScanning) {
                GlassSurface(shape = RoundedCornerShape(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = g.accent)
                        Text(
                            text = if (isHi) "अक्षर पहचाने जा रहे हैं…" else "Recognizing Devanagari & Latin text…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = g.textPrimary,
                        )
                    }
                }
            }

            errorMsg?.let { err ->
                GlassSurface(shape = RoundedCornerShape(14.dp)) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = g.statusError,
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                    )
                }
            }

            result?.let { res ->
                GlassSurface(shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (res.fullText.isBlank()) (if (isHi) "कोई अक्षर नहीं मिला" else "No text found")
                                else "${res.lineCount} ${if (isHi) "पंक्तियाँ" else "lines"} · ${if (res.hasDevanagari) "देवनागरी + EN" else "English / Latin"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = g.textMuted,
                            )
                            Surface(shape = RoundedCornerShape(8.dp), color = g.accentSoft) {
                                Text(
                                    text = "On-Device",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = g.textPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }

                        if (res.fullText.isNotBlank()) {
                            Text(
                                text = res.fullText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = g.textPrimary,
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(res.fullText))
                                        Toast.makeText(context, if (isHi) "टेक्स्ट कॉपी हुआ" else "Copied text", Toast.LENGTH_SHORT).show()
                                    },
                                    border = BorderStroke(0.7.dp, g.glassHairline),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (isHi) "कॉपी" else "Copy")
                                }
                                OutlinedButton(
                                    onClick = { onSpeakText(res.fullText.take(600)) },
                                    border = BorderStroke(0.7.dp, g.glassHairline),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) {
                                    Icon(Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (isHi) "सुनें" else "Speak")
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        onDismiss()
                                        val prompt = if (isHi) {
                                            "इस पहचाने गए टेक्स्ट को सरल हिंदी में समझाओ:\n\n${res.fullText.take(1500)}"
                                        } else {
                                            "Explain and summarize this recognized text:\n\n${res.fullText.take(1500)}"
                                        }
                                        onAskAi(prompt)
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = g.accent, contentColor = g.onAccent),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (isHi) "AI से समझें" else "Ask AI")
                                }
                                OutlinedButton(
                                    onClick = {
                                        val svc = JarvisAccessibilityService.instance
                                        if (svc != null) {
                                            val outcome = runCatching { svc.typeText(null, res.fullText.take(400), false, false) }
                                                .getOrElse { it.message ?: "Could not type" }
                                            Toast.makeText(context, outcome, Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, if (isHi) "Accessibility चालू करें" else "Enable Accessibility first", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    border = BorderStroke(0.7.dp, g.glassHairline),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) {
                                    Icon(Icons.Rounded.Keyboard, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (isHi) "टाइप करें" else "Type")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
