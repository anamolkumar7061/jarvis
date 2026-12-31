package com.jarvis.assistant.runtime

import android.content.Context
import android.os.SystemClock
import com.jarvis.assistant.ModelProfile
import com.jarvis.assistant.ProviderConfig
import com.jarvis.assistant.agent.ChatSession
import com.jarvis.assistant.agent.Llm
import com.jarvis.assistant.agent.ToolSpec
import com.jarvis.assistant.agent.bool
import com.jarvis.assistant.agent.obj
import com.jarvis.assistant.perf.PerformanceEngine
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class ModelBenchmarkResult(
    val profileId: String,
    val profileName: String,
    val providerId: String,
    val model: String,
    val available: Boolean,
    val ttftMs: Long,
    val totalLatencyMs: Long,
    val tokensPerSec: Double,
    val reliabilityPct: Int,
    val supportsTools: Boolean,
    val codingPassed: Boolean,
    val contextHint: String,
    val costHint: String,
    val error: String,
    val measuredAtMs: Long,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("profileId", profileId)
        .put("profileName", profileName)
        .put("providerId", providerId)
        .put("model", model)
        .put("available", available)
        .put("ttftMs", ttftMs)
        .put("totalLatencyMs", totalLatencyMs)
        .put("tps", tokensPerSec)
        .put("reliability", reliabilityPct)
        .put("tools", supportsTools)
        .put("coding", codingPassed)
        .put("ctx", contextHint)
        .put("cost", costHint)
        .put("error", error.take(240))
        .put("at", measuredAtMs)

    companion object {
        fun fromJson(o: JSONObject) = ModelBenchmarkResult(
            profileId = o.optString("profileId"),
            profileName = o.optString("profileName"),
            providerId = o.optString("providerId"),
            model = o.optString("model"),
            available = o.optBoolean("available", false),
            ttftMs = o.optLong("ttftMs", -1L),
            totalLatencyMs = o.optLong("totalLatencyMs", -1L),
            tokensPerSec = o.optDouble("tps", 0.0),
            reliabilityPct = o.optInt("reliability", 0),
            supportsTools = o.optBoolean("tools", false),
            codingPassed = o.optBoolean("coding", false),
            contextHint = o.optString("ctx", "Unknown"),
            costHint = o.optString("cost", "Provider metered"),
            error = o.optString("error", ""),
            measuredAtMs = o.optLong("at", 0L),
        )
    }
}

data class BenchmarkRecommendations(
    val fastestAvailable: ModelBenchmarkResult?,
    val fastCommand: ModelBenchmarkResult?,
    val generalChat: ModelBenchmarkResult?,
    val coding: ModelBenchmarkResult?,
    val complexAgent: ModelBenchmarkResult?,
    val longContext: ModelBenchmarkResult?,
)

/**
 * Automatic Model Benchmark & Recommendation Engine (v0.5.0).
 * Runs real HTTP/LLM probes measuring actual TTFT, end-to-end latency, approx output tokens/sec,
 * tool-calling schema acceptance, coding check, and availability. Never fabricates scores.
 */
class ModelBenchmarkEngine(
    context: Context,
    private val sessionFactory: (ProviderConfig, String, List<ToolSpec>) -> ChatSession = { cfg, sys, tools ->
        Llm.newSession(cfg, sys, tools)
    },
) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun savedResults(): List<ModelBenchmarkResult> = runCatching {
        val raw = prefs.getString(KEY_RESULTS, "[]") ?: "[]"
        val arr = JSONArray(raw)
        (0 until arr.length()).map { ModelBenchmarkResult.fromJson(arr.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    fun clearResults() {
        prefs.edit().remove(KEY_RESULTS).apply()
    }

    /** Executes real benchmark probes against [profile] and persists the measured result. */
    fun benchmark(profile: ModelProfile): ModelBenchmarkResult {
        val cfg = profile.toConfig()
        var successes = 0
        var attempts = 0
        var ttftMs = -1L
        var totalMs = -1L
        var tps = 0.0
        var supportsTools = false
        var codingPassed = false
        var lastError = ""

        // Probe 1: Latency + TTFT + Tool-calling check.
        attempts++
        val t0 = SystemClock.elapsedRealtime()
        try {
            val pingTool = ToolSpec("ping", "Acknowledge probe.", obj("ok" to bool("Always true"), required = listOf("ok")))
            val session = sessionFactory(cfg, "Reply with the exact word OK.", listOf(pingTool))
            var firstChunkAt = -1L
            val turn = session.send("Ping: respond OK.", emptyList()) { chunk ->
                if (firstChunkAt < 0L && chunk.isNotEmpty()) firstChunkAt = SystemClock.elapsedRealtime()
            }
            val elapsed = (SystemClock.elapsedRealtime() - t0).coerceAtLeast(1L)
            totalMs = elapsed
            ttftMs = if (firstChunkAt >= 0L) (firstChunkAt - t0).coerceAtLeast(1L) else elapsed
            val charCount = turn.text.length.coerceAtLeast(4)
            tps = (charCount / 4.0) / (elapsed / 1000.0)
            supportsTools = true
            successes++
            PerformanceEngine.aiResponseLatency.record(elapsed)
        } catch (err: Throwable) {
            val msg = err.message.orEmpty()
            val looksNoTools = listOf("tool", "function", "unsupported", "not support").any { it in msg.lowercase(Locale.ROOT) }
            if (looksNoTools) {
                try {
                    val tRetry = SystemClock.elapsedRealtime()
                    var firstAt = -1L
                    val turn = sessionFactory(cfg, "Reply with OK.", emptyList()).send("Say OK.", emptyList()) { chunk ->
                        if (firstAt < 0L && chunk.isNotEmpty()) firstAt = SystemClock.elapsedRealtime()
                    }
                    val elapsed = (SystemClock.elapsedRealtime() - tRetry).coerceAtLeast(1L)
                    totalMs = elapsed
                    ttftMs = if (firstAt >= 0L) (firstAt - tRetry).coerceAtLeast(1L) else elapsed
                    tps = (turn.text.length.coerceAtLeast(4) / 4.0) / (elapsed / 1000.0)
                    supportsTools = false
                    successes++
                    PerformanceEngine.aiResponseLatency.record(elapsed)
                } catch (e2: Throwable) {
                    lastError = e2.message ?: e2.javaClass.simpleName
                }
            } else {
                lastError = msg.ifBlank { err.javaClass.simpleName }
            }
        }

        // Probe 2: Lightweight coding verification (only if Probe 1 succeeded).
        if (successes > 0) {
            attempts++
            try {
                val tCode = SystemClock.elapsedRealtime()
                val turn = sessionFactory(cfg, "Return only a single Kotlin function named add(a: Int, b: Int): Int.", emptyList())
                    .send("Write add(a: Int, b: Int): Int in Kotlin.", emptyList())
                val elapsedCode = (SystemClock.elapsedRealtime() - tCode).coerceAtLeast(1L)
                val body = turn.text
                codingPassed = body.contains("fun ") && body.contains("add") && body.contains("Int")
                val estTokens = body.length.coerceAtLeast(8) / 4.0
                val codeTps = estTokens / (elapsedCode / 1000.0)
                if (codeTps > tps) tps = codeTps
                successes++
            } catch (e: Throwable) {
                lastError = e.message ?: e.javaClass.simpleName
            }
        }

        val reliability = if (attempts == 0) 0 else (successes * 100) / attempts
        val result = ModelBenchmarkResult(
            profileId = profile.id,
            profileName = profile.name,
            providerId = profile.providerId,
            model = profile.model,
            available = successes > 0,
            ttftMs = ttftMs,
            totalLatencyMs = totalMs,
            tokensPerSec = tps,
            reliabilityPct = reliability,
            supportsTools = supportsTools,
            codingPassed = codingPassed,
            contextHint = estimateContextHint(profile.model),
            costHint = estimateCostHint(profile.providerId, profile.model),
            error = lastError,
            measuredAtMs = System.currentTimeMillis(),
        )
        upsert(result)
        return result
    }

    /** Produces category recommendations strictly from actual measured [results]. */
    fun recommend(results: List<ModelBenchmarkResult> = savedResults()): BenchmarkRecommendations {
        val ok = results.filter { it.available && it.totalLatencyMs > 0L }
        val fastest = ok.minByOrNull { it.ttftMs.takeIf { v -> v > 0 } ?: it.totalLatencyMs }
        val fastCmd = ok.minByOrNull { it.totalLatencyMs }
        val chat = ok.sortedWith(compareByDescending<ModelBenchmarkResult> { it.reliabilityPct }.thenBy { it.totalLatencyMs }).firstOrNull()
        val coding = ok.filter { it.codingPassed }.minByOrNull { it.totalLatencyMs } ?: ok.firstOrNull { it.codingPassed }
        val agent = ok.filter { it.supportsTools }.sortedWith(compareByDescending<ModelBenchmarkResult> { it.reliabilityPct }.thenBy { it.totalLatencyMs }).firstOrNull()
        val longCtx = ok.sortedWith(compareByDescending<ModelBenchmarkResult> { contextWeight(it.contextHint) }.thenBy { it.totalLatencyMs }).firstOrNull()
        return BenchmarkRecommendations(
            fastestAvailable = fastest,
            fastCommand = fastCmd,
            generalChat = chat,
            coding = coding,
            complexAgent = agent,
            longContext = longCtx,
        )
    }

    private fun upsert(result: ModelBenchmarkResult) {
        val updated = savedResults().filterNot { it.profileId == result.profileId } + result
        prefs.edit().putString(KEY_RESULTS, JSONArray(updated.map { it.toJson() }).toString()).apply()
    }

    private fun estimateContextHint(model: String): String {
        val m = model.lowercase(Locale.ROOT)
        return when {
            "gemini" in m -> "1M+ tokens (provider spec)"
            "claude" in m -> "200K+ tokens (provider spec)"
            "gpt-5" in m || "gpt-4o" in m -> "128K+ tokens (provider spec)"
            "deepseek" in m || "qwen" in m -> "64K–128K tokens (provider spec)"
            else -> "Check provider docs"
        }
    }

    private fun estimateCostHint(providerId: String, model: String): String = when {
        providerId in setOf("ollama", "lmstudio") -> "Local (no API cost)"
        "free" in model.lowercase(Locale.ROOT) -> "Free tier (rate limited)"
        providerId == "groq" -> "Low-cost / free quota"
        providerId == "gemini" -> "Free/paid tier (provider billing)"
        else -> "Metered by provider"
    }

    private fun contextWeight(hint: String): Int = when {
        "1M" in hint -> 4
        "200K" in hint -> 3
        "128K" in hint -> 2
        "64K" in hint -> 1
        else -> 0
    }

    companion object {
        private const val PREFS = "jarvis_model_benchmarks"
        private const val KEY_RESULTS = "results"
    }
}
