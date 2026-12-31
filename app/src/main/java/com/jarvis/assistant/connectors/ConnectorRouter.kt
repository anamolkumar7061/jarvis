package com.jarvis.assistant.connectors

import android.content.Context
import com.jarvis.assistant.agent.SensitiveActions
import com.jarvis.assistant.mcp.McpManager
import com.jarvis.assistant.router.FastActionExecutor
import org.json.JSONObject
import java.util.Locale

/**
 * Interprets English, Hindi, and Hinglish natural-language requests targeting connected apps,
 * public knowledge connectors, custom connectors, or approved MCP tools.
 * Never fabricates results: checks credentials, asks missing inputs, enforces confirmation gates,
 * executes real requests, and reports exact successes or actionable errors.
 */
class ConnectorRouter(
    context: Context,
    private val catalog: ConnectorCatalog = ConnectorCatalog(context),
    private val accounts: ConnectorAccountStore = ConnectorAccountStore(context),
    private val executor: ConnectorExecutor = ConnectorExecutor(context),
    private val mcp: McpManager = McpManager(context),
) {
    data class MatchedIntent(
        val connectorId: String,
        val actionId: String,
        val params: Map<String, String> = emptyMap(),
        val accountHint: String? = null,
        val summarize: Boolean = false,
        val mcpServerId: String? = null,
        val mcpToolName: String? = null,
    )

    fun matchIntent(rawText: String): MatchedIntent? {
        val text = rawText.trim()
        if (text.isEmpty()) return null
        val lower = text.lowercase(Locale.ROOT)
        val wantSummary = "summarize" in lower || "summary" in lower || "saar" in lower

        val isInfoQuestion = isInformationalQuestion(lower)

        // GitHub
        if ("github" in lower && ("repo" in lower || "repositories" in lower || "dikhao" in lower || "list" in lower)) {
            return MatchedIntent("github", "list_repos", summarize = wantSummary)
        }
        val ghIssueMatch = Regex("""github.*?(?:issues?|bug)s?\s+(?:for|of|in|on)?\s*([a-zA-Z0-9_.-]+)/([a-zA-Z0-9_.-]+)""", RegexOption.IGNORE_CASE).find(text)
        if (ghIssueMatch != null) {
            return MatchedIntent(
                connectorId = "github",
                actionId = "list_issues",
                params = mapOf("owner" to ghIssueMatch.groupValues[1], "repo" to ghIssueMatch.groupValues[2]),
            )
        }

        // Gmail
        if ("gmail" in lower && ("unread" in lower || "email" in lower || "mail" in lower || "inbox" in lower)) {
            val searchMatch = Regex("""(?:search|dhundo|find)\s+(?:gmail|emails?)\s+(?:for\s+)?(.+)""", RegexOption.IGNORE_CASE).find(text)
            return if (searchMatch != null) {
                MatchedIntent("gmail", "search", mapOf("query" to searchMatch.groupValues[1].trim()), summarize = wantSummary)
            } else {
                MatchedIntent("gmail", "unread", summarize = true)
            }
        }

        // Google Drive
        if (!isInfoQuestion && ("google drive" in lower || "drive mein" in lower || "on drive" in lower)) {
            val folderCreate = Regex("""(?:folder|directory)\s+(?:named|called)?\s*["']?([^"']+?)["']?\s*(?:banao|create|make|$)""", RegexOption.IGNORE_CASE).find(text)
                ?: Regex("""(?:create|make|banao)\s+(?:a\s+)?(?:new\s+)?(?:google drive\s+)?folder\s+(?:named\s+|called\s+)?(.+)""", RegexOption.IGNORE_CASE).find(text)
            if ("banao" in lower || "create" in lower || "make" in lower) {
                val folderName = folderCreate?.groupValues?.getOrNull(1)
                    ?.replace(Regex("""(?i)\s+(?:on|in)\s+(?:google\s+)?drive\b.*$"""), "")
                    ?.replace(Regex("""(?i)\s+drive\s+mein\b.*$"""), "")
                    ?.trim(' ', '"', '\'', ':', '-', '.')
                    .orEmpty()
                return MatchedIntent("google_drive", "create_folder", if (folderName.isNotEmpty()) mapOf("folderName" to folderName) else emptyMap())
            }
            return MatchedIntent("google_drive", "list_files")
        }

        // Notion
        if (!isInfoQuestion && "notion" in lower) {
            val createNotion = Regex("""(?:update|add|create|likho|jodo)\s+(?:task|item|note)?\s*[:\-]?\s*(.+)""", RegexOption.IGNORE_CASE).find(text)
            if ("add" in lower || "create" in lower || "update" in lower || "likho" in lower) {
                val title = createNotion?.groupValues?.getOrNull(1)
                    ?.replace(Regex("""(?i)\b(in notion|on notion|notion mein|karo)\b"""), "")
                    ?.trim(' ', ':', '-', ',', '.')
                    .orEmpty()
                return MatchedIntent("notion", "create_task_page", if (title.isNotEmpty()) mapOf("title" to title) else emptyMap())
            }
            return MatchedIntent("notion", "search")
        }

        // Todoist
        if (!isInfoQuestion && "todoist" in lower) {
            if ("add" in lower || "create" in lower || "banao" in lower || "jodo" in lower) {
                val cleanTask = text
                    .replace(Regex("""(?i)\b(todoist|on|in|mein|par|add|create|task|karo|please|jarvis)\b"""), "")
                    .replace(Regex("""\s+"""), " ")
                    .trim(' ', ':', '-', ',', '.')
                return MatchedIntent("todoist", "add_task", if (cleanTask.isNotEmpty()) mapOf("content" to cleanTask) else emptyMap())
            }
            return MatchedIntent("todoist", "tasks")
        }

        // Telegram
        if (!isInfoQuestion && "telegram" in lower) {
            if ("send" in lower || "bhejo" in lower || "message" in lower) {
                return MatchedIntent("telegram_bot", "send_message")
            }
            return MatchedIntent("telegram_bot", "get_updates")
        }

        // Slack / Discord
        if (!isInfoQuestion && "slack" in lower) {
            return if ("post" in lower || "send" in lower || "bhejo" in lower) {
                MatchedIntent("slack", "post_message")
            } else {
                MatchedIntent("slack", "channels")
            }
        }
        if (!isInfoQuestion && "discord" in lower) {
            return if ("send" in lower || "post" in lower || "bhejo" in lower) {
                MatchedIntent("discord", "send_channel")
            } else {
                MatchedIntent("discord", "guilds")
            }
        }

        // Wikipedia / arXiv / Hacker News / Reddit / Home Assistant
        val wikiMatch = Regex("""wikipedia\s+(?:par|pe|on|for|about|search)?\s*(.+)""", RegexOption.IGNORE_CASE).find(text)
        if (wikiMatch != null) {
            val topic = wikiMatch.groupValues[1].replace(Regex("""(?i)\b(search karo|batao|dikhao)\b"""), "").trim()
            if (topic.isNotEmpty()) return MatchedIntent("wikipedia", "summary", mapOf("topic" to topic.replace(' ', '_')))
        }
        val arxivMatch = Regex("""arxiv\s+(?:par|pe|on|for|search)?\s*(.+)""", RegexOption.IGNORE_CASE).find(text)
        if (arxivMatch != null) {
            val q = arxivMatch.groupValues[1].replace(Regex("""(?i)\b(papers?|dhundo|search karo|dikhao)\b"""), "").trim()
            if (q.isNotEmpty()) return MatchedIntent("arxiv", "search", mapOf("query" to q))
        }
        if (!isInfoQuestion && ("hacker news" in lower || "hackernews" in lower)) {
            return MatchedIntent("hacker_news", "front_page")
        }
        if (!isInfoQuestion && "home assistant" in lower) {
            return MatchedIntent("home_assistant", "states")
        }

        // Approved MCP tool call by name or "mcp <tool>"
        if (lower.startsWith("mcp ") || "mcp tool" in lower) {
            val normalizedLower = lower.replace('_', ' ').replace('-', ' ')
            for (srv in mcp.servers().filter { it.enabled }) {
                for (tool in srv.tools.filter { it.approved }) {
                    val toolLower = tool.name.lowercase(Locale.ROOT)
                    val normalizedTool = toolLower.replace('_', ' ').replace('-', ' ')
                    if (toolLower in lower || normalizedTool in normalizedLower) {
                        return MatchedIntent("mcp_streamable", tool.name, mcpServerId = srv.id, mcpToolName = tool.name)
                    }
                }
            }
        }

        // Generic "run connector <name>" or matching custom connector name directly
        if ("connector" in lower || "plugin" in lower) {
            val match = catalog.allManifests().firstOrNull { m ->
                m.actions.isNotEmpty() && m.name.lowercase() in lower
            }
            if (match != null) {
                return MatchedIntent(match.id, match.actions.first().id, summarize = wantSummary)
            }
        }

        return null
    }

    private fun isInformationalQuestion(lower: String): Boolean {
        val prefixes = listOf(
            "what is ", "what's ", "what are ", "who made ", "who built ", "who created ",
            "explain ", "define ", "meaning of ", "tell me about ", "how does ", "why is ",
        )
        return prefixes.any { lower.startsWith(it) }
    }

    fun executeNaturalLanguage(
        rawText: String,
        asker: ((String) -> String?)? = null,
        summarizer: ((String, String) -> String)? = null,
    ): FastActionExecutor.Result {
        val matched = matchIntent(rawText) ?: return FastActionExecutor.Result(false, false, "")

        // Handle MCP tool path
        if (matched.mcpServerId != null && matched.mcpToolName != null) {
            val srv = mcp.findServer(matched.mcpServerId)
                ?: return FastActionExecutor.Result(true, false, "MCP server not found.")
            if (asker != null) {
                val ok = SensitiveActions.isYes(asker("Run approved MCP tool ${matched.mcpToolName} on ${srv.name}?"))
                if (!ok) return FastActionExecutor.Result(true, true, "Okay, cancelled MCP tool execution.")
            }
            val res = mcp.callTool(srv.id, matched.mcpToolName, JSONObject())
            return res.fold(
                onSuccess = { out ->
                    val safe = ConnectorSecurity.wrapUntrustedPayload(srv.name, out)
                    val reply = if (summarizer != null) summarizer(rawText, safe) else out.take(600)
                    FastActionExecutor.Result(true, true, reply)
                },
                onFailure = { e -> FastActionExecutor.Result(true, false, e.message ?: "MCP call failed.") },
            )
        }

        val manifest = catalog.findById(matched.connectorId)
            ?: return FastActionExecutor.Result(true, false, "Connector ${matched.connectorId} was not found.")
        val action = manifest.actions.firstOrNull { it.id == matched.actionId }
            ?: return FastActionExecutor.Result(true, false, "${manifest.name} does not expose action ${matched.actionId}.")

        if (manifest.tier == ConnectorTier.PLANNED) {
            return FastActionExecutor.Result(
                handled = true,
                success = false,
                message = "${manifest.name} is planned: ${manifest.limitationNote}",
            )
        }

        val account = if (matched.accountHint != null) {
            accounts.findAccountByLabel(manifest.id, matched.accountHint) ?: accounts.activeAccount(manifest.id)
        } else {
            accounts.activeAccount(manifest.id)
        }

        if (manifest.authType != AuthType.NONE && account == null) {
            return FastActionExecutor.Result(
                handled = true,
                success = false,
                message = "${manifest.name} is not connected yet. Open Connector Hub to connect your account (${manifest.authType.label}).",
            )
        }

        if (account != null && !ConnectorSecurity.isScopeGranted(account, action.scope)) {
            return FastActionExecutor.Result(
                handled = true,
                success = false,
                message = "Permission '${action.scope.label}' is disabled on your ${manifest.name} (${account.label}) account.",
            )
        }

        // Fill any missing required parameters interactively when asker is available.
        val resolvedParams = matched.params.toMutableMap()
        for (p in action.params) {
            if (p.required && resolvedParams[p.name].isNullOrBlank() && p.defaultValue.isBlank()) {
                val answer = asker?.invoke("What ${p.label} should I use for ${manifest.name}?")
                if (answer.isNullOrBlank()) {
                    return FastActionExecutor.Result(true, false, "Missing required input: ${p.label} for ${manifest.name}.")
                }
                resolvedParams[p.name] = answer.trim()
            }
        }

        // Explicit confirmation gate for sensitive / write / messaging / publishing / delete actions.
        val needsConfirm = ConnectorSecurity.requiresConfirmation(manifest, action)
        if (needsConfirm) {
            if (asker == null) {
                return FastActionExecutor.Result(
                    handled = true,
                    success = false,
                    message = "${manifest.name} (${action.name}) requires your confirmation before running.",
                )
            }
            val acctLabel = account?.label ?: "Public"
            val confirmed = SensitiveActions.isYes(
                asker("Confirm ${manifest.name} ($acctLabel): run ${action.name}?"),
            )
            if (!confirmed) {
                return FastActionExecutor.Result(true, true, "Okay, I cancelled ${action.name} on ${manifest.name}.")
            }
        }

        val execResult = executor.execute(manifest, action, account, resolvedParams)
        if (!execResult.success) {
            return FastActionExecutor.Result(true, false, execResult.summary)
        }

        val finalMessage = if (matched.summarize && summarizer != null) {
            val wrapped = ConnectorSecurity.wrapUntrustedPayload(manifest.name, execResult.summary)
            runCatching { summarizer(rawText, wrapped) }.getOrElse { execResult.summary }
        } else {
            execResult.summary
        }
        return FastActionExecutor.Result(
            handled = true,
            success = true,
            message = finalMessage,
            irreversible = needsConfirm,
        )
    }
}
