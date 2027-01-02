package com.jarvis.assistant.ui.future

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ModelProfile
import com.jarvis.assistant.ai.ConnectionStatus
import com.jarvis.assistant.ai.ProviderCatalog
import com.jarvis.assistant.ai.ProviderCategory
import com.jarvis.assistant.ai.ProviderMeta
import com.jarvis.assistant.ai.ProviderTestResult
import com.jarvis.assistant.connectors.OpenRouterAuthManager
import com.jarvis.assistant.runtime.LocalModelCatalog
import com.jarvis.assistant.security.CredentialCipher
import com.jarvis.assistant.ui.CustomConnectorActivity
import com.jarvis.assistant.ui.LocalModelHubActivity
import com.jarvis.assistant.ui.OnlineModelHubActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class HubAccessMode { SIGN_IN, API_KEY }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderHubScreen(
    state: FutureUiState,
    onSaveProfile: (existingId: String?, providerId: String, name: String, key: String, model: String, baseUrl: String, makePrimary: Boolean) -> Unit,
    onSetPrimary: (String) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onTestProfile: (ModelProfile) -> Unit,
    onProfilesChanged: () -> Unit = {},
) {
    val g = GlassTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isHi = state.isHindiUi
    var accessMode by remember { mutableStateOf(HubAccessMode.API_KEY) }
    var showCodePaste by remember { mutableStateOf(false) }
    var pastedCode by remember { mutableStateOf("") }
    var isExchanging by remember { mutableStateOf(false) }
    var signInMessage by remember { mutableStateOf<String?>(null) }
    var category by remember { mutableStateOf(ProviderCategory.ALL) }
    var search by remember { mutableStateOf("") }
    var sheetProvider by remember { mutableStateOf<ProviderMeta?>(null) }
    var editingProfile by remember { mutableStateOf<ModelProfile?>(null) }

    val filtered = remember(category, search) {
        ProviderCatalog.filter(category, search)
    }

    fun startOpenRouterSignIn() {
        runCatching {
            val intent = OpenRouterAuthManager.buildSignInIntent(context)
            context.startActivity(intent)
            showCodePaste = true
            signInMessage = if (isHi) {
                "ब्राउज़र खुल गया। लॉगिन के बाद ऐप पर लौटें या रिडायरेक्ट URL नीचे पेस्ट करें।"
            } else {
                "Browser opened. Return to Jarvis after sign-in or paste the callback URL/code below."
            }
        }.onFailure {
            Toast.makeText(context, "Unable to open browser", Toast.LENGTH_SHORT).show()
        }
    }

    fun completeOpenRouterCode() {
        val raw = pastedCode.trim()
        if (raw.isEmpty() || isExchanging) return
        isExchanging = true
        signInMessage = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                OpenRouterAuthManager.handleCallbackOrCode(context, raw)
            }
            isExchanging = false
            result.onSuccess { profile ->
                pastedCode = ""
                showCodePaste = false
                signInMessage = if (isHi) {
                    "✓ ${profile.name} जुड़ गया और प्राथमिक AI बन गया!"
                } else {
                    "✓ Connected ${profile.name} as primary AI!"
                }
                onProfilesChanged()
            }.onFailure { err ->
                signInMessage = err.message ?: "Sign-in failed"
            }
        }
    }

    fun openOfficialKeyPage(url: String, label: String) {
        if (!url.startsWith("https://")) {
            Toast.makeText(context, "No online key portal required for $label", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }.onFailure {
            Toast.makeText(context, "Unable to open browser", Toast.LENGTH_SHORT).show()
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 780.dp)
                .testTag("provider_hub_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (isHi) "AI प्रोवाइडर हब" else "AI Provider Hub",
                            style = MaterialTheme.typography.headlineMedium,
                            color = g.textPrimary,
                        )
                        Text(
                            text = if (isHi) "${ProviderCatalog.ALL.size}+ समर्थित मॉडल और सुरक्षित API Keys" else "${ProviderCatalog.ALL.size}+ providers with encrypted local key storage",
                            style = MaterialTheme.typography.bodySmall,
                            color = g.textMuted,
                        )
                    }

                    GlassSurface(shape = RoundedCornerShape(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Shield,
                                contentDescription = "Encrypted storage",
                                tint = g.textMuted,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = if (isHi) ProviderCatalog.FREE_TIER_DISCLAIMER_HI else ProviderCatalog.FREE_TIER_DISCLAIMER_EN,
                                style = MaterialTheme.typography.bodySmall,
                                color = g.textMuted,
                            )
                        }
                    }
                }
            }

            // Connected Keys
            if (state.savedProfiles.isNotEmpty()) {
                item {
                    Text(
                        text = if (isHi) "जुड़े हुए प्रोवाइडर (${state.savedProfiles.size})" else "Connected (${state.savedProfiles.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = g.textMuted,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                items(state.savedProfiles, key = { "saved_${it.id}" }) { profile ->
                    val isPrimary = profile.id == state.primaryProfileId
                    val test = state.providerTestResults[profile.id]
                    val testing = profile.id in state.testingProfileIds
                    SavedProfileCard(
                        profile = profile,
                        isPrimary = isPrimary,
                        testResult = test,
                        isTesting = testing,
                        isHi = isHi,
                        onMakePrimary = { onSetPrimary(profile.id) },
                        onTest = { onTestProfile(profile) },
                        onEdit = {
                            editingProfile = profile
                            sheetProvider = ProviderCatalog.metaFor(profile.providerId)
                        },
                        onDelete = { onDeleteProfile(profile.id) },
                    )
                }
            }

            // Dual Online Access Mode Switch: Sign In vs API Key
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        Triple(HubAccessMode.SIGN_IN, if (isHi) "साइन इन (OAuth)" else "Sign In", Icons.Rounded.Login),
                        Triple(HubAccessMode.API_KEY, if (isHi) "API Key (${ProviderCatalog.ALL.size}+)" else "API Key (${ProviderCatalog.ALL.size}+)", Icons.Rounded.Key),
                    ).forEach { (mode, label, icon) ->
                        val selected = accessMode == mode
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) g.accent else g.accentSoft,
                            border = BorderStroke(0.8.dp, if (selected) g.accent else g.glassHairline),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clickable { accessMode = mode }
                                .testTag("hub_mode_${mode.name.lowercase()}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    icon,
                                    contentDescription = label,
                                    tint = if (selected) g.onAccent else g.textMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) g.onAccent else g.textPrimary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            if (accessMode == HubAccessMode.SIGN_IN) {
                // 1) OpenRouter One-Tap PKCE Sign In
                item {
                    GlassSurface(shape = RoundedCornerShape(20.dp), elevated = true) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(g.accentSoft),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.Login, contentDescription = null, tint = g.textPrimary, modifier = Modifier.size(18.dp))
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = if (isHi) "OpenRouter से 1-टैप साइन इन" else "OpenRouter One-Tap Sign In",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = g.textPrimary,
                                    )
                                    Text(
                                        text = if (isHi) "GPT, Claude, Gemini, DeepSeek — बिना API Key पेस्ट किए" else "OAuth PKCE for GPT, Claude, Gemini & DeepSeek",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = g.textMuted,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = ::startOpenRouterSignIn,
                                    colors = ButtonDefaults.buttonColors(containerColor = g.accent, contentColor = g.onAccent),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("openrouter_signin_btn"),
                                ) {
                                    Icon(Icons.Rounded.Login, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isHi) "साइन इन करें" else "Sign In")
                                }
                                OutlinedButton(
                                    onClick = { showCodePaste = !showCodePaste },
                                    border = BorderStroke(0.8.dp, g.glassHairline),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(if (isHi) "कोड पेस्ट" else "Paste Code", color = g.textPrimary)
                                }
                            }
                            AnimatedVisibility(visible = showCodePaste) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = pastedCode,
                                        onValueChange = { pastedCode = it },
                                        label = { Text(if (isHi) "Redirect URL या Authorization Code" else "Redirect URL or Auth Code") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = g.accent.copy(alpha = 0.55f),
                                            unfocusedBorderColor = g.glassHairline,
                                            focusedContainerColor = g.glassFillTop,
                                            unfocusedContainerColor = g.glassFillBottom,
                                            focusedTextColor = g.textPrimary,
                                            unfocusedTextColor = g.textPrimary,
                                            cursorColor = g.accent,
                                        ),
                                        modifier = Modifier.fillMaxWidth().testTag("openrouter_code_input"),
                                    )
                                    Button(
                                        onClick = ::completeOpenRouterCode,
                                        enabled = pastedCode.isNotBlank() && !isExchanging,
                                        colors = ButtonDefaults.buttonColors(containerColor = g.accent, contentColor = g.onAccent),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    ) {
                                        if (isExchanging) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = g.onAccent)
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text(if (isHi) "साइन इन पूरा करें" else "Complete Sign-In")
                                    }
                                }
                            }
                            signInMessage?.let { msg ->
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = g.textMuted,
                                )
                            }
                        }
                    }
                }

                // 2) Honest ChatGPT / OpenAI Card
                item {
                    GlassSurface(shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = if (isHi) "ChatGPT / OpenAI" else "ChatGPT / OpenAI",
                                style = MaterialTheme.typography.titleMedium,
                                color = g.textPrimary,
                            )
                            Text(
                                text = if (isHi) {
                                    "OpenAI किसी तीसरे Android ऐप को सामान्य ChatGPT अकाउंट से सीधे OAuth लॉगिन की अनुमति नहीं देता। GPT मॉडल चलाने के 3 असली रास्ते नीचे हैं:"
                                } else {
                                    "OpenAI does not offer a public consumer ChatGPT Plus OAuth API for third-party Android apps. Use one of these 3 real options:"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = g.textMuted,
                            )
                            Button(
                                onClick = ::startOpenRouterSignIn,
                                colors = ButtonDefaults.buttonColors(containerColor = g.accent, contentColor = g.onAccent),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Text(if (isHi) "OpenRouter साइन इन से GPT चलाएं" else "Use GPT via OpenRouter Sign-In")
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { openOfficialKeyPage("https://chatgpt.com", "ChatGPT Web") },
                                    border = BorderStroke(0.8.dp, g.glassHairline),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp), tint = g.textPrimary)
                                    Spacer(Modifier.width(5.dp))
                                    Text("ChatGPT", color = g.textPrimary, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { openOfficialKeyPage("https://platform.openai.com/api-keys", "OpenAI API") },
                                    border = BorderStroke(0.8.dp, g.glassHairline),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) {
                                    Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(15.dp), tint = g.textPrimary)
                                    Spacer(Modifier.width(5.dp))
                                    Text(if (isHi) "API Key लें" else "Get Key", color = g.textPrimary, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // 3) Online Hub & Connectors
                item {
                    GlassSurface(shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Link, contentDescription = null, tint = g.textPrimary, modifier = Modifier.size(18.dp))
                                Text(
                                    text = if (isHi) "Google, Microsoft व GitHub कनेक्टर" else "Google, Microsoft & GitHub Connectors",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = g.textPrimary,
                                )
                            }
                            Text(
                                text = if (isHi) "OAuth कनेक्टर और ऑनलाइन मॉडल हब खोलकर अपनी सेवाएँ जोड़ें।" else "Configure OAuth connectors and manage online AI endpoints.",
                                style = MaterialTheme.typography.bodySmall,
                                color = g.textMuted,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { context.startActivity(Intent(context, OnlineModelHubActivity::class.java)) },
                                    border = BorderStroke(0.8.dp, g.glassHairline),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) {
                                    Text(if (isHi) "ऑनलाइन हब" else "Online Hub", color = g.textPrimary, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { context.startActivity(Intent(context, CustomConnectorActivity::class.java)) },
                                    border = BorderStroke(0.8.dp, g.glassHairline),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) {
                                    Text(if (isHi) "कस्टम OAuth" else "Connectors", color = g.textPrimary, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // 4) Offline Hindi Models Shortcut
                item {
                    GlassSurface(
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { context.startActivity(Intent(context, LocalModelHubActivity::class.java)) }
                            .testTag("hub_offline_models_card"),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(g.accentSoft),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.SmartToy, contentDescription = null, tint = g.textPrimary, modifier = Modifier.size(20.dp))
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (isHi) "ऑफ़लाइन हिंदी AI डाउनलोड (${LocalModelCatalog.ALL_MODELS.size})" else "Offline Hindi AI Models (${LocalModelCatalog.ALL_MODELS.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = g.textPrimary,
                                )
                                Text(
                                    text = if (isHi) "Sarvam 2B हिंदी, Qwen2.5/3, Phi-4 Mini · हर मॉडल की tok/s स्पीड" else "Sarvam 2B Hindi, Qwen2.5/3, Phi-4 Mini · tok/s speed ratings",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = g.textMuted,
                                )
                            }
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = g.textDim, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            } else {
                // Search & Category Filters (API Key Mode)
                item {
                    Spacer(Modifier.height(2.dp))
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = {
                            Text(
                                if (isHi) "प्रोवाइडर या मॉडल खोजें..." else "Search providers or models…",
                                color = g.textDim,
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = "Search", tint = g.textMuted) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = g.accent.copy(alpha = 0.55f),
                            unfocusedBorderColor = g.glassHairline,
                            focusedContainerColor = g.glassFillTop,
                            unfocusedContainerColor = g.glassFillBottom,
                            focusedTextColor = g.textPrimary,
                            unfocusedTextColor = g.textPrimary,
                            cursorColor = g.accent,
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("provider_search_input"),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ProviderCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(if (isHi) cat.labelHi else cat.labelEn) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = g.chipSelectedFill,
                                    selectedLabelColor = g.textPrimary,
                                    containerColor = g.chipUnselectedFill,
                                    labelColor = g.textMuted,
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = category == cat,
                                    borderColor = g.glassHairline,
                                    selectedBorderColor = g.accent.copy(alpha = 0.5f),
                                ),
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }

                item {
                    Text(
                        text = if (isHi) "डायरेक्टरी (${filtered.size})" else "Directory (${filtered.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = g.textDim,
                    )
                }

                items(filtered, key = { it.id }) { meta ->
                    val count = state.savedProfiles.count { it.providerId == meta.id }
                    ProviderCatalogCard(
                        meta = meta,
                        savedCount = count,
                        isHi = isHi,
                        onGetKey = { openOfficialKeyPage(meta.signupUrl, meta.preset.label) },
                        onClick = {
                            editingProfile = null
                            sheetProvider = meta
                        },
                    )
                }
            }
        }
    }

    sheetProvider?.let { meta ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = {
                sheetProvider = null
                editingProfile = null
            },
            sheetState = sheetState,
            containerColor = g.glassSheet,
            contentColor = g.textPrimary,
        ) {
            ConnectProviderSheet(
                meta = meta,
                existing = editingProfile,
                isHi = isHi,
                lastResult = editingProfile?.let { state.providerTestResults[it.id] },
                isTesting = editingProfile?.id in state.testingProfileIds,
                onGetKey = { openOfficialKeyPage(meta.signupUrl, meta.preset.label) },
                onSaveAndTest = { name, key, model, url, makePrimary ->
                    onSaveProfile(editingProfile?.id, meta.id, name, key, model, url, makePrimary)
                    sheetProvider = null
                    editingProfile = null
                },
                onClose = {
                    sheetProvider = null
                    editingProfile = null
                },
            )
        }
    }
}

@Composable
private fun SavedProfileCard(
    profile: ModelProfile,
    isPrimary: Boolean,
    testResult: ProviderTestResult?,
    isTesting: Boolean,
    isHi: Boolean,
    onMakePrimary: () -> Unit,
    onTest: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val g = GlassTheme.colors
    val meta = ProviderCatalog.metaFor(profile.providerId)
    val dotColor = when (testResult?.status) {
        ConnectionStatus.CONNECTED -> g.statusConnected
        ConnectionStatus.INVALID_KEY, ConnectionStatus.FAILED -> g.statusError
        ConnectionStatus.RATE_LIMITED, ConnectionStatus.MODEL_UNAVAILABLE -> g.statusWarning
        else -> g.textDim
    }

    GlassSurface(
        elevated = isPrimary,
        shape = RoundedCornerShape(18.dp),
        borderStroke = if (isPrimary) BorderStroke(1.1.dp, g.accent.copy(alpha = 0.5f)) else null,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onEdit() },
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(g.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        meta.shortBadge,
                        style = MaterialTheme.typography.labelMedium,
                        color = g.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            profile.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = g.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isPrimary) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = g.accentSoft,
                                border = BorderStroke(0.5.dp, g.glassHairline),
                            ) {
                                Text(
                                    if (isHi) "मुख्य" else "Primary",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = g.textPrimary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Text(
                        "${profile.model} · ${CredentialCipher.mask(profile.apiKey)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onMakePrimary) {
                    Icon(
                        if (isPrimary) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        contentDescription = "Set primary",
                        tint = if (isPrimary) g.textPrimary else g.textDim,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete provider",
                        tint = g.textMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 1.6.dp, color = g.accent)
                    } else {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                    }
                    Text(
                        text = when {
                            isTesting -> if (isHi) "जाँचा जा रहा है…" else "Testing…"
                            testResult != null -> "${if (isHi) testResult.status.labelHi else testResult.status.labelEn} · ${testResult.message}"
                            else -> if (isHi) "परीक्षण बाकी" else "Not tested yet"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onTest,
                    enabled = !isTesting,
                    border = BorderStroke(0.8.dp, g.glassHairline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("test_provider_${profile.providerId}"),
                ) {
                    Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(if (isHi) "टेस्ट" else "Test", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun ProviderCatalogCard(
    meta: ProviderMeta,
    savedCount: Int,
    isHi: Boolean,
    onGetKey: () -> Unit,
    onClick: () -> Unit,
) {
    val g = GlassTheme.colors
    val hasKeyUrl = meta.signupUrl.startsWith("https://")

    GlassSurface(
        shape = RoundedCornerShape(18.dp),
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("provider_card_${meta.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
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
                Text(
                    meta.shortBadge,
                    style = MaterialTheme.typography.labelMedium,
                    color = g.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        meta.preset.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = g.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (meta.hasFreeTier) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = g.accentSoft,
                            border = BorderStroke(0.5.dp, g.glassHairline),
                        ) {
                            Text(
                                if (isHi) "फ्री" else "Free",
                                style = MaterialTheme.typography.labelSmall,
                                color = g.textMuted,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                    if (savedCount > 0) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(g.statusConnected),
                        )
                    }
                }
                Text(
                    if (isHi) meta.descriptionHi else meta.descriptionEn,
                    style = MaterialTheme.typography.bodySmall,
                    color = g.textMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (hasKeyUrl) {
                Surface(
                    shape = CircleShape,
                    color = g.accentSoft,
                    border = BorderStroke(0.6.dp, g.glassHairline),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onGetKey)
                        .testTag("get_key_card_${meta.id}"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            if (isHi) "Key लें" else "Get Key",
                            style = MaterialTheme.typography.labelSmall,
                            color = g.textPrimary,
                        )
                        Icon(
                            Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Open official API key page",
                            tint = g.textMuted,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            } else {
                IconButton(onClick = onClick) {
                    Icon(Icons.Rounded.Add, contentDescription = "Configure provider", tint = g.textMuted)
                }
            }
        }
    }
}

@Composable
private fun ConnectProviderSheet(
    meta: ProviderMeta,
    existing: ModelProfile?,
    isHi: Boolean,
    lastResult: ProviderTestResult?,
    isTesting: Boolean,
    onGetKey: () -> Unit,
    onSaveAndTest: (name: String, key: String, model: String, url: String, makePrimary: Boolean) -> Unit,
    onClose: () -> Unit,
) {
    val g = GlassTheme.colors
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var name by remember { mutableStateOf(existing?.name ?: meta.preset.label) }
    var apiKey by remember { mutableStateOf(existing?.apiKey.orEmpty()) }
    var model by remember { mutableStateOf(existing?.model ?: meta.preset.defaultModel) }
    var baseUrl by remember { mutableStateOf(existing?.baseUrl ?: meta.preset.defaultBaseUrl) }
    var showKey by remember { mutableStateOf(false) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = g.accent.copy(alpha = 0.65f),
        unfocusedBorderColor = g.glassHairline,
        focusedTextColor = g.textPrimary,
        unfocusedTextColor = g.textPrimary,
        focusedLabelColor = g.textPrimary,
        unfocusedLabelColor = g.textMuted,
        cursorColor = g.accent,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (existing == null) (if (isHi) "${meta.preset.label} जोड़ें" else "Connect ${meta.preset.label}")
                    else (if (isHi) "${meta.preset.label} संपादित करें" else "Edit ${meta.preset.label}"),
                    style = MaterialTheme.typography.headlineMedium,
                    color = g.textPrimary,
                )
                Text(meta.freeTierNote, style = MaterialTheme.typography.bodySmall, color = g.textMuted)
            }
        }

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(if (isHi) "लेबल" else "Label") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth(),
        )

        if (meta.preset.needsKey || meta.id == "custom") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (isHi) "API Key (Android Keystore से एन्क्रिप्टेड)" else "API Key (encrypted locally)",
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textMuted,
                    )
                    if (meta.signupUrl.startsWith("https://")) {
                        Surface(
                            shape = CircleShape,
                            color = g.accentSoft,
                            border = BorderStroke(0.7.dp, g.glassHairline),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable(onClick = onGetKey)
                                .testTag("get_key_sheet_${meta.id}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    if (isHi) "Get Key" else "Get Key",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = g.textPrimary,
                                    fontWeight = FontWeight.Medium,
                                )
                                Icon(
                                    Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = "Open official API key portal",
                                    tint = g.textPrimary,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    placeholder = { Text(if (isHi) "अपनी API Key पेस्ट करें" else "Paste your API key", color = g.textDim) },
                    leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, tint = g.textMuted) },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(
                                    if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Toggle key visibility",
                                    tint = g.textMuted,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                    },
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().testTag("provider_api_key_input"),
                )

                // Copy-friendly Paste & Copy utility row
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val clip = clipboard.getText()?.text?.trim().orEmpty()
                            if (clip.isNotEmpty()) {
                                apiKey = clip
                                Toast.makeText(context, if (isHi) "API Key पेस्ट हो गई" else "Pasted from clipboard", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, if (isHi) "क्लिपबोर्ड खाली है" else "Clipboard is empty", Toast.LENGTH_SHORT).show()
                            }
                        },
                        border = BorderStroke(0.7.dp, g.glassHairline),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("provider_paste_key_btn"),
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (isHi) "पेस्ट करें" else "Paste", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(
                        onClick = {
                            if (apiKey.isNotBlank()) {
                                clipboard.setText(AnnotatedString(apiKey.trim()))
                                Toast.makeText(context, if (isHi) "API Key कॉपी हो गई" else "Copied API key", Toast.LENGTH_SHORT).show()
                            }
                        },
                        enabled = apiKey.isNotBlank(),
                        border = BorderStroke(0.7.dp, g.glassHairline),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("provider_copy_key_btn"),
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (isHi) "कॉपी करें" else "Copy", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        OutlinedTextField(
            value = model,
            onValueChange = { model = it },
            label = { Text(if (isHi) "मॉडल ID" else "Model ID") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth().testTag("provider_model_input"),
        )

        val suggestions = (lastResult?.availableModels.orEmpty() + meta.freeTierModels + meta.recommendedModels).distinct().take(10)
        if (suggestions.isNotEmpty()) {
            Text(
                if (isHi) "उपलब्ध व फ्री-टियर मॉडल:" else "Available & free-tier models:",
                style = MaterialTheme.typography.labelSmall,
                color = g.textMuted,
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                suggestions.forEach { m ->
                    FilterChip(
                        selected = model == m,
                        onClick = { model = m },
                        label = { Text(m, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = g.chipSelectedFill,
                            selectedLabelColor = g.textPrimary,
                            containerColor = g.chipUnselectedFill,
                            labelColor = g.textMuted,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = model == m,
                            borderColor = g.glassHairline,
                            selectedBorderColor = g.accent.copy(alpha = 0.5f),
                        ),
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }

        AnimatedVisibility(visible = meta.editableUrl || !meta.preset.needsKey) {
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text("Base URL (HTTPS)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp, top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onClose,
                border = BorderStroke(0.8.dp, g.glassHairline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = g.textPrimary),
                modifier = Modifier.weight(1f).heightIn(min = 50.dp),
            ) {
                Text(if (isHi) "रद्द करें" else "Cancel")
            }
            Button(
                onClick = { onSaveAndTest(name, apiKey, model, baseUrl, true) },
                enabled = !isTesting,
                colors = ButtonDefaults.buttonColors(containerColor = g.accent, contentColor = g.onAccent),
                modifier = Modifier.weight(1.4f).heightIn(min = 50.dp).testTag("provider_save_test_btn"),
            ) {
                Text(if (isHi) "सेव व टेस्ट करें" else "Save & Test", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
