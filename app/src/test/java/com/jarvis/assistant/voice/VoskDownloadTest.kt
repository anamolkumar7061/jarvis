package com.jarvis.assistant.voice

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/** Vosk model installs: zip layout, resumable download, MD5 check and model detection. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VoskDownloadTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        File(ctx.filesDir, "vosk").deleteRecursively()
        File(ctx.cacheDir, "hi.download").delete()
    }

    @After
    fun tearDown() {
        server.shutdown()
        File(ctx.filesDir, "vosk").deleteRecursively()
        File(ctx.cacheDir, "hi.download").delete()
    }

    private fun zipBytes(entries: List<Pair<String, String>>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipArchiveOutputStream(bytes).use { zip ->
            for ((name, content) in entries) {
                zip.putArchiveEntry(ZipArchiveEntry(name))
                if (content.isNotEmpty()) zip.write(content.toByteArray())
                zip.closeArchiveEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun md5(bytes: ByteArray) =
        MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }

    /** A miniature archive with the same top-level folder and required files as a real Vosk model. */
    private fun modelZip(): ByteArray = zipBytes(
        listOf(
            VoskModels.HINDI.folder + "/" to "",
            VoskModels.HINDI.folder + "/am/" to "",
            VoskModels.HINDI.folder + "/am/final.mdl" to "model",
            VoskModels.HINDI.folder + "/conf/mfcc.conf" to "mfcc",
            VoskModels.HINDI.folder + "/conf/model.conf" to "conf",
            VoskModels.HINDI.folder + "/ivector/final.ie" to "ivector",
            VoskModels.HINDI.folder + "/graph/Gr.fst" to "gr",
            VoskModels.HINDI.folder + "/graph/HCLr.fst" to "hclr",
            "README.md" to "not model",
        ),
    )

    @Test
    fun resumedZipDownloadIsVerifiedAndInstalled() {
        val zip = modelZip()
        val split = zip.size / 2
        val tmp = File(ctx.cacheDir, "hi.download")
        tmp.writeBytes(zip.copyOfRange(0, split)) // an interrupted earlier download
        val rest = zip.copyOfRange(split, zip.size)
        server.enqueue(
            MockResponse().setResponseCode(206)
                .setHeader("Content-Range", "bytes $split-${zip.size - 1}/${zip.size}")
                .setBody(Buffer().write(rest)),
        )

        val target = VoskModels.dir(ctx, VoskModels.HINDI)
        var lastProgress = -1
        ModelDownloader.download(
            ctx, server.url("/hi.zip").toString(), target, { lastProgress = it },
            ModelDownloader::openZip, expectedSize = zip.size.toLong(), expectedMd5 = md5(zip),
        )

        val request = server.takeRequest()
        assertEquals("bytes=$split-", request.getHeader("Range"))
        assertEquals(100, lastProgress)
        assertTrue(VoskModels.isInstalled(ctx, VoskModels.HINDI))
        assertEquals("model", File(target, "am/final.mdl").readText())
        assertEquals("hclr", File(target, "graph/HCLr.fst").readText())
        assertFalse("archive top folder stripped", File(target, VoskModels.HINDI.folder).exists())
        assertFalse("staging cleaned", File(target.parentFile, "hi.new").exists())
        assertFalse("temporary archive deleted", tmp.exists())
        assertFalse("other language not marked installed", VoskModels.isInstalled(ctx, VoskModels.ENGLISH))

        assertTrue(VoskModels.delete(ctx, VoskModels.HINDI))
        assertFalse(VoskModels.isInstalled(ctx, VoskModels.HINDI))
    }

    @Test
    fun aCorruptDownloadIsRejectedAndRetriedFromScratch() {
        val zip = modelZip()
        repeat(3) { server.enqueue(MockResponse().setBody(Buffer().write(zip))) } // every copy has a wrong checksum
        val target = VoskModels.dir(ctx, VoskModels.HINDI)
        val error = runCatching {
            ModelDownloader.download(
                ctx, server.url("/hi.zip").toString(), target, {},
                ModelDownloader::openZip, expectedSize = zip.size.toLong(), expectedMd5 = "0".repeat(32),
            )
        }.exceptionOrNull()
        assertTrue(error != null)
        assertTrue(error!!.message!!.contains("checksum", ignoreCase = true))
        assertEquals(3, server.requestCount)
        assertFalse("corrupt archive never installed", target.exists())
        assertFalse("corrupt archive deleted", File(ctx.cacheDir, "hi.download").exists())
    }
}
