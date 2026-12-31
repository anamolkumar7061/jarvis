package com.jarvis.assistant.search

import android.content.Context
import com.jarvis.assistant.brain.CommandBrain
import com.jarvis.assistant.memory.MemoryStore
import com.jarvis.assistant.tasks.TaskOrchestrator
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

data class SearchResult(
    val title: String,
    val snippet: String,
    val source: String,
    val url: String? = null,
    val isFact: Boolean = true,
    val isOnline: Boolean = false,
)

data class SearchResponse(
    val query: String,
    val isOnlineModeUsed: Boolean,
    val statusNote: String,
    val results: List<SearchResult>,
)

/**
 * Hybrid Online & Offline Search Intelligence Engine (v0.6.0).
 * - Offline: searches real local [MemoryStore] notes/aliases, [CommandBrain] history, and [TaskOrchestrator] runs.
 * - Online: queries Wikipedia Search API (Hindi or English by script) + DuckDuckGo Instant Answer over strict HTTPS.
 * Never pretends live internet search works offline.
 */
object SearchEngine {

    private val defaultClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .followSslRedirects(true)
            .build()
    }

    fun isDevanagari(text: String): Boolean = text.any { it in '\u0900'..'\u097F' }

    fun searchOffline(context: Context, query: String): SearchResponse {
        val q = query.trim()
        if (q.isEmpty()) {
            return SearchResponse(q, isOnlineModeUsed = false, statusNote = "Enter a query to search local memory and history.", results = emptyList())
        }
        val out = mutableListOf<SearchResult>()
        val ql = q.lowercase(Locale.ROOT)

        // 1. Real MemoryStore notes & aliases
        runCatching {
            val store = MemoryStore.get(context)
            store.memories(query = q, category = "All").take(8).forEach { item ->
                out += SearchResult(
                    title = item.title,
                    snippet = "Local memory (${item.detail})",
                    source = "Local Memory",
                    isFact = true,
                    isOnline = false,
                )
            }
            store.history(30).filter { it.title.lowercase(Locale.ROOT).contains(ql) }.take(5).forEach { item ->
                out += SearchResult(
                    title = item.title,
                    snippet = item.detail,
                    source = "Task History",
                    isFact = true,
                    isOnline = false,
                )
            }
        }

        // 2. Real CommandBrain history
        runCatching {
            CommandBrain.get(context).queryHistory(query = q, limit = 8).forEach { entry ->
                out += SearchResult(
                    title = entry.rawCommand,
                    snippet = "${entry.executionPath.label} · ${entry.durationMs}ms · ${entry.resultSummary}".trimEnd(' ', '·'),
                    source = "Command History",
                    isFact = true,
                    isOnline = false,
                )
            }
        }

        // 3. Real active/recent TaskOrchestrator tasks
        runCatching {
            TaskOrchestrator.snapshot()
                .filter { it.instruction.lowercase(Locale.ROOT).contains(ql) || it.result.lowercase(Locale.ROOT).contains(ql) }
                .take(5)
                .forEach { t ->
                    out += SearchResult(
                        title = "${t.taskId}: ${t.instruction}",
                        snippet = "${t.status.label} · ${t.assignedAgent}${if (t.result.isNotBlank()) " — ${t.result}" else ""}",
                        source = "Orchestrator",
                        isFact = true,
                        isOnline = false,
                    )
                }
        }

        val note = if (out.isEmpty()) {
            "Offline search checked local memory, command history, and tasks — no matching items found. (Live web search requires internet.)"
        } else {
            "Offline search returned ${out.size} verified local item(s)."
        }
        return SearchResponse(q, isOnlineModeUsed = false, statusNote = note, results = out)
    }

    fun searchOnline(
        query: String,
        httpClient: OkHttpClient = defaultClient,
    ): SearchResponse {
        val q = query.trim()
        if (q.isEmpty()) {
            return SearchResponse(q, isOnlineModeUsed = true, statusNote = "Enter a query for online search.", results = emptyList())
        }
        val encoded = URLEncoder.encode(q, "UTF-8")
        val wikiHost = if (isDevanagari(q)) "hi.wikipedia.org" else "en.wikipedia.org"
        val results = mutableListOf<SearchResult>()
        val errors = mutableListOf<String>()

        // 1. DuckDuckGo Instant Answer API (HTTPS)
        runCatching {
            val url = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "AnamolJarvisAI/0.6.0")
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("HTTP ${res.code}")
                val body = res.body?.string().orEmpty()
                results += parseDuckDuckGo(body)
            }
        }.onFailure { errors += "DuckDuckGo: ${it.message}" }

        // 2. Wikipedia Search API (HTTPS)
        runCatching {
            val url = "https://$wikiHost/w/api.php?action=query&list=search&srsearch=$encoded&format=json&srlimit=5"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "AnamolJarvisAI/0.6.0")
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("HTTP ${res.code}")
                val body = res.body?.string().orEmpty()
                results += parseWikipediaSearch(body, wikiHost)
            }
        }.onFailure { errors += "Wikipedia: ${it.message}" }

        val note = when {
            results.isNotEmpty() && errors.isEmpty() ->
                "Online search (${if (wikiHost.startsWith("hi")) "Hindi" else "English"} Wikipedia + DuckDuckGo): ${results.size} sourced result(s)."
            results.isNotEmpty() ->
                "Online search returned ${results.size} result(s) (partial: ${errors.joinToString("; ")})."
            errors.isNotEmpty() ->
                "Online search unavailable (${errors.joinToString("; ")})."
            else ->
                "No instant answers found online for \"$q\". Try Browser Assistant for full web search."
        }
        return SearchResponse(q, isOnlineModeUsed = true, statusNote = note, results = results)
    }

    internal fun parseDuckDuckGo(rawJson: String): List<SearchResult> {
        if (rawJson.isBlank()) return emptyList()
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<SearchResult>()
        val abstractText = obj.optString("AbstractText").trim()
        val abstractUrl = obj.optString("AbstractURL").trim().takeIf { it.startsWith("https://") }
        val heading = obj.optString("Heading").trim().ifEmpty { obj.optString("AbstractSource", "DuckDuckGo") }
        if (abstractText.isNotEmpty()) {
            out += SearchResult(
                title = heading,
                snippet = abstractText.take(360),
                source = obj.optString("AbstractSource").ifBlank { "DuckDuckGo" },
                url = abstractUrl,
                isFact = true,
                isOnline = true,
            )
        }
        val topics = obj.optJSONArray("RelatedTopics")
        if (topics != null) {
            for (i in 0 until minOf(topics.length(), 4)) {
                val t = topics.optJSONObject(i) ?: continue
                val text = t.optString("Text").trim()
                val firstUrl = t.optString("FirstURL").trim().takeIf { it.startsWith("https://") }
                if (text.isNotEmpty()) {
                    out += SearchResult(
                        title = text.substringBefore(" - ").take(80),
                        snippet = text.take(260),
                        source = "DuckDuckGo",
                        url = firstUrl,
                        isFact = true,
                        isOnline = true,
                    )
                }
            }
        }
        return out
    }

    internal fun parseWikipediaSearch(rawJson: String, wikiHost: String): List<SearchResult> {
        if (rawJson.isBlank()) return emptyList()
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val arr = obj.optJSONObject("query")?.optJSONArray("search") ?: return emptyList()
        val out = mutableListOf<SearchResult>()
        for (i in 0 until minOf(arr.length(), 5)) {
            val item = arr.optJSONObject(i) ?: continue
            val title = item.optString("title").trim()
            val snippetRaw = item.optString("snippet")
                .replace(Regex("<[^>]+>"), "")
                .replace("&quot;", "\"")
                .replace("&amp;", "&")
                .trim()
            if (title.isNotEmpty()) {
                val slug = URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
                out += SearchResult(
                    title = title,
                    snippet = snippetRaw.take(300),
                    source = wikiHost,
                    url = "https://$wikiHost/wiki/$slug",
                    isFact = true,
                    isOnline = true,
                )
            }
        }
        return out
    }
}
