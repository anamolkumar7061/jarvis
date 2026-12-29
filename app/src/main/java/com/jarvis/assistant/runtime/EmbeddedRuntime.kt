package com.jarvis.assistant.runtime

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.jarvis.assistant.Settings
import com.jarvis.assistant.ai.Connectivity
import com.jarvis.assistant.ai.ServerHealth
import java.io.File
import java.net.Proxy
import java.util.UUID
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs the on-device model server (llama-server) as a child process of the app and keeps it healthy: starts it on
 * demand, reuses one that is already answering, restarts it after a crash or a hang (with a growing pause and a limit),
 * and stops it after a while without use to give the memory back. The binary ships inside the APK; the model file is
 * downloaded once, with progress, resume and verification.
 *
 * Android does not promise that any background process survives. This is a supervisor inside the app's own process,
 * shared by the assistant service and foreground text requests. The last owner releases the child.
 * Call the blocking methods from a worker thread.
 */
class EmbeddedRuntime private constructor(context: Context) {
    enum class Phase { NO_BINARY, NO_MODEL, DOWNLOADING, STOPPED, STARTING, RUNNING, FAILED }

    data class Status(val phase: Phase, val detail: String = "", val percent: Int = -1)

    private val app = context.applicationContext
    private val settings = Settings(app)
    private val lock = Any()
    private val downloadRunning = AtomicBoolean(false)

    @Volatile private var process: Process? = null
    @Volatile private var socketFile: File? = null
    private val owners = mutableSetOf<Any>()
    private val socketFactory = RuntimeSocketFactory { socketFile?.path?.takeIf { process?.isAlive == true } }
    internal val client = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .dns(object : okhttp3.Dns {
            override fun lookup(hostname: String) = listOf(java.net.InetAddress.getLoopbackAddress())
        })
        .socketFactory(socketFactory)
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .build()

    fun attach(owner: Any) { synchronized(lock) { owners.add(owner) } }

    fun detach(owner: Any) {
        synchronized(lock) {
            if (owners.remove(owner) && owners.isEmpty()) stop("last owner finished")
        }
    }

    @Volatile private var supervisor: Thread? = null
    @Volatile private var lastUse = SystemClock.elapsedRealtime()
    @Volatile private var crashes = 0
    @Volatile private var downloader: GgufDownloader? = null
    @Volatile private var downloadModelId: String? = null

    @Volatile var status: Status = Status(if (binary() == null) Phase.NO_BINARY else if (hasModel()) Phase.STOPPED else Phase.NO_MODEL)
        private set

    @Volatile var onStatus: ((Status) -> Unit)? = null

    private fun set(s: Status) {
        status = s
        onStatus?.invoke(s)
    }

    // ---- what is installed ----

    fun binary(): File? = File(app.applicationInfo.nativeLibraryDir, RuntimeConfig.BINARY).takeIf { it.isFile }

    fun isSupported(): Boolean = binary() != null

    /** The offline model chosen in Settings (Qwen3.5-2B by default, Qwen3.5-0.8B on weak phones). */
    fun selectedModel(): OfflineModel = OfflineModels.byId(settings.offlineModelId)

    /** Model name sent to llama-server / model warm-up. */
    fun modelName(): String = selectedModel().name

    fun modelFile(model: OfflineModel = selectedModel()): File = File(File(app.filesDir, "models"), model.fileName)

    fun hasModel(model: OfflineModel = selectedModel()): Boolean =
        GgufDownloader("https://invalid.example/", modelFile(model)).isComplete()

    fun installedModels(): List<OfflineModel> = OfflineModels.all.filter { hasModel(it) }

    /** True while [model] (or the selected model) is being downloaded. */
    fun isDownloading(model: OfflineModel = selectedModel()): Boolean =
        downloadRunning.get() && downloadModelId == model.id

    /**
     * Selects another offline model. If a model server is running it is stopped, so the next request starts the
     * newly selected model instead of answering with the old one.
     */
    fun switchModel(id: String): OfflineModel {
        val model = OfflineModels.byId(id)
        if (model.id == selectedModel().id) return model
        stop("switching to ${model.name}")
        settings.offlineModelId = model.id
        if (!downloadRunning.get()) set(Status(if (hasModel(model)) Phase.STOPPED else Phase.NO_MODEL))
        return model
    }

    /** Deletes a downloaded model from the phone. Refuses while that model is downloading. */
    fun deleteModel(id: String): Boolean {
        val model = OfflineModels.byId(id)
        if (isDownloading(model)) return false
        val wasSelected = model.id == selectedModel().id
        if (wasSelected) stop("deleting ${model.name}")
        val file = modelFile(model)
        val deleted = !file.exists() || file.delete()
        File(file.path + ".part").delete()
        File(file.path + ".ok").delete()
        if (wasSelected && !downloadRunning.get()) set(Status(Phase.NO_MODEL))
        return deleted && !file.exists()
    }

    fun baseUrl(): String = "http://localhost/v1"

    @Synchronized fun apiKey(): String = settings.runtimeApiKey.ifBlank { RuntimeConfig.newApiKey().also { settings.runtimeApiKey = it } }

    /** Marks the runtime as in use now, so the idle timer starts over. */
    fun touch() {
        lastUse = SystemClock.elapsedRealtime()
    }

    // ---- model download ----

    /**
     * Downloads the model if it is missing. Returns at once; progress arrives through [onStatus]. Does nothing if a
     * download is already running, the model is present, or there is no usable connection. On mobile data it waits
     * for [allowMobileData] (the user's choice) because the file is about 1 GB.
     */
    fun startDownloadIfNeeded(allowMobileData: Boolean, model: OfflineModel = selectedModel()) {
        if (hasModel(model)) { if (status.phase == Phase.NO_MODEL) set(Status(Phase.STOPPED)); return }
        if (!Connectivity.isOnline(app)) { set(Status(Phase.NO_MODEL, "Connect to the internet to download ${model.name}.")); return }
        if (!allowMobileData && Connectivity.isMetered(app)) {
            set(Status(Phase.NO_MODEL, "${model.name} (${model.downloadSizeLabel}) will download on Wi-Fi, or allow mobile data in Settings."))
            return
        }
        if (!downloadRunning.compareAndSet(false, true)) return
        downloadModelId = model.id
        Thread({
            try {
                downloadNow(model)
            } finally {
                downloadRunning.set(false)
                downloadModelId = null
            }
        }, "jarvis-model-download").apply { isDaemon = true }.start()
    }

    /** Starts downloading the selected model, or returns at once if one is already downloading. */
    fun downloadSelected(allowMobileData: Boolean) = startDownloadIfNeeded(allowMobileData, selectedModel())

    fun cancelDownload() {
        downloader?.cancel()
    }

    private fun downloadNow(model: OfflineModel) {
        var lastReason = "unknown"
        for (source in model.sources) {
            val d = GgufDownloader(
                source.url, modelFile(model),
                expectedSha256 = source.sha256, expectedSize = source.sizeBytes,
            )
            downloader = d
            var lastPct = -1
            val result = d.download(
                onProgress = { done, total ->
                    val pct = if (total > 0) (done * 100 / total).toInt() else -1
                    if (pct != lastPct) { lastPct = pct; set(Status(Phase.DOWNLOADING, "Downloading ${model.name}", pct)) }
                },
                onPhase = { p -> set(Status(Phase.DOWNLOADING, "${model.name}: $p", lastPct)) },
            )
            when (result) {
                is GgufDownloader.Result.Ok -> {
                    set(Status(if (model.id == selectedModel().id) Phase.STOPPED else if (hasModel()) Phase.STOPPED else Phase.NO_MODEL))
                    return
                }
                GgufDownloader.Result.Cancelled -> {
                    val msg = "Download paused. It will resume where it stopped."
                    set(if (model.id == selectedModel().id) Status(Phase.NO_MODEL, msg) else Status(if (hasModel()) Phase.STOPPED else Phase.NO_MODEL, msg))
                    return
                }
                is GgufDownloader.Result.Failed -> {
                    lastReason = result.reason
                    Log.w(TAG, "download from one source failed: ${result.reason}")
                    if (!result.retryable) break // storage and file-system problems are the same for every source
                }
            }
        }
        set(if (model.id == selectedModel().id) Status(Phase.NO_MODEL, lastReason) else Status(if (hasModel()) Phase.STOPPED else Phase.NO_MODEL, lastReason))
    }

    // ---- running the server ----

    /** True once the server answers. Starts it (and waits up to [timeoutMs]) if it is not running. */
    fun ensureRunning(timeoutMs: Long = START_WAIT_MS): Boolean {
        touch()
        if (health() == ServerHealth.State.OK) { if (status.phase != Phase.RUNNING) set(Status(Phase.RUNNING)); return true }
        val bin = binary() ?: run { set(Status(Phase.NO_BINARY, "This build has no on-device runtime.")); return false }
        if (!hasModel()) { set(Status(Phase.NO_MODEL, status.detail)); return false }
        val child = synchronized(lock) {
            if (owners.isEmpty()) return false
            if (RuntimePolicy.giveUp(crashes)) {
                set(Status(Phase.FAILED, "The on-device model keeps crashing. See ${logFile().name} in the app's files."))
                return false
            }
            process?.takeIf { it.isAlive } ?: spawn(bin) ?: return false
        }
        return waitUntilHealthy(child, timeoutMs)
    }

    fun health(timeoutMs: Int = 600): ServerHealth.State {
        val child = process ?: return ServerHealth.State.DOWN
        if (!child.isAlive) return ServerHealth.State.DOWN
        return runCatching {
            val call = client.newCall(Request.Builder().url("http://localhost/health").build())
            call.timeout().timeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            call.execute().use {
                when {
                    process !== child || !child.isAlive -> ServerHealth.State.DOWN
                    it.code == 200 -> ServerHealth.State.OK
                    it.code == 503 -> ServerHealth.State.LOADING
                    else -> ServerHealth.State.DOWN
                }
            }
        }.getOrDefault(ServerHealth.State.DOWN)
    }

    private fun spawn(bin: File): Process? {
        set(Status(Phase.STARTING, "Starting the on-device model"))
        socketFile?.delete()
        val socket = File(app.filesDir, "model-${UUID.randomUUID()}.sock")
        val model = selectedModel()
        val cmd = listOf(bin.path) + RuntimeConfig.args(
            modelFile(model).path, socket.path, apiKey(),
            RuntimeConfig.threadsFor(Runtime.getRuntime().availableProcessors()), model.contextSize,
        )
        return try {
            val pb = ProcessBuilder(cmd).redirectErrorStream(true).directory(app.filesDir)
            pb.environment()["LD_LIBRARY_PATH"] = app.applicationInfo.nativeLibraryDir
            val p = pb.start()
            socketFile = socket
            process = p
            drainToLog(p)
            startSupervisor()
            p
        } catch (e: Exception) {
            Log.e(TAG, "could not start the on-device runtime", e)
            crashes++
            set(Status(Phase.FAILED, "Could not start the on-device model: ${e.message}"))
            null
        }
    }

    private fun waitUntilHealthy(child: Process, timeoutMs: Long): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        try {
            while (SystemClock.elapsedRealtime() < deadline) {
                if (process !== child) return false
                if (health() == ServerHealth.State.OK) {
                    synchronized(lock) {
                        if (process !== child) return false
                        crashes = 0
                        set(Status(Phase.RUNNING))
                        return true
                    }
                }
                if (process?.isAlive != true) {
                    crashes++
                    set(Status(Phase.FAILED, "The on-device model stopped while starting. ${lastLogLine()}"))
                    return false
                }
                Thread.sleep(300)
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        set(Status(Phase.STARTING, "Still loading the model…"))
        return false
    }

    /** Watches the process: restarts it after a crash, kills a hung one, stops an idle one. */
    private fun startSupervisor() {
        if (supervisor?.isAlive == true) return
        supervisor = Thread({
            var failedChecks = 0
            try {
                while (true) {
                    Thread.sleep(CHECK_EVERY_MS)
                    val p = process
                    if (p == null && status.phase == Phase.STOPPED) return@Thread
                    val idle = SystemClock.elapsedRealtime() - lastUse
                    failedChecks = if (health() == ServerHealth.State.OK) 0 else failedChecks + 1
                    when (RuntimePolicy.next(p?.isAlive == true, failedChecks, idle, settings.runtimeKeepWarmMinutes * 60_000L)) {
                        RuntimePolicy.Action.NONE -> Unit
                        RuntimePolicy.Action.STOP_IDLE -> { stop("idle"); return@Thread }
                        RuntimePolicy.Action.KILL_HUNG -> { Log.w(TAG, "server not answering: restarting it"); p?.destroyForcibly(); failedChecks = 0 }
                        RuntimePolicy.Action.RESTART -> {
                            crashes++
                            if (RuntimePolicy.giveUp(crashes)) { set(Status(Phase.FAILED, "The on-device model keeps crashing.")); return@Thread }
                            Log.w(TAG, "server exited: restarting (crash $crashes)")
                            Thread.sleep(RuntimePolicy.restartDelayMs(crashes))
                            synchronized(lock) {
                                if (Thread.currentThread() !== supervisor || owners.isEmpty()) return@Thread
                                binary()?.let { if (process?.isAlive != true) spawn(it) }
                            }
                        }
                    }
                }
            } catch (_: InterruptedException) {
                // stopped on purpose
            }
        }, "jarvis-runtime-supervisor").apply { isDaemon = true }
        supervisor?.start()
    }

    /** Stops the server and frees its memory. It starts again on the next use. */
    fun stop(reason: String = "requested") {
        synchronized(lock) {
            Log.i(TAG, "stopping the on-device runtime ($reason)")
            supervisor?.interrupt()
            supervisor = null
            process?.destroyForcibly()
            process = null
            socketFile?.delete()
            socketFile = null
            client.connectionPool.evictAll()
            if (status.phase != Phase.DOWNLOADING) set(Status(if (hasModel()) Phase.STOPPED else Phase.NO_MODEL))
        }
    }

    // ---- bookkeeping ----

    private fun logFile() = File(app.filesDir, "llama.log")

    private fun lastLogLine(): String = runCatching { logFile().readLines().lastOrNull { it.isNotBlank() }.orEmpty().take(160) }.getOrDefault("")

    private fun drainToLog(p: Process) {
        Thread({
            try {
                val log = logFile()
                if (log.length() > 1_000_000) log.renameTo(File(log.path + ".1"))
                log.appendText("--- start ${java.util.Date()} ---\n")
                p.inputStream.bufferedReader().useLines { lines -> lines.forEach { log.appendText(it + "\n") } }
            } catch (_: Exception) {
                // process ended
            }
        }, "jarvis-runtime-log").apply { isDaemon = true; start() }
    }

    companion object {
        private const val TAG = "EmbeddedRuntime"
        private const val START_WAIT_MS = 45_000L
        private const val CHECK_EVERY_MS = 15_000L

        @Volatile private var instance: EmbeddedRuntime? = null

        fun get(context: Context): EmbeddedRuntime =
            instance ?: synchronized(this) { instance ?: EmbeddedRuntime(context).also { instance = it } }
    }
}
