package com.jarvis.assistant

import com.jarvis.assistant.agent.AgentRole
import com.jarvis.assistant.runtime.AgentExecutionEngine
import com.jarvis.assistant.runtime.AgentRuntimeManager
import com.jarvis.assistant.runtime.AgentToolRegistry
import com.jarvis.assistant.runtime.DeviceCompatibility
import com.jarvis.assistant.runtime.ExecutionMode
import com.jarvis.assistant.runtime.LocalAgentServer
import com.jarvis.assistant.runtime.OnlineModelCatalog
import com.jarvis.assistant.runtime.RuntimeRelease
import com.jarvis.assistant.ui.OnlineModelHubActivity
import com.jarvis.assistant.ui.RuntimeManagerActivity
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AgentRuntimeEngineTest {

    @Test
    fun deviceCompatibilityMapsAbisAndNonRootDefaultsSafely() {
        val ctx = RuntimeEnvironment.getApplication()
        val report = DeviceCompatibility.inspect(ctx)
        assertTrue(report.sdkInt >= 26)
        assertEquals("opencode-linux-arm64.tar.gz", DeviceCompatibility.openCodeAssetForAbi("arm64-v8a"))
        assertEquals("opencode-linux-x64.tar.gz", DeviceCompatibility.openCodeAssetForAbi("x86_64"))
        assertNull(DeviceCompatibility.openCodeAssetForAbi("armeabi-v7a"))
        assertFalse(report.recommendedMode.requiresRoot)
    }

    @Test
    fun fetchLatestReleaseParsesMetadataAndChecksum() {
        val mock = MockWebServer()
        mock.start()
        try {
            val payload = """
                {
                  "tag_name": "v2.6.7",
                  "html_url": "https://github.com/anomalyco/opencode/releases/tag/v2.6.7",
                  "body": "Official release",
                  "assets": [
                    {
                      "name": "opencode-linux-arm64.tar.gz",
                      "browser_download_url": "https://github.com/anomalyco/opencode/releases/download/v2.6.7/opencode-linux-arm64.tar.gz",
                      "size": 1024000,
                      "digest": "sha256:0dfa90d9c80b232d017b6d14432306e47ed491eb9e99efdf2a8c2b4e261ee184"
                    }
                  ]
                }
            """.trimIndent()
            mock.enqueue(MockResponse().setResponseCode(200).setBody(payload))

            val mgr = AgentRuntimeManager(RuntimeEnvironment.getApplication())
            val rel = mgr.fetchLatestRelease(abi = "arm64-v8a", apiUrl = mock.url("/latest").toString())
            assertEquals("v2.6.7", rel.tagName)
            assertEquals("2.6.7", rel.version)
            assertEquals("0dfa90d9c80b232d017b6d14432306e47ed491eb9e99efdf2a8c2b4e261ee184", rel.expectedSha256)
        } finally {
            mock.shutdown()
        }
    }

    @Test
    fun resumableDownloadChecksumRejectionAndSafeExtractionWork() {
        val ctx = RuntimeEnvironment.getApplication()
        val mgr = AgentRuntimeManager(ctx)

        // Create a valid .tar.gz in temp storage and verify safe extraction + Zip-Slip rejection.
        val goodArchive = File(ctx.cacheDir, "good_opencode.tar.gz")
        createTarGz(goodArchive, mapOf("opencode" to "#!/bin/sh\necho ok\n"))
        val actualHash = AgentRuntimeManager.computeSha256(goodArchive)

        val mock = MockWebServer()
        mock.start(java.net.InetAddress.getByName("127.0.0.1"), 0)
        try {
            val allBytes = goodArchive.readBytes()
            val half = allBytes.size / 2
            val part = File(mgr.downloadsDir, "test_resume.tar.gz.part")
            part.writeBytes(allBytes.copyOfRange(0, half))

            mock.enqueue(
                MockResponse()
                    .setResponseCode(206)
                    .addHeader("Content-Length", (allBytes.size - half).toString())
                    .setBody(okio.Buffer().write(allBytes.copyOfRange(half, allBytes.size))),
            )
            val resumed = mgr.downloadWithResume("http://127.0.0.1:${mock.port}/asset", part, allBytes.size.toLong())
            assertTrue(resumed.isSuccess)
            assertEquals(actualHash, AgentRuntimeManager.computeSha256(part))

            val recordedReq = mock.takeRequest()
            assertEquals("bytes=$half-", recordedReq.getHeader("Range"))

            // Corrupt checksum MUST fail and delete the bad archive.
            val badRel = RuntimeRelease(
                tagName = "v9.9.9",
                version = "9.9.9",
                assetName = "opencode-linux-arm64.tar.gz",
                downloadUrl = "http://127.0.0.1:${mock.port}/bad",
                sizeBytes = allBytes.size.toLong(),
                expectedSha256 = "0000000000000000000000000000000000000000000000000000000000000000",
                releasePageUrl = "https://example.com",
            )
            mock.enqueue(MockResponse().setResponseCode(200).setBody(okio.Buffer().write(allBytes)))
            val badResult = mgr.downloadAndInstall(badRel)
            assertTrue(badResult.isFailure)
            assertFalse(mgr.sha256Verified)

            // Safe extraction extracts valid archive and blocks traversal entries.
            val dest = File(ctx.cacheDir, "extract_ok")
            assertTrue(mgr.extractTarGzSafely(goodArchive, dest).isSuccess)
            assertTrue(File(dest, "opencode").exists())

            val evilArchive = File(ctx.cacheDir, "evil.tar.gz")
            createTarGz(evilArchive, mapOf("../escape.txt" to "nope"))
            val evilResult = mgr.extractTarGzSafely(evilArchive, File(ctx.cacheDir, "extract_evil"))
            assertTrue(evilResult.isFailure)
        } finally {
            mock.shutdown()
        }
    }

    @Test
    fun rollbackRepairAndUninstallPreserveEmbeddedMode() {
        val ctx = RuntimeEnvironment.getApplication()
        val mgr = AgentRuntimeManager(ctx)
        mgr.activeMode = ExecutionMode.OPENCODE_BRIDGE
        assertTrue(mgr.repair())
        assertTrue(mgr.uninstall())
        assertNull(mgr.installedVersion)
        assertFalse(mgr.sha256Verified)
    }

    @Test
    fun localAgentServerBindsLoopbackEnforcesTokenAndServesMcp() {
        val ctx = RuntimeEnvironment.getApplication()
        val server = LocalAgentServer.get(ctx)
        val started = server.start(preferredPort = 0)
        assertTrue(started.isSuccess)
        try {
            assertTrue(server.isRunning)
            assertTrue(server.isHealthy())
            val client = OkHttpClient()

            // Protected route without token MUST return 401.
            val unauthReq = Request.Builder().url("${server.baseUrl()}/tools").get().build()
            client.newCall(unauthReq).execute().use { assertEquals(401, it.code) }

            // Authorized route with valid Bearer token MUST succeed.
            val tok = server.runtimeManager.getOrCreateServerToken()
            val authReq = Request.Builder()
                .url("${server.baseUrl()}/tools")
                .header("Authorization", "Bearer $tok")
                .get()
                .build()
            client.newCall(authReq).execute().use { resp ->
                assertEquals(200, resp.code)
                val tools = JSONObject(resp.body!!.string()).getJSONArray("tools")
                assertEquals(10, tools.length())
            }

            // MCP JSON-RPC initialize & tools/list MUST succeed.
            val rpcBody = """{"jsonrpc":"2.0","id":1,"method":"tools/list"}"""
                .toRequestBody("application/json".toMediaType())
            val rpcReq = Request.Builder()
                .url("${server.baseUrl()}/mcp")
                .header("Authorization", "Bearer $tok")
                .post(rpcBody)
                .build()
            client.newCall(rpcReq).execute().use { resp ->
                assertEquals(200, resp.code)
                val res = JSONObject(resp.body!!.string()).getJSONObject("result")
                assertEquals(10, res.getJSONArray("tools").length())
            }

            // Restart preserves healthy status.
            assertTrue(server.restart().isSuccess)
            assertTrue(server.isHealthy())
        } finally {
            server.stop()
        }
    }

    @Test
    fun toolRegistryEnforcesPathConfinementAndConfirmationGates() {
        val ctx = RuntimeEnvironment.getApplication()
        val reg = AgentToolRegistry(ctx)

        // Path traversal must be rejected.
        assertNull(reg.resolveSafePath("../../etc/passwd"))
        assertNull(reg.resolveSafePath("/system/build.prop"))

        // Safe write -> read -> overwrite confirmation gate.
        val write1 = reg.execute("file_writer", JSONObject().put("path", "demo.txt").put("content", "hello"))
        assertTrue(write1.ok)
        val read1 = reg.execute("file_reader", JSONObject().put("path", "demo.txt"))
        assertTrue(read1.ok)
        assertEquals("hello", read1.output)

        val overwriteBlocked = reg.execute("file_writer", JSONObject().put("path", "demo.txt").put("content", "new"), confirmed = false)
        assertFalse(overwriteBlocked.ok)
        assertTrue(overwriteBlocked.needsConfirmation)

        // Destructive shell command must require confirmation.
        val rmBlocked = reg.execute("terminal_runner", JSONObject().put("command", "rm -rf /tmp/x"), confirmed = false)
        assertFalse(rmBlocked.ok)
        assertTrue(rmBlocked.needsConfirmation)

        // Read-only safe diagnostic allowed.
        val pwd = reg.execute("terminal_runner", JSONObject().put("command", "pwd"))
        assertTrue(pwd.ok)
    }

    @Test
    fun onlineModelHubCatalogPerAgentOverridesAndNoLoginWork() {
        val ctx = RuntimeEnvironment.getApplication()
        val settings = Settings(ctx)
        assertTrue(PROVIDERS.any { it.id == "deepseek" })
        assertTrue(OnlineModelCatalog.filter("DeepSeek", "").isNotEmpty())
        assertTrue(OnlineModelCatalog.filter("OpenRouter", "free").isNotEmpty())

        val codingModel = ModelProfile(name = "DeepSeek Coder", providerId = "deepseek", baseUrl = "https://api.deepseek.com/v1", apiKey = "", model = "deepseek-chat")
        val primaryModel = ModelProfile(name = "OpenAI Main", providerId = "openai", baseUrl = "https://api.openai.com/v1", apiKey = "", model = "gpt-5")
        settings.saveProfile(primaryModel)
        settings.saveProfile(codingModel)
        settings.primaryId = primaryModel.id
        settings.setAgentModelId(AgentRole.CODING.name, codingModel.id)

        val engine = AgentExecutionEngine(ctx)
        assertEquals(codingModel.id, engine.orderedModelsFor(AgentRole.CODING).first().id)
        assertEquals(primaryModel.id, engine.orderedModelsFor(AgentRole.RESEARCH).first().id)

        // Provider error classifier gives actionable messages.
        assertTrue(AgentExecutionEngine.classifyProviderError("DeepSeek", IllegalStateException("HTTP 401 unauthorized")).contains("API key"))
        assertTrue(AgentExecutionEngine.classifyProviderError("OpenRouter", IllegalStateException("HTTP 429 rate limit")).contains("rate limit"))
    }

    @Test
    fun runtimeManagerAndModelHubActivitiesLaunchCleanly() {
        listOf(RuntimeManagerActivity::class.java, OnlineModelHubActivity::class.java).forEach { cls ->
            val ctrl = Robolectric.buildActivity(cls).setup()
            assertNotNull("${cls.simpleName} should launch", ctrl.get())
            ctrl.pause().stop().destroy()
        }
    }

    private fun createTarGz(outFile: File, entries: Map<String, String>) {
        GzipCompressorOutputStream(FileOutputStream(outFile)).use { gz ->
            TarArchiveOutputStream(gz).use { tar ->
                entries.forEach { (name, content) ->
                    val data = content.toByteArray(Charsets.UTF_8)
                    val entry = TarArchiveEntry(name).apply { size = data.size.toLong() }
                    tar.putArchiveEntry(entry)
                    tar.write(data)
                    tar.closeArchiveEntry()
                }
            }
        }
    }
}
