package com.jarvis.assistant

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.ai.AiMode
import com.jarvis.assistant.ai.AiRouter
import com.jarvis.assistant.ai.LocalServerManager
import com.jarvis.assistant.ai.TaskKind
import com.jarvis.assistant.runtime.CompatibilityLevel
import com.jarvis.assistant.runtime.EmbeddedRuntime
import com.jarvis.assistant.runtime.GgufDownloader
import com.jarvis.assistant.runtime.LocalModelCatalog
import com.jarvis.assistant.runtime.ModelCategory
import com.jarvis.assistant.runtime.ModelDownloadQueue
import com.jarvis.assistant.ui.LegalInfoActivity
import com.jarvis.assistant.ui.LocalModelHubActivity
import com.jarvis.assistant.ui.OfflineActivity
import com.jarvis.assistant.ui.UpdateActivity
import com.jarvis.assistant.update.GitHubReleaseChecker
import com.jarvis.assistant.update.ReleaseAsset
import com.jarvis.assistant.update.UpdateInstaller
import com.jarvis.assistant.update.UpdatePrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.ServerSocket
import java.security.MessageDigest
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class OfflineModelAndUpdateHardeningTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences(LocalModelCatalog.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        LocalModelCatalog.modelsDir(app).listFiles()?.forEach { it.delete() }
        File(app.filesDir, "models").listFiles()?.forEach { it.delete() }
    }

    private fun writeFakeValidGguf(file: File, size: Int = 256): File {
        file.parentFile?.mkdirs()
        val data = ByteArray(size) { 0x41 }
        "GGUF".toByteArray(Charsets.US_ASCII).copyInto(data)
        file.writeBytes(data)
        File(file.path + ".ok").writeText("${data.size}")
        return file
    }

    @Test
    fun embeddedRuntimeResolvesDownloadedHubModelAndSwitchesCleanly() {
        val rt = EmbeddedRuntime.get(app)
        val hubDir = LocalModelCatalog.modelsDir(app)
        val qwen05 = LocalModelCatalog.ALL_MODELS.first { it.id == "qwen2.5-0.5b" }
        val smol = LocalModelCatalog.ALL_MODELS.first { it.id == "smollm2-360m" }

        writeFakeValidGguf(qwen05.fileIn(hubDir))
        writeFakeValidGguf(smol.fileIn(hubDir))

        rt.switchActiveModel(qwen05.id)
        val resolvedA = rt.resolveActiveModel()
        assertTrue(resolvedA.isInstalled)
        assertEquals("qwen2.5-0.5b", resolvedA.id)
        assertEquals(qwen05.name, rt.activeModelName())
        assertEquals(qwen05.fileIn(hubDir).absolutePath, rt.modelFile().absolutePath)

        rt.switchActiveModel(smol.id)
        val resolvedB = rt.resolveActiveModel()
        assertTrue(resolvedB.isInstalled)
        assertEquals("smollm2-360m", resolvedB.id)
        assertEquals(smol.name, rt.activeModelName())
    }

    @Test
    fun aiRouterStrictlyBlocksCloudInOfflineModeAndAllowsLoopback() {
        val settings = Settings(app)
        settings.aiMode = AiMode.OFFLINE
        val cloudProfile = ModelProfile(
            id = "cloud-1",
            name = "Cloud GPT",
            providerId = "openai",
            baseUrl = "https://api.openai.com/v1",
            apiKey = "sk-test",
            model = "gpt-4o-mini",
            effort = "",
        )
        val loopbackProfile = ModelProfile(
            id = "local-termux",
            name = "Termux Local",
            providerId = "custom",
            baseUrl = "http://127.0.0.1:8080/v1",
            apiKey = "",
            model = "local-gguf",
            effort = "",
        )
        settings.saveProfile(cloudProfile)
        settings.saveProfile(loopbackProfile)

        val router = AiRouter(app, settings, LocalServerManager(app, settings), { null }, EmbeddedRuntime.get(app))
        val planned = router.plan("hello", TaskKind.CHAT)
        assertFalse("Cloud profile must never be planned in Offline Mode", planned.any { it.id == "cloud-1" })
        assertFalse("Saved loopback servers must also be excluded in strict Offline Mode", planned.any { it.id == "local-termux" })

        var statusMsg = ""
        val cloudReady = router.ready(cloudProfile, hasAlternative = false) { statusMsg = it }
        assertFalse("Cloud profile must be blocked by ready() in Offline Mode", cloudReady)
        assertTrue(statusMsg.contains("blocked", ignoreCase = true))
    }

    @Test
    fun modelCatalogFiltersByCategoryAndReportsHonestCompatibilityLevels() {
        val qwen3_17 = LocalModelCatalog.ALL_MODELS.first { it.id == "qwen3-1.7b" }
        assertEquals("Q8_0", qwen3_17.quantization)
        assertEquals(1830, qwen3_17.downloadSizeMb)

        val hindiModels = LocalModelCatalog.filter(category = ModelCategory.HINDI_MULTILINGUAL)
        assertTrue(hindiModels.any { it.id == "qwen2.5-1.5b" })
        assertFalse(hindiModels.any { it.id == "tinyllama-1.1b" })

        val qwen4b = LocalModelCatalog.ALL_MODELS.first { it.id == "qwen3-4b" }
        val severe = LocalModelCatalog.checkDeviceCompatibility(qwen4b, totalRamMb = 4096, freeStorageMb = 1000)
        assertEquals(CompatibilityLevel.NOT_RECOMMENDED, severe.level)

        val needsConv = LocalModelCatalog.ALL_MODELS.first { it.id == "phi-3.5-mini" }
        val unsup = LocalModelCatalog.checkDeviceCompatibility(needsConv, totalRamMb = 12000, freeStorageMb = 20000)
        assertEquals(CompatibilityLevel.UNSUPPORTED, unsup.level)
    }

    @Test
    fun ggufDownloaderReportsMetricsAndDeletesPartialOnCancel() {
        val payload = ByteArray(600_000).also {
            java.util.Random(42).nextBytes(it)
            "GGUF".toByteArray(Charsets.US_ASCII).copyInto(it)
        }
        val sha = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
        val ss = ServerSocket(0)
        thread(isDaemon = true) {
            while (!ss.isClosed) {
                runCatching {
                    ss.accept().use { sock ->
                        val r = sock.getInputStream().bufferedReader()
                        val req = r.readLine() ?: return@use
                        while (true) { val h = r.readLine() ?: break; if (h.isEmpty()) break }
                        val out = sock.getOutputStream()
                        out.write("HTTP/1.1 200 OK\r\nAccept-Ranges: bytes\r\nContent-Length: ${payload.size}\r\nX-Linked-ETag: \"$sha\"\r\nConnection: close\r\n\r\n".toByteArray())
                        if (!req.startsWith("HEAD")) out.write(payload)
                        out.flush()
                    }
                }
            }
        }
        try {
            val dest = File(app.cacheDir, "metrics_test.gguf")
            dest.delete(); File(dest.path + ".part").delete(); File(dest.path + ".ok").delete()
            val dl = GgufDownloader("http://127.0.0.1:${ss.localPort}/m.gguf", dest, retryPauseMs = 10)
            val seenMetrics = mutableListOf<GgufDownloader.Metrics>()
            val res = dl.download(
                onMetrics = { m ->
                    seenMetrics += m
                    if (m.done > 100_000) dl.cancelAndDeletePartial()
                },
            )
            assertEquals(GgufDownloader.Result.Cancelled, res)
            assertTrue(seenMetrics.isNotEmpty())
            assertTrue(seenMetrics.first().supportsRange)
            assertFalse("Partial file must be deleted on cancelAndDeletePartial", File(dest.path + ".part").exists())
        } finally {
            ss.close()
        }
    }

    @Test
    fun modelDownloadQueueVerifiesAndRejectsCorruptGguf() {
        val queue = ModelDownloadQueue.get(app)
        val model = LocalModelCatalog.ALL_MODELS.first { it.id == "smollm2-360m" }
        val file = model.fileIn(LocalModelCatalog.modelsDir(app))

        file.writeBytes(ByteArray(128) { 0x00 })
        File(file.path + ".ok").writeText("128")
        val (badOk, badMsg) = queue.verifyModel(model)
        assertFalse(badOk)
        assertTrue(badMsg.contains("GGUF", ignoreCase = true))

        writeFakeValidGguf(file)
        val (goodOk, _) = queue.verifyModel(model)
        assertTrue(goodOk)

        queue.deleteModel(model)
        assertFalse(file.exists())
    }

    @Test
    fun abiSelectorNeverDownloadsIncompatibleArchitecture() {
        val armOnly = listOf(
            ReleaseAsset("Jarvis-v0.7.0-arm64-v8a.apk", "https://github.com/a/b/releases/download/v0.7.0/arm64.apk", 32_000, "application/vnd.android.package-archive", "arm64-v8a"),
            ReleaseAsset("Jarvis-v0.7.0-armeabi-v7a.apk", "https://github.com/a/b/releases/download/v0.7.0/armv7.apk", 30_000, "application/vnd.android.package-archive", "armeabi-v7a"),
        )
        assertEquals("arm64-v8a", GitHubReleaseChecker.selectBestApkAsset(armOnly, arrayOf("arm64-v8a"))?.abi)
        assertNull("Must return null rather than picking an incompatible ABI", GitHubReleaseChecker.selectBestApkAsset(armOnly, arrayOf("x86_64")))
        assertEquals("x86", GitHubReleaseChecker.detectAbiFromFilename("jarvis-v0.7.0-x86.apk"))
        assertEquals("x86_64", GitHubReleaseChecker.detectAbiFromFilename("jarvis-v0.7.0-x86_64.apk"))
    }

    @Test
    fun updateInstallerRejectsSigningMismatchAndIncompatibleMinSdk() {
        assertTrue(UpdateInstaller.certificatesCompatible(setOf("abc"), setOf("abc", "def")))
        assertFalse(UpdateInstaller.certificatesCompatible(setOf("abc"), setOf("xyz")))
        assertTrue(UpdateInstaller.isMinSdkCompatible(archiveMinSdk = 26, deviceSdk = 33))
        assertFalse(UpdateInstaller.isMinSdkCompatible(archiveMinSdk = 35, deviceSdk = 33))

        val prefs = UpdatePrefs(app)
        prefs.recordHistory("0.6.2", 8, "Installed", "Verified upgrade")
        val hist = prefs.history(5)
        assertTrue(hist.isNotEmpty())
        assertEquals("0.6.2", hist.first().versionName)
    }

    @Test
    fun redesignedScreensAndModelPolicyLaunchCleanly() {
        listOf(
            Intent(app, OfflineActivity::class.java),
            Intent(app, LocalModelHubActivity::class.java),
            Intent(app, UpdateActivity::class.java),
            LegalInfoActivity.intent(app, LegalInfoActivity.SECTION_MODEL_POLICY),
        ).forEach { intent ->
            val cls = Class.forName(intent.component!!.className) as Class<out androidx.appcompat.app.AppCompatActivity>
            val ctrl = Robolectric.buildActivity(cls, intent).setup()
            assertNotNull(ctrl.get())
            ctrl.pause().stop().destroy()
        }
    }
}
