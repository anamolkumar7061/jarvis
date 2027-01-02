package com.jarvis.assistant.connectors

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.jarvis.assistant.ModelProfile
import com.jarvis.assistant.Settings
import com.jarvis.assistant.ai.ProviderCatalog
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Real OpenRouter OAuth 2.0 PKCE browser sign-in (zero hardcoded Client ID or secret).
 * Opens https://openrouter.ai/auth with S256 code_challenge, then exchanges the returned
 * authorization code + code_verifier for an encrypted user-owned OpenRouter API key.
 */
object OpenRouterAuthManager {

    private const val PREFS = "jarvis_openrouter_pkce"
    private const val KEY_VERIFIER = "code_verifier"
    private const val KEY_CREATED_AT = "created_at"
    private const val AUTH_URL = "https://openrouter.ai/auth"
    private const val EXCHANGE_URL = "https://openrouter.ai/api/v1/auth/keys"
    const val CALLBACK_URI = "com.jarvis.assistant://oauth2redirect?provider=openrouter"

    fun hasPendingSession(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ts = prefs.getLong(KEY_CREATED_AT, 0L)
        val verifier = prefs.getString(KEY_VERIFIER, null)
        return !verifier.isNullOrBlank() && (System.currentTimeMillis() - ts) < 15 * 60_000L
    }

    fun buildSignInIntent(context: Context): Intent {
        val verifier = OAuthPkceManager.generateCodeVerifier()
        val challenge = OAuthPkceManager.generateCodeChallengeS256(verifier)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_VERIFIER, verifier)
            .putLong(KEY_CREATED_AT, System.currentTimeMillis())
            .apply()

        val uri = Uri.parse(AUTH_URL).buildUpon()
            .appendQueryParameter("callback_url", CALLBACK_URI)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .build()

        return Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Accepts either a full redirect URI string or a raw authorization code pasted by the user. */
    fun extractCode(rawInput: String): String {
        val clean = rawInput.trim()
        if (clean.contains("code=")) {
            val parsed = runCatching { Uri.parse(clean).getQueryParameter("code") }.getOrNull()
            if (!parsed.isNullOrBlank()) return parsed.trim()
        }
        return clean
    }

    fun handleCallbackOrCode(
        context: Context,
        rawCodeOrUri: String,
        preferredModel: String = "openai/gpt-4o-mini",
    ): Result<ModelProfile> = runCatching {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val verifier = prefs.getString(KEY_VERIFIER, null).orEmpty()
        val ts = prefs.getLong(KEY_CREATED_AT, 0L)
        require(verifier.isNotBlank() && System.currentTimeMillis() - ts < 15 * 60_000L) {
            "Sign-in session expired. Tap Sign In again to start a fresh PKCE session."
        }
        val code = extractCode(rawCodeOrUri)
        require(code.isNotBlank()) { "Authorization code is empty." }

        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()

        val payload = JSONObject()
            .put("code", code)
            .put("code_verifier", verifier)
            .put("code_challenge_method", "S256")
            .toString()

        val req = Request.Builder()
            .url(EXCHANGE_URL)
            .header("Accept", "application/json")
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        val body = client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("OpenRouter sign-in exchange failed (HTTP ${resp.code}): ${ConnectorSecurity.redact(raw).take(180)}")
            }
            raw
        }

        val apiKey = JSONObject(body).optString("key").trim()
        require(apiKey.isNotBlank()) { "OpenRouter did not return an API key." }

        // Clear one-time PKCE verifier immediately
        prefs.edit().remove(KEY_VERIFIER).remove(KEY_CREATED_AT).apply()

        val meta = ProviderCatalog.metaFor("openrouter")
        val settings = Settings(context)
        val existing = settings.profiles().firstOrNull {
            it.providerId == "openrouter" && it.name.contains("Sign-In", ignoreCase = true)
        }
        val profile = ModelProfile(
            id = existing?.id ?: UUID.randomUUID().toString(),
            name = "OpenRouter (Sign-In)",
            providerId = "openrouter",
            baseUrl = meta.preset.defaultBaseUrl,
            apiKey = apiKey,
            model = preferredModel.ifBlank { meta.preset.defaultModel },
        )
        settings.saveProfile(profile)
        settings.primaryId = profile.id
        profile
    }
}
