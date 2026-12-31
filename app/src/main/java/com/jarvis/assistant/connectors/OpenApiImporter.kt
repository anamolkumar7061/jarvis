package com.jarvis.assistant.connectors

import org.json.JSONObject
import java.util.UUID

/**
 * Parses OpenAPI 3.0+ / Swagger 2.0 JSON specifications into editable [ConnectorManifest]s.
 * Validates base URLs and bounds maximum payload/operation counts to protect device memory.
 */
object OpenApiImporter {

    private const val MAX_BYTES = 512_000
    private const val MAX_ACTIONS = 25

    fun parse(rawJson: String, allowLocalNetwork: Boolean = false): Result<ConnectorManifest> = runCatching {
        require(rawJson.isNotBlank()) { "OpenAPI JSON is empty." }
        require(rawJson.length <= MAX_BYTES) { "OpenAPI specification exceeds 512 KB limit." }
        val root = JSONObject(rawJson)

        val info = root.optJSONObject("info") ?: JSONObject()
        val title = info.optString("title", "Imported API").trim().take(60)
        val version = info.optString("version", "1.0.0").trim().take(20)
        val description = info.optString("description", "Imported from OpenAPI specification.").trim().take(200)

        var baseUrl = root.optJSONArray("servers")?.optJSONObject(0)?.optString("url")?.trim().orEmpty()
        if (baseUrl.isEmpty() && root.has("host")) {
            val schemes = root.optJSONArray("schemes")
            val scheme = schemes?.optString(0)?.takeIf { it == "https" || it == "http" } ?: "https"
            val host = root.optString("host").trim()
            val basePath = root.optString("basePath").trim()
            if (host.isNotEmpty()) baseUrl = "$scheme://$host$basePath"
        }
        require(baseUrl.isNotBlank()) { "OpenAPI spec must define a server URL." }
        val urlCheck = ConnectorSecurity.validateUrl(baseUrl, allowLocalNetwork = allowLocalNetwork, resolveDns = false)
        require(urlCheck.allowed) { urlCheck.reason }

        var authType = AuthType.NONE
        var authHeader = "Authorization"
        var authPrefix = "Bearer "
        var apiKeyQuery = ""

        val securitySchemes = root.optJSONObject("components")?.optJSONObject("securitySchemes")
            ?: root.optJSONObject("securityDefinitions")
        if (securitySchemes != null) {
            val keys = securitySchemes.keys()
            if (keys.hasNext()) {
                val schemeObj = securitySchemes.optJSONObject(keys.next())
                if (schemeObj != null) {
                    val type = schemeObj.optString("type").lowercase()
                    when (type) {
                        "http" -> {
                            val sch = schemeObj.optString("scheme").lowercase()
                            authType = if (sch == "basic") AuthType.BASIC_AUTH else AuthType.BEARER_TOKEN
                        }
                        "apikey" -> {
                            authType = AuthType.API_KEY
                            val location = schemeObj.optString("in").lowercase()
                            val paramName = schemeObj.optString("name", "X-API-Key")
                            if (location == "query") {
                                apiKeyQuery = paramName
                            } else {
                                authHeader = paramName
                                authPrefix = ""
                            }
                        }
                        "oauth2" -> authType = AuthType.OAUTH2_PKCE
                    }
                }
            }
        }

        val pathsObj = root.optJSONObject("paths") ?: error("OpenAPI spec contains no paths.")
        val actions = mutableListOf<ConnectorAction>()
        val pathKeys = pathsObj.keys()
        while (pathKeys.hasNext() && actions.size < MAX_ACTIONS) {
            val path = pathKeys.next()
            val itemObj = pathsObj.optJSONObject(path) ?: continue
            for (method in HttpMethod.entries) {
                if (actions.size >= MAX_ACTIONS) break
                val opObj = itemObj.optJSONObject(method.name.lowercase()) ?: continue
                val opId = opObj.optString("operationId")
                    .ifBlank { "${method.name.lowercase()}_${path.trim('/').replace(Regex("[^a-zA-Z0-9]+"), "_")}" }
                    .take(40)
                val summary = opObj.optString("summary")
                    .ifBlank { opObj.optString("description") }
                    .ifBlank { "${method.name} $path" }
                    .take(100)

                val params = mutableListOf<ConnectorParam>()
                val queryDefaults = linkedMapOf<String, String>()
                val paramsArr = opObj.optJSONArray("parameters")
                if (paramsArr != null) {
                    for (i in 0 until paramsArr.length()) {
                        val pObj = paramsArr.optJSONObject(i) ?: continue
                        val pName = pObj.optString("name").takeIf { it.isNotBlank() } ?: continue
                        val pIn = pObj.optString("in").lowercase()
                        val req = pObj.optBoolean("required", pIn == "path")
                        if (pIn == "query") {
                            queryDefaults[pName] = "{{$pName}}"
                        }
                        if (pIn == "path" || pIn == "query") {
                            params.add(ConnectorParam(name = pName, label = pName, required = req, description = pObj.optString("description").take(80)))
                        }
                    }
                }

                // Replace OpenAPI {param} path placeholders with {{param}} for Jarvis template execution.
                val templatePath = path.replace(Regex("\\{([a-zA-Z0-9_.-]+)\\}"), "{{$1}}")
                val scope = when (method) {
                    HttpMethod.GET -> ConnectorScope.READ_ONLY
                    HttpMethod.DELETE, HttpMethod.PUT, HttpMethod.PATCH, HttpMethod.POST -> ConnectorScope.WRITE
                }
                val hasBody = method != HttpMethod.GET && opObj.has("requestBody")
                if (hasBody && params.none { it.name == "payload" }) {
                    params.add(ConnectorParam("payload", "JSON Body", required = false))
                }
                actions.add(
                    ConnectorAction(
                        id = opId,
                        name = summary,
                        description = opObj.optString("description", summary).take(140),
                        method = method,
                        pathTemplate = templatePath,
                        queryParams = queryDefaults,
                        bodyType = if (hasBody) BodyType.JSON else BodyType.NONE,
                        bodyTemplate = if (hasBody) """{"payload":"{{payload}}"}""" else "",
                        scope = scope,
                        sensitive = scope.requiresConfirmationByDefault,
                        params = params,
                    ),
                )
            }
        }

        require(actions.isNotEmpty()) { "No HTTP operations found in OpenAPI paths." }
        val scopes = actions.map { it.scope }.distinct()
        ConnectorManifest(
            id = "openapi_${UUID.randomUUID().toString().take(8)}",
            name = title,
            category = ConnectorCategory.CUSTOM_DEVELOPER,
            tier = ConnectorTier.LIVE,
            description = description,
            version = version,
            authType = authType,
            baseUrl = baseUrl,
            authHeaderName = authHeader,
            authPrefix = authPrefix,
            apiKeyQueryParam = apiKeyQuery,
            scopes = scopes,
            actions = actions,
            allowLocalNetwork = allowLocalNetwork,
            isCustom = true,
            recentlyAdded = true,
        )
    }
}
