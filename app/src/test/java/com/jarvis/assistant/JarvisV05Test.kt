package com.jarvis.assistant

import android.graphics.Color
import android.util.Base64
import com.jarvis.assistant.brain.CommandBrain
import com.jarvis.assistant.brain.CommandPackManager
import com.jarvis.assistant.brain.RoutingPath
import com.jarvis.assistant.cursor.CursorActionState
import com.jarvis.assistant.cursor.CursorConfig
import com.jarvis.assistant.cursor.CursorOverlayView
import com.jarvis.assistant.cursor.CursorQuality
import com.jarvis.assistant.cursor.CursorTaskDescriptor
import com.jarvis.assistant.perf.ExecutionMode
import com.jarvis.assistant.perf.PerformanceEngine
import com.jarvis.assistant.router.FastCommand
import com.jarvis.assistant.runtime.ModelBenchmarkEngine
import com.jarvis.assistant.tasks.OrchestratedStatus
import com.jarvis.assistant.tasks.TaskOrchestrator
import com.jarvis.assistant.ui.CommandBrainActivity
import com.jarvis.assistant.ui.CommandHistoryActivity
import com.jarvis.assistant.ui.CustomVoiceApiActivity
import com.jarvis.assistant.ui.DeveloperWorkspaceActivity
import com.jarvis.assistant.ui.MultiCursorMonitorActivity
import com.jarvis.assistant.ui.OnlineModelHubActivity
import com.jarvis.assistant.ui.PerformanceCenterActivity
import com.jarvis.assistant.ui.TaskOrchestratorActivity
import com.jarvis.assistant.agent.OpenAiCompatibleSession
import com.jarvis.assistant.voice.CloudVoice
import com.jarvis.assistant.voice.CustomVoiceApiProfile
import com.jarvis.assistant.voice.VoiceApiAdapter
import com.jarvis.assistant.voice.VoiceProviderManager
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.net.InetAddress
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JarvisV05Test {

    private val ctx get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        PerformanceEngine.resetMetrics()
        CommandBrain.resetForTest()
        TaskOrchestrator.resetForTest()
        VoiceProviderManager.resetForTest()
    }

    @After
    fun tearDown() {
        TaskOrchestrator.resetForTest()
        CommandBrain.resetForTest()
        VoiceProviderManager.resetForTest()
    }

    @Test
    fun performanceEngine_recordsLatencyInitOnceAndErrors() {
        PerformanceEngine.recognitionLatency.record(12)
        PerformanceEngine.recognitionLatency.record(20)
        PerformanceEngine.recognitionLatency.record(40)
        val rec = PerformanceEngine.recognitionLatency.snapshot()
        assertEquals(3, rec.count)
        assertEquals(40L, rec.maxMs)
        assertEquals(40L, rec.lastMs)
        assertTrue(rec.avgMs > 20.0)

        val key = "unit_test_module_${System.nanoTime()}"
        val initRuns = AtomicInteger(0)
        assertTrue(PerformanceEngine.initOnce(key) { initRuns.incrementAndGet() })
        assertFalse(PerformanceEngine.initOnce(key) { initRuns.incrementAndGet() })
        assertEquals(1, initRuns.get())
        assertTrue(PerformanceEngine.isInitialized(key))

        PerformanceEngine.setExecutionMode(ctx, ExecutionMode.LOCAL_FAST)
        assertEquals(ExecutionMode.LOCAL_FAST, PerformanceEngine.getExecutionMode(ctx))
        PerformanceEngine.recordError("UnitTest", "Sample perf error")
        val snap = PerformanceEngine.snapshot(ctx)
        assertEquals(1, snap.errors.size)
        assertTrue(snap.cacheHits >= 1)
        assertTrue(snap.cacheMisses >= 1)
    }

    @Test
    fun commandBrain_learnsPreloadsRoutesAndSearchesHistory() {
        val brain = CommandBrain.get(ctx)
        brain.clearAll()

        brain.recordExecution("open chrome", RoutingPath.LOCAL_FAST, 45L, true, "Opened Chrome")
        brain.recordExecution("open chrome", RoutingPath.LOCAL_FAST, 15L, true, "Opened Chrome")
        brain.recordExecution("open chrome", RoutingPath.LOCAL_FAST, 30L, false, "Not found")

        val top = brain.queryTopLearned(10)
        assertEquals(1, top.size)
        assertEquals(3, top.first().executionCount)
        assertEquals(30.0, top.first().avgExecutionMs, 0.01)
        assertEquals(66, top.first().successRatePct)

        assertEquals(1, brain.preloadFrequentCommands(10))
        val hitsBefore = PerformanceEngine.snapshot(ctx).cacheHits
        val localDecision = brain.route("open chrome", ExecutionMode.HYBRID_AUTO, localAiReady = false, cloudOnline = true)
        assertEquals(RoutingPath.LOCAL_FAST, localDecision.path)
        assertTrue(localDecision.fastCommand is FastCommand.OpenApp)
        assertTrue(PerformanceEngine.snapshot(ctx).cacheHits > hitsBefore)

        val localOnly = brain.route("explain quantum tunneling", ExecutionMode.LOCAL_FAST, localAiReady = true, cloudOnline = true)
        assertEquals(RoutingPath.LOCAL_FAST, localOnly.path)
        assertEquals(null, localOnly.fastCommand)

        val localAi = brain.route("explain quantum tunneling", ExecutionMode.LOCAL_AI, localAiReady = true, cloudOnline = true)
        assertEquals(RoutingPath.LOCAL_AI, localAi.path)

        val cloud = brain.route("explain quantum tunneling", ExecutionMode.CLOUD_AI, localAiReady = true, cloudOnline = true)
        assertEquals(RoutingPath.CLOUD_AI, cloud.path)

        assertEquals(3, brain.queryHistory("chrome", RoutingPath.LOCAL_FAST, 20).size)
        assertTrue(brain.queryHistory("chrome", RoutingPath.CLOUD_AI, 20).isEmpty())
        brain.clearHistory()
        assertTrue(brain.queryHistory("", null, 20).isEmpty())
    }

    @Test
    fun commandPackManager_coreAliasesDownloadSha256RollbackAndDelete() {
        val mgr = CommandPackManager(ctx)
        val brain = CommandBrain.get(ctx)
        brain.clearAll()

        val core = mgr.installBuiltInCorePack().getOrThrow()
        assertTrue(core.aliasCount > 0)
        val aliasRoute = brain.route("chrome kholo", ExecutionMode.LOCAL_FAST)
        assertEquals(RoutingPath.LOCAL_FAST, aliasRoute.path)
        assertTrue(aliasRoute.fastCommand is FastCommand.OpenApp)

        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val v2Json = """{"id":"custom-pack","version":"2.0.0","aliases":{"browser launch":"open chrome"}}"""
            val v2Bytes = v2Json.toByteArray(Charsets.UTF_8)
            val goodSha = MessageDigest.getInstance("SHA-256").digest(v2Bytes)
                .joinToString("") { "%02x".format(it) }

            // Reject mismatched SHA-256
            server.enqueue(MockResponse().setResponseCode(200).setBody(v2Json))
            val bad = mgr.downloadAndInstall("http://127.0.0.1:${server.port}/bad.json", expectedSha256 = "0".repeat(64))
            assertTrue(bad.exceptionOrNull() is SecurityException)

            // Accept matching SHA-256 and backup previous core pack
            server.enqueue(MockResponse().setResponseCode(200).setBody(v2Json))
            val ok = mgr.downloadAndInstall("http://127.0.0.1:${server.port}/good.json", expectedSha256 = goodSha)
            assertTrue(ok.exceptionOrNull()?.message.orEmpty(), ok.isSuccess)
            assertEquals("2.0.0", mgr.activeVersion)
            assertTrue(mgr.canRollback())
            assertTrue(brain.route("browser launch", ExecutionMode.LOCAL_FAST).fastCommand is FastCommand.OpenApp)

            // Rollback restores previous version
            val rolled = mgr.rollback().getOrThrow()
            assertEquals(core.version, rolled.version)
            assertTrue(mgr.storageBytes() > 0L)
            mgr.deletePack()
            assertFalse(mgr.isInstalled())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun cursorModelsAndOverlay_useSafePaletteAndTaskBoundCursors() {
        val cfg = CursorConfig()
        assertEquals(CursorQuality.BALANCED, cfg.quality)
        // Verify default palette has NO red/pink/orange hues (R high while G & B low).
        val allDefaults = listOf(cfg.primaryHex, cfg.secondaryHex, cfg.glowHex, cfg.trailHex) + CursorConfig.MULTI_CURSOR_PALETTE
        allDefaults.forEach { hex ->
            val c = Color.parseColor(hex)
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            val isReddishOrangePink = r > 180 && g < 110 && b < 140
            assertFalse("Default cursor color $hex must not be red/pink/orange", isReddishOrangePink)
        }
        CursorConfig.COLOR_PRESETS.forEach { preset ->
            assertFalse("Crimson red preset should be replaced", preset.first.contains("Crimson", ignoreCase = true))
        }

        val view = CursorOverlayView(ctx)
        assertEquals(0, view.activeTaskCursorCount())
        view.setActiveCursorTasks(
            listOf(
                CursorTaskDescriptor("cursor-0", "#3B82F6", "Research", "T-1", CursorActionState.PROCESSING, 0.3f, 0.3f),
                CursorTaskDescriptor("cursor-1", "#10B981", "Files", "T-2", CursorActionState.PROCESSING, 0.7f, 0.4f),
            ),
        )
        assertEquals(2, view.activeTaskCursorCount())
        view.setActiveCursorTasks(emptyList())
        assertEquals(0, view.activeTaskCursorCount())
    }

    @Test
    fun taskOrchestrator_parallelNonUiUiMutexDedupApprovalCancelRetry() {
        // 1. Sensitive task waits for explicit approval
        val sensitive = TaskOrchestrator.submit("Delete temp file", RoutingPath.LOCAL_FAST, "Files", sensitive = true) { "deleted" }
        assertEquals(OrchestratedStatus.WAITING_CONFIRMATION, sensitive.status)
        assertTrue(TaskOrchestrator.approveAndRun(sensitive.taskId))

        // 2. Parallel non-UI tasks overlap genuinely
        val bothStarted = CountDownLatch(2)
        val release = CountDownLatch(1)
        val a = TaskOrchestrator.submit("Task A", RoutingPath.CLOUD_AI, "Research", requiresUiLock = false) {
            bothStarted.countDown()
            release.await(3, TimeUnit.SECONDS)
            "A done"
        }
        val b = TaskOrchestrator.submit("Task B", RoutingPath.LOCAL_FAST, "Files", requiresUiLock = false) {
            bothStarted.countDown()
            release.await(3, TimeUnit.SECONDS)
            "B done"
        }
        assertTrue("Independent non-UI tasks must run in parallel", bothStarted.await(3, TimeUnit.SECONDS))
        // Deduplication returns existing running task
        val dup = TaskOrchestrator.submit("task a", RoutingPath.CLOUD_AI, "Research", requiresUiLock = false) { "dup" }
        assertEquals(a.taskId, dup.taskId)
        release.countDown()

        // 3. UI mutex prevents concurrent UI tasks
        val uiOverlap = AtomicInteger(0)
        val maxUiOverlap = AtomicInteger(0)
        val uiDone = CountDownLatch(2)
        val u1 = TaskOrchestrator.submit("Tap button 1", RoutingPath.LOCAL_FAST, "UI", requiresUiLock = true) {
            val cur = uiOverlap.incrementAndGet()
            maxUiOverlap.accumulateAndGet(cur, ::maxOf)
            Thread.sleep(60)
            uiOverlap.decrementAndGet()
            uiDone.countDown()
            "u1"
        }
        val u2 = TaskOrchestrator.submit("Tap button 2", RoutingPath.LOCAL_FAST, "UI", requiresUiLock = true) {
            val cur = uiOverlap.incrementAndGet()
            maxUiOverlap.accumulateAndGet(cur, ::maxOf)
            Thread.sleep(60)
            uiOverlap.decrementAndGet()
            uiDone.countDown()
            "u2"
        }
        assertTrue(uiDone.await(5, TimeUnit.SECONDS))
        assertEquals("UI tasks must never overlap", 1, maxUiOverlap.get())
        assertNotNull(u1)
        assertNotNull(u2)
        assertNotNull(b)

        // 4. Cancel & retry
        val gate = CountDownLatch(1)
        val slow = TaskOrchestrator.submit("Slow cancellable", RoutingPath.CLOUD_AI, "Assistant", requiresUiLock = false) {
            gate.await(5, TimeUnit.SECONDS)
            "finished"
        }
        assertTrue(TaskOrchestrator.cancel(slow.taskId))
        assertEquals(OrchestratedStatus.CANCELLED, TaskOrchestrator.snapshot().first { it.taskId == slow.taskId }.status)
        gate.countDown()
        assertTrue(TaskOrchestrator.retry(slow.taskId))
    }

    @Test
    fun modelBenchmarkEngine_runsRealProbesAndRecommends() {
        val server = MockWebServer()
        server.start()
        try {
            val okJson = JSONObject()
                .put("choices", org.json.JSONArray().put(JSONObject().put("message", JSONObject().put("content", "OK"))))
                .toString()
            val codeJson = JSONObject()
                .put("choices", org.json.JSONArray().put(JSONObject().put("message", JSONObject().put("content", "fun add(a: Int, b: Int): Int = a + b"))))
                .toString()
            server.enqueue(MockResponse().setResponseCode(200).addHeader("Content-Type", "application/json").setBody(okJson))
            server.enqueue(MockResponse().setResponseCode(200).addHeader("Content-Type", "application/json").setBody(codeJson))

            val profile = ModelProfile(
                id = "bench-local",
                name = "Mock Fast Coder",
                providerId = "custom",
                baseUrl = server.url("/v1").toString().trimEnd('/'),
                apiKey = "test-key",
                model = "gpt-4o-mini",
            )
            val engine = ModelBenchmarkEngine(ctx) { cfg, sys, tools ->
                OpenAiCompatibleSession(cfg, sys, tools)
            }
            val result = engine.benchmark(profile)
            assertTrue(result.available)
            assertTrue(result.totalLatencyMs > 0L)
            assertTrue(result.ttftMs > 0L)
            assertTrue(result.supportsTools)
            assertTrue(result.codingPassed)
            assertEquals(100, result.reliabilityPct)

            val recs = engine.recommend(listOf(result))
            assertEquals("bench-local", recs.fastestAvailable?.profileId)
            assertEquals("bench-local", recs.coding?.profileId)
            assertEquals("bench-local", recs.complexAgent?.profileId)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun voiceProviderManagerAndCloudVoice_crudMaskingGoogleTtsAndTestConnection() {
        val mgr = VoiceProviderManager.get(ctx)
        mgr.clearAll()

        val p = CustomVoiceApiProfile(
            id = "vp-1",
            name = "My Google TTS",
            adapter = VoiceApiAdapter.GOOGLE_CLOUD_TTS,
            baseUrl = "https://texttospeech.googleapis.com/v1",
            apiKey = "AIzaSySecretKey1234",
            model = "standard",
            voiceId = "hi-IN-Standard-B",
            languageCode = "hi-IN",
            isDefault = true,
        )
        mgr.saveProfile(p)
        val loaded = mgr.defaultProfile()
        assertNotNull(loaded)
        assertEquals("••••1234", loaded!!.maskedKey())
        assertFalse(loaded.maskedKey().contains("SecretKey"))

        mgr.setEnabled("vp-1", false)
        assertEquals(null, mgr.defaultProfile())
        mgr.setEnabled("vp-1", true)
        assertEquals("vp-1", mgr.defaultProfile()?.id)

        // Google Cloud TTS WAV header stripping
        val pcm = byteArrayOf(1, 2, 3, 4, 5, 6)
        val wavHeader = ByteArray(44).also {
            it[0] = 'R'.code.toByte(); it[1] = 'I'.code.toByte(); it[2] = 'F'.code.toByte(); it[3] = 'F'.code.toByte()
        }
        val b64 = Base64.encodeToString(wavHeader + pcm, Base64.NO_WRAP)
        val decoded = CloudVoice.googleCloudTtsAudio("""{"audioContent":"$b64"}""")
        assertEquals(pcm.size, decoded.size)
        assertEquals(1.toByte(), decoded[0])

        // Live testConnection against MockWebServer
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"audioContent":"$b64"}"""))
            val rewriteClient = OkHttpClient.Builder().addInterceptor { chain ->
                val req = chain.request()
                val target = server.url(req.url.encodedPath).newBuilder().encodedQuery(req.url.encodedQuery).build()
                chain.proceed(req.newBuilder().url(target).build())
            }.build()
            val cv = CloudVoice(rewriteClient)
            val res = cv.testConnection(
                p.toCloudConfig(),
                "Jarvis OK",
            )
            assertTrue(res.isSuccess)
            assertTrue(res.getOrThrow() >= 1L)
            val recorded = server.takeRequest()
            assertTrue(recorded.path!!.endsWith("/text:synthesize"))
            assertEquals("AIzaSySecretKey1234", recorded.getHeader("x-goog-api-key"))
        } finally {
            server.shutdown()
        }

        mgr.deleteProfile("vp-1")
        assertTrue(mgr.allProfiles().isEmpty())
    }

    @Test
    fun developerWorkspace_computeUnifiedDiffProducesClearChanges() {
        val before = "fun greet() {\n  println(\"hi\")\n}"
        val after = "fun greet() {\n  println(\"namaste\")\n}"
        val diff = DeveloperWorkspaceActivity.computeUnifiedDiff(before, after)
        assertTrue(diff.contains("- L2:   println(\"hi\")"))
        assertTrue(diff.contains("+ L2:   println(\"namaste\")"))
    }

    @Test
    fun v05Activities_launchCleanlyInRobolectric() {
        Robolectric.buildActivity(PerformanceCenterActivity::class.java).setup().get()
        Robolectric.buildActivity(CommandBrainActivity::class.java).setup().get()
        Robolectric.buildActivity(CommandHistoryActivity::class.java).setup().get()
        Robolectric.buildActivity(MultiCursorMonitorActivity::class.java).setup().get()
        Robolectric.buildActivity(TaskOrchestratorActivity::class.java).setup().get()
        Robolectric.buildActivity(CustomVoiceApiActivity::class.java).setup().get()
        Robolectric.buildActivity(OnlineModelHubActivity::class.java).setup().get()
    }
}
