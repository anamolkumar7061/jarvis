package com.jarvis.assistant.runtime

import android.app.ActivityManager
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
import java.util.concurrent.atomic.AtomicBoolean
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Runs the on-device model server (llama-server) as a child process of the app and keeps it healthy: starts it on
 * demand, reuses one that is already answering, restarts it after a crash or a hang (with a growing pause and a limit),
 * and stops it after a while without use to give the memory back.
 *
 * Resolves the active model dynamically from [LocalModelCatalog] (with legacy fallback to `filesDir/models/`),
 * prevents duplicate server instances during model switches, and reports explicit [OfflineEngineState] statuses.
 */
class EmbeddedRuntime private constructor(context: Context) {
    enum class Phase { NO_BINARY, NO_MODEL, DOWNLOADING, STOPPED, STARTING, RUNNING, FAILED }

    enum class OfflineEngineState(val label: String) {
        ENGINE_READY("Engine Ready"),
        MODEL_INSTALLED("Model Installed"),
        MODEL_NOT_INSTALLED("Model Not Installed"),
        MODEL_LOADING("Model Loading"),
        MODEL_DOWNLOADING("Model Downloading"),
        INIT_FAILED("Initialization Failed"),
        INSUFFICIENT_STORAGE("Insufficient Storage"),
        INSUFFICIENT_MEMORY("Insufficient Memory"),
        UNSUPPORTED_FORMAT("Unsupported Model Format"),
        RUNTIME_UNAVAILABLE("Runtime Unavailable"),
    }

    data class Status(val phase: Phase, val detail: String = "", val percent: Int = -1)

    data class ResolvedModel(
        val id: String?,
        val name: String,
        val file: File,
        val candidate: LocalModelCandidate?,
        val isInstalled: Boolean,
    )

    private val app = context.applicationContext
    private val settings = Settings(app)
    private val lock = Any()
    private val downloadRunning = AtomicBoolean(false)
    private val manualOwnerToken = Any()

    @Volatile private var process: Process? = null
    @Volatile private var socketFile: File? = null
    @Volatile private var loadedModelPath: String? = null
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

    @Volatile var status: Status = initialStatus()
        private set

    @Volatile var onStatus: ((Status) -> Unit)? = null

    private fun initialStatus(): Status =
        Status(if (binary() == null) Phase.NO_BINARY else if (hasModel()) Phase.STOPPED else Phase.NO_MODEL)

    private fun set(s: Status) {
        status = s
        onStatus?.invoke(s)
    }

    // ---- what is installed ----

    fun binary(): File? = File(app.applicationInfo.nativeLibraryDir, RuntimeConfig.BINARY).takeIf { it.isFile }

    fun isSupported(): Boolean = binary() != null

    /** Legacy fixed path for backwards compatibility with earlier installs. */
    private fun legacyModelFile(): File = File(File(app.filesDir, "models"), RuntimeConfig.MODEL_FILE)

    /**
     * Resolves the currently active local model:
     * 1. Explicit active model selected in [LocalModelCatalog] (if downloaded & valid GGUF).
     * 2. Legacy `filesDir/models/qwen2.5-1.5b-instruct-q4_k_m.gguf` (if present & valid GGUF).
     * 3. Any other verified GGUF downloaded via [LocalModelCatalog] (first match).
     * 4. Otherwise returns the target placeholder (not installed).
     */
    fun resolveActiveModel(): ResolvedModel {
        val hubDir = LocalModelCatalog.modelsDir(app)
        val selectedId = LocalModelCatalog.getActiveModelId(app)
        if (!selectedId.isNullOrBlank()) {
            val selected = LocalModelCatalog.ALL_MODELS.firstOrNull { it.id == selectedId }
            if (selected != null) {
                val f = selected.fileIn(hubDir)
                if (isValidModelFile(f)) {
                    return ResolvedModel(selected.id, selected.name, f, selected, isInstalled = true)
                }
                // Selected file is missing or corrupt — fall through only to report accurately
                if (f.isFile && !GgufDownloader.hasGgufHeader(f)) {
                    return ResolvedModel(selected.id, selected.name, f, selected, isInstalled = false)
                }
            }
        }
        val legacy = legacyModelFile()
        if (isValidModelFile(legacy)) {
            val defaultCandidate = LocalModelCatalog.ALL_MODELS.firstOrNull { it.id == DEFAULT_MODEL_ID }
            return ResolvedModel(
                id = defaultCandidate?.id ?: RuntimeConfig.MODEL_NAME,
                name = defaultCandidate?.name ?: "Qwen2.5 1.5B Instruct",
                file = legacy,
                candidate = defaultCandidate,
                isInstalled = true,
            )
        }
        val firstDownloaded = LocalModelCatalog.ALL_MODELS.firstOrNull { it.isDownloaded(hubDir) }
        if (firstDownloaded != null) {
            return ResolvedModel(
                id = firstDownloaded.id,
                name = firstDownloaded.name,
                file = firstDownloaded.fileIn(hubDir),
                candidate = firstDownloaded,
                isInstalled = true,
            )
        }
        val fallbackCandidate = LocalModelCatalog.ALL_MODELS.firstOrNull { it.id == selectedId }
            ?: LocalModelCatalog.ALL_MODELS.firstOrNull { it.id == DEFAULT_MODEL_ID }
        val targetFile = fallbackCandidate?.fileIn(hubDir) ?: legacy
        return ResolvedModel(
            id = fallbackCandidate?.id,
            name = fallbackCandidate?.name ?: RuntimeConfig.MODEL_NAME,
            file = targetFile,
            candidate = fallbackCandidate,
            isInstalled = false,
        )
    }

    private fun isValidModelFile(file: File): Boolean {
        val marker = File(file.path + ".ok")
        return file.isFile && marker.isFile && marker.readText().trim() == "${file.length()}" && GgufDownloader.hasGgufHeader(file)
    }

    fun modelFile(): File = resolveActiveModel().file

    fun activeModelName(): String = resolveActiveModel().name

    fun activeModelId(): String? = resolveActiveModel().id

    fun hasModel(): Boolean = resolveActiveModel().isInstalled

    fun baseUrl(): String = "http://localhost/v1"

    @Synchronized fun apiKey(): String = settings.runtimeApiKey.ifBlank { RuntimeConfig.newApiKey().also { settings.runtimeApiKey = it } }

    /** Maps current runtime/device conditions to one of the 10 explicit offline engine states. */
    fun engineState(): OfflineEngineState {
        if (!isSupported()) return OfflineEngineState.RUNTIME_UNAVAILABLE
        if (status.phase == Phase.DOWNLOADING || downloadRunning.get()) return OfflineEngineState.MODEL_DOWNLOADING
        val resolved = resolveActiveModel()
        if (resolved.file.isFile && !GgufDownloader.hasGgufHeader(resolved.file) && !resolved.file.name.endsWith(".part")) {
            return OfflineEngineState.UNSUPPORTED_FORMAT
        }
        if (!resolved.isInstalled) {
            val freeMb = LocalModelCatalog.freeStorageMb(app)
            val neededMb = (resolved.candidate?.downloadSizeMb ?: 1000) + 250
            if (freeMb in 1L until neededMb.toLong()) return OfflineEngineState.INSUFFICIENT_STORAGE
            return OfflineEngineState.MODEL_NOT_INSTALLED
        }
        if (health(timeoutMs = 250) == ServerHealth.State.OK || status.phase == Phase.RUNNING) {
            return OfflineEngineState.ENGINE_READY
        }
        if (status.phase == Phase.STARTING) return OfflineEngineState.MODEL_LOADING
        if (status.phase == Phase.FAILED) return OfflineEngineState.INIT_FAILED
        val availMb = availableRamMb()
        val estMb = resolved.candidate?.estimatedRamMb ?: 0
        if (availMb > 0L && estMb > 0 && availMb < estMb * 0.65) return OfflineEngineState.INSUFFICIENT_MEMORY
        return OfflineEngineState.MODEL_INSTALLED
    }

    fun availableRamMb(): Long {
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0L
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.availMem / (1024L * 1024L)
    }

    /** Switches the active local model, cleanly stopping the previous instance to free RAM. */
    fun switchActiveModel(modelId: String?): Boolean {
        synchronized(lock) {
            LocalModelCatalog.setActiveModelId(app, modelId)
            val resolved = resolveActiveModel()
            if (loadedModelPath != null && loadedModelPath != resolved.file.absolutePath) {
                stop("switched active model")
            }
            crashes = 0
            if (!isSupported()) {
                set(Status(Phase.NO_BINARY, "This build has no on-device runtime binary."))
            } else if (resolved.isInstalled) {
                set(Status(Phase.STOPPED, "Selected ${resolved.name}"))
            } else {
                set(Status(Phase.NO_MODEL, "Model ${resolved.name} is not downloaded yet."))
            }
            return resolved.isInstalled
        }
    }

    /** Stops the model server cleanly and releases the manual user-load owner token. */
    fun unload() {
        synchronized(lock) {
            owners.remove(manualOwnerToken)
            stop("user unloaded model")
        }
    }

    /** Marks the runtime as in use now, so the idle timer starts over. */
    fun touch() {
        lastUse = SystemClock.elapsedRealtime()
    }

    // ---- model download ----

    /**
     * Downloads the active/default model if missing. Returns at once; progress arrives through [onStatus].
     * On mobile data it waits for [allowMobileData] (the user's choice).
     */
    fun startDownloadIfNeeded(allowMobileData: Boolean) {
        if (hasModel()) {
            if (status.phase == Phase.NO_MODEL) set(Status(Phase.STOPPED, "Ready: ${activeModelName()}"))
            return
        }
        if (!Connectivity.isOnline(app)) {
            set(Status(Phase.NO_MODEL, "Connect to the internet to download the on-device model."))
            return
        }
        if (!allowMobileData && Connectivity.isMetered(app)) {
            set(Status(Phase.NO_MODEL, "The on-device model (about 1 GB) will download on Wi-Fi, or allow mobile data in Settings."))
            return
        }
        if (!downloadRunning.compareAndSet(false, true)) return
        Thread({
            try {
                downloadNow()
            } finally {
                downloadRunning.set(false)
            }
        }, "jarvis-model-download").apply { isDaemon = true }.start()
    }

    fun cancelDownload() {
        downloader?.cancel()
    }

    private fun downloadNow() {
        val resolved = resolveActiveModel()
        val urls = buildList {
            resolved.candidate?.downloadUrl?.takeIf { it.isNotBlank() }?.let { add(it) }
            if (resolved.candidate == null || resolved.candidate.id == DEFAULT_MODEL_ID) {
                RuntimeConfig.MODEL_URLS.forEach { if (it !in this) add(it) }
            }
        }
        if (urls.isEmpty()) {
            set(Status(Phase.NO_MODEL, "This model requires manual import or license acceptance in Model Hub."))
            return
        }
        val dest = resolved.file
        var lastReason = "unknown"
        for (url in urls) {
            val d = GgufDownloader(url, dest)
            downloader = d
            var lastPct = -1
            val result = d.download(
                onProgress = { done, total ->
                    val pct = if (total > 0) (done * 100 / total).toInt() else -1
                    if (pct != lastPct) {
                        lastPct = pct
                        set(Status(Phase.DOWNLOADING, "Downloading ${resolved.name}", pct))
                    }
                },
                onPhase = { p -> set(Status(Phase.DOWNLOADING, p, lastPct)) },
            )
            when (result) {
                is GgufDownloader.Result.Ok -> {
                    resolved.candidate?.let { LocalModelCatalog.setActiveModelId(app, it.id) }
                    set(Status(Phase.STOPPED, "Ready: ${resolved.name}"))
                    return
                }
                GgufDownloader.Result.Cancelled -> {
                    set(Status(Phase.NO_MODEL, "Download paused. It will resume where it stopped."))
                    return
                }
                is GgufDownloader.Result.Failed -> {
                    lastReason = result.reason
                    Log.w(TAG, "download from one source failed: ${result.reason}")
                    if (!result.retryable) break
                }
            }
        }
        set(Status(Phase.NO_MODEL, lastReason))
    }

    // ---- running the server ----

    /**
     * True once the server answers for the currently selected model.
     * Starts it (and waits up to [timeoutMs]) if it is not running.
     * Pass [explicitUserStart] = true from user actions like "Load Model" so the runtime attaches cleanly.
     */
    fun ensureRunning(timeoutMs: Long = START_WAIT_MS, explicitUserStart: Boolean = false): Boolean {
        touch()
        val bin = binary() ?: run {
            set(Status(Phase.NO_BINARY, "This build has no on-device runtime binary (${RuntimeConfig.BINARY})."))
            return false
        }
        val resolved = resolveActiveModel()
        if (!resolved.isInstalled) {
            val msg = if (resolved.file.isFile && !GgufDownloader.hasGgufHeader(resolved.file)) {
                "The selected file is not a valid GGUF model."
            } else {
                "No local model is installed. Download one from Offline Model Hub."
            }
            set(Status(Phase.NO_MODEL, msg))
            return false
        }
        // If another model was loaded earlier, restart cleanly with the newly selected one.
        val child: Process = synchronized(lock) {
            if (loadedModelPath != null && loadedModelPath != resolved.file.absolutePath && process?.isAlive == true) {
                stop("reloading for ${resolved.name}")
            }
            if (health() == ServerHealth.State.OK) {
                if (status.phase != Phase.RUNNING) set(Status(Phase.RUNNING, resolved.name))
                return true
            }
            if (explicitUserStart) owners.add(manualOwnerToken)
            if (owners.isEmpty()) {
                set(Status(Phase.STOPPED, "Model ready (${resolved.name}). Tap Load or send a prompt to start."))
                return false
            }
            if (RuntimePolicy.giveUp(crashes)) {
                set(Status(Phase.FAILED, "The on-device model keeps crashing. See ${logFile().name} in app files."))
                return false
            }
            process?.takeIf { it.isAlive } ?: spawn(bin, resolved) ?: return false
        }
        return waitUntilHealthy(child, timeoutMs, resolved.name)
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

    private fun spawn(bin: File, resolved: ResolvedModel): Process? {
        set(Status(Phase.STARTING, "Loading ${resolved.name}…"))
        socketFile?.delete()
        val socket = File(app.filesDir, "model-${UUID.randomUUID()}.sock")
        val ctxLen = (resolved.candidate?.contextLength ?: 4096).coerceAtMost(4096)
        val cmd = listOf(bin.path) + RuntimeConfig.args(
            resolved.file.path, socket.path, apiKey(), RuntimeConfig.threadsFor(Runtime.getRuntime().availableProcessors()), ctxLen,
        )
        return try {
            val pb = ProcessBuilder(cmd).redirectErrorStream(true).directory(app.filesDir)
            pb.environment()["LD_LIBRARY_PATH"] = app.applicationInfo.nativeLibraryDir
            val p = pb.start()
            socketFile = socket
            loadedModelPath = resolved.file.absolutePath
            process = p
            drainToLog(p)
            startSupervisor()
            p
        } catch (e: Exception) {
            Log.e(TAG, "could not start the on-device runtime", e)
            crashes++
            set(Status(Phase.FAILED, "Could not start ${resolved.name}: ${e.message}"))
            null
        }
    }

    private fun waitUntilHealthy(child: Process, timeoutMs: Long, modelName: String): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        try {
            while (SystemClock.elapsedRealtime() < deadline) {
                if (process !== child) return false
                if (health() == ServerHealth.State.OK) {
                    if (process !== child) return false
                    crashes = 0
                    set(Status(Phase.RUNNING, modelName))
                    return true
                }
                if (process?.isAlive != true) {
                    crashes++
                    set(Status(Phase.FAILED, "$modelName stopped while starting. ${lastLogLine()}"))
                    return false
                }
                Thread.sleep(300)
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        set(Status(Phase.STARTING, "Still loading $modelName…"))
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
                                val bin = binary()
                                val resolved = resolveActiveModel()
                                if (bin != null && resolved.isInstalled && process?.isAlive != true) {
                                    spawn(bin, resolved)
                                }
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
            loadedModelPath = null
            socketFile?.delete()
            socketFile = null
            client.connectionPool.evictAll()
            if (status.phase != Phase.DOWNLOADING) {
                set(Status(if (!isSupported()) Phase.NO_BINARY else if (hasModel()) Phase.STOPPED else Phase.NO_MODEL))
            }
        }
    }

    // ---- bookkeeping ----

    fun logFile() = File(app.filesDir, "llama.log")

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
        const val DEFAULT_MODEL_ID = "qwen2.5-1.5b"

        @android.annotation.SuppressLint("StaticFieldLeak") // Holds applicationContext only
        @Volatile private var instance: EmbeddedRuntime? = null

        fun get(context: Context): EmbeddedRuntime {
            val appCtx = context.applicationContext
            val existing = instance
            if (existing != null && existing.app === appCtx) return existing
            return synchronized(this) {
                val again = instance
                if (again != null && again.app === appCtx) again
                else EmbeddedRuntime(appCtx).also { instance = it }
            }
        }
    }
}

