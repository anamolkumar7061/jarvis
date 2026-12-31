package com.jarvis.assistant.runtime

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Process-scoped bounded download queue for offline GGUF models.
 * Prevents duplicate concurrent writes to the same file, enforces configurable max concurrency
 * (default 1, max 2), throttles UI progress updates (>=250 ms), distinguishes Pause vs Cancel,
 * and persists download history locally.
 */
class ModelDownloadQueue private constructor(context: Context) {

    enum class State { QUEUED, DOWNLOADING, PAUSED, VERIFYING, COMPLETED, CANCELLED, FAILED }

    data class ItemSnapshot(
        val modelId: String,
        val state: State,
        val phase: String = "",
        val percent: Int = 0,
        val doneBytes: Long = 0L,
        val totalBytes: Long = 0L,
        val bytesPerSecond: Long = 0L,
        val etaSeconds: Long = -1L,
        val supportsRange: Boolean = false,
        val errorMessage: String = "",
    )

    data class HistoryEntry(
        val modelId: String,
        val modelName: String,
        val outcome: String,
        val bytes: Long,
        val timestampMs: Long,
        val note: String = "",
    )

    private val app = context.applicationContext
    private val modelsDir: File get() = LocalModelCatalog.modelsDir(app)
    private val historyFile: File get() = File(app.filesDir, HISTORY_FILE_NAME)

    private val maxConcurrent = AtomicInteger(1)
    private val activeCount = AtomicInteger(0)
    private val worker = Executors.newFixedThreadPool(2) { r ->
        Thread(r, "jarvis-model-queue").apply { isDaemon = true }
    }

    private val lock = Any()
    private val pendingQueue = ArrayDeque<LocalModelCandidate>()
    private val activeDownloaders = ConcurrentHashMap<String, GgufDownloader>()
    private val snapshots = ConcurrentHashMap<String, ItemSnapshot>()
    private val listeners = CopyOnWriteArrayList<(String, ItemSnapshot) -> Unit>()
    private val lastEmitNs = ConcurrentHashMap<String, Long>()

    fun addListener(listener: (String, ItemSnapshot) -> Unit) {
        listeners.addIfAbsent(listener)
    }

    fun removeListener(listener: (String, ItemSnapshot) -> Unit) {
        listeners.remove(listener)
    }

    fun setMaxConcurrent(max: Int) {
        maxConcurrent.set(max.coerceIn(1, 2))
        drainQueue()
    }

    fun getMaxConcurrent(): Int = maxConcurrent.get()

    fun snapshot(modelId: String): ItemSnapshot? = snapshots[modelId]

    fun allSnapshots(): Map<String, ItemSnapshot> = snapshots.toMap()

    fun activeOrQueuedCount(): Int =
        snapshots.values.count { it.state == State.QUEUED || it.state == State.DOWNLOADING || it.state == State.VERIFYING }

    fun enqueue(model: LocalModelCandidate): Boolean {
        if (model.downloadUrl.isNullOrBlank()) return false
        synchronized(lock) {
            if (activeDownloaders.containsKey(model.id)) return false
            if (pendingQueue.any { it.id == model.id }) return false
            pendingQueue.addLast(model)
            emit(
                ItemSnapshot(
                    modelId = model.id,
                    state = State.QUEUED,
                    phase = "Queued",
                ),
                force = true,
            )
        }
        drainQueue()
        return true
    }

    /** Pauses the download while keeping the `.part` file for HTTP Range resume. */
    fun pause(modelId: String) {
        synchronized(lock) {
            pendingQueue.removeAll { it.id == modelId }
        }
        activeDownloaders[modelId]?.cancel()
        val prev = snapshots[modelId]
        emit(
            ItemSnapshot(
                modelId = modelId,
                state = State.PAUSED,
                phase = "Paused (resumable)",
                percent = prev?.percent ?: 0,
                doneBytes = prev?.doneBytes ?: 0L,
                totalBytes = prev?.totalBytes ?: 0L,
                supportsRange = prev?.supportsRange ?: true,
            ),
            force = true,
        )
    }

    /** Cancels the download and deletes any partial `.part` file. */
    fun cancelAndRemovePartial(model: LocalModelCandidate) {
        synchronized(lock) {
            pendingQueue.removeAll { it.id == model.id }
        }
        val active = activeDownloaders[model.id]
        if (active != null) {
            active.cancelAndDeletePartial()
        } else {
            File(model.fileIn(modelsDir).path + ".part").delete()
        }
        emit(ItemSnapshot(model.id, State.CANCELLED, phase = "Cancelled"), force = true)
        recordHistory(model.id, model.name, "CANCELLED", 0L, "Partial download deleted")
    }

    fun deleteModel(model: LocalModelCandidate): Boolean {
        cancelAndRemovePartial(model)
        val f = model.fileIn(modelsDir)
        val ok = File(f.path + ".ok")
        val part = File(f.path + ".part")
        part.delete()
        ok.delete()
        val deleted = !f.exists() || f.delete()
        snapshots.remove(model.id)
        if (LocalModelCatalog.getActiveModelId(app) == model.id) {
            EmbeddedRuntime.get(app).switchActiveModel(null)
        }
        return deleted
    }

    fun verifyModel(model: LocalModelCandidate): Pair<Boolean, String> {
        val f = model.fileIn(modelsDir)
        if (!f.isFile) return false to "Model file is missing."
        if (!GgufDownloader.hasGgufHeader(f)) return false to "Invalid file header (not a GGUF file)."
        val marker = File(f.path + ".ok")
        if (!marker.isFile || marker.readText().trim() != "${f.length()}") {
            return false to "Verification marker missing or size mismatch."
        }
        val expectedSha = model.expectedSha256?.takeIf { it.length == 64 }
        if (expectedSha != null) {
            val actual = GgufDownloader.sha256Of(f)
            if (!actual.equals(expectedSha, ignoreCase = true)) {
                return false to "SHA-256 mismatch detected."
            }
        }
        return true to "Verified GGUF (${f.length() / (1024L * 1024L)} MB)"
    }

    fun history(limit: Int = 20): List<HistoryEntry> {
        val raw = runCatching { if (historyFile.isFile) historyFile.readText() else "" }.getOrDefault("")
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<HistoryEntry>(arr.length())
            for (i in 0 until minOf(arr.length(), limit)) {
                val o = arr.optJSONObject(i) ?: continue
                list += HistoryEntry(
                    modelId = o.optString("modelId"),
                    modelName = o.optString("modelName"),
                    outcome = o.optString("outcome"),
                    bytes = o.optLong("bytes"),
                    timestampMs = o.optLong("timestampMs"),
                    note = o.optString("note"),
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun drainQueue() {
        while (activeCount.get() < maxConcurrent.get()) {
            val next = synchronized(lock) {
                if (pendingQueue.isEmpty()) null else pendingQueue.removeFirst()
            } ?: return
            activeCount.incrementAndGet()
            worker.execute {
                try {
                    runOne(next)
                } finally {
                    activeCount.decrementAndGet()
                    activeDownloaders.remove(next.id)
                    drainQueue()
                }
            }
        }
    }

    private fun runOne(model: LocalModelCandidate) {
        val url = model.downloadUrl ?: return
        val dest = model.fileIn(modelsDir)
        val dl = GgufDownloader(url = url, dest = dest, expectedSha256 = model.expectedSha256)
        activeDownloaders[model.id] = dl
        emit(ItemSnapshot(model.id, State.DOWNLOADING, phase = "Connecting…"), force = true)
        val result = dl.download(
            onPhase = { phase ->
                val state = if (phase.equals("Verifying", ignoreCase = true)) State.VERIFYING else State.DOWNLOADING
                val prev = snapshots[model.id]
                emit(
                    ItemSnapshot(
                        modelId = model.id,
                        state = state,
                        phase = phase,
                        percent = prev?.percent ?: 0,
                        doneBytes = prev?.doneBytes ?: 0L,
                        totalBytes = prev?.totalBytes ?: 0L,
                        bytesPerSecond = prev?.bytesPerSecond ?: 0L,
                        etaSeconds = prev?.etaSeconds ?: -1L,
                        supportsRange = prev?.supportsRange ?: false,
                    ),
                    force = state == State.VERIFYING,
                )
            },
            onMetrics = { m ->
                emit(
                    ItemSnapshot(
                        modelId = model.id,
                        state = if (m.done >= m.total && m.total > 0L) State.VERIFYING else State.DOWNLOADING,
                        phase = if (m.done >= m.total && m.total > 0L) "Verifying" else "Downloading",
                        percent = m.percent,
                        doneBytes = m.done,
                        totalBytes = m.total,
                        bytesPerSecond = m.bytesPerSecond,
                        etaSeconds = m.etaSeconds,
                        supportsRange = m.supportsRange,
                    ),
                    force = m.done >= m.total,
                )
            },
        )
        when (result) {
            is GgufDownloader.Result.Ok -> {
                emit(
                    ItemSnapshot(
                        modelId = model.id,
                        state = State.COMPLETED,
                        phase = if (result.alreadyPresent) "Already installed" else "Verified & ready",
                        percent = 100,
                        doneBytes = result.file.length(),
                        totalBytes = result.file.length(),
                    ),
                    force = true,
                )
                recordHistory(model.id, model.name, "COMPLETED", result.file.length(), if (result.alreadyPresent) "Already present" else "Verified GGUF")
            }
            GgufDownloader.Result.Cancelled -> {
                val partExists = File(dest.path + ".part").isFile
                if (partExists) {
                    val prev = snapshots[model.id]
                    emit(
                        ItemSnapshot(
                            modelId = model.id,
                            state = State.PAUSED,
                            phase = "Paused (resumable)",
                            percent = prev?.percent ?: 0,
                            doneBytes = prev?.doneBytes ?: 0L,
                            totalBytes = prev?.totalBytes ?: 0L,
                            supportsRange = prev?.supportsRange ?: true,
                        ),
                        force = true,
                    )
                } else {
                    emit(ItemSnapshot(model.id, State.CANCELLED, phase = "Cancelled"), force = true)
                }
            }
            is GgufDownloader.Result.Failed -> {
                emit(
                    ItemSnapshot(
                        modelId = model.id,
                        state = State.FAILED,
                        phase = "Failed",
                        errorMessage = result.reason,
                    ),
                    force = true,
                )
                recordHistory(model.id, model.name, "FAILED", 0L, result.reason)
            }
        }
    }

    private fun emit(snapshot: ItemSnapshot, force: Boolean) {
        snapshots[snapshot.modelId] = snapshot
        val now = System.nanoTime()
        val last = lastEmitNs[snapshot.modelId] ?: 0L
        if (!force && (now - last) < THROTTLE_NS) return
        lastEmitNs[snapshot.modelId] = now
        listeners.forEach { it(snapshot.modelId, snapshot) }
    }

    private fun recordHistory(modelId: String, modelName: String, outcome: String, bytes: Long, note: String) {
        runCatching {
            val current = history(limit = MAX_HISTORY - 1)
            val arr = JSONArray()
            arr.put(JSONObject().apply {
                put("modelId", modelId)
                put("modelName", modelName)
                put("outcome", outcome)
                put("bytes", bytes)
                put("timestampMs", System.currentTimeMillis())
                put("note", note.take(180))
            })
            current.forEach { e ->
                arr.put(JSONObject().apply {
                    put("modelId", e.modelId)
                    put("modelName", e.modelName)
                    put("outcome", e.outcome)
                    put("bytes", e.bytes)
                    put("timestampMs", e.timestampMs)
                    put("note", e.note)
                })
            }
            historyFile.writeText(arr.toString())
        }
    }

    companion object {
        private const val HISTORY_FILE_NAME = "model_download_history.json"
        private const val MAX_HISTORY = 30
        private const val THROTTLE_NS = 250_000_000L // >=250ms UI progress throttle

        @android.annotation.SuppressLint("StaticFieldLeak")
        @Volatile private var instance: ModelDownloadQueue? = null

        fun get(context: Context): ModelDownloadQueue {
            val appCtx = context.applicationContext
            val existing = instance
            if (existing != null && existing.app === appCtx) return existing
            return synchronized(this) {
                val again = instance
                if (again != null && again.app === appCtx) again
                else ModelDownloadQueue(appCtx).also { instance = it }
            }
        }
    }
}
