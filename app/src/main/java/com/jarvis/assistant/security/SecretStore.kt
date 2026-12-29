package com.jarvis.assistant.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps API keys out of plain SharedPreferences.
 *
 * A device-only AES-256-GCM key lives in the Android Keystore; only the random IV + ciphertext is
 * written to a separate preferences file. On devices where the Keystore cannot be opened (notably
 * unit-test environments) [available] is false and the app keeps working with plain storage while
 * the Security Center shows that honestly.
 */
object SecretStore {
    private const val PREFS = "jarvis_secrets"
    private const val ALIAS = "jarvis_api_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val IV_BYTES = 12
    private const val MIGRATED = "secrets_migrated_v1"
    private const val PLAIN_PREFIX = "plain:"

    @Volatile private var cachedKey: SecretKey? = null

    /** Stable, non-secret identifier for a credential belonging to [provider] at [origin]. */
    fun ref(provider: String, origin: String?): String =
        "model:$provider:${origin ?: "default"}"

    fun available(context: Context): Boolean = key(context) != null

    private fun key(context: Context): SecretKey? {
        cachedKey?.let { return it }
        return runCatching {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val existing = ks.getKey(ALIAS, null) as? SecretKey
            val result = existing ?: run {
                val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                val spec = KeyGenParameterSpec.Builder(
                    ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                gen.init(spec)
                gen.generateKey()
            }
            cachedKey = result
            result
        }.getOrNull()
    }

    /**
     * Writes an encrypted secret. When the Android Keystore is unavailable, the key is kept in this
     * separate app-private preferences file unencrypted (clearly reported in the Security Center)
     * instead of being silently lost.
     */
    fun put(context: Context, ref: String, plain: String): Boolean {
        if (plain.isEmpty()) { remove(context, ref); return true }
        val k = key(context)
        if (k == null) {
            prefs(context).edit().putString(ref, PLAIN_PREFIX + plain).apply()
            return true
        }
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, k) }
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val envelope = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, envelope, 0, iv.size)
        System.arraycopy(encrypted, 0, envelope, iv.size, encrypted.size)
        prefs(context).edit().putString(ref, Base64.encodeToString(envelope, Base64.NO_WRAP)).apply()
        return true
    }

    fun get(context: Context, ref: String): String {
        val encoded = prefs(context).getString(ref, null) ?: return ""
        if (encoded.startsWith(PLAIN_PREFIX)) return encoded.removePrefix(PLAIN_PREFIX)
        val k = key(context) ?: return ""
        val envelope = runCatching { Base64.decode(encoded, Base64.NO_WRAP) }.getOrNull() ?: return ""
        if (envelope.size <= IV_BYTES) return ""
        return runCatching {
            val iv = envelope.copyOfRange(0, IV_BYTES)
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(GCM_TAG_BITS, iv))
            }
            String(cipher.doFinal(envelope, IV_BYTES, envelope.size - IV_BYTES), Charsets.UTF_8)
        }.getOrDefault("")
    }

    fun remove(context: Context, ref: String) {
        if (prefs(context).contains(ref)) prefs(context).edit().remove(ref).apply()
    }

    /** Number of credentials protected by the Android Keystore (excludes unencrypted fallbacks). */
    fun encryptedCount(context: Context): Int =
        prefs(context).all.values.count { it is String && !it.startsWith(PLAIN_PREFIX) }

    fun allRefs(context: Context): Set<String> = prefs(context).all.keys

    /** Clears every encrypted credential, e.g. from the Security Center's "clear credentials" control. */
    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }

    /**
     * Moves legacy plaintext API keys out of the main preferences into Keystore-encrypted storage,
     * once, without discarding any key if encryption is unavailable.
     */
    fun migrate(context: Context) {
        val settings = context.applicationContext.getSharedPreferences("jarvis", Context.MODE_PRIVATE)
        if (settings.getBoolean(MIGRATED, false)) return
        if (key(context) == null) return // try again next launch on a Keystore-capable device
        runCatching {
            val raw = settings.getString("profiles", "[]") ?: "[]"
            val arr = JSONArray(raw)
            var changed = false
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val plain = o.optString("key")
                if (plain.isBlank()) continue
                val provider = o.optString("provider", "custom")
                val origin = originOf(o.optString("base"))
                val r = ref(provider, origin)
                if (put(context, r, plain)) {
                    o.put("key", "").put("keyRef", r).put("keyProvider", provider).put("keyOrigin", origin)
                    changed = true
                }
            }
            if (changed) settings.edit().putString("profiles", arr.toString()).apply()

            // Per-provider legacy keys from versions before model profiles existed.
            val providers = context.applicationContext.getSharedPreferences("jarvis", Context.MODE_PRIVATE)
            (providers.all.keys.filter { it.startsWith("p.") && it.endsWith(".key") }).forEach { k ->
                val plain = providers.getString(k, "") ?: ""
                if (plain.isBlank()) return@forEach
                val id = k.removePrefix("p.").removeSuffix(".key")
                val origin = originOf(providers.getString("p.$id.base", "") ?: "")
                val r = ref(id, origin)
                if (put(context, r, plain)) providers.edit().remove(k).apply()
            }

            // Cloud TTS keys (tts_<id>_key) and the local loopback token.
            (providers.all.keys.filter { it.startsWith("tts_") && it.endsWith("_key") }).forEach { k ->
                val plain = providers.getString(k, "") ?: ""
                if (plain.isBlank()) return@forEach
                if (put(context, k.removeSuffix("_key"), plain)) providers.edit().remove(k).apply()
            }
            val runtimeKey = providers.getString("runtime_key", "") ?: ""
            if (runtimeKey.isNotBlank() && put(context, "runtime_key", runtimeKey)) {
                providers.edit().remove("runtime_key").apply()
            }
            settings.edit().putBoolean(MIGRATED, true).apply()
        }
    }

    /** Resolves the key for a stored model JSON object, preferring encrypted storage. */
    fun resolve(context: Context, o: JSONObject): String {
        val ref = o.optString("keyRef")
        if (ref.isNotEmpty()) {
            val decrypted = get(context, ref)
            if (decrypted.isNotEmpty()) return decrypted
        }
        return o.optString("key")
    }

    /** Plaintext key count still left in the main preferences, for honest Security Center status. */
    fun legacyPlaintextCount(context: Context): Int {
        val prefs = context.applicationContext.getSharedPreferences("jarvis", Context.MODE_PRIVATE)
        var count = prefs.all.keys.count { it.startsWith("p.") && it.endsWith(".key") && !prefs.getString(it, "").isNullOrBlank() }
        count += prefs.all.keys.count { it.startsWith("tts_") && it.endsWith("_key") && !prefs.getString(it, "").isNullOrBlank() }
        if (!prefs.getString("runtime_key", "").isNullOrBlank()) count++
        runCatching {
            val arr = JSONArray(prefs.getString("profiles", "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                if (!arr.optJSONObject(i)?.optString("key").isNullOrBlank()) count++
            }
        }
        return count
    }

    private fun originOf(url: String): String? =
        runCatching { val u = url.toHttpUrlOrNull() ?: return null; "${u.scheme}://${u.host}:${u.port}" }.getOrNull()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
