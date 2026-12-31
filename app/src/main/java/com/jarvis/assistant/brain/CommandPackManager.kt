package com.jarvis.assistant.brain

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class CommandPackInfo(
    val id: String,
    val version: String,
    val sha256: String,
    val sizeBytes: Long,
    val aliasCount: Int,
    val installedAtMs: Long,
)

/**
 * Manages downloadable, SHA-256-verified Offline Command Packs stored in app-private storage.
 * Supports install/update with HTTP Range resume, rollback to previous pack version, delete,
 * real storage reporting, and a built-in default English/Hindi/Hinglish alias seed pack.
 */
class CommandPackManager(
    context: Context,
    private val http: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val rootDir = File(app.filesDir, "command_packs").apply { mkdirs() }
    private val activeFile = File(rootDir, "active_pack.json")
    private val backupFile = File(rootDir, "previous_pack.json")

    var activeVersion: String?
        get() = prefs.getString(KEY_ACTIVE_VERSION, null)
        private set(value) = prefs.edit().putString(KEY_ACTIVE_VERSION, value).apply()

    var previousVersion: String?
        get() = prefs.getString(KEY_PREV_VERSION, null)
        private set(value) = prefs.edit().putString(KEY_PREV_VERSION, value).apply()

    var activeSha256: String?
        get() = prefs.getString(KEY_ACTIVE_SHA, null)
        private set(value) = prefs.edit().putString(KEY_ACTIVE_SHA, value).apply()

    fun isInstalled(): Boolean = activeFile.exists() && activeFile.length() > 0L

    fun canRollback(): Boolean = backupFile.exists() && backupFile.length() > 0L && !previousVersion.isNullOrBlank()

    fun storageBytes(): Long = rootDir.listFiles()?.sumOf { it.length() } ?: 0L

    fun readActivePackJson(): String? = runCatching {
        if (activeFile.exists()) activeFile.readText(Charsets.UTF_8) else null
    }.getOrNull()

    fun activeInfo(): CommandPackInfo? {
        val raw = readActivePackJson() ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            CommandPackInfo(
                id = obj.optString("id", "jarvis-core-pack"),
                version = obj.optString("version", activeVersion ?: "1.0.0"),
                sha256 = activeSha256.orEmpty(),
                sizeBytes = activeFile.length(),
                aliasCount = obj.optJSONObject("aliases")?.length() ?: 0,
                installedAtMs = prefs.getLong(KEY_INSTALLED_AT, 0L),
            )
        }.getOrNull()
    }

    /** Installs the bundled offline English/Hindi/Hinglish command pack with verified SHA-256. */
    fun installBuiltInCorePack(): Result<CommandPackInfo> = runCatching {
        val json = builtInCorePackJson()
        val bytes = json.toByteArray(Charsets.UTF_8)
        val sha = sha256(bytes)
        commitPack(json, sha)
    }

    /**
     * Downloads a remote command pack JSON over HTTPS (or localhost for testing) with HTTP Range
     * resume, validates SHA-256 when [expectedSha256] is supplied, validates JSON schema, and
     * backs up any existing active pack so [rollback] always restores a working version.
     */
    fun downloadAndInstall(
        url: String,
        expectedSha256: String? = null,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Result<CommandPackInfo> = runCatching {
        require(url.startsWith("https://") || url.startsWith("http://127.0.0.1")) {
            "Command pack downloads must use HTTPS."
        }
        val partFile = File(rootDir, "download.part")
        val existing = if (partFile.exists()) partFile.length() else 0L
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", "AnamolJarvisAI/0.6.0")
        if (existing > 0L) reqBuilder.header("Range", "bytes=$existing-")

        http.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 416) {
                throw IllegalStateException("Pack download failed (HTTP ${resp.code}).")
            }
            if (resp.code != 416) {
                val append = resp.code == 206 && existing > 0L
                val body = resp.body ?: throw IllegalStateException("Empty pack response.")
                val contentLen = body.contentLength().takeIf { it > 0L } ?: 0L
                val total = if (append && contentLen > 0L) existing + contentLen else contentLen
                var downloaded = if (append) existing else 0L
                body.byteStream().use { input ->
                    FileOutputStream(partFile, append).use { out ->
                        val buf = ByteArray(8192)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            downloaded += n
                            onProgress(downloaded, total)
                        }
                    }
                }
            }
        }

        val bytes = partFile.readBytes()
        val actualSha = sha256(bytes)
        val normalizedExpected = expectedSha256?.trim()?.removePrefix("sha256:")?.lowercase()
        if (!normalizedExpected.isNullOrEmpty() && !actualSha.equals(normalizedExpected, ignoreCase = true)) {
            partFile.delete()
            throw SecurityException("Checksum mismatch! Expected $normalizedExpected, got $actualSha.")
        }

        val text = bytes.toString(Charsets.UTF_8)
        val info = commitPack(text, actualSha)
        partFile.delete()
        info
    }

    /** Restores the previously installed pack version if present. */
    fun rollback(): Result<CommandPackInfo> = runCatching {
        check(canRollback()) { "No previous command pack version available for rollback." }
        val prevText = backupFile.readText(Charsets.UTF_8)
        val prevObj = JSONObject(prevText)
        val prevSha = sha256(prevText.toByteArray(Charsets.UTF_8))
        val prevVer = prevObj.optString("version", previousVersion ?: "0.0.0")
        activeFile.writeText(prevText, Charsets.UTF_8)
        backupFile.delete()
        activeVersion = prevVer
        previousVersion = null
        activeSha256 = prevSha
        prefs.edit().putLong(KEY_INSTALLED_AT, System.currentTimeMillis()).apply()
        CommandBrain.get(app).reloadPackAliases(prevText)
        activeInfo() ?: error("Rollback pack invalid.")
    }

    /** Deletes installed pack files and clears cached aliases. */
    fun deletePack() {
        activeFile.delete()
        backupFile.delete()
        File(rootDir, "download.part").delete()
        prefs.edit().remove(KEY_ACTIVE_VERSION).remove(KEY_PREV_VERSION).remove(KEY_ACTIVE_SHA).remove(KEY_INSTALLED_AT).apply()
        CommandBrain.get(app).reloadPackAliases("")
    }

    private fun commitPack(jsonText: String, sha: String): CommandPackInfo {
        val obj = JSONObject(jsonText)
        val aliases = obj.optJSONObject("aliases")
            ?: throw IllegalArgumentException("Invalid command pack: missing 'aliases' object.")
        val version = obj.optString("version").ifBlank { throw IllegalArgumentException("Missing pack version.") }
        val id = obj.optString("id", "jarvis-core-pack")

        if (activeFile.exists()) {
            activeFile.copyTo(backupFile, overwrite = true)
            previousVersion = activeVersion
        }
        val tmp = File(rootDir, "active_pack.tmp")
        tmp.writeText(jsonText, Charsets.UTF_8)
        if (!tmp.renameTo(activeFile)) {
            activeFile.writeText(jsonText, Charsets.UTF_8)
            tmp.delete()
        }
        val now = System.currentTimeMillis()
        activeVersion = version
        activeSha256 = sha
        prefs.edit().putLong(KEY_INSTALLED_AT, now).apply()
        CommandBrain.get(app).reloadPackAliases(jsonText)

        return CommandPackInfo(
            id = id,
            version = version,
            sha256 = sha,
            sizeBytes = activeFile.length(),
            aliasCount = aliases.length(),
            installedAtMs = now,
        )
    }

    companion object {
        private const val PREFS = "jarvis_command_pack"
        private const val KEY_ACTIVE_VERSION = "active_version"
        private const val KEY_PREV_VERSION = "prev_version"
        private const val KEY_ACTIVE_SHA = "active_sha256"
        private const val KEY_INSTALLED_AT = "installed_at"

        fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

        fun builtInCorePackJson(): String = JSONObject()
            .put("id", "jarvis-core-hi-en")
            .put("version", "0.6.0")
            .put("aliases", JSONObject()
                .put("chrome kholo", "open chrome")
                .put("youtube chalao", "open youtube")
                .put("telegram kholo", "open telegram")
                .put("settings kholo", "open settings")
                .put("whatsapp kholo", "open whatsapp")
                .put("instagram kholo", "open instagram")
                .put("niche scroll karo", "scroll down")
                .put("neeche jao", "scroll down")
                .put("upar jao", "scroll up")
                .put("piche chalo", "go back")
                .put("home par jao", "go home")
                .put("recent apps dikhao", "open recents")
                .put("torch jalao", "flashlight on")
                .put("torch band karo", "flashlight off")
                .put("awaaz badhao", "volume up")
                .put("awaaz kam karo", "volume down")
                .put("screen shot lo", "take screenshot")
                .put("wifi settings kholo", "open wifi settings")
                .put("bluetooth settings kholo", "open bluetooth settings")
                .put("battery kitni hai", "battery level")
                .put("samay kya hua", "what is the time")
            ).toString()
    }
}
