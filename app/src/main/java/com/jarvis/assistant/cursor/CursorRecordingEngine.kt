package com.jarvis.assistant.cursor

import android.content.Context
import com.jarvis.assistant.cursor.intelligence.CursorTargetNode
import com.jarvis.assistant.cursor.intelligence.CursorTargetType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

enum class RecordingStatus(val label: String) {
    IDLE("Idle"),
    RECORDING("Recording"),
    PAUSED("Paused"),
    STOPPED("Stopped"),
}

data class RecordedStep(
    val stepIndex: Int,
    val taskId: String,
    val cursorId: String,
    val actionType: CursorActionState,
    val targetLabel: String,
    val targetType: CursorTargetType,
    val resourceId: String,
    val className: String,
    val parentSignature: String,
    val packageName: String,
    val screenSignature: String,
    val normalizedX: Float,
    val normalizedY: Float,
    val resultOk: Boolean,
    val verifiedSuccess: Boolean,
    val durationMs: Long,
    val timestampMs: Long = System.currentTimeMillis(),
    val sensitiveRedacted: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("stepIndex", stepIndex)
        .put("taskId", taskId)
        .put("cursorId", cursorId)
        .put("actionType", actionType.name)
        .put("targetLabel", targetLabel)
        .put("targetType", targetType.name)
        .put("resourceId", resourceId)
        .put("className", className)
        .put("parentSignature", parentSignature)
        .put("packageName", packageName)
        .put("screenSignature", screenSignature)
        .put("normalizedX", normalizedX.toDouble())
        .put("normalizedY", normalizedY.toDouble())
        .put("resultOk", resultOk)
        .put("verifiedSuccess", verifiedSuccess)
        .put("durationMs", durationMs)
        .put("timestampMs", timestampMs)
        .put("sensitiveRedacted", sensitiveRedacted)

    companion object {
        fun fromJson(o: JSONObject): RecordedStep = RecordedStep(
            stepIndex = o.optInt("stepIndex", 0),
            taskId = o.optString("taskId", ""),
            cursorId = o.optString("cursorId", "cursor-0"),
            actionType = runCatching { CursorActionState.valueOf(o.optString("actionType")) }
                .getOrDefault(CursorActionState.CLICKING),
            targetLabel = o.optString("targetLabel", ""),
            targetType = runCatching { CursorTargetType.valueOf(o.optString("targetType")) }
                .getOrDefault(CursorTargetType.BUTTON),
            resourceId = o.optString("resourceId", ""),
            className = o.optString("className", ""),
            parentSignature = o.optString("parentSignature", ""),
            packageName = o.optString("packageName", ""),
            screenSignature = o.optString("screenSignature", ""),
            normalizedX = o.optDouble("normalizedX", 0.5).toFloat().coerceIn(0f, 1f),
            normalizedY = o.optDouble("normalizedY", 0.5).toFloat().coerceIn(0f, 1f),
            resultOk = o.optBoolean("resultOk", true),
            verifiedSuccess = o.optBoolean("verifiedSuccess", true),
            durationMs = o.optLong("durationMs", 0L),
            timestampMs = o.optLong("timestampMs", 0L),
            sensitiveRedacted = o.optBoolean("sensitiveRedacted", false),
        )
    }
}

data class CursorRecording(
    val recordingId: String,
    val name: String,
    val taskId: String,
    val appPackage: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val totalDurationMs: Long,
    val status: RecordingStatus,
    val steps: List<RecordedStep>,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("recordingId", recordingId)
        .put("name", name)
        .put("taskId", taskId)
        .put("appPackage", appPackage)
        .put("createdAtMs", createdAtMs)
        .put("updatedAtMs", updatedAtMs)
        .put("totalDurationMs", totalDurationMs)
        .put("status", status.name)
        .put("steps", JSONArray(steps.map { it.toJson() }))

    companion object {
        fun fromJson(o: JSONObject): CursorRecording {
            val arr = o.optJSONArray("steps") ?: JSONArray()
            val steps = (0 until arr.length()).mapNotNull { idx ->
                arr.optJSONObject(idx)?.let { RecordedStep.fromJson(it) }
            }
            return CursorRecording(
                recordingId = o.optString("recordingId", "REC-0"),
                name = o.optString("name", "Untitled Recording"),
                taskId = o.optString("taskId", ""),
                appPackage = o.optString("appPackage", ""),
                createdAtMs = o.optLong("createdAtMs", 0L),
                updatedAtMs = o.optLong("updatedAtMs", 0L),
                totalDurationMs = o.optLong("totalDurationMs", 0L),
                status = runCatching { RecordingStatus.valueOf(o.optString("status")) }
                    .getOrDefault(RecordingStatus.STOPPED),
                steps = steps,
            )
        }
    }
}

/**
 * PART C — Privacy-Safe Cursor Recording System.
 * - Strictly user-controlled Start / Pause / Resume / Stop / Save / Delete / Export / Import.
 * - Never captures passwords, OTPs, PINs, card numbers, private messages, or sensitive screens.
 */
class CursorRecordingEngine(context: Context? = null) {

    private val storageFile: File? = context?.applicationContext?.filesDir?.let { File(it, FILE_NAME) }
    private val seq = AtomicInteger(1)
    private val recordings = LinkedHashMap<String, CursorRecording>()

    @Volatile
    var status: RecordingStatus = RecordingStatus.IDLE
        private set

    private var activeId: String? = null
    private var activeName: String = ""
    private var activeTaskId: String = ""
    private var activePackage: String = ""
    private var activeStartedAtMs: Long = 0L
    private val activeSteps = ArrayList<RecordedStep>()

    init {
        loadFromDisk()
    }

    @Synchronized
    fun startRecording(
        name: String,
        taskId: String = "manual",
        appPackage: String = "",
    ): CursorRecording {
        val now = System.currentTimeMillis()
        val id = "REC-${seq.getAndIncrement()}-${now % 10000}"
        activeId = id
        activeName = name.trim().take(48).ifBlank { "Cursor Flow ${recordings.size + 1}" }
        activeTaskId = taskId
        activePackage = appPackage
        activeStartedAtMs = now
        activeSteps.clear()
        status = RecordingStatus.RECORDING
        return activeDraftSnapshot()
    }

    @Synchronized
    fun pauseRecording(): Boolean {
        if (status != RecordingStatus.RECORDING) return false
        status = RecordingStatus.PAUSED
        return true
    }

    @Synchronized
    fun resumeRecording(): Boolean {
        if (status != RecordingStatus.PAUSED) return false
        status = RecordingStatus.RECORDING
        return true
    }

    /**
     * Records a single semantic step ONLY when actively [RecordingStatus.RECORDING].
     * Redacts passwords, OTPs, private messages, or sensitive nodes whenever detected.
     */
    @Synchronized
    fun recordStep(
        taskId: String,
        cursorId: String,
        actionType: CursorActionState,
        target: CursorTargetNode?,
        packageName: String,
        screenSignature: String,
        normalizedX: Float,
        normalizedY: Float,
        resultOk: Boolean,
        verifiedSuccess: Boolean,
        durationMs: Long = 0L,
        strictPrivacy: Boolean = true,
        screenIsSensitive: Boolean = false,
    ): RecordedStep? {
        if (status != RecordingStatus.RECORDING) return null

        val rawLabel = target?.primaryText.orEmpty()
        val rawRes = target?.resourceId.orEmpty()
        val rawClass = target?.className.orEmpty()
        val sensitiveDetected = screenIsSensitive ||
            (target?.isSensitive == true) ||
            isSensitiveContent(rawLabel, rawRes, rawClass, packageName)

        if (sensitiveDetected && strictPrivacy) {
            val redacted = RecordedStep(
                stepIndex = activeSteps.size,
                taskId = taskId,
                cursorId = cursorId,
                actionType = actionType,
                targetLabel = REDACTED_LABEL,
                targetType = target?.targetType ?: CursorTargetType.TEXT_FIELD,
                resourceId = "",
                className = "",
                parentSignature = "",
                packageName = packageName,
                screenSignature = screenSignature,
                normalizedX = normalizedX.coerceIn(0f, 1f),
                normalizedY = normalizedY.coerceIn(0f, 1f),
                resultOk = resultOk,
                verifiedSuccess = verifiedSuccess,
                durationMs = durationMs.coerceAtLeast(0L),
                sensitiveRedacted = true,
            )
            activeSteps.add(redacted)
            return redacted
        }

        if (activePackage.isBlank() && packageName.isNotBlank()) {
            activePackage = packageName
        }

        val step = RecordedStep(
            stepIndex = activeSteps.size,
            taskId = taskId,
            cursorId = cursorId,
            actionType = actionType,
            targetLabel = sanitizeLabel(rawLabel),
            targetType = target?.targetType ?: CursorTargetType.BUTTON,
            resourceId = rawRes.take(80),
            className = rawClass.take(80),
            parentSignature = target?.parentSignature.orEmpty().take(80),
            packageName = packageName,
            screenSignature = screenSignature,
            normalizedX = normalizedX.coerceIn(0f, 1f),
            normalizedY = normalizedY.coerceIn(0f, 1f),
            resultOk = resultOk,
            verifiedSuccess = verifiedSuccess,
            durationMs = durationMs.coerceAtLeast(0L),
            sensitiveRedacted = false,
        )
        activeSteps.add(step)
        return step
    }

    @Synchronized
    fun stopRecording(saveImmediately: Boolean = true): CursorRecording? {
        if (status != RecordingStatus.RECORDING && status != RecordingStatus.PAUSED) return null
        val finished = activeDraftSnapshot().copy(
            status = RecordingStatus.STOPPED,
            updatedAtMs = System.currentTimeMillis(),
            totalDurationMs = (System.currentTimeMillis() - activeStartedAtMs).coerceAtLeast(0L),
        )
        status = RecordingStatus.IDLE
        activeId = null
        activeSteps.clear()
        if (saveImmediately) {
            recordings[finished.recordingId] = finished
            persistToDisk()
        }
        return finished
    }

    @Synchronized
    fun saveRecording(recording: CursorRecording): CursorRecording {
        val clean = recording.copy(
            updatedAtMs = System.currentTimeMillis(),
            status = RecordingStatus.STOPPED,
        )
        recordings[clean.recordingId] = clean
        persistToDisk()
        return clean
    }

    @Synchronized
    fun deleteRecording(recordingId: String): Boolean {
        val removed = recordings.remove(recordingId) != null
        if (removed) persistToDisk()
        return removed
    }

    @Synchronized
    fun listRecordings(): List<CursorRecording> =
        recordings.values.sortedByDescending { it.updatedAtMs }

    @Synchronized
    fun getRecording(recordingId: String): CursorRecording? = recordings[recordingId]

    @Synchronized
    fun currentActiveRecording(): CursorRecording? =
        if (status == RecordingStatus.RECORDING || status == RecordingStatus.PAUSED) activeDraftSnapshot() else null

    @Synchronized
    fun exportRecordingJson(recordingId: String): String? =
        recordings[recordingId]?.toJson()?.toString(2)

    @Synchronized
    fun exportAllJson(): String =
        JSONArray(listRecordings().map { it.toJson() }).toString(2)

    @Synchronized
    fun importRecordingJson(rawJson: String): CursorRecording? = runCatching {
        val obj = JSONObject(rawJson)
        val parsed = CursorRecording.fromJson(obj)
        // Re-apply privacy sanitization upon import so untrusted files cannot inject sensitive secrets.
        val sanitizedSteps = parsed.steps.mapIndexed { idx, s ->
            val bad = s.sensitiveRedacted || isSensitiveContent(s.targetLabel, s.resourceId, s.className, s.packageName)
            if (bad) {
                s.copy(
                    stepIndex = idx,
                    targetLabel = REDACTED_LABEL,
                    resourceId = "",
                    className = "",
                    parentSignature = "",
                    sensitiveRedacted = true,
                )
            } else {
                s.copy(stepIndex = idx, targetLabel = sanitizeLabel(s.targetLabel))
            }
        }
        val cleanId = if (parsed.recordingId.isBlank() || parsed.recordingId in recordings) {
            "REC-IMP-${seq.getAndIncrement()}"
        } else parsed.recordingId
        val safe = parsed.copy(
            recordingId = cleanId,
            status = RecordingStatus.STOPPED,
            updatedAtMs = System.currentTimeMillis(),
            steps = sanitizedSteps,
        )
        recordings[safe.recordingId] = safe
        persistToDisk()
        safe
    }.getOrNull()

    private fun activeDraftSnapshot(): CursorRecording = CursorRecording(
        recordingId = activeId ?: "REC-DRAFT",
        name = activeName.ifBlank { "Active Recording" },
        taskId = activeTaskId,
        appPackage = activePackage,
        createdAtMs = activeStartedAtMs,
        updatedAtMs = System.currentTimeMillis(),
        totalDurationMs = (System.currentTimeMillis() - activeStartedAtMs).coerceAtLeast(0L),
        status = status,
        steps = activeSteps.toList(),
    )

    private fun loadFromDisk() {
        val f = storageFile ?: return
        if (!f.exists() || !f.isFile) return
        runCatching {
            val arr = JSONArray(f.readText())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val rec = CursorRecording.fromJson(obj)
                recordings[rec.recordingId] = rec
            }
        }
    }

    private fun persistToDisk() {
        val f = storageFile ?: return
        runCatching {
            f.parentFile?.mkdirs()
            val list = listRecordings().take(MAX_RECORDINGS)
            f.writeText(JSONArray(list.map { it.toJson() }).toString())
        }
    }

    companion object {
        private const val FILE_NAME = "cursor_recordings.json"
        private const val MAX_RECORDINGS = 50
        const val REDACTED_LABEL = "[REDACTED_SENSITIVE]"

        private val SENSITIVE_KEYWORDS = Regex(
            "(password|passcode|otp|one.?time|pin\\b|cvv|card.?number|ssn|aadhaar|secret|token|private.?message|chat.?body|bank|upi.?pin|mpin)",
            RegexOption.IGNORE_CASE,
        )

        private val SENSITIVE_PACKAGES = setOf(
            "com.android.settings.password",
            "com.google.android.apps.walletnfcrel",
        )

        fun isSensitiveContent(
            label: String,
            resourceId: String,
            className: String,
            packageName: String,
        ): Boolean {
            if (packageName in SENSITIVE_PACKAGES) return true
            if (SENSITIVE_KEYWORDS.containsMatchIn(label)) return true
            if (SENSITIVE_KEYWORDS.containsMatchIn(resourceId)) return true
            if (className.contains("Password", ignoreCase = true)) return true
            return false
        }

        private fun sanitizeLabel(raw: String): String =
            raw.replace(Regex("[\\r\\n\\t]+"), " ").trim().take(48)
    }
}
