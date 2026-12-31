package com.jarvis.assistant.runtime

import android.content.Context
import com.jarvis.assistant.ai.Endpoints
import com.jarvis.assistant.memory.MemoryStore
import com.jarvis.assistant.tasks.TaskPlanner
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class ToolRiskLevel(val label: String) {
    LOW("Low Risk"),
    MEDIUM("Medium Risk"),
    HIGH("High Risk · Confirm"),
}

/** Formal descriptor declared by every tool in the controlled Agent Tool Registry. */
data class AgentToolSpec(
    val name: String,
    val purpose: String,
    val requiredPermissions: List<String>,
    val inputSchema: JSONObject,
    val outputSchema: JSONObject,
    val riskLevel: ToolRiskLevel,
    val requiresConfirmation: Boolean,
) {
    fun toJson(lastStatus: String = "READY"): JSONObject = JSONObject()
        .put("name", name)
        .put("purpose", purpose)
        .put("permissions", JSONArray(requiredPermissions))
        .put("inputSchema", inputSchema)
        .put("outputSchema", outputSchema)
        .put("riskLevel", riskLevel.name)
        .put("requiresConfirmation", requiresConfirmation)
        .put("status", lastStatus)
}

data class ToolExecutionResult(
    val toolName: String,
    val ok: Boolean,
    val output: String,
    val needsConfirmation: Boolean = false,
    val confirmationPrompt: String? = null,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("tool", toolName)
        .put("ok", ok)
        .put("output", output)
        .put("needsConfirmation", needsConfirmation)
        .apply { if (confirmationPrompt != null) put("confirmationPrompt", confirmationPrompt) }
}

/**
 * Controlled tool registry invoked by the Local Agent Server and online AI models.
 * Enforces strict app-workspace confinement (no path traversal) and explicit confirmation
 * before destructive writes, overwrites, installs, or shell commands.
 */
class AgentToolRegistry(context: Context) {
    private val app = context.applicationContext
    private val statuses = ConcurrentHashMap<String, String>()

    val workspaceDir: File
        get() = File(app.filesDir, "agent_workspace").apply { mkdirs() }

    val tools: List<AgentToolSpec> = listOf(
        AgentToolSpec(
            name = "file_reader",
            purpose = "Read text/code files strictly inside the Jarvis agent workspace.",
            requiredPermissions = listOf("App-private workspace"),
            inputSchema = schema("path" to "Relative path inside agent workspace"),
            outputSchema = schema("content" to "UTF-8 file content"),
            riskLevel = ToolRiskLevel.LOW,
            requiresConfirmation = false,
        ),
        AgentToolSpec(
            name = "file_writer",
            purpose = "Create or overwrite a text/code file inside the Jarvis agent workspace.",
            requiredPermissions = listOf("App-private workspace", "User confirmation for overwrites"),
            inputSchema = schema("path" to "Relative file path", "content" to "Text content to write"),
            outputSchema = schema("bytes" to "Number of bytes written"),
            riskLevel = ToolRiskLevel.HIGH,
            requiresConfirmation = true,
        ),
        AgentToolSpec(
            name = "project_explorer",
            purpose = "List files and folders inside the Jarvis agent workspace.",
            requiredPermissions = listOf("App-private workspace"),
            inputSchema = schema("path" to "Optional relative directory path"),
            outputSchema = schema("entries" to "List of files and directories"),
            riskLevel = ToolRiskLevel.LOW,
            requiresConfirmation = false,
        ),
        AgentToolSpec(
            name = "code_editor",
            purpose = "Replace a targeted snippet inside an existing workspace code file.",
            requiredPermissions = listOf("App-private workspace", "User confirmation"),
            inputSchema = schema("path" to "Relative file path", "find" to "Exact substring", "replace" to "Replacement text"),
            outputSchema = schema("updated" to "True if replacement succeeded"),
            riskLevel = ToolRiskLevel.MEDIUM,
            requiresConfirmation = true,
        ),
        AgentToolSpec(
            name = "browser_connector",
            purpose = "Fetch and extract readable text from a public HTTPS webpage.",
            requiredPermissions = listOf("INTERNET (HTTPS only)"),
            inputSchema = schema("url" to "Public https:// URL"),
            outputSchema = schema("text" to "Extracted page text"),
            riskLevel = ToolRiskLevel.LOW,
            requiresConfirmation = false,
        ),
        AgentToolSpec(
            name = "git_integration",
            purpose = "Inspect public GitHub repositories and generate safe git command previews.",
            requiredPermissions = listOf("INTERNET (public GitHub API)"),
            inputSchema = schema("repo" to "owner/repo string or preview action"),
            outputSchema = schema("metadata" to "Repository summary or preview command"),
            riskLevel = ToolRiskLevel.LOW,
            requiresConfirmation = false,
        ),
        AgentToolSpec(
            name = "terminal_runner",
            purpose = "Run strictly allowlisted non-destructive diagnostic checks or preview shell commands safely.",
            requiredPermissions = listOf("Controlled sandbox", "User confirmation for non-read-only commands"),
            inputSchema = schema("command" to "Command to inspect or run"),
            outputSchema = schema("result" to "Diagnostic output or confirmation request"),
            riskLevel = ToolRiskLevel.HIGH,
            requiresConfirmation = true,
        ),
        AgentToolSpec(
            name = "task_manager",
            purpose = "Create or list Smart Task Plans tracked by Jarvis.",
            requiredPermissions = listOf("Local TaskPlanner storage"),
            inputSchema = schema("action" to "list | create", "goal" to "Optional task goal"),
            outputSchema = schema("plans" to "Active task plans"),
            riskLevel = ToolRiskLevel.LOW,
            requiresConfirmation = false,
        ),
        AgentToolSpec(
            name = "android_automation",
            purpose = "Check Accessibility phone-control availability and queue safe reviewed UI actions.",
            requiredPermissions = listOf("Accessibility Service (optional)", "User confirmation"),
            inputSchema = schema("action" to "status | describe_screen"),
            outputSchema = schema("state" to "Accessibility readiness or screen summary"),
            riskLevel = ToolRiskLevel.HIGH,
            requiresConfirmation = true,
        ),
        AgentToolSpec(
            name = "search_integration",
            purpose = "Search local memories and files inside the Jarvis workspace.",
            requiredPermissions = listOf("Local SQLite memory & workspace"),
            inputSchema = schema("query" to "Search phrase"),
            outputSchema = schema("matches" to "Matching memories and file hits"),
            riskLevel = ToolRiskLevel.LOW,
            requiresConfirmation = false,
        ),
    )

    fun specOf(name: String): AgentToolSpec? = tools.firstOrNull { it.name == name }

    fun statusOf(name: String): String = statuses[name] ?: "READY"

    fun listAsJson(): JSONArray = JSONArray(tools.map { it.toJson(statusOf(it.name)) })

    /**
     * Resolves [relativePath] strictly inside [baseDir]. Rejects `..`, null bytes, and absolute escapes.
     */
    fun resolveSafePath(relativePath: String, baseDir: File = workspaceDir): File? {
        val clean = relativePath.trim().replace('\\', '/')
        if (clean.isEmpty() || clean.contains('\u0000') || clean.startsWith("/")) return null
        val rootCanonical = runCatching { baseDir.canonicalFile }.getOrNull() ?: return null
        val candidate = runCatching { File(rootCanonical, clean).canonicalFile }.getOrNull() ?: return null
        val prefix = rootCanonical.path + File.separator
        return if (candidate.path == rootCanonical.path || candidate.path.startsWith(prefix)) candidate else null
    }

    fun execute(name: String, args: JSONObject, confirmed: Boolean = false): ToolExecutionResult {
        val spec = specOf(name) ?: return ToolExecutionResult(
            toolName = name,
            ok = false,
            output = "Unsupported tool '$name'.",
        )
        statuses[name] = "RUNNING"

        val result = when (name) {
            "file_reader" -> runFileReader(args)
            "file_writer" -> runFileWriter(args, confirmed)
            "project_explorer" -> runProjectExplorer(args)
            "code_editor" -> runCodeEditor(args, confirmed)
            "browser_connector" -> runBrowserConnector(args)
            "git_integration" -> runGitIntegration(args)
            "terminal_runner" -> runTerminalRunner(args, confirmed)
            "task_manager" -> runTaskManager(args)
            "android_automation" -> runAndroidAutomation(args, confirmed)
            "search_integration" -> runSearch(args)
            else -> ToolExecutionResult(name, false, "Unsupported tool '$name'.")
        }

        statuses[name] = when {
            result.needsConfirmation -> "AWAITING_CONFIRM"
            result.ok -> "OK"
            else -> "ERROR"
        }
        return result
    }

    private fun runFileReader(args: JSONObject): ToolExecutionResult {
        val path = args.optString("path")
        val target = resolveSafePath(path) ?: return ToolExecutionResult("file_reader", false, "Invalid or restricted path.")
        if (!target.exists() || !target.isFile) return ToolExecutionResult("file_reader", false, "File not found: $path")
        if (target.length() > MAX_FILE_BYTES) return ToolExecutionResult("file_reader", false, "File exceeds 256 KB safety limit.")
        return ToolExecutionResult("file_reader", true, target.readText(Charsets.UTF_8))
    }

    private fun runFileWriter(args: JSONObject, confirmed: Boolean): ToolExecutionResult {
        val path = args.optString("path")
        val content = args.optString("content")
        val target = resolveSafePath(path) ?: return ToolExecutionResult("file_writer", false, "Invalid or restricted path.")
        if (target.exists() && !confirmed) {
            return ToolExecutionResult(
                toolName = "file_writer",
                ok = false,
                output = "Overwrite confirmation required.",
                needsConfirmation = true,
                confirmationPrompt = "Allow overwriting '${target.name}' inside the Jarvis workspace?",
            )
        }
        target.parentFile?.mkdirs()
        target.writeText(content, Charsets.UTF_8)
        return ToolExecutionResult("file_writer", true, "Wrote ${content.toByteArray(Charsets.UTF_8).size} bytes to $path.")
    }

    private fun runProjectExplorer(args: JSONObject): ToolExecutionResult {
        val rel = args.optString("path").trim()
        val dir = if (rel.isEmpty()) workspaceDir else (resolveSafePath(rel)
            ?: return ToolExecutionResult("project_explorer", false, "Invalid or restricted path."))
        if (!dir.exists() || !dir.isDirectory) return ToolExecutionResult("project_explorer", false, "Directory not found.")
        val items = dir.listFiles().orEmpty()
            .sortedBy { it.name.lowercase() }
            .take(100)
            .joinToString("\n") { f -> if (f.isDirectory) "[DIR] ${f.name}/" else "[FILE] ${f.name} (${f.length()} B)" }
        return ToolExecutionResult("project_explorer", true, items.ifBlank { "(empty workspace)" })
    }

    private fun runCodeEditor(args: JSONObject, confirmed: Boolean): ToolExecutionResult {
        val path = args.optString("path")
        val find = args.optString("find")
        val replace = args.optString("replace")
        if (find.isEmpty()) return ToolExecutionResult("code_editor", false, "Missing 'find' snippet.")
        val target = resolveSafePath(path) ?: return ToolExecutionResult("code_editor", false, "Invalid or restricted path.")
        if (!target.exists() || !target.isFile) return ToolExecutionResult("code_editor", false, "File not found: $path")
        if (!confirmed) {
            return ToolExecutionResult(
                toolName = "code_editor",
                ok = false,
                output = "Edit confirmation required.",
                needsConfirmation = true,
                confirmationPrompt = "Apply targeted edit to '${target.name}'?",
            )
        }
        val original = target.readText(Charsets.UTF_8)
        if (!original.contains(find)) return ToolExecutionResult("code_editor", false, "Target snippet not found in $path.")
        target.writeText(original.replaceFirst(find, replace), Charsets.UTF_8)
        return ToolExecutionResult("code_editor", true, "Updated $path.")
    }

    private val netClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private fun runBrowserConnector(args: JSONObject): ToolExecutionResult {
        val url = args.optString("url").trim()
        val parsed = url.toHttpUrlOrNull()
            ?: return ToolExecutionResult("browser_connector", false, "Invalid URL.")
        if (!parsed.isHttps || Endpoints.isLocal(url)) {
            return ToolExecutionResult("browser_connector", false, "Only public HTTPS URLs are permitted (local/private hosts blocked).")
        }
        return runCatching {
            val req = Request.Builder().url(parsed).header("User-Agent", "AnamolJarvisAI/0.4.0").build()
            netClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use ToolExecutionResult("browser_connector", false, "HTTP ${resp.code}")
                val raw = resp.body?.string().orEmpty().take(32_000)
                val clean = raw
                    .replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
                    .replace(Regex("<[^>]+>"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .take(4000)
                ToolExecutionResult("browser_connector", true, clean.ifBlank { "(empty readable response)" })
            }
        }.getOrElse { e ->
            ToolExecutionResult("browser_connector", false, "Fetch failed: ${e.message}")
        }
    }

    private fun runGitIntegration(args: JSONObject): ToolExecutionResult {
        val clean = args.optString("repo").trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .trimEnd('/')
        if (!Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$").matches(clean)) {
            return ToolExecutionResult("git_integration", false, "Provide a valid owner/repo (e.g. anomalyco/opencode).")
        }
        return runCatching {
            val req = Request.Builder()
                .url("https://api.github.com/repos/$clean")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "AnamolJarvisAI/0.4.0")
                .build()
            netClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use ToolExecutionResult("git_integration", false, "GitHub HTTP ${resp.code}")
                val j = JSONObject(resp.body?.string().orEmpty())
                val summary = buildString {
                    append("${j.optString("full_name")} — ${j.optString("description")}\n")
                    append("Stars: ${j.optInt("stargazers_count")} · Forks: ${j.optInt("forks_count")} · Open issues: ${j.optInt("open_issues_count")}\n")
                    append("Default branch: ${j.optString("default_branch")} · Language: ${j.optString("language")}")
                }
                ToolExecutionResult("git_integration", true, summary)
            }
        }.getOrElse { e ->
            ToolExecutionResult("git_integration", false, "GitHub lookup failed: ${e.message}")
        }
    }

    private fun runTerminalRunner(args: JSONObject, confirmed: Boolean): ToolExecutionResult {
        val cmd = args.optString("command").trim()
        if (cmd.isEmpty()) return ToolExecutionResult("terminal_runner", false, "Empty command.")
        val lower = cmd.lowercase()
        val destructive = listOf("rm ", "dd ", "mkfs", "reboot", "chmod ", "chown ", "su ", "pkg install", "apt install", "curl | sh", "wget | sh")
        if (destructive.any { it in lower }) {
            return ToolExecutionResult(
                toolName = "terminal_runner",
                ok = false,
                output = "Potentially destructive or privileged command blocked pending manual review.",
                needsConfirmation = true,
                confirmationPrompt = "Review this command manually in Termux/Root terminal: $cmd",
            )
        }
        val allowedReadOnly = mapOf(
            "uname -m" to System.getProperty("os.arch").orEmpty(),
            "pwd" to workspaceDir.absolutePath,
            "ls" to (workspaceDir.listFiles().orEmpty().joinToString("\n") { it.name }.ifBlank { "(empty)" }),
            "whoami" to "app_sandbox_non_root",
        )
        allowedReadOnly[lower]?.let { return ToolExecutionResult("terminal_runner", true, it) }
        if (!confirmed) {
            return ToolExecutionResult(
                toolName = "terminal_runner",
                ok = false,
                output = "Arbitrary shell execution requires user review.",
                needsConfirmation = true,
                confirmationPrompt = "Command preview only on Android non-root sandbox: `$cmd`",
            )
        }
        return ToolExecutionResult(
            "terminal_runner",
            true,
            "Preview approved for external Termux / Linux shell (Android blocks unrestricted in-app exec):\n$cmd",
        )
    }

    private fun runTaskManager(args: JSONObject): ToolExecutionResult {
        val planner = TaskPlanner(app)
        val action = args.optString("action", "list").lowercase()
        return if (action == "create") {
            val goal = args.optString("goal").trim()
            if (goal.isEmpty()) return ToolExecutionResult("task_manager", false, "Missing 'goal'.")
            val plan = planner.createPlan(goal, "Agent Runtime", listOf("Analyze request", "Execute approved steps", "Verify outcome"))
            ToolExecutionResult("task_manager", true, "Created plan '${plan.goal}' (${plan.steps.size} steps, id=${plan.id.take(8)}).")
        } else {
            val plans = planner.allPlans().take(10)
            val txt = if (plans.isEmpty()) "No saved task plans." else plans.joinToString("\n") {
                "• ${it.goal} (${it.progressPercent}% complete)"
            }
            ToolExecutionResult("task_manager", true, txt)
        }
    }

    private fun runAndroidAutomation(args: JSONObject, confirmed: Boolean): ToolExecutionResult {
        val svc = com.jarvis.assistant.accessibility.JarvisAccessibilityService.instance
            ?: return ToolExecutionResult("android_automation", false, "Accessibility phone control is currently disabled.")
        val action = args.optString("action", "status").lowercase()
        if (action == "status") return ToolExecutionResult("android_automation", true, "Accessibility service is active.")
        if (!confirmed) {
            return ToolExecutionResult(
                toolName = "android_automation",
                ok = false,
                output = "Screen inspection confirmation required.",
                needsConfirmation = true,
                confirmationPrompt = "Allow reading visible screen elements?",
            )
        }
        val summary = com.jarvis.assistant.accessibility.ScreenIntelligence.captureCurrent()
            ?: return ToolExecutionResult("android_automation", false, "Could not capture screen snapshot.")
        return ToolExecutionResult("android_automation", true, summary.explainText())
    }

    private fun runSearch(args: JSONObject): ToolExecutionResult {
        val q = args.optString("query").trim()
        if (q.isEmpty()) return ToolExecutionResult("search_integration", false, "Missing 'query'.")
        val memHits = runCatching {
            MemoryStore.get(app).memories(query = q).take(5).map { "[MEMORY] ${it.title}" }
        }.getOrDefault(emptyList())
        val fileHits = workspaceDir.walkTopDown()
            .filter { it.isFile && it.length() < MAX_FILE_BYTES }
            .take(50)
            .mapNotNull { f ->
                val text = runCatching { f.readText(Charsets.UTF_8) }.getOrNull() ?: return@mapNotNull null
                if (text.contains(q, ignoreCase = true)) "[FILE] ${f.relativeTo(workspaceDir).path}" else null
            }
            .toList()
        val combined = (memHits + fileHits)
        return ToolExecutionResult(
            "search_integration",
            true,
            if (combined.isEmpty()) "No matches found for '$q'." else combined.joinToString("\n"),
        )
    }

    companion object {
        private const val MAX_FILE_BYTES = 256 * 1024

        private fun schema(vararg pairs: Pair<String, String>): JSONObject = JSONObject().apply {
            put("type", "object")
            val props = JSONObject()
            pairs.forEach { (k, v) -> props.put(k, JSONObject().put("type", "string").put("description", v)) }
            put("properties", props)
        }
    }
}
