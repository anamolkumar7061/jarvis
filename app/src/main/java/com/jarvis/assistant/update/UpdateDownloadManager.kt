package com.jarvis.assistant.update

import android.content.Context
import android.os.StatFs
import com.jarvis.assistant.config.AppLinks
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Downloads official Jarvis APK updates with:
 * - HTTP Range pause/resume support when the server honors byte ranges
 * - Live progress %, bytes/sec speed, cancel, and retry
 * - Available storage check via [StatFs]
 * - Strict canonical path confinement inside the app-private updates directory
 * - Strict HTTPS host validation on the request and every redirect
 * - SHA-256 checksum verification whenever a published digest is available
 */
class UpdateDownloadManager(
    context: Context,
    private val client: OkHttpClient = defaultClient(),
    private val allowLoopbackForTests: Boolean = false,
) {
    private val appContext = context.applicationContext
    val updatesDir: File = File(appContext.filesDir, UPDATES_DIR_NAME).apply { mkdirs() }

    private val cancelFlag = AtomicBoolean(false)
    private val pauseFlag = AtomicBoolean(false)

    fun cancel() {
        cancelFlag.set(true)
        pauseFlag.set(false)
    }

    fun pause() {
        pauseFlag.set(true)
    }

    fun targetFileFor(assetName: String): File {
        val safeName = assetName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "jarvis-update.apk" }
        val file = File(updatesDir, safeName)
        val baseCanonical = updatesDir.canonicalPath + File.separator
        require(file.canonicalPath.startsWith(baseCanonical)) { "Invalid update destination path." }
        return file
    }

    fun partFileFor(assetName: String): File = File(targetFileFor(assetName).absolutePath + ".part")

    fun totalStoredBytes(): Long {
        if (!updatesDir.exists()) return 0L
        return updatesDir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
    }

    fun clearAllDownloads(): Long {
        val freed = totalStoredBytes()
        updatesDir.listFiles()?.forEach { runCatching { it.delete() } }
        return freed
    }

    fun deleteOlderThan(keepFileName: String) {
        updatesDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name != keepFileName && file.name != "$keepFileName.part") {
                runCatching { file.delete() }
            }
        }
    }

    fun hasSufficientStorage(requiredBytes: Long): Boolean {
        if (requiredBytes <= 0L) return true
        return runCatching {
            val stat = StatFs(updatesDir.absolutePath)
            if (stat.totalBytes <= 0L) return true
            val needed = requiredBytes + MIN_FREE_BUFFER_BYTES
            stat.availableBytes >= needed
        }.getOrDefault(true)
    }

    fun download(
        asset: ReleaseAsset,
        expectedSha256: String = "",
        onProgress: (DownloadProgress) -> Unit,
    ): DownloadProgress {
        cancelFlag.set(false)
        pauseFlag.set(false)

        if (!isUrlAllowed(asset.downloadUrl)) {
            return DownloadProgress(
                phase = DownloadPhase.ERROR,
                errorMessage = "Download blocked: URL is not from the configured official GitHub repository.",
            ).also(onProgress)
        }

        val finalFile = runCatching { targetFileFor(asset.name) }.getOrElse {
            return DownloadProgress(
                phase = DownloadPhase.ERROR,
                errorMessage = "Invalid APK file name.",
            ).also(onProgress)
        }
        val partFile = File(finalFile.absolutePath + ".part")

        onProgress(DownloadProgress(phase = DownloadPhase.CHECKING_STORAGE, totalBytes = asset.sizeBytes))
        val existingBytes = if (partFile.exists()) partFile.length() else 0L
        val remainingEstimate = (asset.sizeBytes - existingBytes).coerceAtLeast(0L)
        if (!hasSufficientStorage(remainingEstimate)) {
            return DownloadProgress(
                phase = DownloadPhase.ERROR,
                errorMessage = "Not enough storage space to download this update.",
            ).also(onProgress)
        }

        val reqBuilder = Request.Builder()
            .url(asset.downloadUrl)
            .header("User-Agent", "Jarvis-Android-Updater")
        if (existingBytes > 0L) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
        }

        try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val finalReqHost = resp.request.url.host.lowercase(Locale.US)
                if (!allowLoopbackForTests && (
                        !resp.request.url.isHttps ||
                            finalReqHost !in AppLinks.ALLOWED_DOWNLOAD_HOSTS
                        )
                ) {
                    return DownloadProgress(
                        phase = DownloadPhase.ERROR,
                        errorMessage = "Download redirected to an untrusted host and was blocked.",
                    ).also(onProgress)
                }

                if (resp.code == 416) {
                    partFile.delete()
                    return DownloadProgress(
                        phase = DownloadPhase.ERROR,
                        errorMessage = "Partial download reset. Tap retry to download again.",
                    ).also(onProgress)
                }
                if (!resp.isSuccessful) {
                    return DownloadProgress(
                        phase = DownloadPhase.ERROR,
                        errorMessage = "Download failed (HTTP ${resp.code}).",
                    ).also(onProgress)
                }

                val resumed = resp.code == 206 && existingBytes > 0L
                val startBytes = if (resumed) existingBytes else 0L
                val body = resp.body ?: return DownloadProgress(
                    phase = DownloadPhase.ERROR,
                    errorMessage = "Server returned an empty APK response.",
                ).also(onProgress)

                val totalBytes = if (body.contentLength() > 0L) {
                    startBytes + body.contentLength()
                } else {
                    asset.sizeBytes
                }

                var downloaded = startBytes
                var lastTickMs = System.currentTimeMillis()
                var lastTickBytes = downloaded
                var lastSpeed = 0L

                FileOutputStream(partFile, resumed).use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            if (cancelFlag.get()) {
                                out.flush()
                                partFile.delete()
                                return DownloadProgress(phase = DownloadPhase.CANCELLED).also(onProgress)
                            }
                            if (pauseFlag.get()) {
                                out.flush()
                                return DownloadProgress(
                                    phase = DownloadPhase.PAUSED,
                                    downloadedBytes = downloaded,
                                    totalBytes = totalBytes,
                                ).also(onProgress)
                            }
                            val read = input.read(buffer)
                            if (read == -1) break
                            out.write(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            val dt = now - lastTickMs
                            if (dt >= 250L) {
                                lastSpeed = (((downloaded - lastTickBytes) * 1000L) / dt).coerceAtLeast(0L)
                                lastTickMs = now
                                lastTickBytes = downloaded
                                onProgress(
                                    DownloadProgress(
                                        phase = DownloadPhase.DOWNLOADING,
                                        downloadedBytes = downloaded,
                                        totalBytes = totalBytes,
                                        bytesPerSecond = lastSpeed,
                                    )
                                )
                            }
                        }
                        out.flush()
                    }
                }

                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }

                onProgress(
                    DownloadProgress(
                        phase = DownloadPhase.VERIFYING,
                        downloadedBytes = downloaded,
                        totalBytes = downloaded,
                    )
                )

                val digest = computeSha256(finalFile)
                val expected = expectedSha256.trim().lowercase(Locale.US)
                if (expected.length == 64 && digest != expected) {
                    finalFile.delete()
                    return DownloadProgress(
                        phase = DownloadPhase.ERROR,
                        errorMessage = "Checksum mismatch — the downloaded APK did not match the published SHA-256 digest and was deleted.",
                    ).also(onProgress)
                }

                deleteOlderThan(finalFile.name)
                return DownloadProgress(
                    phase = DownloadPhase.READY_TO_INSTALL,
                    downloadedBytes = finalFile.length(),
                    totalBytes = finalFile.length(),
                    filePath = finalFile.absolutePath,
                    sha256Verified = if (expected.length == 64) true else null,
                ).also(onProgress)
            }
        } catch (e: IOException) {
            return DownloadProgress(
                phase = DownloadPhase.ERROR,
                downloadedBytes = if (partFile.exists()) partFile.length() else 0L,
                totalBytes = asset.sizeBytes,
                errorMessage = "Download interrupted. You can retry to resume where it stopped.",
            ).also(onProgress)
        }
    }

    private fun isUrlAllowed(url: String): Boolean {
        if (allowLoopbackForTests && (url.startsWith("http://127.0.0.1:") || url.startsWith("http://localhost:"))) {
            return true
        }
        val repoPath = if (AppLinks.isRepoConfigured) "/${AppLinks.GITHUB_OWNER}/${AppLinks.GITHUB_REPO}/" else ""
        return GitHubReleaseChecker.isAllowedReleaseAssetUrl(url, repoPath)
    }

    companion object {
        const val UPDATES_DIR_NAME = "updates"
        private const val MIN_FREE_BUFFER_BYTES = 25L * 1024L * 1024L

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        fun computeSha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    md.update(buf, 0, n)
                }
            }
            return md.digest().joinToString("") { String.format(Locale.US, "%02x", it) }
        }
    }
}
