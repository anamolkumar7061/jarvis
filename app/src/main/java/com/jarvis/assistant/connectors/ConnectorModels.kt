package com.jarvis.assistant.connectors

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class ConnectorCategory(val code: String, val label: String, val badge: String) {
    AI_PLATFORMS("A", "AI & AI Platforms", "AI"),
    DEVELOPER_CODING("B", "Developer & Coding", "DEV"),
    GOOGLE_WORKSPACE("C", "Google Workspace", "GWS"),
    MICROSOFT_ECOSYSTEM("D", "Microsoft Ecosystem", "MS"),
    COMMUNICATION_SOCIAL("E", "Communication & Social", "MSG"),
    PRODUCTIVITY_PM("F", "Productivity & PM", "PM"),
    STORAGE_FILES("G", "Storage & Files", "FILE"),
    DESIGN_MEDIA("H", "Design & Media", "MED"),
    AUTOMATION_INFRA("I", "Automation & Infra", "AUTO"),
    FINANCE_COMMERCE("J", "Finance & Commerce", "FIN"),
    RESEARCH_KNOWLEDGE("K", "Research & Knowledge", "RES"),
    CUSTOM_DEVELOPER("L", "Custom & Developer", "SDK");

    companion object {
        fun fromName(raw: String): ConnectorCategory =
            entries.firstOrNull { it.name.equals(raw, true) || it.code.equals(raw, true) || it.label.equals(raw, true) }
                ?: CUSTOM_DEVELOPER
    }
}

/** Honest implementation status of an integration. */
enum class ConnectorTier(val label: String) {
    LIVE("Live Ready"),
    OAUTH_SETUP("Needs Setup"),
    PLANNED("Planned");

    companion object {
        fun fromName(raw: String): ConnectorTier =
            entries.firstOrNull { it.name.equals(raw, true) } ?: PLANNED
    }
}

enum class AuthType(val label: String) {
    NONE("No Auth (Public)"),
    API_KEY("API Key"),
    BEARER_TOKEN("Bearer Token / PAT"),
    BOT_TOKEN("Bot Token"),
    BASIC_AUTH("Basic Auth"),
    OAUTH2_PKCE("OAuth 2.0 (PKCE)"),
    WEBHOOK_SECRET("Webhook URL / Secret"),
    CUSTOM_HEADER("Custom Header");

    companion object {
        fun fromName(raw: String): AuthType =
            entries.firstOrNull { it.name.equals(raw, true) } ?: BEARER_TOKEN
    }
}

enum class ConnectorScope(val label: String, val requiresConfirmationByDefault: Boolean) {
    READ_ONLY("Read-only", false),
    WRITE("Write", true),
    EXECUTE("Execute", true),
    FILE("File access", true),
    MESSAGING("Messaging", true),
    ACCOUNT_MANAGEMENT("Account management", true);

    companion object {
        fun fromName(raw: String): ConnectorScope =
            entries.firstOrNull { it.name.equals(raw, true) } ?: READ_ONLY
    }
}

enum class HttpMethod { GET, POST, PUT, PATCH, DELETE }

enum class BodyType { NONE, JSON, GRAPHQL, FORM }

data class ConnectorParam(
    val name: String,
    val label: String,
    val required: Boolean = false,
    val defaultValue: String = "",
    val description: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("name", name)
        .put("label", label)
        .put("required", required)
        .put("default", defaultValue)
        .put("desc", description)

    companion object {
        fun fromJson(o: JSONObject) = ConnectorParam(
            name = o.optString("name"),
            label = o.optString("label", o.optString("name")),
            required = o.optBoolean("required", false),
            defaultValue = o.optString("default"),
            description = o.optString("desc"),
        )
    }
}

data class ConnectorAction(
    val id: String,
    val name: String,
    val description: String,
    val method: HttpMethod = HttpMethod.GET,
    val pathTemplate: String,
    val queryParams: Map<String, String> = emptyMap(),
    val headers: Map<String, String> = emptyMap(),
    val bodyType: BodyType = BodyType.NONE,
    val bodyTemplate: String = "",
    val responsePath: String = "",
    val scope: ConnectorScope = ConnectorScope.READ_ONLY,
    val sensitive: Boolean = scope.requiresConfirmationByDefault,
    val params: List<ConnectorParam> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("desc", description)
        .put("method", method.name)
        .put("path", pathTemplate)
        .put("query", JSONObject(queryParams))
        .put("headers", JSONObject(headers))
        .put("bodyType", bodyType.name)
        .put("body", bodyTemplate)
        .put("respPath", responsePath)
        .put("scope", scope.name)
        .put("sensitive", sensitive)
        .put("params", JSONArray(params.map { it.toJson() }))

    companion object {
        fun fromJson(o: JSONObject): ConnectorAction {
            val scope = ConnectorScope.fromName(o.optString("scope", "READ_ONLY"))
            return ConnectorAction(
                id = o.optString("id", UUID.randomUUID().toString()),
                name = o.optString("name", "Run Action"),
                description = o.optString("desc"),
                method = runCatching { HttpMethod.valueOf(o.optString("method", "GET")) }.getOrDefault(HttpMethod.GET),
                pathTemplate = o.optString("path", "/"),
                queryParams = jsonToMap(o.optJSONObject("query")),
                headers = jsonToMap(o.optJSONObject("headers")),
                bodyType = runCatching { BodyType.valueOf(o.optString("bodyType", "NONE")) }.getOrDefault(BodyType.NONE),
                bodyTemplate = o.optString("body"),
                responsePath = o.optString("respPath"),
                scope = scope,
                sensitive = o.optBoolean("sensitive", scope.requiresConfirmationByDefault),
                params = (o.optJSONArray("params") ?: JSONArray()).let { arr ->
                    (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(ConnectorParam::fromJson) }
                },
            )
        }
    }
}

data class OAuthConfig(
    val authorizationUrl: String,
    val tokenUrl: String,
    val scopes: List<String>,
    val redirectUri: String = DEFAULT_REDIRECT_URI,
    val pkceRequired: Boolean = true,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("authUrl", authorizationUrl)
        .put("tokenUrl", tokenUrl)
        .put("scopes", JSONArray(scopes))
        .put("redirect", redirectUri)
        .put("pkce", pkceRequired)

    companion object {
        const val DEFAULT_REDIRECT_URI = "com.jarvis.assistant://oauth2redirect"

        fun fromJson(o: JSONObject): OAuthConfig {
            val arr = o.optJSONArray("scopes") ?: JSONArray()
            val scopes = (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
            return OAuthConfig(
                authorizationUrl = o.optString("authUrl"),
                tokenUrl = o.optString("tokenUrl"),
                scopes = scopes,
                redirectUri = o.optString("redirect", DEFAULT_REDIRECT_URI),
                pkceRequired = o.optBoolean("pkce", true),
            )
        }
    }
}

data class ConnectorManifest(
    val id: String,
    val name: String,
    val category: ConnectorCategory,
    val tier: ConnectorTier,
    val description: String,
    val version: String = "1.0.0",
    val authType: AuthType = AuthType.BEARER_TOKEN,
    val baseUrl: String = "",
    val authHeaderName: String = "Authorization",
    val authPrefix: String = "Bearer ",
    val apiKeyQueryParam: String = "",
    val healthCheckPath: String = "",
    val scopes: List<ConnectorScope> = listOf(ConnectorScope.READ_ONLY),
    val actions: List<ConnectorAction> = emptyList(),
    val oauthConfig: OAuthConfig? = null,
    val supportsMultiAccount: Boolean = true,
    val allowLocalNetwork: Boolean = false,
    val setupNotes: String = "",
    val limitationNote: String = "",
    val popular: Boolean = false,
    val recommended: Boolean = false,
    val recentlyAdded: Boolean = false,
    val isCustom: Boolean = false,
    val badgeColorHex: String = "#E4E4E7",
) {
    val monogram: String
        get() = name.split(" ", "-", "/")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { name.take(2).uppercase() }

    /** Exports manifest JSON strictly stripped of any user secrets. */
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("category", category.name)
        .put("tier", tier.name)
        .put("desc", description)
        .put("version", version)
        .put("authType", authType.name)
        .put("baseUrl", baseUrl)
        .put("authHeader", authHeaderName)
        .put("authPrefix", authPrefix)
        .put("apiKeyQuery", apiKeyQueryParam)
        .put("healthPath", healthCheckPath)
        .put("scopes", JSONArray(scopes.map { it.name }))
        .put("actions", JSONArray(actions.map { it.toJson() }))
        .put("oauth", oauthConfig?.toJson())
        .put("multiAccount", supportsMultiAccount)
        .put("localNet", allowLocalNetwork)
        .put("setupNotes", setupNotes)
        .put("limitation", limitationNote)
        .put("popular", popular)
        .put("recommended", recommended)
        .put("recent", recentlyAdded)
        .put("custom", isCustom)
        .put("color", badgeColorHex)

    companion object {
        fun fromJson(o: JSONObject): ConnectorManifest {
            val scopesArr = o.optJSONArray("scopes") ?: JSONArray()
            val scopes = (0 until scopesArr.length()).mapNotNull { i ->
                scopesArr.optString(i).takeIf(String::isNotBlank)?.let(ConnectorScope::fromName)
            }.ifEmpty { listOf(ConnectorScope.READ_ONLY) }
            val actionsArr = o.optJSONArray("actions") ?: JSONArray()
            val actions = (0 until actionsArr.length()).mapNotNull { i ->
                actionsArr.optJSONObject(i)?.let(ConnectorAction::fromJson)
            }
            return ConnectorManifest(
                id = o.optString("id", "custom_${UUID.randomUUID()}"),
                name = o.optString("name", "Custom Connector"),
                category = ConnectorCategory.fromName(o.optString("category", "CUSTOM_DEVELOPER")),
                tier = ConnectorTier.fromName(o.optString("tier", "LIVE")),
                description = o.optString("desc"),
                version = o.optString("version", "1.0.0"),
                authType = AuthType.fromName(o.optString("authType", "BEARER_TOKEN")),
                baseUrl = o.optString("baseUrl"),
                authHeaderName = o.optString("authHeader", "Authorization"),
                authPrefix = o.optString("authPrefix", "Bearer "),
                apiKeyQueryParam = o.optString("apiKeyQuery"),
                healthCheckPath = o.optString("healthPath"),
                scopes = scopes,
                actions = actions,
                oauthConfig = o.optJSONObject("oauth")?.let(OAuthConfig::fromJson),
                supportsMultiAccount = o.optBoolean("multiAccount", true),
                allowLocalNetwork = o.optBoolean("localNet", false),
                setupNotes = o.optString("setupNotes"),
                limitationNote = o.optString("limitation"),
                popular = o.optBoolean("popular", false),
                recommended = o.optBoolean("recommended", false),
                recentlyAdded = o.optBoolean("recent", false),
                isCustom = o.optBoolean("custom", true),
                badgeColorHex = o.optString("color", "#E4E4E7"),
            )
        }
    }
}

data class ConnectorAccount(
    val id: String = UUID.randomUUID().toString(),
    val connectorId: String,
    val label: String,
    val isActive: Boolean = true,
    val enabled: Boolean = true,
    val primarySecret: String = "",
    val secondarySecret: String = "",
    val refreshToken: String = "",
    val oauthClientId: String = "",
    val tokenExpiresAtMs: Long = 0L,
    val baseUrlOverride: String = "",
    val customHeaders: Map<String, String> = emptyMap(),
    val grantedScopes: Set<ConnectorScope> = setOf(ConnectorScope.READ_ONLY),
    val lastSyncAtMs: Long = 0L,
    val lastStatus: String = "Connected",
    val lastError: String = "",
)

data class RateLimitInfo(
    val remaining: Int? = null,
    val limit: Int? = null,
    val resetEpochSec: Long? = null,
)

data class ConnectorLogEntry(
    val timestampMs: Long,
    val connectorId: String,
    val accountLabel: String,
    val actionId: String,
    val httpCode: Int,
    val success: Boolean,
    val message: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("ts", timestampMs)
        .put("cid", connectorId)
        .put("acct", accountLabel)
        .put("act", actionId)
        .put("code", httpCode)
        .put("ok", success)
        .put("msg", message)

    companion object {
        fun fromJson(o: JSONObject) = ConnectorLogEntry(
            timestampMs = o.optLong("ts"),
            connectorId = o.optString("cid"),
            accountLabel = o.optString("acct"),
            actionId = o.optString("act"),
            httpCode = o.optInt("code", 0),
            success = o.optBoolean("ok", false),
            message = o.optString("msg"),
        )
    }
}

data class ConnectorExecutionResult(
    val success: Boolean,
    val httpCode: Int = 0,
    val summary: String,
    val rawBody: String = "",
    val extractedData: String = "",
    val rateLimit: RateLimitInfo? = null,
    val error: String? = null,
)

internal fun jsonToMap(obj: JSONObject?): Map<String, String> {
    if (obj == null) return emptyMap()
    val out = linkedMapOf<String, String>()
    val keys = obj.keys()
    while (keys.hasNext()) {
        val k = keys.next()
        out[k] = obj.optString(k)
    }
    return out
}
