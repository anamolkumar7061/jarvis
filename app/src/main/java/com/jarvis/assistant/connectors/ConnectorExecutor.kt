package com.jarvis.assistant.connectors

import android.content.Context
import android.util.Base64
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Real HTTP / GraphQL / Webhook execution engine for Connectors.
 * Supports rate-limit tracking, Retry-After backoff, automatic OAuth refresh,
 * SSRF validation, secret redaction, and safe JSON response path extraction.
 */
class ConnectorExecutor(
    context: Context,
    private val http: OkHttpClient = defaultHttpClient(),
) {
    private val app = context.applicationContext
    private val store = ConnectorAccountStore(app)

    fun testConnection(
        manifest: ConnectorManifest,
        account: ConnectorAccount?,
    ): ConnectorExecutionResult {
        if (manifest.tier == ConnectorTier.PLANNED) {
            return ConnectorExecutionResult(
                success = false,
                summary = manifest.limitationNote.ifBlank { "${manifest.name} is planned and restricted by the upstream platform." },
                error = "Platform restriction",
            )
        }
        val testAction = when {
            manifest.healthCheckPath.isNotBlank() -> ConnectorAction(
                id = "health_check",
                name = "Health Check",
                description = "Verify endpoint and credentials.",
                method = HttpMethod.GET,
                pathTemplate = manifest.healthCheckPath,
                scope = ConnectorScope.READ_ONLY,
                sensitive = false,
            )
            manifest.actions.isNotEmpty() -> {
                manifest.actions.firstOrNull { a ->
                    a.method == HttpMethod.GET && a.params.none { it.required && it.defaultValue.isBlank() }
                } ?: manifest.actions.first()
            }
            else -> return ConnectorExecutionResult(
                success = false,
                summary = "No health-check endpoint configured for ${manifest.name} yet.",
                error = "Missing health endpoint",
            )
        }
        val defaultParams = testAction.params.associate { it.name to it.defaultValue }
        return execute(manifest, testAction, account, defaultParams)
    }

    fun execute(
        manifest: ConnectorManifest,
        action: ConnectorAction,
        accountOrNull: ConnectorAccount?,
        params: Map<String, String> = emptyMap(),
    ): ConnectorExecutionResult {
        if (manifest.tier == ConnectorTier.PLANNED) {
            return ConnectorExecutionResult(
                success = false,
                summary = manifest.limitationNote.ifBlank { "${manifest.name} is not supported by an official API." },
                error = "Planned integration",
            )
        }

        var account = accountOrNull
        if (manifest.authType != AuthType.NONE && account == null) {
            return ConnectorExecutionResult(
                success = false,
                summary = "${manifest.name} requires connecting an account (${manifest.authType.label}) first.",
                error = "Not connected",
            )
        }

        if (account != null) {
            if (!account.enabled) {
                return ConnectorExecutionResult(false, summary = "Account '${account.label}' is disabled.", error = "Account disabled")
            }
            if (!ConnectorSecurity.isScopeGranted(account, action.scope)) {
                return ConnectorExecutionResult(
                    success = false,
                    summary = "Scope '${action.scope.label}' is not granted on '${account.label}'. Enable it in Connector Permissions.",
                    error = "Permission denied",
                )
            }
            if (manifest.authType == AuthType.OAUTH2_PKCE &&
                account.tokenExpiresAtMs in 1..System.currentTimeMillis() &&
                account.refreshToken.isNotBlank()
            ) {
                OAuthPkceManager.refreshAccessToken(app, manifest, account, http).onSuccess { refreshed ->
                    account = refreshed
                }
            }
        }

        val missingRequired = action.params.filter { it.required && params[it.name].isNullOrBlank() && it.defaultValue.isBlank() }
        if (missingRequired.isNotEmpty()) {
            return ConnectorExecutionResult(
                success = false,
                summary = "Missing required parameter(s): ${missingRequired.joinToString { it.label }}",
                error = "Missing parameters",
            )
        }

        val mergedParams = LinkedHashMap<String, String>()
        action.params.forEach { p -> mergedParams[p.name] = p.defaultValue }
        params.forEach { (k, v) -> if (v.isNotEmpty()) mergedParams[k] = v }

        val secrets = listOfNotNull(account?.primarySecret, account?.secondarySecret, account?.refreshToken)
        val baseUrl = account?.baseUrlOverride?.takeIf { it.isNotBlank() } ?: manifest.baseUrl
        val resolvedPath = substituteUrlPath(action.pathTemplate, mergedParams, account)
        val fullBase = combineBaseAndPath(baseUrl, resolvedPath)
        val parsedUrl = fullBase.toHttpUrlOrNull()
            ?: return ConnectorExecutionResult(false, summary = "Invalid connector URL: ${ConnectorSecurity.redact(fullBase, secrets)}", error = "Malformed URL")

        val urlBuilder = parsedUrl.newBuilder()
        action.queryParams.forEach { (k, vTemplate) ->
            val v = substitutePlain(vTemplate, mergedParams, account)
            if (v.isNotEmpty()) urlBuilder.addQueryParameter(k, v)
        }
        if (manifest.authType == AuthType.API_KEY && manifest.apiKeyQueryParam.isNotBlank() && account != null) {
            urlBuilder.addQueryParameter(manifest.apiKeyQueryParam, account.primarySecret)
        }
        val finalUrl = urlBuilder.build().toString()

        val urlCheck = ConnectorSecurity.validateActionUrl(manifest, finalUrl)
        if (!urlCheck.allowed) {
            return ConnectorExecutionResult(false, summary = urlCheck.reason, error = "Blocked URL")
        }

        val reqBuilder = Request.Builder()
            .url(finalUrl)
            .header("User-Agent", "AnamolJarvisAI/0.4.0")
            .header("Accept", "application/json, text/plain, application/xml;q=0.9")

        action.headers.forEach { (k, v) ->
            reqBuilder.header(k, substitutePlain(v, mergedParams, account))
        }
        account?.customHeaders?.forEach { (k, v) ->
            if (k.isNotBlank()) reqBuilder.header(k, v)
        }
        applyAuthHeader(manifest, account, reqBuilder)

        val requestBody = buildBody(action, mergedParams, account)
        when (action.method) {
            HttpMethod.GET -> reqBuilder.get()
            HttpMethod.POST -> reqBuilder.post(requestBody ?: "".toRequestBody("application/json; charset=utf-8".toMediaType()))
            HttpMethod.PUT -> reqBuilder.put(requestBody ?: "".toRequestBody("application/json; charset=utf-8".toMediaType()))
            HttpMethod.PATCH -> reqBuilder.patch(requestBody ?: "".toRequestBody("application/json; charset=utf-8".toMediaType()))
            HttpMethod.DELETE -> if (requestBody != null) reqBuilder.delete(requestBody) else reqBuilder.delete()
        }

        val req = reqBuilder.build()
        var attempt = 0
        var lastException: Throwable? = null
        while (attempt < 3) {
            attempt++
            try {
                http.newCall(req).execute().use { resp ->
                    val rate = parseRateLimit(resp)
                    if (rate != null) store.saveRateLimit(manifest.id, rate)
                    val bodyStr = resp.body?.string().orEmpty().take(32_000)

                    if ((resp.code == 429 || resp.code == 503) && attempt < 3) {
                        val waitMs = parseRetryAfterMs(resp.header("Retry-After"))
                            ?: (400L * attempt)
                        Thread.sleep(waitMs.coerceIn(200L, 4_000L))
                        return@use
                    }

                    val redacted = ConnectorSecurity.redact(bodyStr, secrets)
                    val extracted = extractResponse(bodyStr, action.responsePath)
                    val safeSummary = if (resp.isSuccessful) {
                        extracted.ifBlank { redacted }.take(1400).ifBlank { "${manifest.name} succeeded (HTTP ${resp.code})." }
                    } else {
                        "HTTP ${resp.code} from ${manifest.name}: ${redacted.take(240)}"
                    }

                    account?.let { acc ->
                        store.recordSync(
                            acc.id,
                            if (resp.isSuccessful) "Synced (${resp.code})" else "Error (${resp.code})",
                            if (resp.isSuccessful) "" else safeSummary,
                        )
                    }
                    store.recordLog(
                        ConnectorLogEntry(
                            timestampMs = System.currentTimeMillis(),
                            connectorId = manifest.id,
                            accountLabel = account?.label ?: "Public",
                            actionId = action.id,
                            httpCode = resp.code,
                            success = resp.isSuccessful,
                            message = safeSummary.take(180),
                        ),
                        secrets,
                    )

                    return ConnectorExecutionResult(
                        success = resp.isSuccessful,
                        httpCode = resp.code,
                        summary = safeSummary,
                        rawBody = redacted,
                        extractedData = ConnectorSecurity.redact(extracted, secrets),
                        rateLimit = rate,
                        error = if (resp.isSuccessful) null else "HTTP ${resp.code}",
                    )
                }
            } catch (t: Throwable) {
                lastException = t
                if (attempt >= 3) break
                Thread.sleep(300L * attempt)
            }
        }

        val errMsg = ConnectorSecurity.redact(lastException?.message ?: "Network error", secrets)
        account?.let { store.recordSync(it.id, "Network error", errMsg) }
        store.recordLog(
            ConnectorLogEntry(
                timestampMs = System.currentTimeMillis(),
                connectorId = manifest.id,
                accountLabel = account?.label ?: "Public",
                actionId = action.id,
                httpCode = 0,
                success = false,
                message = errMsg,
            ),
            secrets,
        )
        return ConnectorExecutionResult(false, summary = "${manifest.name} failed: $errMsg", error = errMsg)
    }

    private fun applyAuthHeader(manifest: ConnectorManifest, account: ConnectorAccount?, req: Request.Builder) {
        if (account == null) return
        when (manifest.authType) {
            AuthType.NONE -> Unit
            AuthType.API_KEY -> {
                if (manifest.apiKeyQueryParam.isBlank() && account.primarySecret.isNotBlank()) {
                    req.header(manifest.authHeaderName.ifBlank { "Authorization" }, "${manifest.authPrefix}${account.primarySecret}")
                }
            }
            AuthType.BEARER_TOKEN, AuthType.OAUTH2_PKCE -> {
                if (account.primarySecret.isNotBlank()) {
                    req.header(manifest.authHeaderName.ifBlank { "Authorization" }, "${manifest.authPrefix.ifEmpty { "Bearer " }}${account.primarySecret}")
                }
            }
            AuthType.BOT_TOKEN -> {
                // Bot tokens using {{token}} in path (e.g. Telegram) don't inject a duplicate header unless prefix specified.
                if (manifest.authPrefix.isNotBlank() && account.primarySecret.isNotBlank()) {
                    req.header(manifest.authHeaderName.ifBlank { "Authorization" }, "${manifest.authPrefix}${account.primarySecret}")
                }
            }
            AuthType.BASIC_AUTH -> {
                val pair = if (account.secondarySecret.isNotBlank()) "${account.primarySecret}:${account.secondarySecret}" else account.primarySecret
                val encoded = Base64.encodeToString(pair.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                req.header("Authorization", "Basic $encoded")
            }
            AuthType.WEBHOOK_SECRET -> {
                if (account.primarySecret.isNotBlank()) {
                    req.header(manifest.authHeaderName.ifBlank { "X-Webhook-Secret" }, account.primarySecret)
                }
            }
            AuthType.CUSTOM_HEADER -> {
                if (manifest.authHeaderName.isNotBlank() && account.primarySecret.isNotBlank()) {
                    req.header(manifest.authHeaderName, "${manifest.authPrefix}${account.primarySecret}")
                }
            }
        }
    }

    private fun buildBody(action: ConnectorAction, params: Map<String, String>, account: ConnectorAccount?): okhttp3.RequestBody? {
        if (action.bodyType == BodyType.NONE || action.method == HttpMethod.GET) return null
        return when (action.bodyType) {
            BodyType.JSON, BodyType.GRAPHQL -> {
                val payload = substituteJson(action.bodyTemplate, params, account)
                payload.toRequestBody("application/json; charset=utf-8".toMediaType())
            }
            BodyType.FORM -> {
                val form = FormBody.Builder()
                action.bodyTemplate.split('&').forEach { pair ->
                    val parts = pair.split('=', limit = 2)
                    if (parts.size == 2) {
                        form.add(parts[0], substitutePlain(parts[1], params, account))
                    }
                }
                form.build()
            }
            BodyType.NONE -> null
        }
    }

    private fun substituteUrlPath(template: String, params: Map<String, String>, account: ConnectorAccount?): String {
        var out = template
        params.forEach { (k, v) ->
            val encoded = URLEncoder.encode(v, "UTF-8").replace("+", "%20")
            out = out.replace("{{$k}}", encoded)
        }
        account?.let {
            out = out.replace("{{token}}", URLEncoder.encode(it.primarySecret, "UTF-8"))
            out = out.replace("{{secondarySecret}}", URLEncoder.encode(it.secondarySecret, "UTF-8"))
        }
        return out
    }

    private fun substitutePlain(template: String, params: Map<String, String>, account: ConnectorAccount?): String {
        var out = template
        params.forEach { (k, v) -> out = out.replace("{{$k}}", v) }
        account?.let {
            out = out.replace("{{token}}", it.primarySecret)
            out = out.replace("{{secondarySecret}}", it.secondarySecret)
        }
        return out
    }

    private fun substituteJson(template: String, params: Map<String, String>, account: ConnectorAccount?): String {
        var out = template
        params.forEach { (k, v) -> out = out.replace("{{$k}}", jsonEscape(v)) }
        account?.let {
            out = out.replace("{{token}}", jsonEscape(it.primarySecret))
            out = out.replace("{{secondarySecret}}", jsonEscape(it.secondarySecret))
        }
        return out
    }

    private fun jsonEscape(s: String): String = buildString(s.length) {
        for (c in s) {
            when {
                c == '\\' -> append("\\\\")
                c == '"' -> append("\\\"")
                c == '\b' -> append("\\b")
                c == '\u000C' -> append("\\f")
                c == '\n' -> append("\\n")
                c == '\r' -> append("\\r")
                c == '\t' -> append("\\t")
                c.code < 0x20 -> append("\\u%04x".format(c.code))
                else -> append(c)
            }
        }
    }

    private fun combineBaseAndPath(base: String, path: String): String {
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        val cleanBase = base.trimEnd('/')
        if (path.isBlank()) return cleanBase
        return if (path.startsWith("/") || path.startsWith("?")) "$cleanBase$path" else "$cleanBase/$path"
    }

    private fun extractResponse(rawBody: String, responsePath: String): String {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return ""
        val parsed = runCatching { JSONTokener(trimmed).nextValue() }.getOrNull() ?: return trimmed.take(1400)
        var current: Any? = parsed
        if (responsePath.isNotBlank()) {
            for (seg in responsePath.split('.')) {
                current = when (current) {
                    is JSONObject -> current.opt(seg)
                    is JSONArray -> seg.toIntOrNull()?.let { idx -> if (idx in 0 until current.length()) current.opt(idx) else null }
                    else -> null
                }
                if (current == null) break
            }
        }
        return when (current) {
            null -> trimmed.take(1400)
            is String -> current
            is JSONObject -> current.toString(2).take(1400)
            is JSONArray -> summarizeArray(current)
            else -> current.toString()
        }
    }

    private fun summarizeArray(arr: JSONArray): String {
        if (arr.length() == 0) return "No items returned."
        val items = (0 until minOf(arr.length(), 10)).mapNotNull { idx ->
            val el = arr.opt(idx)
            when (el) {
                is JSONObject -> {
                    val label = listOf("full_name", "name", "title", "subject", "summary", "text", "identifier", "id", "url")
                        .firstNotNullOfOrNull { k -> el.optString(k).takeIf(String::isNotBlank) }
                    label ?: el.toString().take(120)
                }
                else -> el?.toString()
            }
        }
        return items.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n")
    }

    private fun parseRateLimit(resp: okhttp3.Response): RateLimitInfo? {
        val rem = resp.header("X-RateLimit-Remaining")?.toIntOrNull()
            ?: resp.header("RateLimit-Remaining")?.toIntOrNull()
        val lim = resp.header("X-RateLimit-Limit")?.toIntOrNull()
            ?: resp.header("RateLimit-Limit")?.toIntOrNull()
        val rst = resp.header("X-RateLimit-Reset")?.toLongOrNull()
        return if (rem != null || lim != null || rst != null) RateLimitInfo(rem, lim, rst) else null
    }

    private fun parseRetryAfterMs(header: String?): Long? {
        val sec = header?.trim()?.toLongOrNull() ?: return null
        return sec * 1000L
    }

    companion object {
        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}
