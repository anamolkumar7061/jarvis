package com.jarvis.assistant.ai

import android.content.Context
import android.os.SystemClock
import com.jarvis.assistant.ModelProfile
import com.jarvis.assistant.Settings
import com.jarvis.assistant.memory.MemoryStore
import com.jarvis.assistant.runtime.EmbeddedRuntime
import com.jarvis.assistant.runtime.RuntimeConfig
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Online / offline / automatic routing between cloud providers and the local model, with a circuit breaker so a dead
 * provider is skipped instead of waited on, and with the local server started on demand.
 */
class AiRouter(
    private val context: Context,
    private val settings: Settings,
    private val server: LocalServerManager,
    private val memory: () -> MemoryStore?,
    private val runtime: EmbeddedRuntime? = null,
) : ModelGate {
    private val breaker = CircuitBreaker(SystemClock::elapsedRealtime)
    private val startingInBackground = AtomicBoolean(false)

    /** The model server that ships inside the app, as a profile. It is tried before the user's own local profiles. */
    private fun builtin(): ModelProfile? {
        val rt = runtime ?: return null
        if (!settings.embeddedRuntimeEnabled || !rt.isSupported()) return null
        val modelName = rt.activeModelName()
        val modelId = rt.activeModelId() ?: RuntimeConfig.MODEL_NAME
        return ModelProfile(
            id = RuntimeConfig.BUILTIN_PROFILE_ID,
            name = "On-device $modelName",
            providerId = "custom",
            baseUrl = rt.baseUrl(),
            apiKey = rt.apiKey(),
            model = modelId,
            effort = "",
            runtimeClient = rt.client,
        )
    }

    override fun plan(task: String, kind: TaskKind): List<ModelProfile> {
        val embedded = builtin()
        if (settings.aiMode == AiMode.OFFLINE) {
            // Strict offline privacy boundary: only the embedded on-device runtime is permitted.
            return listOfNotNull(embedded)
        }
        val saved = settings.modelsInOrder().filter { it.id != RuntimeConfig.BUILTIN_PROFILE_ID }
        val limitedSaved = if (settings.fallbackEnabled) saved else saved.take(1)
        val all = listOfNotNull(embedded) + limitedSaved
        val byId = all.associateBy { it.id }
        val candidates = all.map { Candidate(it.id, Endpoints.isLocal(it.baseUrl)) }
        val ordered = RoutePolicy.order(candidates, settings.aiMode, Connectivity.isOnline(context), kind, task, breaker)
        return ordered.mapNotNull { byId[it.id] }
    }

    override fun ready(profile: ModelProfile, hasAlternative: Boolean, status: (String) -> Unit): Boolean {
        if (profile.runtimeClient != null) return builtinReady(hasAlternative, status)
        if (settings.aiMode == AiMode.OFFLINE) {
            status("External and saved servers are blocked while Offline Mode is enabled.")
            return false
        }
        val isLoopback = Endpoints.isLoopback(profile.baseUrl)
        if (!isLoopback && !Endpoints.secure(profile.toConfig().baseUrl)) {
            status("This model needs a trusted HTTPS address.")
            return false
        }
        if (!isLoopback) return true
        if (profile.providerId == "openjarvis") {
            if (server.health(profile.baseUrl) == ServerHealth.State.OK) return true
            status("OpenJarvis is not running at this address. Start its API server, then try again.")
            return false
        }
        return server.prepare(profile.baseUrl, hasAlternative, status)
    }

    override fun report(profile: ModelProfile, ok: Boolean) {
        if (ok) breaker.success(profile.id) else breaker.failure(profile.id)
    }

    override fun memoryContext(task: String, profile: ModelProfile): String = try {
        memory()?.promptContext(task, profile.runtimeClient != null, settings.shareMemoryWithCloud).orEmpty()
    } catch (_: RuntimeException) {
        ""
    }

    private fun builtinReady(hasAlternative: Boolean, status: (String) -> Unit): Boolean {
        val rt = runtime ?: return false
        if (!rt.hasModel()) {
            if (settings.aiMode == AiMode.OFFLINE) {
                status("Download a local model in Offline Model Hub to use Offline Mode.")
                return false
            }
            // Only download it unasked when it is the only brain Jarvis has; as a fallback it waits until it is wanted.
            if (!hasCloudModel()) {
                rt.startDownloadIfNeeded(settings.downloadModelOnMobile)
                status(rt.status.detail.ifBlank { "The on-device model is still downloading." })
            }
            return false
        }
        if (rt.health() == ServerHealth.State.OK) { rt.touch(); return true }
        if (hasAlternative) {
            // Another model can answer now; bring this one up in the background for the next question.
            if (startingInBackground.compareAndSet(false, true)) {
                Thread({ try { rt.ensureRunning() } finally { startingInBackground.set(false) } }, "jarvis-runtime-start")
                    .apply { isDaemon = true }.start()
            }
            return false
        }
        status("Starting ${rt.activeModelName()}…")
        return rt.ensureRunning(explicitUserStart = settings.aiMode == AiMode.OFFLINE)
    }

    /** True when a cloud model is saved, so the on-device model is only a fallback. */
    fun hasCloudModel(): Boolean =
        settings.modelsInOrder().any { it.id != RuntimeConfig.BUILTIN_PROFILE_ID && !Endpoints.isLocal(it.baseUrl) }

    /** Whether the on-device model is the one that will answer first, so loading it ahead of time pays off. */
    fun localFirst(): Boolean = settings.aiMode == AiMode.OFFLINE || !Connectivity.isOnline(context) || !hasCloudModel()

    /** Why the local model could not be used, for the spoken or shown error message. */
    fun localFailureHint(): String {
        val rt = runtime
        if (rt != null) {
            if (!rt.isSupported()) {
                return "This build does not include the native on-device runtime binary (libllama_server.so)."
            }
            val d = rt.status.detail
            if (d.isNotBlank()) return d
            return rt.engineState().label
        }
        return server.explainFailure()
    }
}
