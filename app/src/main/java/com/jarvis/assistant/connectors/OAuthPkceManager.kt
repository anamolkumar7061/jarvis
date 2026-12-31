package com.jarvis.assistant.connectors

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/**
 * OAuth 2.0 Authorization Code + PKCE (RFC 7636) flow using user-supplied Client IDs.
 * Never embeds proprietary third-party client secrets inside the APK.
 */
object OAuthPkceManager {

    data class PendingAuthSession(
        val state: String,
        val connectorId: String,
        val accountLabel: String,
        val clientId: String,
        val codeVerifier: String,
        val redirectUri: String,
        val tokenUrl: String,
        val createdAtMs: Long,
    )

    private const val PREFS = "jarvis_oauth_pending"
    private val rng = SecureRandom()

    fun generateCodeVerifier(): String {
        val bytes = ByteArray(48)
        rng.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    fun generateCodeChallengeS256(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    fun generateState(): String {
        val bytes = ByteArray(24)
        rng.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    fun buildAuthorizationIntent(
        context: Context,
        manifest: ConnectorManifest,
        clientId: String,
        accountLabel: String,
    ): Result<Intent> = runCatching {
        val oauth = manifest.oauthConfig ?: error("${manifest.name} does not define OAuth 2.0 PKCE endpoints.")
        require(clientId.isNotBlank()) { "Enter your OAuth Client ID first." }
        val authCheck = ConnectorSecurity.validateUrl(oauth.authorizationUrl, allowLocalNetwork = false, resolveDns = false)
        require(authCheck.allowed) { authCheck.reason }
        val tokenCheck = ConnectorSecurity.validateUrl(oauth.tokenUrl, allowLocalNetwork = false, resolveDns = false)
        require(tokenCheck.allowed) { tokenCheck.reason }

        val verifier = generateCodeVerifier()
        val challenge = generateCodeChallengeS256(verifier)
        val state = generateState()

        savePending(
            context,
            PendingAuthSession(
                state = state,
                connectorId = manifest.id,
                accountLabel = accountLabel.trim().ifBlank { "Default" },
                clientId = clientId.trim(),
                codeVerifier = verifier,
                redirectUri = oauth.redirectUri,
                tokenUrl = oauth.tokenUrl,
                createdAtMs = System.currentTimeMillis(),
            ),
        )

        val uri = Uri.parse(oauth.authorizationUrl).buildUpon()
            .appendQueryParameter("client_id", clientId.trim())
            .appendQueryParameter("redirect_uri", oauth.redirectUri)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .apply {
                if (oauth.scopes.isNotEmpty()) {
                    appendQueryParameter("scope", oauth.scopes.joinToString(" "))
                }
                if (oauth.authorizationUrl.contains("accounts.google.com")) {
                    appendQueryParameter("access_type", "offline")
                    appendQueryParameter("prompt", "consent")
                }
            }
            .build()

        Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun handleRedirectUri(
        context: Context,
        redirectUri: Uri,
        client: OkHttpClient = defaultClient(),
    ): Result<ConnectorAccount> = runCatching {
        val error = redirectUri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            val desc = redirectUri.getQueryParameter("error_description") ?: error
            error("Authorization denied: $desc")
        }
        val state = redirectUri.getQueryParameter("state").orEmpty()
        val code = redirectUri.getQueryParameter("code").orEmpty()
        require(state.isNotBlank() && code.isNotBlank()) { "Redirect missing OAuth state or code." }
        val pending = consumePending(context, state) ?: error("OAuth session expired or state mismatch.")
        exchangeCode(context, pending, code, client).getOrThrow()
    }

    fun exchangeCode(
        context: Context,
        pending: PendingAuthSession,
        code: String,
        client: OkHttpClient = defaultClient(),
        allowLocalNetwork: Boolean = false,
    ): Result<ConnectorAccount> = runCatching {
        val check = ConnectorSecurity.validateUrl(pending.tokenUrl, allowLocalNetwork = allowLocalNetwork)
        require(check.allowed) { check.reason }

        val form = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("client_id", pending.clientId)
            .add("code", code.trim())
            .add("redirect_uri", pending.redirectUri)
            .add("code_verifier", pending.codeVerifier)
            .build()

        val req = Request.Builder()
            .url(pending.tokenUrl)
            .header("Accept", "application/json")
            .post(form)
            .build()

        val bodyStr = client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("Token exchange failed (HTTP ${resp.code}): ${ConnectorSecurity.redact(raw)}")
            }
            raw
        }

        val json = JSONObject(bodyStr)
        val accessToken = json.optString("access_token")
        require(accessToken.isNotBlank()) { "OAuth server did not return an access_token." }
        val refreshToken = json.optString("refresh_token")
        val expiresInSec = json.optLong("expires_in", 3600L)
        val expiresAt = System.currentTimeMillis() + (expiresInSec * 1000L)

        val store = ConnectorAccountStore(context)
        val catalog = ConnectorCatalog(context)
        val manifest = catalog.findById(pending.connectorId)
        val granted = manifest?.scopes?.toSet() ?: setOf(ConnectorScope.READ_ONLY)

        val account = ConnectorAccount(
            connectorId = pending.connectorId,
            label = pending.accountLabel,
            isActive = true,
            enabled = true,
            primarySecret = accessToken,
            refreshToken = refreshToken,
            oauthClientId = pending.clientId,
            tokenExpiresAtMs = expiresAt,
            grantedScopes = granted,
            lastSyncAtMs = System.currentTimeMillis(),
            lastStatus = "OAuth PKCE Connected",
        )
        store.saveAccount(account, makeActive = true)
    }

    fun refreshAccessToken(
        context: Context,
        manifest: ConnectorManifest,
        account: ConnectorAccount,
        client: OkHttpClient = defaultClient(),
        allowLocalNetwork: Boolean = false,
    ): Result<ConnectorAccount> = runCatching {
        val oauth = manifest.oauthConfig ?: error("No OAuth config for ${manifest.name}.")
        require(account.refreshToken.isNotBlank() && account.oauthClientId.isNotBlank()) {
            "Missing refresh token or Client ID."
        }
        val check = ConnectorSecurity.validateUrl(oauth.tokenUrl, allowLocalNetwork = allowLocalNetwork)
        require(check.allowed) { check.reason }

        val form = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("client_id", account.oauthClientId)
            .add("refresh_token", account.refreshToken)
            .build()

        val req = Request.Builder()
            .url(oauth.tokenUrl)
            .header("Accept", "application/json")
            .post(form)
            .build()

        val raw = client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Token refresh failed (HTTP ${resp.code})")
            body
        }

        val json = JSONObject(raw)
        val newAccess = json.optString("access_token")
        require(newAccess.isNotBlank()) { "Refresh response missing access_token." }
        val newRefresh = json.optString("refresh_token").ifBlank { account.refreshToken }
        val expiresIn = json.optLong("expires_in", 3600L)
        val updated = account.copy(
            primarySecret = newAccess,
            refreshToken = newRefresh,
            tokenExpiresAtMs = System.currentTimeMillis() + expiresIn * 1000L,
            lastSyncAtMs = System.currentTimeMillis(),
            lastStatus = "Token refreshed",
            lastError = "",
        )
        ConnectorAccountStore(context).saveAccount(updated, makeActive = account.isActive)
    }

    private fun savePending(context: Context, session: PendingAuthSession) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val obj = JSONObject()
            .put("state", session.state)
            .put("cid", session.connectorId)
            .put("label", session.accountLabel)
            .put("clientId", session.clientId)
            .put("verifier", session.codeVerifier)
            .put("redirect", session.redirectUri)
            .put("tokenUrl", session.tokenUrl)
            .put("ts", session.createdAtMs)
        prefs.edit().putString(session.state, obj.toString()).apply()
    }

    private fun consumePending(context: Context, state: String): PendingAuthSession? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(state, null) ?: return null
        prefs.edit().remove(state).apply()
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val ts = o.optLong("ts", 0L)
        if (System.currentTimeMillis() - ts > 15 * 60_000L) return null
        return PendingAuthSession(
            state = o.optString("state"),
            connectorId = o.optString("cid"),
            accountLabel = o.optString("label"),
            clientId = o.optString("clientId"),
            codeVerifier = o.optString("verifier"),
            redirectUri = o.optString("redirect"),
            tokenUrl = o.optString("tokenUrl"),
            createdAtMs = ts,
        )
    }

    private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()
}
