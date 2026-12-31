package com.jarvis.assistant.mcp

import android.content.Context
import com.jarvis.assistant.connectors.ConnectorSecurity
import com.jarvis.assistant.security.CredentialCipher
import com.jarvis.assistant.security.DiagnosticLog
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

enum class McpTransportType(val label: String) {
    STREAMABLE_HTTP("Streamable HTTP"),
    HTTP_SSE("HTTP + SSE"),
}

data class McpToolInfo(
    val name: String,
    val description: String,
    val inputSchemaJson: String = "{}",
    val approved: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("name", name)
        .put("desc", description)
        .put("schema", inputSchemaJson)
        .put("approved", approved)

    companion object {
        fun fromJson(o: JSONObject) = McpToolInfo(
            name = o.optString("name"),
            description = o.optString("desc"),
            inputSchemaJson = o.optString("schema", "{}"),
            approved = o.optBoolean("approved", false),
        )
    }
}

data class McpServerConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val endpointUrl: String,
    val transportType: McpTransportType = McpTransportType.STREAMABLE_HTTP,
    val authToken: String = "",
    val allowLocalNetwork: Boolean = false,
    val enabled: Boolean = true,
    val tools: List<McpToolInfo> = emptyList(),
    val lastStatus: String = "Not tested",
    val lastCheckedMs: Long = 0L,
)

/**
 * Manages Model Context Protocol (MCP) server configurations, Streamable HTTP / SSE JSON-RPC 2.0
 * handshakes, tool discovery, and explicit per-tool trust approvals.
 */
class McpManager(
    context: Context,
    private val http: OkHttpClient = defaultHttpClient(),
) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val rpcCounter = AtomicInteger(1)
    private val sessionIds = ConcurrentHashMap<String, String>()

    @Synchronized
    fun servers(): List<McpServerConfig> {
        val raw = prefs.getString(KEY_SERVERS, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(::fromJson) }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun findServer(id: String): McpServerConfig? = servers().firstOrNull { it.id == id }

    @Synchronized
    fun saveServer(server: McpServerConfig): Result<McpServerConfig> = runCatching {
        val check = ConnectorSecurity.validateUrl(server.endpointUrl, allowLocalNetwork = server.allowLocalNetwork, resolveDns = false)
        require(check.allowed) { check.reason }
        val clean = server.copy(
            name = server.name.trim().take(60).ifBlank { "MCP Server" },
            endpointUrl = server.endpointUrl.trim(),
        )
        val list = servers().toMutableList()
        val idx = list.indexOfFirst { it.id == clean.id }
        if (idx >= 0) list[idx] = clean else list.add(0, clean)
        writeServers(list)
        DiagnosticLog.record(app, "INFO", "MCP", "Saved MCP server '${clean.name}'")
        clean
    }

    @Synchronized
    fun deleteServer(id: String) {
        sessionIds.remove(id)
        writeServers(servers().filterNot { it.id == id })
    }

    @Synchronized
    fun setServerEnabled(id: String, enabled: Boolean) {
        writeServers(servers().map { if (it.id == id) it.copy(enabled = enabled) else it })
    }

    @Synchronized
    fun setToolApproved(serverId: String, toolName: String, approved: Boolean) {
        writeServers(servers().map { s ->
            if (s.id != serverId) s
            else s.copy(tools = s.tools.map { t -> if (t.name == toolName) t.copy(approved = approved) else t })
        })
    }

    fun refreshTools(serverId: String): Result<McpServerConfig> = runCatching {
        val srv = findServer(serverId) ?: error("MCP server not found.")
        val urlCheck = ConnectorSecurity.validateUrl(srv.endpointUrl, allowLocalNetwork = srv.allowLocalNetwork)
        require(urlCheck.allowed) { urlCheck.reason }

        val initPayload = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", rpcCounter.getAndIncrement())
            .put("method", "initialize")
            .put(
                "params",
                JSONObject()
                    .put("protocolVersion", "2025-03-26")
                    .put("capabilities", JSONObject())
                    .put("clientInfo", JSONObject().put("name", "AnamolJarvisAI").put("version", "0.4.0")),
            )
        val sessionHeader = sendJsonRpc(srv, initPayload).second
        if (!sessionHeader.isNullOrBlank()) {
            sessionIds[srv.id] = sessionHeader
        }

        val listPayload = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", rpcCounter.getAndIncrement())
            .put("method", "tools/list")
            .put("params", JSONObject())
        val (listResp, listSession) = sendJsonRpc(srv, listPayload, sessionHeader ?: sessionIds[srv.id])
        if (!listSession.isNullOrBlank()) {
            sessionIds[srv.id] = listSession
        }

        val resultObj = listResp.optJSONObject("result")
            ?: error(listResp.optJSONObject("error")?.optString("message") ?: "Invalid MCP tools/list response.")
        val toolsArr = resultObj.optJSONArray("tools") ?: JSONArray()
        val existingApproved = srv.tools.associate { it.name to it.approved }

        val discovered = (0 until toolsArr.length()).mapNotNull { idx ->
            val tObj = toolsArr.optJSONObject(idx) ?: return@mapNotNull null
            val name = tObj.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            McpToolInfo(
                name = name,
                description = tObj.optString("description", "MCP Tool").take(200),
                inputSchemaJson = tObj.optJSONObject("inputSchema")?.toString() ?: "{}",
                // Never auto-trust newly discovered tools; preserve explicit prior approval only.
                approved = existingApproved[name] ?: false,
            )
        }

        val updated = srv.copy(
            tools = discovered,
            lastStatus = "Connected · ${discovered.size} tool(s)",
            lastCheckedMs = System.currentTimeMillis(),
        )
        saveServer(updated).getOrThrow()
    }.onFailure { err ->
        findServer(serverId)?.let { srv ->
            saveServer(
                srv.copy(
                    lastStatus = "Error: ${ConnectorSecurity.redact(err.message ?: "Connection failed", listOf(srv.authToken)).take(80)}",
                    lastCheckedMs = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun callTool(serverId: String, toolName: String, arguments: JSONObject = JSONObject()): Result<String> = runCatching {
        val srv = findServer(serverId) ?: error("MCP server not found.")
        require(srv.enabled) { "MCP server '${srv.name}' is disabled." }
        val tool = srv.tools.firstOrNull { it.name == toolName } ?: error("Tool '$toolName' not found on '${srv.name}'.")
        require(tool.approved) { "Tool '$toolName' has not been approved by you in MCP Manager." }
        val urlCheck = ConnectorSecurity.validateUrl(srv.endpointUrl, allowLocalNetwork = srv.allowLocalNetwork)
        require(urlCheck.allowed) { urlCheck.reason }

        val payload = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", rpcCounter.getAndIncrement())
            .put("method", "tools/call")
            .put(
                "params",
                JSONObject()
                    .put("name", toolName)
                    .put("arguments", arguments),
            )

        val (respObj, nextSession) = sendJsonRpc(srv, payload, sessionIds[srv.id])
        if (!nextSession.isNullOrBlank()) {
            sessionIds[srv.id] = nextSession
        }
        if (respObj.has("error")) {
            val err = respObj.optJSONObject("error")?.optString("message") ?: "MCP error"
            error(ConnectorSecurity.redact(err, listOf(srv.authToken)))
        }
        val result = respObj.optJSONObject("result") ?: JSONObject()
        val content = result.optJSONArray("content")
        if (content != null && content.length() > 0) {
            (0 until content.length()).mapNotNull { i ->
                content.optJSONObject(i)?.optString("text")?.takeIf { it.isNotBlank() }
            }.joinToString("\n").ifBlank { result.toString(2) }
        } else {
            result.toString(2)
        }
    }

    private fun sendJsonRpc(
        srv: McpServerConfig,
        rpcPayload: JSONObject,
        sessionId: String? = null,
    ): Pair<JSONObject, String?> {
        val reqBuilder = Request.Builder()
            .url(srv.endpointUrl)
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")
            .post(rpcPayload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        if (srv.authToken.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${srv.authToken}")
        }
        if (!sessionId.isNullOrBlank()) {
            reqBuilder.header("Mcp-Session-Id", sessionId)
        }
        http.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("MCP HTTP ${resp.code}: ${ConnectorSecurity.redact(raw, listOf(srv.authToken)).take(180)}")
            }
            val nextSession = resp.header("Mcp-Session-Id") ?: sessionId
            val contentType = resp.header("Content-Type").orEmpty()
            val jsonObj = if (contentType.contains("text/event-stream", true) || raw.trimStart().startsWith("event:") || raw.trimStart().startsWith("data:")) {
                extractLastSseJson(raw)
            } else {
                JSONObject(raw)
            }
            return jsonObj to nextSession
        }
    }

    private fun extractLastSseJson(rawSse: String): JSONObject {
        var lastObj: JSONObject? = null
        val dataBuf = StringBuilder()
        for (line in rawSse.lines()) {
            val trimmed = line.trimEnd()
            if (trimmed.isEmpty()) {
                if (dataBuf.isNotEmpty()) {
                    runCatching { JSONObject(dataBuf.toString()) }.getOrNull()?.let { lastObj = it }
                    dataBuf.setLength(0)
                }
            } else if (trimmed.startsWith("data:")) {
                dataBuf.append(trimmed.removePrefix("data:").trim())
            }
        }
        if (dataBuf.isNotEmpty()) {
            runCatching { JSONObject(dataBuf.toString()) }.getOrNull()?.let { lastObj = it }
        }
        return lastObj ?: error("Empty SSE response from MCP server.")
    }

    private fun writeServers(list: List<McpServerConfig>) {
        prefs.edit().putString(KEY_SERVERS, JSONArray(list.map(::toJson)).toString()).apply()
    }

    private fun toJson(s: McpServerConfig): JSONObject = JSONObject()
        .put("id", s.id)
        .put("name", s.name)
        .put("desc", s.description)
        .put("url", s.endpointUrl)
        .put("transport", s.transportType.name)
        .put("token", CredentialCipher.encrypt(s.authToken))
        .put("localNet", s.allowLocalNetwork)
        .put("enabled", s.enabled)
        .put("tools", JSONArray(s.tools.map { it.toJson() }))
        .put("status", s.lastStatus)
        .put("ts", s.lastCheckedMs)

    private fun fromJson(o: JSONObject): McpServerConfig {
        val toolsArr = o.optJSONArray("tools") ?: JSONArray()
        val tools = (0 until toolsArr.length()).mapNotNull { i -> toolsArr.optJSONObject(i)?.let(McpToolInfo::fromJson) }
        return McpServerConfig(
            id = o.optString("id", UUID.randomUUID().toString()),
            name = o.optString("name", "MCP Server"),
            description = o.optString("desc"),
            endpointUrl = o.optString("url"),
            transportType = runCatching { McpTransportType.valueOf(o.optString("transport")) }.getOrDefault(McpTransportType.STREAMABLE_HTTP),
            authToken = CredentialCipher.decrypt(o.optString("token")),
            allowLocalNetwork = o.optBoolean("localNet", false),
            enabled = o.optBoolean("enabled", true),
            tools = tools,
            lastStatus = o.optString("status", "Not tested"),
            lastCheckedMs = o.optLong("ts", 0L),
        )
    }

    companion object {
        private const val PREFS = "jarvis_mcp_servers"
        private const val KEY_SERVERS = "servers_v1"

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}
