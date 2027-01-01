package com.jarvis.assistant.runtime

/** Curated catalog entry shown in the Online Model Hub with honest account/key disclosures. */
data class HubModelEntry(
    val providerId: String,
    val providerLabel: String,
    val category: String,
    val modelId: String,
    val displayName: String,
    val notes: String,
    val requiresApiKey: Boolean,
    val freeTierNote: String,
)

object OnlineModelCatalog {
    val CATEGORIES = listOf("All", "OpenJarvis", "OpenRouter", "DeepSeek", "Gemini", "OpenAI", "Anthropic", "Local", "Custom")

    val ENTRIES: List<HubModelEntry> = listOf(
        HubModelEntry(
            "openjarvis", "OpenJarvis", "OpenJarvis", "qwen3:8b", "OpenJarvis Local Agent",
            "Connects Jarvis to an OpenJarvis server using its OpenAI-compatible API. Change the model ID to one available on your server.", false,
            "No cloud API key required. OpenJarvis must already be running on this phone or at a trusted HTTPS endpoint.",
        ),
        HubModelEntry(
            "openrouter", "OpenRouter", "OpenRouter", "openrouter/auto", "OpenRouter Auto",
            "Routes across supported models via OpenRouter API.", true,
            "Requires an OpenRouter account & API key. Some `:free` models have provider rate limits.",
        ),
        HubModelEntry(
            "openrouter", "OpenRouter", "OpenRouter", "deepseek/deepseek-chat", "DeepSeek V3 (via OpenRouter)",
            "Strong coding & reasoning over OpenAI-compatible API.", true,
            "Billed via your OpenRouter balance/credits.",
        ),
        HubModelEntry(
            "openrouter", "OpenRouter", "OpenRouter", "meta-llama/llama-3.3-70b-instruct:free", "Llama 3.3 70B (Free Route)",
            "Community free-tier route subject to OpenRouter availability.", true,
            "Requires your own OpenRouter API key; strict upstream rate limits apply.",
        ),
        HubModelEntry(
            "deepseek", "DeepSeek", "DeepSeek", "deepseek-chat", "DeepSeek Chat",
            "Fast coding, explanation, and general assistant model.", true,
            "Requires your own DeepSeek API key and balance.",
        ),
        HubModelEntry(
            "deepseek", "DeepSeek", "DeepSeek", "deepseek-reasoner", "DeepSeek Reasoner",
            "Multi-step reasoning model for complex debugging & planning.", true,
            "Requires your own DeepSeek API key; check tool-calling compatibility per model.",
        ),
        HubModelEntry(
            "gemini", "Google Gemini", "Gemini", "auto", "Gemini Auto (Newest Supported)",
            "Automatically detects the best tool-capable Gemini model for your key.", true,
            "Requires a Google AI Studio / Gemini API key (free tier availability varies by region).",
        ),
        HubModelEntry(
            "openai", "OpenAI", "OpenAI", "gpt-5", "GPT-5",
            "Flagship OpenAI reasoning & tool-calling model.", true,
            "Requires an OpenAI API key and billing.",
        ),
        HubModelEntry(
            "openai", "OpenAI", "OpenAI", "gpt-4.1-mini", "GPT-4.1 Mini",
            "Fast, lower-cost coding and workflow automation model.", true,
            "Requires an OpenAI API key.",
        ),
        HubModelEntry(
            "anthropic", "Claude (Anthropic)", "Anthropic", "claude-opus-5-5", "Claude Opus 5.5",
            "Uses official Anthropic Java SDK with effort tuning.", true,
            "Requires an Anthropic API key and billing.",
        ),
        HubModelEntry(
            "groq", "Groq", "Custom", "llama-3.3-70b-versatile", "Llama 3.3 70B (Groq)",
            "Ultra-low-latency OpenAI-compatible inference.", true,
            "Requires your own Groq API key (rate-limited free tier may be available).",
        ),
        HubModelEntry(
            "ollama", "Ollama (local)", "Local", "qwen2.5:14b", "Qwen 2.5 14B (Ollama)",
            "Connect to your self-hosted Ollama HTTPS `/v1` endpoint.", false,
            "No cloud account needed. Requires your own computer/server running Ollama.",
        ),
        HubModelEntry(
            "lmstudio", "LM Studio (local)", "Local", "local-model", "LM Studio Local Model",
            "Connect to your self-hosted LM Studio HTTPS `/v1` endpoint.", false,
            "No cloud account needed. Requires your own computer running LM Studio.",
        ),
        HubModelEntry(
            "custom", "Custom (OpenAI-compatible)", "Custom", "custom-model", "Custom Endpoint",
            "Any HTTPS OpenAI-compatible `/chat/completions` provider.", false,
            "API key optional depending on your server.",
        ),
    )

    fun filter(category: String, query: String): List<HubModelEntry> {
        val q = query.trim().lowercase()
        return ENTRIES.filter { e ->
            (category == "All" || e.category.equals(category, ignoreCase = true)) &&
                (q.isEmpty() || e.displayName.lowercase().contains(q) ||
                    e.modelId.lowercase().contains(q) ||
                    e.providerLabel.lowercase().contains(q) ||
                    e.notes.lowercase().contains(q))
        }
    }
}
