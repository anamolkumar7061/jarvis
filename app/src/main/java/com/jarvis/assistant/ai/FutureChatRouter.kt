package com.jarvis.assistant.ai

import android.content.Context
import com.jarvis.assistant.ModelProfile
import com.jarvis.assistant.Settings
import com.jarvis.assistant.agent.Llm
import com.jarvis.assistant.agent.ToolOutput
import com.jarvis.assistant.files.ParsedFile
import com.jarvis.assistant.hud.HudTelemetry
import com.jarvis.assistant.hud.OfflineCommandEngine
import com.jarvis.assistant.hud.OfflineResult
import com.jarvis.assistant.hud.PersonalityMode
import com.jarvis.assistant.memory.MemoryStore
import com.jarvis.assistant.persona.LanguageManager
import com.jarvis.assistant.persona.LanguagePreference
import com.jarvis.assistant.search.SearchEngine
import com.jarvis.assistant.skills.SkillStore

data class ChatAttachment(
    val name: String,
    val isImage: Boolean,
    val parsedFile: ParsedFile? = null,
    val imageJpegBytes: ByteArray? = null,
)

data class FutureRouteResponse(
    val text: String,
    val sourceBadge: String,
    val providerLabel: String,
    val isOffline: Boolean,
    val usedFallback: Boolean = false,
    val latencyMs: Long = 0L,
    val offlineResult: OfflineResult? = null,
    val sources: List<String> = emptyList(),
)

/**
 * Intelligent multi-model AI router for Jarvis Future AI.
 * Combines offline commands, local MemoryStore context, active SkillStore plugins,
 * optional live web search grounding (Wikipedia + DuckDuckGo), SAF document/PDF/code context,
 * multimodal image understanding, and automatic fallback across all 35 configured AI providers.
 */
class FutureChatRouter(private val context: Context) {
    private val appContext = context.applicationContext
    private val settings = Settings(appContext)
    private val offlineEngine = OfflineCommandEngine(appContext)

    fun route(
        prompt: String,
        personaName: String,
        personaTrait: String,
        language: LanguagePreference,
        offlineOnly: Boolean,
        useWebSearch: Boolean,
        codingMode: Boolean,
        attachment: ChatAttachment?,
        history: List<Pair<String, String>>,
        telemetry: HudTelemetry,
        activeMode: PersonalityMode,
    ): FutureRouteResponse {
        val clean = prompt.trim()
        val isHindi = language != LanguagePreference.ENGLISH

        // 1. Check instant memory save/forget commands (Hindi & English)
        handleMemoryShortcut(clean, isHindi)?.let { reply ->
            return FutureRouteResponse(
                text = reply,
                sourceBadge = "MEMORY",
                providerLabel = "Local Memory Vault",
                isOffline = true,
            )
        }

        // 2. Check offline instant device/app/math/WhatsApp commands when no file/image/web search is forced
        if (attachment == null && !useWebSearch && !codingMode) {
            val quick = offlineEngine.handle(clean, activeMode, telemetry)
            if (quick !is OfflineResult.Reply || quick.tag !in setOf("LOCAL", "OFFLINE")) {
                val badge = when (quick) {
                    is OfflineResult.Reply -> quick.tag
                    is OfflineResult.SwitchMode -> "MODE"
                    is OfflineResult.StartWhatsApp -> "WHATSAPP"
                    is OfflineResult.OpenFilesPanel -> "FILES"
                }
                val text = when (quick) {
                    is OfflineResult.Reply -> quick.text
                    is OfflineResult.SwitchMode -> "${quick.mode.displayName} मोड सक्रिय किया गया।"
                    is OfflineResult.StartWhatsApp -> "WhatsApp संदेश ड्राफ्ट तैयार है — कृपया पुष्टि करें।"
                    is OfflineResult.OpenFilesPanel -> quick.message
                }
                return FutureRouteResponse(
                    text = text,
                    sourceBadge = badge,
                    providerLabel = "Jarvis On-Device",
                    isOffline = true,
                    offlineResult = quick,
                )
            }
        }

        // 3. Offline document / code quick analysis if offline or no AI providers saved
        val candidates = if (offlineOnly || !telemetry.online) {
            emptyList()
        } else {
            settings.modelsInOrder().filter {
                val cfg = it.toConfig()
                !cfg.preset.needsKey || cfg.apiKey.isNotBlank()
            }
        }

        if (candidates.isEmpty()) {
            return buildOfflineFallback(clean, isHindi, offlineOnly, telemetry.online, useWebSearch, attachment)
        }

        // 4. Optional live web search grounding
        val searchSources = mutableListOf<String>()
        val searchContext = if (useWebSearch) {
            val sr = SearchEngine.searchOnline(clean)
            if (sr.results.isNotEmpty()) {
                sr.results.take(4).forEach { r ->
                    searchSources += "${r.title} (${r.source})"
                }
                "\n\n=== WEB SEARCH RESULTS ===\n" +
                    sr.results.take(4).joinToString("\n") { "- ${it.title}: ${it.snippet} [${it.source}]" }
            } else ""
        } else ""

        // 5. Intelligent memory context (respects user privacy toggle!)
        val memoryBlock = runCatching {
            MemoryStore.get(appContext).promptContext(
                task = clean,
                toLocal = Endpoints.isLocal(candidates.first().toConfig().baseUrl),
                shareWithCloud = settings.shareMemoryWithCloud,
            )
        }.getOrDefault("")

        // 6. Active Skill / Plugin prompt augmentations
        val skillBlock = runCatching {
            SkillStore(appContext).installedEnabled()
                .mapNotNull { it.promptTemplate.takeIf(String::isNotBlank) }
                .take(4)
                .joinToString("\n- ")
        }.getOrDefault("")

        val langDirective = LanguageManager.buildSystemInstruction(
            preference = language,
            userInput = clean,
            customNote = settings.customLanguageNote,
        )

        val systemPrompt = buildString {
            append("You are $personaName, a next-generation futuristic personal AI assistant designed for Indian users. ")
            append("Active persona trait: $personaTrait. ")
            append(langDirective)
            append(" Keep replies clear, helpful, intelligent, and naturally conversational.")
            if (codingMode) {
                append(" You are in CODING ASSISTANT mode: provide clean, production-grade code with concise explanations.")
            }
            if (settings.personalityInstructions.isNotBlank()) {
                append("\nCustom user persona instructions: ${settings.personalityInstructions}")
            }
            if (memoryBlock.isNotBlank()) {
                append("\n\n=== USER MEMORY ===\n$memoryBlock")
            }
            if (skillBlock.isNotBlank()) {
                append("\n\n=== ACTIVE PLUGINS ===\n- $skillBlock")
            }
            if (attachment?.parsedFile != null && attachment.parsedFile.text.isNotBlank()) {
                val pf = attachment.parsedFile
                append("\n\n=== ATTACHED FILE (${pf.displayName}) ===\n${pf.text.take(6500)}")
            }
            if (searchContext.isNotBlank()) {
                append(searchContext)
            }
        }

        // 7. Route across candidate models with automatic fallback
        val errors = mutableListOf<String>()
        candidates.take(4).forEachIndexed { index, profile ->
            val cfg = profile.toConfig()
            val start = System.nanoTime()
            try {
                val session = Llm.newSession(cfg, systemPrompt, emptyList())
                session.seedHistory(history.takeLast(6))
                val toolOutputs = if (attachment?.isImage == true && attachment.imageJpegBytes != null) {
                    listOf(
                        ToolOutput(
                            callId = com.jarvis.assistant.agent.OpenAiCompatibleSession.USER_IMAGE_CALL_ID,
                            text = "User attached image: ${attachment.name}",
                            imageJpeg = attachment.imageJpegBytes,
                        ),
                    )
                } else emptyList()
                val turn = if (toolOutputs.isNotEmpty()) {
                    session.send(clean.ifBlank { if (isHindi) "इस इमेज में क्या है? विस्तार से समझाओ।" else "Describe and analyze this image." }, toolOutputs)
                } else {
                    session.send(clean, emptyList())
                }
                val elapsedMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
                val answer = turn.text.ifBlank { turn.stopNote ?: if (isHindi) "कोई उत्तर नहीं मिला।" else "No response received." }
                return FutureRouteResponse(
                    text = answer,
                    sourceBadge = if (useWebSearch && searchSources.isNotEmpty()) "WEB + AI" else if (attachment != null) "VISION/DOC" else if (codingMode) "CODE AI" else profile.providerId.uppercase(),
                    providerLabel = "${profile.name} · ${cfg.model} (${elapsedMs}ms)",
                    isOffline = Endpoints.isLocal(cfg.baseUrl),
                    usedFallback = index > 0,
                    latencyMs = elapsedMs,
                    sources = searchSources,
                )
            } catch (e: Throwable) {
                val scrubbed = ProviderTester.scrub(e.message.orEmpty(), cfg.apiKey)
                errors += "${profile.name}: ${scrubbed.take(90)}"
            }
        }

        // All providers failed — honest fallback
        val errSummary = errors.joinToString("\n• ")
        val msg = if (isHindi) {
            "AI प्रोवाइडर से संपर्क नहीं हो सका:\n• $errSummary\n\nकृपया 'AI Hub' टैब में अपनी API Key या मॉडल जाँचें।"
        } else {
            "Could not reach configured AI provider(s):\n• $errSummary\n\nCheck your API key or model in the AI Hub tab."
        }
        return FutureRouteResponse(
            text = msg,
            sourceBadge = "ERROR",
            providerLabel = "Fallback exhausted",
            isOffline = true,
        )
    }

    private fun handleMemoryShortcut(text: String, isHindi: Boolean): String? {
        val lower = text.lowercase()
        val saveMatch = Regex("""^(?:yaad\s*rakh(?:o|na)?|remember(?:\s+that)?)\s*[:\-]?\s+(.+)$""", RegexOption.IGNORE_CASE).matchEntire(text)
            ?: Regex("""^याद\s*रखो\s*[:\-]?\s+(.+)$""").matchEntire(text)
        if (saveMatch != null) {
            val fact = saveMatch.groupValues[1].trim()
            if (fact.length >= 3) {
                MemoryStore.get(appContext).addFact(fact, style = false)
                return if (isHindi) "जी, मैंने अपनी मेमोरी में याद रख लिया: \"$fact\"" else "Got it — saved to memory: \"$fact\""
            }
        }
        if (lower == "sab bhul jao" || text == "सब भूल जाओ" || lower == "forget everything") {
            MemoryStore.get(appContext).clearAll()
            return if (isHindi) "सारी स्थानीय मेमोरी साफ़ कर दी गई है।" else "All local memory cleared."
        }
        val forgetMatch = Regex("""^(?:forget|bhul jao)\s+(.+)$""", RegexOption.IGNORE_CASE).matchEntire(text)
        if (forgetMatch != null) {
            val target = forgetMatch.groupValues[1].trim()
            val removed = MemoryStore.get(appContext).forget(target)
            return if (isHindi) "मेमोरी से $removed आइटम हटा दिए गए।" else "Removed $removed memory item(s)."
        }
        return null
    }

    private fun buildOfflineFallback(
        prompt: String,
        isHindi: Boolean,
        offlineOnly: Boolean,
        online: Boolean,
        useWebSearch: Boolean,
        attachment: ChatAttachment?,
    ): FutureRouteResponse {
        // Local PDF/doc/code report works 100% offline!
        if (attachment?.parsedFile != null) {
            val report = com.jarvis.assistant.files.FileIntelligence.buildLocalReport(attachment.parsedFile)
            return FutureRouteResponse(
                text = report,
                sourceBadge = "OFFLINE DOC",
                providerLabel = "On-Device FileIntelligence",
                isOffline = true,
            )
        }
        // Web search without LLM still returns real Wikipedia + DuckDuckGo results!
        if (useWebSearch && online && !offlineOnly) {
            val sr = SearchEngine.searchOnline(prompt)
            if (sr.results.isNotEmpty()) {
                val formatted = sr.results.take(4).joinToString("\n\n") { "• ${it.title}\n${it.snippet}\n(${it.source})" }
                return FutureRouteResponse(
                    text = formatted,
                    sourceBadge = "WEB SEARCH",
                    providerLabel = "Wikipedia + DuckDuckGo (HTTPS)",
                    isOffline = false,
                    sources = sr.results.take(4).map { "${it.title} (${it.source})" },
                )
            }
        }
        // Local memory search
        val localHits = SearchEngine.searchOffline(appContext, prompt).results
        if (localHits.isNotEmpty()) {
            val formatted = localHits.take(3).joinToString("\n") { "• ${it.title}: ${it.snippet}" }
            return FutureRouteResponse(
                text = (if (isHindi) "ऑफ़लाइन मेमोरी में ये जानकारी मिली:\n" else "Found in offline memory:\n") + formatted,
                sourceBadge = "MEMORY",
                providerLabel = "Local Memory Search",
                isOffline = true,
            )
        }

        val reason = when {
            offlineOnly -> if (isHindi) "ऑफ़लाइन मोड चालू है।" else "Offline mode is enabled."
            !online -> if (isHindi) "इंटरनेट उपलब्ध नहीं है।" else "No internet connection."
            else -> if (isHindi) "अभी कोई AI API Key जुड़ी नहीं है।" else "No AI provider API key is configured yet."
        }
        val tip = if (isHindi) {
            "$reason\n\n• त्वरित ऑफ़लाइन कमांड: \"time\", \"battery\", \"24 * 15\", \"note: ...\", \"याद रखो: ...\", \"open YouTube\", \"Spider mode\"\n• स्मार्ट AI उत्तरों के लिए नीचे 'AI Hub' टैब में Gemini, Groq, OpenRouter या NVIDIA NIM की फ्री API Key जोड़ें।"
        } else {
            "$reason\n\n• Try offline commands: \"time\", \"battery\", \"24 * 15\", \"note: ...\", \"remember ...\", \"open YouTube\", \"Spider mode\"\n• For full AI answers, add a free API key (Gemini, Groq, OpenRouter, NVIDIA NIM) in the AI Hub tab."
        }
        return FutureRouteResponse(
            text = tip,
            sourceBadge = "OFFLINE",
            providerLabel = "Jarvis Offline Engine",
            isOffline = true,
        )
    }
}
