package com.jarvis.assistant.ui.future

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.ModelProfile
import com.jarvis.assistant.Settings
import com.jarvis.assistant.ai.ChatAttachment
import com.jarvis.assistant.ai.ConnectionStatus
import com.jarvis.assistant.ai.FutureChatRouter
import com.jarvis.assistant.ai.ProviderCatalog
import com.jarvis.assistant.ai.ProviderTestResult
import com.jarvis.assistant.ai.ProviderTester
import com.jarvis.assistant.files.FileIntelligence
import com.jarvis.assistant.hud.HudTelemetry
import com.jarvis.assistant.hud.OfflineResult
import com.jarvis.assistant.hud.TelemetryMonitor
import com.jarvis.assistant.hud.WhatsAppFlow
import com.jarvis.assistant.hud.WhatsAppFlowState
import com.jarvis.assistant.hud.WhatsAppStep
import com.jarvis.assistant.memory.MemoryStore
import com.jarvis.assistant.persona.LanguageManager
import com.jarvis.assistant.persona.LanguagePreference
import com.jarvis.assistant.search.SearchEngine
import com.jarvis.assistant.search.SearchResponse
import com.jarvis.assistant.skills.JarvisSkill
import com.jarvis.assistant.skills.SkillStore
import com.jarvis.assistant.voice.FutureVoicePreset
import com.jarvis.assistant.voice.HindiVoiceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.UUID

enum class FutureTab(val labelHi: String, val labelEn: String) {
    CORE("कोर", "CORE"),
    CHAT("चैट", "CHAT"),
    HUB("AI Hub", "AI HUB"),
    LAB("लैब", "LAB"),
}

data class FutureChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val badge: String = "",
    val meta: String = "",
    val isOffline: Boolean = false,
    val attachmentName: String? = null,
    val sources: List<String> = emptyList(),
)

data class FutureUiState(
    val tab: FutureTab = FutureTab.CORE,
    val persona: AiPersona = AiPersona.JARVIS,
    val engine: OrbEngine = OrbEngine.DIVE,
    val orbState: OrbState = OrbState.IDLE,
    val autoDive: Boolean = false,
    val zoomLevel: Float = 0f,
    val themeMode: ThemeMode = ThemeMode.AUTO,
    val language: LanguagePreference = LanguagePreference.HINDI,
    val selectedVoice: FutureVoicePreset = HindiVoiceManager.PRESETS.first(),
    val voiceSpeed: Float = 1.0f,
    val voicePitchOffset: Float = 0f,
    val autoSpeak: Boolean = true,
    val offlineOnly: Boolean = false,
    val useWebSearch: Boolean = false,
    val codingMode: Boolean = false,
    val telemetry: HudTelemetry = HudTelemetry(),
    val inputText: String = "",
    val isSending: Boolean = false,
    val messages: List<FutureChatMessage> = emptyList(),
    val attachment: ChatAttachment? = null,
    val whatsAppFlow: WhatsAppFlowState? = null,
    // Providers
    val savedProfiles: List<ModelProfile> = emptyList(),
    val primaryProfileId: String? = null,
    val providerTestResults: Map<String, ProviderTestResult> = emptyMap(),
    val testingProfileIds: Set<String> = emptySet(),
    // Memory
    val memories: List<MemoryStore.Item> = emptyList(),
    val selectedOrbMemory: OrbMemoryNode? = null,
    // Skills / Plugins
    val skills: List<JarvisSkill> = emptyList(),
    // Web Search Lab
    val searchResponse: SearchResponse? = null,
    val isSearching: Boolean = false,
    // Custom Personality
    val assistantName: String = "Jarvis",
    val personalityNote: String = "",
    val customVoiceCount: Int = 0,
    // Custom Studio
    val activeCustomOrb: CustomOrbDesign? = null,
    val activeCustomModel: CustomAiModel? = null,
    // Feedback
    val snackMessage: String? = null,
    val installedHindiVoices: Int = 0,
) {
    val isHindiUi: Boolean get() = language != LanguagePreference.ENGLISH

    val primaryProfile: ModelProfile?
        get() = savedProfiles.firstOrNull { it.id == primaryProfileId } ?: savedProfiles.firstOrNull()

    val orbMemoryNodes: List<OrbMemoryNode>
        get() {
            val fromStore = memories.take(6).map { OrbMemoryNode(it.title.take(14), it.title) }
            if (fromStore.isNotEmpty()) return fromStore
            return if (isHindiUi) {
                listOf(
                    OrbMemoryNode("भाषा", "डिफ़ॉल्ट भाषा: हिंदी"),
                    OrbMemoryNode("आवाज़", selectedVoice.nameHi),
                    OrbMemoryNode("मोड", if (offlineOnly) "ऑफ़लाइन" else "स्मार्ट AI"),
                    OrbMemoryNode("प्रोवाइडर", "${savedProfiles.size} जुड़े"),
                    OrbMemoryNode("स्किल्स", "${skills.count { it.enabled }} सक्रिय"),
                    OrbMemoryNode("ऑर्ब", engine.labelHi),
                )
            } else {
                listOf(
                    OrbMemoryNode("Language", language.label),
                    OrbMemoryNode("Voice", selectedVoice.nameEn),
                    OrbMemoryNode("Mode", if (offlineOnly) "Offline" else "Smart AI"),
                    OrbMemoryNode("Providers", "${savedProfiles.size} saved"),
                    OrbMemoryNode("Plugins", "${skills.count { it.enabled }} active"),
                    OrbMemoryNode("Engine", engine.label),
                )
            }
        }
}

class FutureJarvisViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val settings = Settings(app)
    private val prefs = app.getSharedPreferences("jarvis_future_ui", 0)
    private val voiceManager = HindiVoiceManager(app)
    private val router = FutureChatRouter(app)
    private val memoryStore get() = MemoryStore.get(app)
    private val skillStore = SkillStore(app)

    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<FutureUiState> = _uiState.asStateFlow()

    init {
        refreshAllData()
        // Periodic lightweight hardware telemetry (deferred slightly so frame 1 stays instantaneous)
        viewModelScope.launch {
            delay(800L)
            while (true) {
                val (tele, voiceCount) = withContext(Dispatchers.IO) {
                    val t = TelemetryMonitor.read(app, if (_uiState.value.isHindiUi) "hi-IN" else "en-IN")
                    val v = voiceManager.installedHindiVoicesCount()
                    t to v
                }
                _uiState.update {
                    it.copy(
                        telemetry = tele,
                        installedHindiVoices = voiceCount,
                    )
                }
                delay(6_000L)
            }
        }
    }

    private fun buildInitialState(): FutureUiState {
        // Default to Hindi on fresh install
        val lang = LanguageManager.getPreference(app)
        val persona = AiPersona.fromId(prefs.getString("persona", AiPersona.JARVIS.id))
        val engine = OrbEngine.fromId(prefs.getString("engine", OrbEngine.DIVE.id))
        val themeMode = ThemeMode.fromId(prefs.getString("theme_mode", ThemeMode.AUTO.id))
        val isHi = lang != LanguagePreference.ENGLISH
        val welcome = if (isHi) {
            "नमस्ते! मैं ${settings.assistantName} हूँ — आपका निजी AI सहायक।\n\n• हिंदी या अंग्रेज़ी में बोलें या लिखें\n• 35+ AI प्रोवाइडर जोड़ने के लिए 'AI Hub' खोलें\n• ऑर्ब को घुमाएँ, पिंच करें या टैप करके पर्सोना बदलें"
        } else {
            "Hello! I am ${settings.assistantName} — your personal AI assistant.\n\n• Speak or type naturally in Hindi or English\n• Open 'AI Hub' to connect any of 35+ AI providers\n• Drag, pinch, or tap the Orb to switch personas"
        }
        val savedOrbId = CustomStudioStore.activeOrbId(app)
        val savedOrb = savedOrbId?.let { id -> CustomStudioStore.loadOrbs(app).firstOrNull { it.id == id } }
        val savedModelId = CustomStudioStore.activeModelId(app)
        val savedModel = savedModelId?.let { id -> CustomStudioStore.loadModels(app).firstOrNull { it.id == id } }
        return FutureUiState(
            persona = persona,
            engine = savedOrb?.engine ?: engine,
            themeMode = themeMode,
            language = lang,
            selectedVoice = voiceManager.selectedPreset,
            voiceSpeed = voiceManager.speedMultiplier,
            voicePitchOffset = voiceManager.pitchOffset,
            autoSpeak = voiceManager.autoSpeakEnabled,
            offlineOnly = settings.aiMode.name == "OFFLINE",
            assistantName = savedModel?.name ?: settings.assistantName,
            personalityNote = savedModel?.systemPrompt ?: settings.personalityInstructions,
            activeCustomOrb = savedOrb,
            activeCustomModel = savedModel,
            messages = listOf(FutureChatMessage(isUser = false, text = welcome, badge = savedModel?.name ?: persona.displayName, meta = "Ready")),
        )
    }

    fun refreshAllData() {
        viewModelScope.launch(Dispatchers.IO) {
            val profiles = settings.profiles()
            val primaryId = settings.primaryId
            val memories = runCatching { memoryStore.memories("", "All") }.getOrDefault(emptyList())
            val skills = runCatching { skillStore.all() }.getOrDefault(emptyList())
            val corrections = runCatching { memoryStore.phraseCorrections().size }.getOrDefault(0)
            _uiState.update {
                it.copy(
                    savedProfiles = profiles,
                    primaryProfileId = primaryId,
                    memories = memories,
                    skills = skills,
                    customVoiceCount = corrections,
                )
            }
        }
    }

    // ---- Navigation & Orb Controls ----

    fun selectTab(tab: FutureTab) { _uiState.update { it.copy(tab = tab) } }

    fun selectPersona(persona: AiPersona, announce: Boolean = false) {
        prefs.edit().putString("persona", persona.id).apply()
        _uiState.update { it.copy(persona = persona) }
        if (announce && _uiState.value.autoSpeak) {
            val line = if (_uiState.value.isHindiUi) "${persona.displayName} सक्रिय।" else "${persona.displayName} active."
            speakText(line)
        }
    }

    fun nextPersona() {
        val all = AiPersona.entries
        val next = all[(all.indexOf(_uiState.value.persona) + 1) % all.size]
        selectPersona(next, announce = false)
    }

    fun selectEngine(engine: OrbEngine) {
        prefs.edit().putString("engine", engine.id).apply()
        _uiState.update { it.copy(engine = engine, autoDive = if (engine == OrbEngine.DIVE) it.autoDive else false, zoomLevel = if (engine == OrbEngine.DIVE) 0f else 1f) }
    }

    fun applyCustomOrb(orb: CustomOrbDesign?) {
        if (orb != null) {
            prefs.edit().putString("engine", orb.engine.id).apply()
            _uiState.update {
                it.copy(
                    activeCustomOrb = orb,
                    engine = orb.engine,
                    snackMessage = if (it.isHindiUi) "ऑर्ब सक्रिय: ${orb.name}" else "Custom orb active: ${orb.name}",
                )
            }
        } else {
            _uiState.update { it.copy(activeCustomOrb = null) }
        }
    }

    fun applyCustomModel(model: CustomAiModel?) {
        if (model != null) {
            val basePersona = AiPersona.fromId(model.basePersonaId)
            settings.assistantName = model.name
            settings.personalityInstructions = model.systemPrompt
            voiceManager.speedMultiplier = model.voiceSpeed
            _uiState.update {
                it.copy(
                    activeCustomModel = model,
                    persona = basePersona,
                    assistantName = model.name,
                    personalityNote = model.systemPrompt,
                    voiceSpeed = model.voiceSpeed,
                    snackMessage = if (it.isHindiUi) "AI मॉडल सक्रिय: ${model.name}" else "Custom model active: ${model.name}",
                )
            }
        } else {
            _uiState.update { it.copy(activeCustomModel = null) }
        }
    }

    fun toggleAutoDive() {
        _uiState.update {
            val next = !it.autoDive
            it.copy(engine = if (next) OrbEngine.DIVE else it.engine, autoDive = next)
        }
    }

    fun adjustZoom(delta: Float) {
        _uiState.update { st ->
            if (st.engine == OrbEngine.DIVE) {
                st.copy(zoomLevel = st.zoomLevel + delta)
            } else {
                st.copy(zoomLevel = (st.zoomLevel.takeIf { it > 0.1f } ?: 1f) + delta * 0.45f)
            }
        }
    }

    fun cycleOrbState() {
        _uiState.update { it.copy(orbState = it.orbState.next()) }
    }

    fun setOrbListening(active: Boolean) {
        _uiState.update { it.copy(orbState = if (active) OrbState.LISTENING else OrbState.IDLE) }
    }

    fun selectOrbMemory(node: OrbMemoryNode?) {
        _uiState.update { it.copy(selectedOrbMemory = node) }
    }

    // ---- Theme Mode (Auto / Dark / Light) ----

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString("theme_mode", mode.id).apply()
        _uiState.update {
            val label = if (it.isHindiUi) mode.labelHi else mode.labelEn
            it.copy(
                themeMode = mode,
                snackMessage = if (it.isHindiUi) "थीम बदली गई: $label" else "Theme set to $label",
            )
        }
    }

    fun cycleThemeMode() {
        setThemeMode(_uiState.value.themeMode.next())
    }

    // ---- Language & Voice ----

    fun setLanguage(pref: LanguagePreference) {
        LanguageManager.setPreference(app, pref)
        _uiState.update {
            it.copy(
                language = pref,
                snackMessage = if (pref == LanguagePreference.ENGLISH) "Language switched to English" else "भाषा बदली गई: ${pref.nativeLabel}",
            )
        }
    }

    fun cycleLanguage() {
        val order = listOf(LanguagePreference.HINDI, LanguagePreference.HINGLISH, LanguagePreference.ENGLISH, LanguagePreference.AUTO_DETECT)
        val idx = order.indexOf(_uiState.value.language).coerceAtLeast(0)
        setLanguage(order[(idx + 1) % order.size])
    }

    fun selectVoicePreset(preset: FutureVoicePreset, preview: Boolean = true) {
        voiceManager.selectedPreset = preset
        _uiState.update { it.copy(selectedVoice = preset, orbState = if (preview) OrbState.SPEAKING else it.orbState) }
        if (preview) {
            voiceManager.previewPreset(preset, useHindi = _uiState.value.isHindiUi) {
                _uiState.update { st -> if (st.orbState == OrbState.SPEAKING) st.copy(orbState = OrbState.IDLE) else st }
            }
        }
    }

    fun setVoiceSpeed(speed: Float) {
        voiceManager.speedMultiplier = speed
        _uiState.update { it.copy(voiceSpeed = speed) }
    }

    fun setVoicePitchOffset(offset: Float) {
        voiceManager.pitchOffset = offset
        _uiState.update { it.copy(voicePitchOffset = offset) }
    }

    fun setAutoSpeak(enabled: Boolean) {
        voiceManager.autoSpeakEnabled = enabled
        _uiState.update { it.copy(autoSpeak = enabled) }
        if (!enabled) voiceManager.stop()
    }

    fun speakText(text: String) {
        val isHi = _uiState.value.isHindiUi
        _uiState.update { it.copy(orbState = OrbState.SPEAKING) }
        val loc = if (isHi) Locale.forLanguageTag("hi-IN") else Locale.forLanguageTag("en-IN")
        voiceManager.speak(text, loc) {
            _uiState.update { st -> if (st.orbState == OrbState.SPEAKING) st.copy(orbState = OrbState.IDLE) else st }
        }
    }

    fun stopSpeaking() {
        voiceManager.stop()
        _uiState.update { it.copy(orbState = OrbState.IDLE) }
    }

    // ---- Mode toggles ----

    fun setOfflineOnly(offline: Boolean) {
        settings.aiMode = if (offline) com.jarvis.assistant.ai.AiMode.OFFLINE else com.jarvis.assistant.ai.AiMode.AUTO
        _uiState.update {
            it.copy(
                offlineOnly = offline,
                snackMessage = if (offline) (if (it.isHindiUi) "ऑफ़लाइन मोड चालू" else "Offline mode enabled")
                else (if (it.isHindiUi) "स्मार्ट मल्टी-मॉडल राउटिंग चालू" else "Smart multi-model routing enabled"),
            )
        }
    }

    fun toggleWebSearch() {
        _uiState.update { it.copy(useWebSearch = !it.useWebSearch) }
    }

    fun toggleCodingMode() {
        _uiState.update { it.copy(codingMode = !it.codingMode) }
    }

    // ---- Attachments (PDF/DOC/Code via OpenDocument & Image via PickVisualMedia) ----

    fun attachDocument(uri: Uri, switchToChat: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { FileIntelligence.readUri(app, uri) }
                .onSuccess { parsed ->
                    val att = ChatAttachment(name = parsed.displayName, isImage = false, parsedFile = parsed)
                    _uiState.update {
                        it.copy(
                            attachment = att,
                            codingMode = parsed.isCode || it.codingMode,
                            tab = if (switchToChat) FutureTab.CHAT else it.tab,
                            snackMessage = if (it.isHindiUi) "फ़ाइल जोड़ी गई: ${parsed.displayName}" else "Attached: ${parsed.displayName}",
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackMessage = "File error: ${err.message}") }
                }
        }
    }

    fun attachImage(uri: Uri, switchToChat: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val raw = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Could not read image")
                val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: error("Invalid image")
                val maxDim = 1024
                val scale = minOf(1f, maxDim.toFloat() / maxOf(bmp.width, bmp.height).toFloat())
                val scaled = if (scale < 1f) {
                    Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true)
                } else bmp
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
                if (scaled !== bmp) scaled.recycle()
                bmp.recycle()
                out.toByteArray()
            }.onSuccess { jpeg ->
                val att = ChatAttachment(name = "Image (${jpeg.size / 1024} KB)", isImage = true, imageJpegBytes = jpeg)
                _uiState.update {
                    it.copy(
                        attachment = att,
                        tab = if (switchToChat) FutureTab.CHAT else it.tab,
                        snackMessage = if (it.isHindiUi) "इमेज विश्लेषण के लिए तैयार!" else "Image attached for vision analysis!",
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(snackMessage = "Image error: ${err.message}") }
            }
        }
    }

    fun clearAttachment() { _uiState.update { it.copy(attachment = null) } }

    // ---- Chat & Routing ----

    fun onInputChanged(value: String) { _uiState.update { it.copy(inputText = value) } }

    fun sendPrompt(overridePrompt: String? = null, openChatTab: Boolean = true) {
        val st = _uiState.value
        val prompt = (overridePrompt ?: st.inputText).trim()
        val att = st.attachment
        if (prompt.isEmpty() && att == null) return

        val displayPrompt = prompt.ifBlank { if (att?.isImage == true) (if (st.isHindiUi) "इस इमेज का विश्लेषण करो" else "Analyze this image") else (if (st.isHindiUi) "इस फ़ाइल का सारांश बताओ" else "Summarize this file") }
        val userMsg = FutureChatMessage(isUser = true, text = displayPrompt, attachmentName = att?.name)

        // Instant zero-latency Hindi/English device & Dynamic Island shortcuts
        if (att == null) {
            val shortcutReply = tryHandleDeviceShortcut(displayPrompt, st.isHindiUi)
            if (shortcutReply != null) {
                val aiMsg = FutureChatMessage(
                    isUser = false,
                    text = shortcutReply,
                    badge = if (st.isHindiUi) "स्क्रीन कंट्रोल" else "Screen Control",
                    meta = "Local · Instant",
                    isOffline = true,
                )
                _uiState.update {
                    it.copy(
                        inputText = "",
                        tab = if (openChatTab) FutureTab.CHAT else it.tab,
                        messages = (it.messages + userMsg + aiMsg).takeLast(120),
                        orbState = if (it.autoSpeak) OrbState.SPEAKING else OrbState.IDLE,
                    )
                }
                if (_uiState.value.autoSpeak) speakText(shortcutReply)
                return
            }
        }

        val historyPairs = st.messages.takeLast(8).chunked(2).mapNotNull { chunk ->
            if (chunk.size == 2 && chunk[0].isUser && !chunk[1].isUser) chunk[0].text to chunk[1].text else null
        }

        _uiState.update {
            it.copy(
                inputText = "",
                attachment = null,
                isSending = true,
                orbState = OrbState.THINKING,
                tab = if (openChatTab) FutureTab.CHAT else it.tab,
                messages = (it.messages + userMsg).takeLast(120),
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            val res = router.route(
                prompt = displayPrompt,
                personaName = st.assistantName.ifBlank { st.persona.displayName },
                personaTrait = if (st.isHindiUi) st.persona.subHi else st.persona.subEn,
                language = st.language,
                offlineOnly = st.offlineOnly,
                useWebSearch = st.useWebSearch,
                codingMode = st.codingMode,
                attachment = att,
                history = historyPairs,
                telemetry = st.telemetry,
                activeMode = st.persona.linkedHudMode,
            )

            val aiMsg = FutureChatMessage(
                isUser = false,
                text = res.text,
                badge = res.sourceBadge,
                meta = buildString {
                    append(res.providerLabel)
                    if (res.usedFallback) append(" · fallback")
                },
                isOffline = res.isOffline,
                sources = res.sources,
            )

            withContext(Dispatchers.Main) {
                if (res.offlineResult is OfflineResult.StartWhatsApp) {
                    val flow = WhatsAppFlow.startFlow(res.offlineResult.command)
                    _uiState.update { it.copy(whatsAppFlow = flow) }
                }
                _uiState.update {
                    it.copy(
                        isSending = false,
                        messages = (it.messages + aiMsg).takeLast(120),
                        orbState = if (it.autoSpeak) OrbState.SPEAKING else OrbState.IDLE,
                    )
                }
                refreshAllData()
                if (_uiState.value.autoSpeak) {
                    speakText(res.text)
                }
            }
        }
    }

    fun clearChat() {
        _uiState.update {
            it.copy(
                messages = listOf(
                    FutureChatMessage(
                        isUser = false,
                        text = if (it.isHindiUi) "चैट साफ़ हो गई। नया प्रश्न पूछें!" else "Chat cleared. Ask anything!",
                        badge = it.persona.displayName,
                    ),
                ),
            )
        }
    }

    fun confirmWhatsApp() {
        val flow = _uiState.value.whatsAppFlow ?: return
        val outcome = WhatsAppFlow.launchConfirmed(app, flow.command).getOrElse { "Error: ${it.message}" }
        _uiState.update { it.copy(whatsAppFlow = flow.copy(step = WhatsAppStep.OPENED_IN_WHATSAPP), snackMessage = outcome) }
    }

    fun cancelWhatsApp() {
        _uiState.update { it.copy(whatsAppFlow = null, snackMessage = "WhatsApp draft cancelled.") }
    }

    // ---- AI Provider Hub (35+ Providers, Multi-Key, Live Testing) ----

    fun saveProviderProfile(
        existingId: String? = null,
        providerId: String,
        displayName: String,
        apiKey: String,
        modelId: String,
        baseUrl: String,
        makePrimary: Boolean = true,
        autoTest: Boolean = true,
    ): ModelProfile {
        val meta = ProviderCatalog.metaFor(providerId)
        val cleanUrl = baseUrl.trim().ifBlank { meta.preset.defaultBaseUrl }
        val cleanModel = modelId.trim().ifBlank { meta.preset.defaultModel }
        val cleanName = displayName.trim().ifBlank { meta.preset.label }
        val profile = ModelProfile(
            id = existingId ?: UUID.randomUUID().toString(),
            name = cleanName,
            providerId = providerId,
            baseUrl = cleanUrl,
            apiKey = apiKey.trim(),
            model = cleanModel,
        )
        settings.saveProfile(profile)
        if (makePrimary || settings.primaryId == null) settings.primaryId = profile.id
        refreshAllData()
        _uiState.update {
            it.copy(snackMessage = if (it.isHindiUi) "$cleanName सुरक्षित रूप से सेव हुआ" else "Saved $cleanName securely")
        }
        if (autoTest) testProvider(profile)
        return profile
    }

    fun setPrimaryProfile(id: String) {
        settings.primaryId = id
        refreshAllData()
        val name = settings.profiles().firstOrNull { it.id == id }?.name.orEmpty()
        _uiState.update {
            it.copy(snackMessage = if (it.isHindiUi) "प्राथमिक AI बदला गया: $name" else "Primary AI set to $name")
        }
    }

    fun deleteProviderProfile(id: String) {
        settings.deleteProfile(id)
        refreshAllData()
        _uiState.update {
            it.copy(
                providerTestResults = it.providerTestResults - id,
                snackMessage = if (it.isHindiUi) "प्रोवाइडर हटाया गया" else "Provider removed",
            )
        }
    }

    fun testProvider(profile: ModelProfile) {
        _uiState.update {
            it.copy(
                testingProfileIds = it.testingProfileIds + profile.id,
                providerTestResults = it.providerTestResults + (
                    profile.id to ProviderTestResult(ConnectionStatus.TESTING, message = "Testing…")
                    ),
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val result = ProviderTester.test(profile)
            settings.saveModelTest(
                profile.id,
                latencyMs = result.latencyMs,
                supportsTools = result.supportsTools,
                error = if (result.status == ConnectionStatus.CONNECTED) "" else result.message,
            )
            _uiState.update {
                it.copy(
                    testingProfileIds = it.testingProfileIds - profile.id,
                    providerTestResults = it.providerTestResults + (profile.id to result),
                )
            }
        }
    }

    // ---- Memory Vault ----

    fun addMemory(text: String, isStyle: Boolean = false) {
        val clean = text.trim()
        if (clean.length < 3) return
        viewModelScope.launch(Dispatchers.IO) {
            memoryStore.addFact(clean, style = isStyle)
            refreshAllData()
            _uiState.update {
                it.copy(snackMessage = if (it.isHindiUi) "मेमोरी में सुरक्षित!" else "Saved to memory!")
            }
        }
    }

    fun deleteMemory(item: MemoryStore.Item) {
        viewModelScope.launch(Dispatchers.IO) {
            memoryStore.delete(item.kind, item.id)
            refreshAllData()
        }
    }

    fun clearMemories() {
        viewModelScope.launch(Dispatchers.IO) {
            memoryStore.clearAll()
            refreshAllData()
            _uiState.update {
                it.copy(snackMessage = if (it.isHindiUi) "सारी मेमोरी साफ़ कर दी गई" else "All memories cleared")
            }
        }
    }

    fun addCustomVoiceCommand(heard: String, means: String) {
        if (heard.isBlank() || means.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            memoryStore.addPhraseCorrection(heard, means)
            refreshAllData()
            _uiState.update {
                it.copy(snackMessage = if (it.isHindiUi) "कस्टम वॉयस कमांड जोड़ा गया!" else "Custom voice command saved!")
            }
        }
    }

    // ---- Plugins / Skills ----

    fun toggleSkillInstall(id: String, installed: Boolean) {
        skillStore.setInstalled(id, installed)
        refreshAllData()
    }

    fun toggleSkillEnabled(id: String, enabled: Boolean) {
        skillStore.setEnabled(id, enabled)
        refreshAllData()
    }

    fun addCustomSkill(name: String, desc: String, prompt: String) {
        if (name.isBlank()) return
        skillStore.addCustomSkill(name, desc.ifBlank { "Custom prompt plugin" }, "Custom", prompt)
        refreshAllData()
        _uiState.update { it.copy(snackMessage = if (it.isHindiUi) "नया प्लगइन जुड़ गया!" else "Custom plugin added!") }
    }

    // ---- Web Search ----

    fun runWebSearch(query: String, offline: Boolean) {
        val q = query.trim()
        if (q.isEmpty()) return
        _uiState.update { it.copy(isSearching = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val res = if (offline) SearchEngine.searchOffline(app, q) else SearchEngine.searchOnline(q)
            _uiState.update { it.copy(isSearching = false, searchResponse = res) }
        }
    }

    // ---- Custom Personality ----

    fun savePersonality(name: String, instructions: String) {
        settings.assistantName = name.ifBlank { "Jarvis" }
        settings.personalityInstructions = instructions
        _uiState.update {
            it.copy(
                assistantName = settings.assistantName,
                personalityNote = settings.personalityInstructions,
                snackMessage = if (it.isHindiUi) "पर्सनैलिटी अपडेट हो गई" else "Personality updated",
            )
        }
    }

    fun consumeSnack() { _uiState.update { it.copy(snackMessage = null) } }

    private fun tryHandleDeviceShortcut(rawPrompt: String, isHi: Boolean): String? {
        val q = rawPrompt.trim().lowercase(Locale.ROOT)
        val wantShowIsland = listOf("show island", "open island", "dock island", "आइलैंड दिखाओ", "आइलैंड खोलो", "island dikhao").any { q.contains(it) }
        val wantHideIsland = listOf("hide island", "close island", "आइलैंड छुपाओ", "आइलैंड बंद", "island chupao", "island band").any { q.contains(it) }
        val wantScrollUp = listOf("scroll up", "ऊपर स्क्रॉल", "upar scroll").any { q.contains(it) }
        val wantScrollDown = listOf("scroll down", "नीचे स्क्रॉल", "niche scroll", "neeche scroll").any { q.contains(it) }
        val wantBack = q == "back" || q == "go back" || listOf("वापस जाओ", "पीछे जाओ", "wapas jao", "piche jao").any { q.contains(it) }
        val wantHome = q == "home" || q == "go home" || listOf("होम जाओ", "होम स्क्रीन", "home jao").any { q.contains(it) }
        val wantTestCursor = listOf("test cursor", "test cursors", "show cursors", "कर्सर टेस्ट", "कर्सर दिखाओ", "cursor dikhao", "cursor test").any { q.contains(it) }
        val wantReadScreen = listOf("read screen", "scan screen", "स्क्रीन पढ़ो", "स्क्रीन देखो", "screen padho", "screen dekho").any { q.contains(it) }

        val matchedAny = wantShowIsland || wantHideIsland || wantScrollUp || wantScrollDown || wantBack || wantHome || wantTestCursor || wantReadScreen
        if (!matchedAny) return null

        val svc = com.jarvis.assistant.accessibility.JarvisAccessibilityService.instance
            ?: return if (isHi) {
                "स्क्रीन कंट्रोल, डायनामिक आइलैंड और क्यूट कर्सर के लिए कृपया सेटिंग्स में Jarvis Accessibility अनुमति चालू करें (Lab → Dynamic Island)।"
            } else {
                "Please enable Jarvis Accessibility permission first (Lab → Dynamic Island) to control the screen, Island, and cute cursors."
            }

        return when {
            wantShowIsland -> {
                val count = svc.cursorOverlay.manager.multi.activeCount().coerceAtLeast(1)
                svc.island.showStandby(count)
                if (isHi) "डायनामिक आइलैंड कैमरा के पास डॉक कर दिया गया।" else "Dynamic Island docked near the camera cutout."
            }
            wantHideIsland -> {
                svc.island.hide()
                if (isHi) "डायनामिक आइलैंड छुपा दिया गया।" else "Dynamic Island hidden."
            }
            wantScrollUp -> {
                val msg = svc.scroll(null, "up")
                if (isHi) "ऊपर स्क्रॉल किया गया। ($msg)" else msg
            }
            wantScrollDown -> {
                val msg = svc.scroll(null, "down")
                if (isHi) "नीचे स्क्रॉल किया गया। ($msg)" else msg
            }
            wantBack -> {
                val msg = svc.pressKey("back")
                if (isHi) "वापस जाया गया। ($msg)" else msg
            }
            wantHome -> {
                val msg = svc.pressKey("home")
                if (isHi) "होम स्क्रीन खोली गई। ($msg)" else msg
            }
            wantTestCursor -> {
                val parsed = Regex("""\b(\d{1,4})\b""").find(q)?.groupValues?.get(1)?.toIntOrNull()
                val count = when {
                    parsed != null -> parsed.coerceIn(1, 1000)
                    q.contains("हज़ार") || q.contains("hazar") -> 1000
                    q.contains("सौ") || q.contains("sau") -> 100
                    q.contains("तीन") -> 3
                    q.contains("एक") -> 1
                    else -> 12
                }
                svc.cursorOverlay.demoMultiCursors(count)
                svc.island.updateCursorBadge(count)
                if (isHi) "स्क्रीन पर $count कर्सर स्वॉर्म चालू किया गया (1→1000 क्षमता)।" else "Launched $count-cursor swarm (up to 1000 dynamic tasks)."
            }
            wantReadScreen -> {
                val snap = runCatching { svc.readScreen(45) }.getOrNull()
                if (snap == null) {
                    if (isHi) "अभी स्क्रीन पढ़ी नहीं जा सकी।" else "Could not read the screen right now."
                } else {
                    val items = snap.elements.values
                        .mapNotNull { (it.text ?: it.contentDescription)?.toString()?.trim()?.takeIf(String::isNotEmpty) }
                        .distinct()
                        .take(10)
                    if (items.isEmpty()) {
                        if (isHi) "स्क्रीन स्कैन हो गई (${snap.elements.size} तत्व), पर कोई टेक्स्ट नहीं मिला।" else "Scanned screen (${snap.elements.size} nodes), no visible text found."
                    } else {
                        val prefix = if (isHi) "स्क्रीन पर दिखा टेक्स्ट (${items.size}):\n• " else "Visible on screen (${items.size}):\n• "
                        prefix + items.joinToString("\n• ")
                    }
                }
            }
            else -> null
        }
    }

    override fun onCleared() {
        voiceManager.shutdown()
        super.onCleared()
    }
}
