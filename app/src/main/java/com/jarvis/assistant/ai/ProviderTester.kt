package com.jarvis.assistant.ai

import com.jarvis.assistant.ApiKind
import com.jarvis.assistant.ModelProfile
import com.jarvis.assistant.ProviderConfig
import com.jarvis.assistant.agent.Llm
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

enum class ConnectionStatus(val labelEn: String, val labelHi: String) {
    UNTESTED("Untested", "परीक्षण बाकी"),
    TESTING("Testing…", "जाँच हो रही है…"),
    CONNECTED("Connected", "कनेक्टेड"),
    INVALID_KEY("Invalid Key", "अमान्य API Key"),
    RATE_LIMITED("Rate Limited", "लिमिट पूरी (429)"),
    MODEL_UNAVAILABLE("Model Unavailable", "मॉडल उपलब्ध नहीं"),
    FAILED("Failed", "कनेक्शन विफल"),
}

data class ProviderTestResult(
    val status: ConnectionStatus,
    val latencyMs: Long = -1L,
    val supportsTools: Boolean = false,
    val message: String,
    val availableModels: List<String> = emptyList(),
    val testedAtMs: Long = System.currentTimeMillis(),
)

/**
 * Tests real AI provider connections and classifies outcomes accurately
 * without ever logging or returning the raw API key.
 */
object ProviderTester {
    private val probeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .followRedirects(false)
            .build()
    }

    fun test(profile: ModelProfile): ProviderTestResult {
        val cfg = profile.toConfig()
        val needsKey = cfg.preset.needsKey
        if (needsKey && cfg.apiKey.isBlank()) {
            return ProviderTestResult(
                status = ConnectionStatus.INVALID_KEY,
                message = "API Key दर्ज करें / Please enter an API key first.",
            )
        }
        if (cfg.preset.id == "cloudflare" && cfg.baseUrl.contains("ACCOUNT_ID")) {
            return ProviderTestResult(
                status = ConnectionStatus.FAILED,
                message = "URL में ACCOUNT_ID की जगह अपना Cloudflare Account ID डालें।",
            )
        }
        if (!Endpoints.secure(cfg.baseUrl) && !Endpoints.isLoopback(cfg.baseUrl)) {
            return ProviderTestResult(
                status = ConnectionStatus.FAILED,
                message = "केवल सुरक्षित HTTPS या localhost URL समर्थित है।",
            )
        }

        // First probe model list for OpenAI-compatible endpoints (fast & reveals available models)
        val discovered = if (cfg.preset.kind == ApiKind.OPENAI_COMPATIBLE) {
            fetchAvailableModels(cfg)
        } else {
            emptyList()
        }

        return try {
            val report = Llm.diagnose(cfg)
            ProviderTestResult(
                status = ConnectionStatus.CONNECTED,
                latencyMs = report.latencyMs,
                supportsTools = report.supportsTools,
                message = "OK (${report.latencyMs}ms) · ${report.toolNote}",
                availableModels = discovered,
            )
        } catch (err: Throwable) {
            classifyError(err, cfg.apiKey, discovered)
        }
    }

    fun fetchAvailableModels(config: ProviderConfig): List<String> {
        if (config.preset.kind != ApiKind.OPENAI_COMPATIBLE) return emptyList()
        return runCatching {
            val url = if (GeminiModels.isGemini(config)) {
                config.baseUrl.trimEnd('/').removeSuffix("/openai") + "/models?pageSize=100"
            } else {
                config.baseUrl.trimEnd('/') + "/models"
            }
            val req = Request.Builder()
                .url(url)
                .apply {
                    if (config.apiKey.isNotBlank()) {
                        if (GeminiModels.isGemini(config)) header("x-goog-api-key", config.apiKey)
                        else header("Authorization", "Bearer ${config.apiKey}")
                    }
                }
                .get()
                .build()
            probeClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                val root = JSONObject(body)
                val out = mutableListOf<String>()
                root.optJSONArray("data")?.let { arr ->
                    for (i in 0 until minOf(arr.length(), 40)) {
                        val id = arr.optJSONObject(i)?.optString("id").orEmpty()
                        if (id.isNotBlank()) out += id
                    }
                }
                root.optJSONArray("models")?.let { arr ->
                    for (i in 0 until minOf(arr.length(), 40)) {
                        val name = arr.optJSONObject(i)?.optString("name")?.removePrefix("models/").orEmpty()
                        if (name.isNotBlank()) out += name
                    }
                }
                out.distinct()
            }
        }.getOrDefault(emptyList())
    }

    internal fun classifyError(
        err: Throwable,
        secretKey: String,
        discovered: List<String> = emptyList(),
    ): ProviderTestResult {
        val raw = scrub(err.message.orEmpty(), secretKey)
        val lower = raw.lowercase()
        val status = when {
            lower.contains("http 401") || lower.contains("http 403") ||
                lower.contains("unauthorized") || lower.contains("invalid api key") ||
                lower.contains("invalid_api_key") || lower.contains("authentication") ||
                lower.contains("api key not valid") || lower.contains("incorrect api key") ->
                ConnectionStatus.INVALID_KEY
            lower.contains("http 429") || lower.contains("rate limit") || lower.contains("quota") ->
                ConnectionStatus.RATE_LIMITED
            lower.contains("http 404") || lower.contains("model not found") ||
                lower.contains("does not exist") || lower.contains("not_found") ->
                ConnectionStatus.MODEL_UNAVAILABLE
            err is SocketTimeoutException || err is UnknownHostException || err is SSLException ->
                ConnectionStatus.FAILED
            else -> ConnectionStatus.FAILED
        }
        val cleanMsg = when (status) {
            ConnectionStatus.INVALID_KEY -> "अमान्य या अस्वीकृत API Key (401/403). Key जाँचें।"
            ConnectionStatus.RATE_LIMITED -> "प्रोवाइडर की फ्री/मिनट लिमिट पूरी हो गई (429). कुछ देर बाद कोशिश करें।"
            ConnectionStatus.MODEL_UNAVAILABLE -> "यह मॉडल ID इस प्रोवाइडर पर उपलब्ध नहीं है (404). दूसरा मॉडल चुनें।"
            ConnectionStatus.FAILED -> when (err) {
                is UnknownHostException -> "इंटरनेट या सर्वर पता उपलब्ध नहीं।"
                is SocketTimeoutException -> "कनेक्शन टाइम आउट हो गया।"
                is SSLException -> "सुरक्षित SSL/TLS कनेक्शन विफल।"
                else -> raw.take(180).ifBlank { "कनेक्शन विफल रहा।" }
            }
            else -> raw.take(180)
        }
        return ProviderTestResult(
            status = status,
            message = cleanMsg,
            availableModels = discovered,
        )
    }

    /** Guarantees an API key never leaks into UI messages or logs. */
    fun scrub(text: String, secretKey: String): String {
        var out = text
        if (secretKey.length >= 6) {
            out = out.replace(secretKey, "[REDACTED]")
        }
        return out
            .replace(Regex("""(sk-|gsk_|nvapi-|hf_|ghp_|github_pat_|AIza)[A-Za-z0-9_\-]{10,}"""), "[REDACTED_KEY]")
            .trim()
    }
}
