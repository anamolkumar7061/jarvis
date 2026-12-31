package com.jarvis.assistant.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Reliable, resumable HTTPS voice-model download manager supporting:
 * - Multiple concurrent downloads (max 2 to protect RAM & bandwidth)
 * - HTTP Range pause/resume
 * - Live progress, download speed, and remaining bytes
 * - Available-storage check before downloading
 * - SHA-256 verification (when checksum provided) + atomic unpack via staging dir
 */
object VoiceDownloadManager {
    enum class Status { IDLE, DOWNLOADING, PAUSED, UNPACKING, VERIFIED, FAILED, CANCELLED }

    data class JobState(
        val modelId: String,
        val displayName: String,
        val status: Status,
        val progressPct: Int,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val speedBytesPerSec: Long,
        val error: String? = null,
    ) {
        val remainingBytes: Long get() = (totalBytes - downloadedBytes).coerceAtLeast(0L)
    }

    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newFixedThreadPool(2)
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val states = ConcurrentHashMap<String, JobState>()
    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val flags = ConcurrentHashMap<String, String>() // "pause" | "cancel"
    private val listeners = mutableSetOf<() -> Unit>()

    fun listen(cb: () -> Unit) { synchronized(listeners) { listeners += cb } }
    fun unlisten(cb: () -> Unit) { synchronized(listeners) { listeners -= cb } }

    fun state(modelId: String): JobState? = states[modelId]
    fun allJobs(): List<JobState> = states.values.sortedBy { it.displayName.lowercase() }

    private fun partFile(context: Context, modelId: String): File {
        val dir = File(context.cacheDir, "voice_downloads").apply { mkdirs() }
        return File(dir, "$modelId.tar.bz2.part")
    }

    private fun notifyChanged() {
        val snapshot = synchronized(listeners) { listeners.toList() }
        main.post { snapshot.forEach { it() } }
    }

    fun availableStorageBytes(context: Context): Long = runCatching {
        StatFs(context.filesDir.path).availableBytes
    }.getOrDefault(Long.MAX_VALUE)

    fun start(context: Context, entry: VoiceEntry) {
        val url = entry.downloadUrl ?: return
        val modelId = entry.modelId
        val existing = states[modelId]
        if (existing?.status == Status.DOWNLOADING || existing?.status == Status.UNPACKING) return

        val requiredBytes = entry.estimatedSizeMb * 1024L * 1024L * 2L // archive + unpacked headroom
        val freeBytes = availableStorageBytes(context)
        if (freeBytes < requiredBytes) {
            states[modelId] = JobState(
                modelId = modelId,
                displayName = entry.displayName,
                status = Status.FAILED,
                progressPct = 0,
                downloadedBytes = 0L,
                totalBytes = entry.estimatedSizeMb * 1024L * 1024L,
                speedBytesPerSec = 0L,
                error = "Not enough storage. Free at least ${entry.estimatedSizeMb * 2} MB.",
            )
            notifyChanged()
            return
        }

        flags.remove(modelId)
        val app = context.applicationContext
        val part = partFile(app, modelId)
        val initialBytes = if (part.exists()) part.length() else 0L
        states[modelId] = JobState(
            modelId = modelId,
            displayName = entry.displayName,
            status = Status.DOWNLOADING,
            progressPct = 0,
            downloadedBytes = initialBytes,
            totalBytes = entry.estimatedSizeMb * 1024L * 1024L,
            speedBytesPerSec = 0L,
        )
        notifyChanged()

        pool.execute {
            runDownload(app, entry, url, part)
        }
    }

    fun pause(modelId: String) {
        flags[modelId] = "pause"
        activeCalls.remove(modelId)?.cancel()
    }

    fun cancel(context: Context, modelId: String) {
        flags[modelId] = "cancel"
        activeCalls.remove(modelId)?.cancel()
        partFile(context.applicationContext, modelId).delete()
        states[modelId]?.let {
            states[modelId] = it.copy(status = Status.CANCELLED, speedBytesPerSec = 0L, progressPct = 0, downloadedBytes = 0L)
        }
        notifyChanged()
    }

    private fun runDownload(app: Context, entry: VoiceEntry, url: String, part: File) {
        val modelId = entry.modelId
        try {
            val resumeFrom = if (part.exists()) part.length() else 0L
            val reqBuilder = Request.Builder().url(url)
            if (resumeFrom > 0L) reqBuilder.header("Range", "bytes=$resumeFrom-")
            val call = http.newCall(reqBuilder.build())
            activeCalls[modelId] = call

            call.execute().use { resp ->
                val append = resp.code == 206 && resumeFrom > 0L
                if (!resp.isSuccessful && resp.code != 206) {
                    throw IOException("HTTP ${resp.code} while downloading ${entry.displayName}")
                }
                val body = resp.body ?: throw IOException("Empty download response")
                val total = if (append) resumeFrom + body.contentLength()
                else body.contentLength().takeIf { it > 0L } ?: (entry.estimatedSizeMb * 1024L * 1024L)
                var downloaded = if (append) resumeFrom else 0L
                var windowBytes = 0L
                var windowStart = System.currentTimeMillis()

                FileOutputStream(part, append).use { out ->
                    val buf = ByteArray(64 * 1024)
                    body.byteStream().use { input ->
                        while (true) {
                            val flag = flags[modelId]
                            if (flag == "pause" || flag == "cancel") break
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            downloaded += n
                            windowBytes += n
                            val now = System.currentTimeMillis()
                            if (now - windowStart >= 250L) {
                                val speed = (windowBytes * 1000L / (now - windowStart).coerceAtLeast(1L))
                                val pct = ((downloaded * 90L) / total.coerceAtLeast(1L)).toInt().coerceIn(0, 90)
                                states[modelId] = JobState(modelId, entry.displayName, Status.DOWNLOADING, pct, downloaded, total, speed)
                                notifyChanged()
                                windowStart = now
                                windowBytes = 0L
                            }
                        }
                    }
                }

                when (flags[modelId]) {
                    "pause" -> {
                        states[modelId] = JobState(modelId, entry.displayName, Status.PAUSED, ((downloaded * 90L) / total.coerceAtLeast(1L)).toInt().coerceIn(0, 90), downloaded, total, 0L)
                        notifyChanged()
                        return
                    }
                    "cancel" -> return
                }

                // Verify optional SHA-256 checksum
                if (!entry.sha256.isNullOrBlank()) {
                    val actual = sha256Of(part)
                    if (!actual.equals(entry.sha256, ignoreCase = true)) {
                        part.delete()
                        throw IOException("Checksum mismatch — download corrupted. Please retry.")
                    }
                }

                states[modelId] = JobState(modelId, entry.displayName, Status.UNPACKING, 92, downloaded, total, 0L)
                notifyChanged()

                val target = if (modelId == VoiceCatalog.KOKORO_EN_MODEL) Kokoro.modelDir(app)
                else PiperTts.modelDir(app, modelId)
                ModelDownloader.unpack(part, target, ModelDownloader::openTarBz2)
                part.delete()

                // Verify extracted files exist
                if (!PiperTts.isInstalled(app, modelId)) {
                    throw IOException("Unpacked model is missing required ONNX or tokens files.")
                }

                states[modelId] = JobState(modelId, entry.displayName, Status.VERIFIED, 100, downloaded, total, 0L)
                notifyChanged()
            }
        } catch (e: Exception) {
            when (flags[modelId]) {
                "pause" -> {
                    val bytes = if (part.exists()) part.length() else 0L
                    states[modelId] = JobState(modelId, entry.displayName, Status.PAUSED, states[modelId]?.progressPct ?: 0, bytes, states[modelId]?.totalBytes ?: 0L, 0L)
                }
                "cancel" -> return
                else -> {
                    val bytes = if (part.exists()) part.length() else 0L
                    states[modelId] = JobState(
                        modelId, entry.displayName, Status.FAILED,
                        states[modelId]?.progressPct ?: 0, bytes,
                        states[modelId]?.totalBytes ?: (entry.estimatedSizeMb * 1024L * 1024L),
                        0L, e.message ?: "Download failed",
                    )
                }
            }
            notifyChanged()
        } finally {
            activeCalls.remove(modelId)
            flags.remove(modelId)
        }
    }

    private fun sha256Of(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
