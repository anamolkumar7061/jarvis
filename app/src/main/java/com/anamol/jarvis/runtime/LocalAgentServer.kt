package com.anamol.jarvis.runtime

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class AgentSessionInfo(
    val id: String,
    val title: String,
    val agentName: String,
    val createdAt: Long,
    var status: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("agent", agentName)
        .put("createdAt", createdAt)
        .put("status", status)
}

/**
 * Lightweight, localhost-only OpenCode-compatible HTTP & MCP JSON-RPC agent server.
 *
 * Security guarantees:
 * - Binds strictly to `127.0.0.1` (never exposed publicly to LAN/internet).
 * - Requires app-managed `Authorization: Bearer <token>` on every endpoint except `/health`.
 * - Compares tokens in constant time using `MessageDigest.isEqual`.
 * - Caps request body size (64 KB) and socket timeout (5s) for 4–8 GB RAM safety.
 * - Prevents duplicate instances via synchronized lifecycle lock.
 */
class LocalAgentServer private constructor(context: Context) {
    private val app = context.applicationContext
    val runtimeManager = AgentRuntimeManager(app)
    val toolRegistry = AgentToolRegistry(app)

    private val lock = Any()
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var workers: ExecutorService? = null

    private val sessions = ConcurrentHashMap<String, AgentSessionInfo>()
    private val serverLogs = CopyOnWriteArrayList<String>()
    private val requestCount = AtomicInteger(0)

    @Volatile var port: Int = DEFAULT_PORT
        private set

    @Volatile var activeAgent: String = "Planner"
        internal set

    @Volatile var lastRequestStatus: String = "Idle"
        private set

    val isRunning: Boolean
        get() = running.get() && serverSocket?.isClosed == false

    fun baseUrl(): String = "http://$HOST:$port"

    fun start(preferredPort: Int = DEFAULT_PORT): Result<Int> = synchronized(lock) {
        if (isRunning) return Result.success(port)
        val token = runtimeManager.getOrCreateServerToken()
        if (token.length < 32) return Result.failure(IllegalStateException("Could not initialize server access token."))

        val bound = runCatching {
            ServerSocket(preferredPort, 16, InetAddress.getByName(HOST))
        }.recoverCatching {
            // Fallback to ephemeral loopback port if preferred port is occupied.
            ServerSocket(0, 16, InetAddress.getByName(HOST))
        }.getOrElse { err ->
            appendLog("Startup failed: ${err.message}")
            return Result.failure(IllegalStateException("Local server startup failed: ${err.message}"))
        }

        serverSocket = bound
        port = bound.localPort
        runtimeManager.saveServerPort(port)
        running.set(true)
        workers = Executors.newFixedThreadPool(4) { r ->
            Thread(r, "jarvis-agent-http").apply { isDaemon = true }
        }
        acceptThread = Thread({ acceptLoop(bound) }, "jarvis-agent-accept").apply {
            isDaemon = true
            start()
        }
        appendLog("Started localhost server on $HOST:$port (token-protected).")
        runtimeManager.log("Local Agent Server listening on $HOST:$port")
        Result.success(port)
    }

    fun stop() = synchronized(lock) {
        if (!running.getAndSet(false) && serverSocket == null) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        workers?.shutdownNow()
        workers = null
        acceptThread?.interrupt()
        acceptThread = null
        lastRequestStatus = "Stopped"
        appendLog("Stopped local agent server.")
    }

    fun restart(): Result<Int> {
        stop()
        return start(port.takeIf { it > 0 } ?: DEFAULT_PORT)
    }

    fun isHealthy(): Boolean {
        if (!isRunning) return false
        return runCatching {
            val client = OkHttpClient.Builder()
                .connectTimeout(700, TimeUnit.MILLISECONDS)
                .readTimeout(900, TimeUnit.MILLISECONDS)
                .build()
            val req = Request.Builder().url("${baseUrl()}/health").get().build()
            client.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    fun createSession(title: String, agentName: String): AgentSessionInfo {
        val info = AgentSessionInfo(
            id = UUID.randomUUID().toString().take(8),
            title = title.trim().take(80).ifBlank { "Agent Session" },
            agentName = agentName,
            createdAt = System.currentTimeMillis(),
            status = "ACTIVE",
        )
        sessions[info.id] = info
        if (sessions.size > 40) {
            val oldest = sessions.values.minByOrNull { it.createdAt }?.id
            if (oldest != null) sessions.remove(oldest)
        }
        activeAgent = agentName
        return info
    }

    fun activeSessions(): List<AgentSessionInfo> = sessions.values.sortedByDescending { it.createdAt }

    fun recentLogs(): List<String> = serverLogs.toList()

    fun totalRequests(): Int = requestCount.get()

    fun appendLog(msg: String) {
        serverLogs.add(msg)
        while (serverLogs.size > 120) serverLogs.removeAt(0)
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (running.get() && !socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (_: Exception) {
                break
            }
            val pool = workers
            if (pool == null || pool.isShutdown) {
                runCatching { client.close() }
                break
            }
            pool.execute { handleClient(client) }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            runCatching {
                sock.soTimeout = 5000
                val input = BufferedInputStream(sock.getInputStream())
                val requestLine = readLineAscii(input) ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) {
                    writeJson(sock, 400, "Bad Request", JSONObject().put("error", "Malformed request line"))
                    return
                }
                val method = parts[0].uppercase()
                val path = parts[1].substringBefore("?")

                val headers = LinkedHashMap<String, String>()
                var contentLength = 0
                while (true) {
                    val line = readLineAscii(input) ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        val k = line.substring(0, idx).trim().lowercase()
                        val v = line.substring(idx + 1).trim()
                        headers[k] = v
                        if (k == "content-length") contentLength = v.toIntOrNull()?.coerceIn(0, MAX_BODY_BYTES) ?: 0
                    }
                }

                val rawBody = if (contentLength > 0) {
                    val buf = ByteArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = input.read(buf, read, contentLength - read)
                        if (n <= 0) break
                        read += n
                    }
                    String(buf, 0, read, Charsets.UTF_8)
                } else ""

                requestCount.incrementAndGet()
                // Public minimal loopback health probe (reveals zero secrets or user data).
                if (method == "GET" && path == "/health") {
                    lastRequestStatus = "200 /health"
                    writeJson(
                        sock, 200, "OK",
                        JSONObject()
                            .put("status", "ok")
                            .put("runtime", AgentRuntimeManager.EMBEDDED_RUNTIME_VERSION)
                            .put("mode", runtimeManager.activeMode.id),
                    )
                    return
                }

                // Enforce constant-time Bearer token authentication on every other endpoint.
                val authHeader = headers["authorization"].orEmpty()
                val presented = if (authHeader.startsWith("Bearer ", ignoreCase = true)) {
                    authHeader.substring(7).trim()
                } else ""
                val expected = runtimeManager.getOrCreateServerToken()
                if (!constantTimeEquals(presented, expected)) {
                    lastRequestStatus = "401 $path"
                    appendLog("Rejected unauthorized request to $path")
                    writeJson(sock, 401, "Unauthorized", JSONObject().put("error", "Missing or invalid Bearer token."))
                    return
                }

                routeAuthorized(sock, method, path, rawBody)
            }.onFailure { err ->
                lastRequestStatus = "ERR"
                appendLog("Request error: ${err.javaClass.simpleName}")
            }
        }
    }

    private fun routeAuthorized(sock: Socket, method: String, path: String, rawBody: String) {
        when {
            method == "GET" && path == "/status" -> {
                lastRequestStatus = "200 /status"
                writeJson(
                    sock, 200, "OK",
                    JSONObject()
                        .put("running", isRunning)
                        .put("host", HOST)
                        .put("port", port)
                        .put("mode", runtimeManager.activeMode.id)
                        .put("activeAgent", activeAgent)
                        .put("sessions", sessions.size)
                        .put("requests", requestCount.get())
                        .put("opencodeVersion", runtimeManager.installedVersion ?: "none"),
                )
            }
            method == "GET" && path == "/tools" -> {
                lastRequestStatus = "200 /tools"
                writeJson(sock, 200, "OK", JSONObject().put("tools", toolRegistry.listAsJson()))
            }
            method == "POST" && path == "/tools/execute" -> {
                val json = runCatching { JSONObject(rawBody.ifBlank { "{}" }) }.getOrNull()
                    ?: return writeJson(sock, 400, "Bad Request", JSONObject().put("error", "Invalid JSON body"))
                val tool = json.optString("tool")
                val args = json.optJSONObject("arguments") ?: JSONObject()
                val confirmed = json.optBoolean("confirmed", false)
                val res = toolRegistry.execute(tool, args, confirmed)
                lastRequestStatus = "${if (res.ok) 200 else 409} /tools/execute"
                appendLog("Tool '$tool' -> ${if (res.ok) "OK" else if (res.needsConfirmation) "CONFIRM" else "ERR"}")
                writeJson(sock, if (res.ok) 200 else if (res.needsConfirmation) 409 else 400, if (res.ok) "OK" else "Blocked", res.toJson())
            }
            method == "GET" && path == "/sessions" -> {
                lastRequestStatus = "200 /sessions"
                writeJson(sock, 200, "OK", JSONObject().put("sessions", JSONArray(activeSessions().map { it.toJson() })))
            }
            method == "POST" && path == "/sessions" -> {
                val json = runCatching { JSONObject(rawBody.ifBlank { "{}" }) }.getOrDefault(JSONObject())
                val created = createSession(json.optString("title", "Session"), json.optString("agent", activeAgent))
                lastRequestStatus = "201 /sessions"
                writeJson(sock, 201, "Created", created.toJson())
            }
            method == "GET" && path == "/logs" -> {
                lastRequestStatus = "200 /logs"
                writeJson(sock, 200, "OK", JSONObject().put("logs", JSONArray(recentLogs())))
            }
            method == "POST" && path == "/mcp" -> {
                handleMcpRpc(sock, rawBody)
            }
            else -> {
                lastRequestStatus = "404 $path"
                writeJson(sock, 404, "Not Found", JSONObject().put("error", "Unknown endpoint '$path'"))
            }
        }
    }

    /** Basic MCP JSON-RPC 2.0 handler (`initialize`, `tools/list`, `tools/call`). */
    private fun handleMcpRpc(sock: Socket, rawBody: String) {
        val req = runCatching { JSONObject(rawBody) }.getOrNull()
            ?: return writeJson(sock, 400, "Bad Request", JSONObject().put("error", "Invalid JSON-RPC"))
        val id = req.opt("id")
        val method = req.optString("method")
        val params = req.optJSONObject("params") ?: JSONObject()

        val result = when (method) {
            "initialize" -> JSONObject()
                .put("protocolVersion", "2024-11-05")
                .put("serverInfo", JSONObject().put("name", "Anamol Jarvis Agent Runtime").put("version", AgentRuntimeManager.EMBEDDED_RUNTIME_VERSION))
                .put("capabilities", JSONObject().put("tools", JSONObject()))
            "tools/list" -> JSONObject().put("tools", toolRegistry.listAsJson())
            "tools/call" -> {
                val name = params.optString("name")
                val args = params.optJSONObject("arguments") ?: JSONObject()
                val res = toolRegistry.execute(name, args, confirmed = params.optBoolean("confirmed", false))
                JSONObject()
                    .put("isError", !res.ok)
                    .put("content", JSONArray().put(JSONObject().put("type", "text").put("text", res.output)))
            }
            else -> {
                writeJson(
                    sock, 200, "OK",
                    JSONObject().put("jsonrpc", "2.0").put("id", id)
                        .put("error", JSONObject().put("code", -32601).put("message", "Method not found: $method")),
                )
                return
            }
        }
        lastRequestStatus = "200 /mcp ($method)"
        writeJson(sock, 200, "OK", JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result))
    }

    private fun readLineAscii(input: BufferedInputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) return if (buf.size() == 0) null else buf.toString("US-ASCII").trimEnd('\r')
            if (b == '\n'.code) return buf.toString("US-ASCII").trimEnd('\r')
            if (buf.size() < 4096) buf.write(b)
        }
    }

    private fun writeJson(sock: Socket, code: Int, reason: String, body: JSONObject) {
        val payload = body.toString().toByteArray(Charsets.UTF_8)
        val headers = "HTTP/1.1 $code $reason\r\n" +
            "Content-Type: application/json; charset=utf-8\r\n" +
            "Content-Length: ${payload.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        sock.getOutputStream().apply {
            write(headers.toByteArray(Charsets.US_ASCII))
            write(payload)
            flush()
        }
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.isEmpty() || b.isEmpty()) return false
        return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
    }

    companion object {
        const val HOST = "127.0.0.1"
        const val DEFAULT_PORT = 4096
        private const val MAX_BODY_BYTES = 64 * 1024

        @android.annotation.SuppressLint("StaticFieldLeak") // Holds applicationContext only
        @Volatile private var instance: LocalAgentServer? = null

        fun get(context: Context): LocalAgentServer =
            instance ?: synchronized(this) {
                instance ?: LocalAgentServer(context).also { instance = it }
            }
    }
}
