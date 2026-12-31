package com.jarvis.assistant.connectors

import android.content.Context
import com.jarvis.assistant.security.CredentialCipher
import com.jarvis.assistant.security.DiagnosticLog
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Multi-account encrypted credential vault, custom connector registry, favorites,
 * rate-limit telemetry, and redacted connector logs.
 */
class ConnectorAccountStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun allAccounts(): List<ConnectorAccount> {
        val raw = prefs.getString(KEY_ACCOUNTS, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let(::accountFromJson)
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun accountsFor(connectorId: String): List<ConnectorAccount> =
        allAccounts().filter { it.connectorId == connectorId }

    @Synchronized
    fun activeAccount(connectorId: String): ConnectorAccount? {
        val matches = accountsFor(connectorId).filter { it.enabled }
        return matches.firstOrNull { it.isActive } ?: matches.firstOrNull()
    }

    @Synchronized
    fun findAccountByLabel(connectorId: String, labelQuery: String): ConnectorAccount? {
        val q = labelQuery.trim().lowercase()
        val list = accountsFor(connectorId)
        return list.firstOrNull { it.label.equals(q, true) }
            ?: list.firstOrNull { it.label.lowercase().contains(q) }
    }

    @Synchronized
    fun connectedConnectorIds(): Set<String> =
        allAccounts().filter { it.enabled }.map { it.connectorId }.toSet()

    @Synchronized
    fun saveAccount(account: ConnectorAccount, makeActive: Boolean = true): ConnectorAccount {
        val existing = allAccounts().toMutableList()
        val clean = account.copy(
            label = account.label.trim().take(48).ifBlank { "Default" },
            isActive = makeActive || existing.none { it.connectorId == account.connectorId && it.id != account.id && it.isActive },
        )
        if (clean.isActive) {
            for (i in existing.indices) {
                if (existing[i].connectorId == clean.connectorId && existing[i].id != clean.id && existing[i].isActive) {
                    existing[i] = existing[i].copy(isActive = false)
                }
            }
        }
        val idx = existing.indexOfFirst { it.id == clean.id }
        if (idx >= 0) existing[idx] = clean else existing.add(clean)
        writeAccounts(existing)
        DiagnosticLog.record(app, "INFO", "Connector", "Saved account '${clean.label}' for ${clean.connectorId}")
        return clean
    }

    @Synchronized
    fun setActiveAccount(connectorId: String, accountId: String) {
        val next = allAccounts().map { acc ->
            if (acc.connectorId == connectorId) acc.copy(isActive = acc.id == accountId) else acc
        }
        writeAccounts(next)
    }

    @Synchronized
    fun renameAccount(accountId: String, newLabel: String) {
        val clean = newLabel.trim().take(48)
        if (clean.isEmpty()) return
        writeAccounts(allAccounts().map { if (it.id == accountId) it.copy(label = clean) else it })
    }

    @Synchronized
    fun setAccountEnabled(accountId: String, enabled: Boolean) {
        writeAccounts(allAccounts().map { if (it.id == accountId) it.copy(enabled = enabled) else it })
    }

    @Synchronized
    fun updateScopes(accountId: String, scopes: Set<ConnectorScope>) {
        val safeScopes = scopes + ConnectorScope.READ_ONLY
        writeAccounts(allAccounts().map { if (it.id == accountId) it.copy(grantedScopes = safeScopes) else it })
    }

    @Synchronized
    fun disconnectAccount(accountId: String) {
        val all = allAccounts()
        val removed = all.firstOrNull { it.id == accountId } ?: return
        val remaining = all.filterNot { it.id == accountId }.toMutableList()
        if (removed.isActive) {
            val idx = remaining.indexOfFirst { it.connectorId == removed.connectorId }
            if (idx >= 0) remaining[idx] = remaining[idx].copy(isActive = true)
        }
        writeAccounts(remaining)
        DiagnosticLog.record(app, "INFO", "Connector", "Disconnected '${removed.label}' from ${removed.connectorId}")
    }

    @Synchronized
    fun recordSync(accountId: String, status: String, error: String = "") {
        val now = System.currentTimeMillis()
        writeAccounts(allAccounts().map {
            if (it.id == accountId) {
                it.copy(
                    lastSyncAtMs = now,
                    lastStatus = status.take(64),
                    lastError = ConnectorSecurity.redact(error, listOf(it.primarySecret, it.secondarySecret, it.refreshToken)).take(180),
                )
            } else it
        })
    }

    @Synchronized
    fun favoriteIds(): Set<String> = prefs.getStringSet(KEY_FAVORITES, emptySet()) ?: emptySet()

    @Synchronized
    fun toggleFavorite(connectorId: String): Boolean {
        val next = favoriteIds().toMutableSet()
        val added = if (connectorId in next) { next.remove(connectorId); false } else { next.add(connectorId); true }
        prefs.edit().putStringSet(KEY_FAVORITES, next).apply()
        return added
    }

    @Synchronized
    fun customConnectors(): List<ConnectorManifest> {
        val raw = prefs.getString(KEY_CUSTOM, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(ConnectorManifest::fromJson) }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun saveCustomConnector(manifest: ConnectorManifest): ConnectorManifest {
        val clean = manifest.copy(
            id = manifest.id.trim().ifBlank { "custom_${UUID.randomUUID().toString().take(8)}" },
            name = manifest.name.trim().take(60).ifBlank { "Custom Connector" },
            isCustom = true,
        )
        val list = customConnectors().toMutableList()
        val idx = list.indexOfFirst { it.id == clean.id }
        if (idx >= 0) list[idx] = clean else list.add(0, clean)
        prefs.edit().putString(KEY_CUSTOM, JSONArray(list.map { it.toJson() }).toString()).apply()
        return clean
    }

    @Synchronized
    fun deleteCustomConnector(connectorId: String): Boolean {
        val list = customConnectors()
        if (list.none { it.id == connectorId }) return false
        prefs.edit().putString(KEY_CUSTOM, JSONArray(list.filterNot { it.id == connectorId }.map { it.toJson() }).toString()).apply()
        allAccounts().filter { it.connectorId == connectorId }.forEach { disconnectAccount(it.id) }
        return true
    }

    /** Exports secret-free SDK manifest JSON suitable for sharing/backup. */
    fun exportManifestJson(manifest: ConnectorManifest): String =
        manifest.toJson().toString(2)

    fun importManifestJson(rawJson: String): Result<ConnectorManifest> = runCatching {
        require(rawJson.length <= 128_000) { "Manifest JSON too large." }
        val obj = JSONObject(rawJson)
        val m = ConnectorManifest.fromJson(obj).copy(isCustom = true)
        if (m.baseUrl.isNotBlank()) {
            val check = ConnectorSecurity.validateUrl(m.baseUrl, allowLocalNetwork = m.allowLocalNetwork, resolveDns = false)
            require(check.allowed) { check.reason }
        }
        saveCustomConnector(m)
    }

    @Synchronized
    fun recordLog(entry: ConnectorLogEntry, secretsToScrub: List<String> = emptyList()) {
        val safe = entry.copy(message = ConnectorSecurity.redact(entry.message, secretsToScrub))
        val list = logs().toMutableList()
        list.add(0, safe)
        val capped = list.take(MAX_LOGS)
        prefs.edit().putString(KEY_LOGS, JSONArray(capped.map { it.toJson() }).toString()).apply()
    }

    @Synchronized
    fun logs(): List<ConnectorLogEntry> = runCatching {
        val arr = JSONArray(prefs.getString(KEY_LOGS, "[]") ?: "[]")
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(ConnectorLogEntry::fromJson) }
    }.getOrDefault(emptyList())

    @Synchronized
    fun clearLogs() {
        prefs.edit().remove(KEY_LOGS).apply()
    }

    @Synchronized
    fun saveRateLimit(connectorId: String, info: RateLimitInfo) {
        val raw = prefs.getString(KEY_RATELIMITS, "{}") ?: "{}"
        val root = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
        root.put(
            connectorId,
            JSONObject()
                .put("rem", info.remaining ?: -1)
                .put("lim", info.limit ?: -1)
                .put("rst", info.resetEpochSec ?: -1L),
        )
        prefs.edit().putString(KEY_RATELIMITS, root.toString()).apply()
    }

    @Synchronized
    fun rateLimitFor(connectorId: String): RateLimitInfo? {
        val raw = prefs.getString(KEY_RATELIMITS, "{}") ?: "{}"
        val o = runCatching { JSONObject(raw).optJSONObject(connectorId) }.getOrNull() ?: return null
        val rem = o.optInt("rem", -1).takeIf { it >= 0 }
        val lim = o.optInt("lim", -1).takeIf { it >= 0 }
        val rst = o.optLong("rst", -1L).takeIf { it >= 0 }
        return if (rem == null && lim == null && rst == null) null else RateLimitInfo(rem, lim, rst)
    }

    @Synchronized
    fun clearAllCredentials() {
        prefs.edit().remove(KEY_ACCOUNTS).remove(KEY_LOGS).remove(KEY_RATELIMITS).apply()
    }

    private fun writeAccounts(list: List<ConnectorAccount>) {
        val arr = JSONArray(list.map(::accountToJson))
        prefs.edit().putString(KEY_ACCOUNTS, arr.toString()).apply()
    }

    private fun accountToJson(a: ConnectorAccount): JSONObject = JSONObject()
        .put("id", a.id)
        .put("cid", a.connectorId)
        .put("label", a.label)
        .put("active", a.isActive)
        .put("enabled", a.enabled)
        .put("sec1", CredentialCipher.encrypt(a.primarySecret))
        .put("sec2", CredentialCipher.encrypt(a.secondarySecret))
        .put("refresh", CredentialCipher.encrypt(a.refreshToken))
        .put("clientId", a.oauthClientId)
        .put("exp", a.tokenExpiresAtMs)
        .put("base", a.baseUrlOverride)
        .put("headers", JSONObject(a.customHeaders))
        .put("scopes", JSONArray(a.grantedScopes.map { it.name }))
        .put("syncTs", a.lastSyncAtMs)
        .put("status", a.lastStatus)
        .put("err", a.lastError)

    private fun accountFromJson(o: JSONObject): ConnectorAccount {
        val scopesArr = o.optJSONArray("scopes") ?: JSONArray()
        val scopes = (0 until scopesArr.length()).mapNotNull { i ->
            scopesArr.optString(i).takeIf(String::isNotBlank)?.let(ConnectorScope::fromName)
        }.toSet().ifEmpty { setOf(ConnectorScope.READ_ONLY) }
        return ConnectorAccount(
            id = o.optString("id", UUID.randomUUID().toString()),
            connectorId = o.optString("cid"),
            label = o.optString("label", "Default"),
            isActive = o.optBoolean("active", true),
            enabled = o.optBoolean("enabled", true),
            primarySecret = CredentialCipher.decrypt(o.optString("sec1")),
            secondarySecret = CredentialCipher.decrypt(o.optString("sec2")),
            refreshToken = CredentialCipher.decrypt(o.optString("refresh")),
            oauthClientId = o.optString("clientId"),
            tokenExpiresAtMs = o.optLong("exp", 0L),
            baseUrlOverride = o.optString("base"),
            customHeaders = jsonToMap(o.optJSONObject("headers")),
            grantedScopes = scopes,
            lastSyncAtMs = o.optLong("syncTs", 0L),
            lastStatus = o.optString("status", "Connected"),
            lastError = o.optString("err"),
        )
    }

    companion object {
        private const val PREFS = "jarvis_connectors"
        private const val KEY_ACCOUNTS = "accounts_v1"
        private const val KEY_CUSTOM = "custom_manifests_v1"
        private const val KEY_FAVORITES = "favorites_v1"
        private const val KEY_LOGS = "connector_logs_v1"
        private const val KEY_RATELIMITS = "rate_limits_v1"
        private const val MAX_LOGS = 120
    }
}
