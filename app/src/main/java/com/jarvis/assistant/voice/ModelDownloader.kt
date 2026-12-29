package com.jarvis.assistant.voice

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.ArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.MessageDigest

/** Downloads and unpacks the on-device voice models. */
object ModelDownloader {

    /** The "Hey Jarvis" keyword model: a 17 MB download, of which only ~5 MB of int8 files are kept. */
    fun downloadWakeWord(context: Context, progress: (Int) -> Unit) {
        download(context, WakeModel.URL, WakeModel.dir(context), progress, ::openTarBz2)
        prune(WakeModel.dir(context), WakeModel.KEEP_FILES)
    }

    /** Offline speech recognition for commands (57 MB download). */
    fun downloadSpeech(context: Context, progress: (Int) -> Unit) {
        download(context, SpeechModel.URL, SpeechModel.dir(context), progress, ::openTarBz2)
        prune(SpeechModel.dir(context), SpeechModel.KEEP_FILES)
    }

    /** Deletes everything in [dir] except [keep] (sample audio, unused model variants). */
    internal fun prune(dir: File, keep: Set<String>) =
        dir.walkBottomUp().filter { it != dir && it.name !in keep }.forEach { it.delete() }

    /** The ~100 MB Kokoro voice. */
    fun downloadKokoro(context: Context, progress: (Int) -> Unit) =
        download(context, Kokoro.MODEL_URL, Kokoro.modelDir(context), progress, ::openTarBz2)

    /** One of the ~21 MB Piper Hindi voices (priyamvada, pratham or rohan). */
    fun downloadPiper(context: Context, voice: PiperVoice, progress: (Int) -> Unit) =
        download(context, voice.url, PiperTts.dir(context, voice.id), progress, ::openTarBz2, expectedSize = voice.sizeBytes)

    /** One of the small Vosk streaming recognizers (Hindi ~44 MB, English ~41 MB), verified by MD5. */
    fun downloadVosk(context: Context, info: VoskModelInfo, progress: (Int) -> Unit) =
        download(
            context, info.url, VoskModels.dir(context, info), progress, ::openZip,
            expectedSize = info.sizeBytes, expectedMd5 = info.md5,
        )

    /**
     * Downloads [url] to a temporary file and resumes an interrupted download with an HTTP Range request (up to 3
     * attempts), verifies its size and optional MD5, then unpacks it. The last 10% of [progress] covers unpacking.
     */
    internal fun download(
        context: Context,
        url: String,
        target: File,
        progress: (Int) -> Unit,
        open: (InputStream) -> ArchiveInputStream<*>,
        expectedSize: Long? = null,
        expectedMd5: String? = null,
        client: OkHttpClient = OkHttpClient(),
    ) {
        val tmp = File(context.cacheDir, target.name + ".download")
        tmp.parentFile?.mkdirs()
        var attempt = 0
        var total = expectedSize ?: 0L
        while (true) {
            attempt++
            try {
                val have = if (tmp.isFile) tmp.length() else 0L
                val request = Request.Builder().url(url).apply {
                    if (have > 0 && (expectedSize == null || have < expectedSize)) header("Range", "bytes=$have-")
                }.build()
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("Download failed: HTTP ${resp.code}")
                    val body = resp.body ?: throw IOException("Empty download")
                    val append = resp.code == 206 && have > 0
                    val start = if (append) have else 0L
                    if (!append) tmp.delete()
                    val contentLength = body.contentLength()
                    val responseTotal = if (append) {
                        resp.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
                    } else contentLength.takeIf { it > 0 }?.plus(start)
                    total = expectedSize ?: responseTotal ?: total
                    RandomAccessFile(tmp, "rw").use { out ->
                        out.seek(start)
                        body.byteStream().use { input ->
                            val buf = ByteArray(64 * 1024)
                            var done = start
                            var last = -1
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                done += n
                                val pct = if (total > 0) (done * 90 / total).coerceIn(0, 90).toInt() else 0
                                if (pct != last) { last = pct; progress(pct) }
                            }
                        }
                    }
                }
                if (expectedSize != null && tmp.length() != expectedSize) {
                    throw IOException("Download incomplete (${tmp.length()} of $expectedSize bytes)")
                }
                if (expectedMd5 != null && !md5(tmp).equals(expectedMd5, ignoreCase = true)) {
                    tmp.delete() // corrupt file: start over rather than resuming from bad bytes
                    throw IOException("Download was corrupt (checksum mismatch)")
                }
                break
            } catch (e: IOException) {
                if (attempt >= 3) throw e
                Thread.sleep(1000L * attempt)
            }
        }
        try {
            unpack(tmp, target, open)
        } finally {
            tmp.delete()
        }
        progress(100)
    }

    /** Unpacks [file] into [target], dropping the archive's top-level folder. */
    internal fun unpack(file: File, target: File, open: (InputStream) -> ArchiveInputStream<*>) {
        // Unpack next to the target, then swap in, so a failed unpack never leaves a half-installed model.
        val staging = File(target.parentFile, target.name + ".new").apply { deleteRecursively(); mkdirs() }
        val root = staging.canonicalPath + File.separator
        try {
            open(file.inputStream()).use { archive ->
                while (true) {
                    val entry = archive.nextEntry ?: break
                    // Strip the archive's top-level folder.
                    val relative = entry.name.substringAfter('/', "")
                    if (relative.isEmpty()) continue
                    val file = File(staging, relative)
                    if (!file.canonicalPath.startsWith(root)) throw IOException("Bad archive entry ${entry.name}")
                    if (entry.isDirectory) file.mkdirs()
                    else {
                        file.parentFile?.mkdirs()
                        file.outputStream().use { archive.copyTo(it) }
                    }
                }
            }
            target.deleteRecursively()
            if (!staging.renameTo(target)) throw IOException("Could not install model")
        } finally {
            staging.deleteRecursively()
        }
    }

    internal fun openTarBz2(input: InputStream): ArchiveInputStream<*> =
        TarArchiveInputStream(BZip2CompressorInputStream(input.buffered()))

    internal fun openZip(input: InputStream): ArchiveInputStream<*> = ZipArchiveInputStream(input.buffered())

    /** Lower-case hex MD5 of [file], read in chunks so large archives don't need memory. */
    internal fun md5(file: File): String {
        val digest = MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
