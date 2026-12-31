package com.jarvis.assistant.runtime

import android.content.Context
import android.os.SystemClock
import com.jarvis.assistant.security.CredentialCipher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages installation, SHA-256 verification, safe extraction, updates, rollback, uninstall,
 * resumable downloads, root permission probing, and local token persistence for the
 * Jarvis Agent Runtime (both Embedded Non-Root and official OpenCode Linux ARM64 bridge).
 */
class AgentRuntimeManager(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val cancelFlag = AtomicBoolean(false)
    private val pauseFlag = AtomicBoolean(false)
    private val logs = CopyOnWriteArrayList<String>()

    init {
        val saved = prefs.getString(KEY_LOGS, "").orEmpty()
        if (saved.isNotBlank()) logs.addAll(saved.lines().filter { it.isNotBlank() }.takeLast(MAX_LOGS))
    }

    val runtimeRoot: File
        get() = File(app.filesDir, "agent_runtime").apply { mkdirs() }

    val downloadsDir: File
        get() = File(runtimeRoot, "downloads").apply { mkdirs() }

    val versionsDir: File
        get() = File(runtimeRoot, "versions").apply { mkdirs() }

    var activeMode: ExecutionMode
        get() = ExecutionMode.fromId(prefs.getString(KEY_MODE, null))
        set(value) {
            prefs.edit().putString(KEY_MODE, value.id).apply()
            log("Execution mode set to ${value.title}")
        }

    var installedVersion: String?
        get() = prefs.getString(KEY_INSTALLED_VERSION, null)
        private set(value) = prefs.edit().putString(KEY_INSTALLED_VERSION, value).apply()

    var previousVersion: String?
        get() = prefs.getString(KEY_PREV_VERSION, null)
        private set(value) = prefs.edit().putString(KEY_PREV_VERSION, value).apply()

    var installedBinaryPath: String?
        get() = prefs.getString(KEY_BINARY_PATH, null)
        private set(value) = prefs.edit().putString(KEY_BINARY_PATH, value).apply()

    var sha256Verified: Boolean
        get() = prefs.getBoolean(KEY_VERIFIED, false)
        private set(value) = prefs.edit().putBoolean(KEY_VERIFIED, value).apply()

    var rootAccessGranted: Boolean
        get() = prefs.getBoolean(KEY_ROOT_GRANTED, false)
        private set(value) = prefs.edit().putBoolean(KEY_ROOT_GRANTED, value).apply()

    var lastError: String?
        get() = prefs.getString(KEY_LAST_ERROR, null)
        private set(value) = prefs.edit().putString(KEY_LAST_ERROR, value).apply()

    var lastCheckedMs: Long
        get() = prefs.getLong(KEY_LAST_CHECKED, 0L)
        private set(value) = prefs.edit().putLong(KEY_LAST_CHECKED, value).apply()

    var autoStartEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_START, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_START, value).apply()

    /** Returns the persistent app-managed localhost Bearer token (encrypted via Android Keystore). */
    fun getOrCreateServerToken(): String {
        val stored = prefs.getString(KEY_SERVER_TOKEN, "").orEmpty()
        if (stored.isNotEmpty()) {
            val dec = CredentialCipher.decrypt(stored)
            if (dec.length >= 32) return dec
        }
        val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
        prefs.edit().putString(KEY_SERVER_TOKEN, CredentialCipher.encrypt(raw)).apply()
        return raw
    }

    fun rotateServerToken(): String {
        prefs.edit().remove(KEY_SERVER_TOKEN).apply()
        log("Rotated localhost server access token.")
        return getOrCreateServerToken()
    }

    fun snapshot(server: LocalAgentServer? = null): RuntimeSnapshot = RuntimeSnapshot(
        activeMode = activeMode,
        installedVersion = installedVersion,
        previousVersion = previousVersion,
        embeddedVersion = EMBEDDED_RUNTIME_VERSION,
        opencodeInstalledPath = installedBinaryPath,
        sha256Verified = sha256Verified,
        serverHost = LocalAgentServer.HOST,
        serverPort = server?.port ?: prefs.getInt(KEY_SERVER_PORT, LocalAgentServer.DEFAULT_PORT),
        serverRunning = server?.isRunning == true,
        serverHealthy = server?.isHealthy() == true,
        rootAccessGranted = rootAccessGranted,
        lastCheckedMs = lastCheckedMs,
        lastError = lastError,
        logs = logs.toList(),
    )

    fun saveServerPort(port: Int) {
        prefs.edit().putInt(KEY_SERVER_PORT, port).apply()
    }

    fun pauseDownload() {
        pauseFlag.set(true)
        log("Download pause requested.")
    }

    fun cancelDownload() {
        cancelFlag.set(true)
        log("Download cancel requested.")
    }

    fun clearLogs() {
        logs.clear()
        prefs.edit().remove(KEY_LOGS).apply()
    }

    fun log(message: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val line = "[$stamp] $message"
        logs.add(line)
        while (logs.size > MAX_LOGS) logs.removeAt(0)
        prefs.edit().putString(KEY_LOGS, logs.joinToString("\n")).apply()
    }

    /** Queries the official OpenCode GitHub Releases API (no login or token required). */
    fun fetchLatestRelease(
        abi: String = DeviceCompatibility.inspect(app).primaryAbi,
        apiUrl: String = OPENCODE_RELEASES_API,
    ): RuntimeRelease {
        val assetName = DeviceCompatibility.openCodeAssetForAbi(abi)
            ?: throw IllegalStateException("Unsupported CPU architecture '$abi' for OpenCode prebuilt archives. Use the Embedded Agent Runtime instead.")
        val req = Request.Builder()
            .url(apiUrl)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "AnamolJarvisAI/0.6.0")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Release check failed (HTTP ${resp.code}). Verify internet connection or retry later.")
            }
            val body = resp.body?.string().orEmpty()
            val json = JSONObject(body)
            val tag = json.optString("tag_name").ifBlank { throw IllegalStateException("Missing release tag in upstream metadata.") }
            val pageUrl = json.optString("html_url")
            val notes = json.optString("body").take(500)
            val assets = json.optJSONArray("assets") ?: throw IllegalStateException("Upstream release lists no downloadable assets.")
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                if (a.optString("name").equals(assetName, ignoreCase = true)) {
                    val dlUrl = a.optString("browser_download_url")
                    if (!dlUrl.startsWith("https://")) {
                        throw IllegalStateException("Refusing non-HTTPS release asset URL.")
                    }
                    val size = a.optLong("size", 0L)
                    val digest = a.optString("digest").takeIf { it.isNotBlank() }?.let(::normalizeSha256)
                    lastCheckedMs = System.currentTimeMillis()
                    log("Found OpenCode $tag ($assetName, ${size / (1024 * 1024)} MB).")
                    return RuntimeRelease(
                        tagName = tag,
                        version = tag.removePrefix("v"),
                        assetName = assetName,
                        downloadUrl = dlUrl,
                        sizeBytes = size,
                        expectedSha256 = digest,
                        releasePageUrl = pageUrl,
                        notes = notes,
                    )
                }
            }
            throw IllegalStateException("Official release $tag does not publish asset '$assetName'.")
        }
    }

    /**
     * Downloads [release] with genuine HTTP `Range` resumption, live speed & ETA calculation,
     * pause/cancel support, SHA-256 verification, and safe `.tar.gz` extraction into app-private storage.
     */
    fun downloadAndInstall(
        release: RuntimeRelease,
        onProgress: (DownloadProgress) -> Unit = {},
    ): Result<File> {
        pauseFlag.set(false)
        cancelFlag.set(false)
        lastError = null

        val compat = DeviceCompatibility.inspect(app)
        val requiredMb = ((release.sizeBytes / (1024L * 1024L)) * 3L).coerceAtLeast(DeviceCompatibility.MIN_STORAGE_OPENCODE_MB)
        if (compat.freeStorageMb > 0L && compat.freeStorageMb < requiredMb) {
            val err = "Insufficient storage: need ~${requiredMb} MB free, have ${compat.freeStorageMb} MB."
            lastError = err
            log(err)
            onProgress(DownloadProgress(InstallStage.FAILED, message = err, error = err))
            return Result.failure(IllegalStateException(err))
        }

        val partFile = File(downloadsDir, "${release.assetName}.${release.version}.part")
        val dlResult = downloadWithResume(release.downloadUrl, partFile, release.sizeBytes, onProgress)
        if (dlResult.isFailure) {
            val msg = dlResult.exceptionOrNull()?.message ?: "Download interrupted."
            if (pauseFlag.get()) {
                onProgress(DownloadProgress(InstallStage.PAUSED, partFile.length(), release.sizeBytes, message = "Paused at ${partFile.length() / 1024} KB — tap Resume."))
            } else {
                lastError = msg
                log(msg)
                onProgress(DownloadProgress(InstallStage.FAILED, partFile.length(), release.sizeBytes, message = msg, error = msg))
            }
            return dlResult
        }

        onProgress(DownloadProgress(InstallStage.VERIFYING, partFile.length(), partFile.length(), message = "Verifying SHA-256 checksum…"))
        log("Verifying integrity of ${partFile.name}…")
        val actualSha = computeSha256(partFile)
        val expectedSha = release.expectedSha256?.let(::normalizeSha256)
        if (expectedSha != null && !actualSha.equals(expectedSha, ignoreCase = true)) {
            partFile.delete()
            sha256Verified = false
            val err = "Checksum mismatch! Expected $expectedSha, got $actualSha. Corrupt archive removed."
            lastError = err
            log(err)
            onProgress(DownloadProgress(InstallStage.FAILED, message = err, error = err))
            return Result.failure(SecurityException(err))
        }
        sha256Verified = expectedSha != null
        log(if (expectedSha != null) "SHA-256 verified: ${actualSha.take(16)}…" else "Upstream metadata lacked SHA-256; recorded local hash ${actualSha.take(16)}…")

        onProgress(DownloadProgress(InstallStage.EXTRACTING, partFile.length(), partFile.length(), message = "Extracting into private app storage…"))
        val targetDir = File(versionsDir, release.version)
        val extractResult = extractTarGzSafely(partFile, targetDir)
        if (extractResult.isFailure) {
            val err = "Extraction failed: ${extractResult.exceptionOrNull()?.message}"
            lastError = err
            log(err)
            onProgress(DownloadProgress(InstallStage.FAILED, message = err, error = err))
            return Result.failure(IllegalStateException(err))
        }

        partFile.delete()
        onProgress(DownloadProgress(InstallStage.CONFIGURING, message = "Configuring runtime metadata & launcher…"))
        if (installedVersion != null && installedVersion != release.version) {
            previousVersion = installedVersion
        }
        installedVersion = release.version
        val binary = findBinary(targetDir)
        binary?.setExecutable(true, true)
        installedBinaryPath = binary?.absolutePath ?: targetDir.absolutePath

        // Write safe launcher metadata (never exposes API keys).
        File(runtimeRoot, "launcher.conf").writeText(
            "version=${release.version}\nasset=${release.assetName}\nsha256=$actualSha\nverified=${sha256Verified}\n",
        )
        log("Installed OpenCode ${release.version} to ${targetDir.name}.")
        onProgress(DownloadProgress(InstallStage.READY, message = "OpenCode ${release.version} installed."))
        return Result.success(targetDir)
    }

    /** Performs real HTTP Range download into [destFile], preserving partial bytes across pause/interrupts. */
    fun downloadWithResume(
        url: String,
        destFile: File,
        expectedSize: Long,
        onProgress: (DownloadProgress) -> Unit = {},
    ): Result<File> = runCatching {
        require(url.startsWith("https://") || url.startsWith("http://127.0.0.1")) {
            "Only HTTPS release downloads are allowed."
        }
        val existing = if (destFile.exists()) destFile.length() else 0L
        val reqBuilder = Request.Builder().url(url).header("User-Agent", "AnamolJarvisAI/0.6.0")
        if (existing > 0L) {
            reqBuilder.header("Range", "bytes=$existing-")
            log("Resuming download from ${existing / 1024} KB…")
        }
        http.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 416) {
                throw IllegalStateException("Download failed (HTTP ${resp.code}).")
            }
            if (resp.code == 416) return@use // Already complete on disk.
            val append = resp.code == 206 && existing > 0L
            val contentLen = resp.body?.contentLength()?.takeIf { it > 0L } ?: 0L
            val total = when {
                append && contentLen > 0L -> existing + contentLen
                expectedSize > 0L -> expectedSize
                else -> contentLen
            }
            var downloaded = if (append) existing else 0L
            val startMs = SystemClock.elapsedRealtime()
            val startBytes = downloaded
            var lastEmit = 0L

            resp.body?.byteStream()?.use { input ->
                FileOutputStream(destFile, append).use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        if (cancelFlag.get()) {
                            out.flush()
                            destFile.delete()
                            throw IllegalStateException("Download cancelled.")
                        }
                        if (pauseFlag.get()) {
                            out.flush()
                            throw IllegalStateException("Download paused.")
                        }
                        val n = input.read(buf)
                        if (n == -1) break
                        out.write(buf, 0, n)
                        downloaded += n
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastEmit >= 120L || (total > 0L && downloaded >= total)) {
                            lastEmit = now
                            val elapsedSec = ((now - startMs) / 1000.0).coerceAtLeast(0.1)
                            val speed = ((downloaded - startBytes) / elapsedSec).toLong().coerceAtLeast(0L)
                            val eta = if (total > 0L && speed > 0L) (total - downloaded).coerceAtLeast(0L) / speed else null
                            onProgress(
                                DownloadProgress(
                                    stage = InstallStage.DOWNLOADING,
                                    bytesDownloaded = downloaded,
                                    totalBytes = total,
                                    bytesPerSecond = speed,
                                    etaSeconds = eta,
                                    message = "Downloading… ${downloaded / 1024} KB" + if (total > 0L) " / ${total / 1024} KB" else "",
                                ),
                            )
                        }
                    }
                }
            } ?: throw IllegalStateException("Empty download stream.")
        }
        destFile
    }

    /** Safely extracts a `.tar.gz` archive into [destDir], blocking path traversal and symlink escapes. */
    fun extractTarGzSafely(archive: File, destDir: File): Result<File> = runCatching {
        if (destDir.exists()) destDir.deleteRecursively()
        destDir.mkdirs()
        val destCanonical = destDir.canonicalFile
        val prefix = destCanonical.path + File.separator

        TarArchiveInputStream(GzipCompressorInputStream(BufferedInputStream(FileInputStream(archive)))).use { tar ->
            var entry = tar.nextEntry
            while (entry != null) {
                val entryName = entry.name
                if (entry.isSymbolicLink || entry.isLink) {
                    entry = tar.nextEntry
                    continue
                }
                val outFile = File(destCanonical, entryName).canonicalFile
                if (outFile.path != destCanonical.path && !outFile.path.startsWith(prefix)) {
                    throw SecurityException("Blocked unsafe archive entry path: $entryName")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { out -> tar.copyTo(out) }
                }
                entry = tar.nextEntry
            }
        }
        destDir
    }

    fun rollback(): Boolean {
        val prev = previousVersion ?: return false
        val prevDir = File(versionsDir, prev)
        if (!prevDir.exists()) return false
        val current = installedVersion
        installedVersion = prev
        previousVersion = current
        installedBinaryPath = findBinary(prevDir)?.absolutePath ?: prevDir.absolutePath
        log("Rolled back OpenCode runtime to $prev.")
        return true
    }

    fun repair(): Boolean {
        downloadsDir.listFiles()?.forEach { it.delete() }
        val ver = installedVersion
        val ok = if (ver != null) File(versionsDir, ver).exists() else true
        if (!ok) {
            installedVersion = null
            installedBinaryPath = null
            sha256Verified = false
            log("Repair cleared stale metadata for missing runtime version $ver.")
        } else {
            log("Repair cleared temporary partial downloads; runtime state verified.")
        }
        lastError = null
        return ok
    }

    fun uninstall(): Boolean {
        val deleted = runCatching {
            versionsDir.deleteRecursively()
            downloadsDir.deleteRecursively()
            File(runtimeRoot, "launcher.conf").delete()
            true
        }.getOrDefault(false)
        installedVersion = null
        previousVersion = null
        installedBinaryPath = null
        sha256Verified = false
        lastError = null
        log("Uninstalled downloaded OpenCode runtime files. Embedded Agent Runtime remains available.")
        return deleted
    }

    /**
     * Requests root permission ONLY when explicitly triggered by the user in Advanced Root Mode.
     * Never called automatically on launch.
     */
    fun probeRootExplicitly(): Boolean {
        val granted = runCatching {
            val proc = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader().readText()
            val exited = proc.waitFor(4, TimeUnit.SECONDS)
            if (!exited) proc.destroyForcibly()
            exited && proc.exitValue() == 0 && out.contains("uid=0")
        }.getOrDefault(false)
        rootAccessGranted = granted
        log(if (granted) "Explicit root check succeeded (uid=0)." else "Root access denied or unavailable; staying in non-root mode.")
        return granted
    }

    private fun findBinary(dir: File): File? =
        dir.walkTopDown().firstOrNull { it.isFile && (it.name == "opencode" || it.name.startsWith("opencode-")) }

    companion object {
        const val OPENCODE_RELEASES_API = "https://api.github.com/repos/anomalyco/opencode/releases/latest"
        const val EMBEDDED_RUNTIME_VERSION = "jarvis-embedded-1.0.0"

        private const val PREFS_NAME = "jarvis_runtime"
        private const val KEY_MODE = "mode"
        private const val KEY_INSTALLED_VERSION = "installed_ver"
        private const val KEY_PREV_VERSION = "prev_ver"
        private const val KEY_BINARY_PATH = "binary_path"
        private const val KEY_VERIFIED = "sha_verified"
        private const val KEY_ROOT_GRANTED = "root_granted"
        private const val KEY_LAST_ERROR = "last_error"
        private const val KEY_LAST_CHECKED = "last_checked"
        private const val KEY_SERVER_TOKEN = "server_token_enc"
        private const val KEY_SERVER_PORT = "server_port"
        private const val KEY_AUTO_START = "auto_start"
        private const val KEY_LOGS = "logs"
        private const val MAX_LOGS = 200

        fun normalizeSha256(raw: String): String =
            raw.trim().removePrefix("sha256:").removePrefix("SHA256:").lowercase(Locale.US)

        fun computeSha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    md.update(buf, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
