package com.jarvis.assistant.runtime

/** Controlled execution modes supported by the Jarvis Agent Runtime Manager. */
enum class ExecutionMode(val id: String, val title: String, val subtitle: String, val requiresRoot: Boolean) {
    NON_ROOT_EMBEDDED(
        "non_root_embedded",
        "Embedded Agent Runtime (Non-Root)",
        "Runs inside Jarvis on localhost with Tool Registry, MCP & online models. Works on all Android 8+ devices.",
        false,
    ),
    OPENCODE_BRIDGE(
        "opencode_bridge",
        "OpenCode Bridge (Non-Root / Termux)",
        "Downloads & verifies official OpenCode linux-arm64 archive and bridges to `opencode serve` on localhost.",
        false,
    ),
    ROOT_LINUX(
        "root_linux",
        "Advanced Root Linux Mode",
        "Optional isolated Linux environment for rooted devices. Never requested unless you tap Request Root.",
        true,
    );

    companion object {
        fun fromId(id: String?): ExecutionMode = entries.firstOrNull { it.id == id } ?: NON_ROOT_EMBEDDED
    }
}

/** Genuine runtime setup/installation lifecycle stages (never simulated). */
enum class InstallStage(val label: String) {
    IDLE("Ready"),
    CHECKING("Checking compatibility & releases…"),
    DOWNLOADING("Downloading runtime…"),
    PAUSED("Download paused"),
    VERIFYING("Verifying SHA-256 checksum…"),
    EXTRACTING("Extracting into private storage…"),
    CONFIGURING("Configuring runtime & launcher…"),
    STARTING("Starting local agent server…"),
    HEALTH_CHECK("Verifying server health…"),
    READY("Installed & healthy"),
    FAILED("Setup failed"),
}

/** Metadata parsed from official GitHub Releases API (`anomalyco/opencode`). */
data class RuntimeRelease(
    val tagName: String,
    val version: String,
    val assetName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val expectedSha256: String?,
    val releasePageUrl: String,
    val notes: String = "",
)

/** Real byte-level progress emitted by the resumable downloader & installer. */
data class DownloadProgress(
    val stage: InstallStage,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val bytesPerSecond: Long = 0L,
    val etaSeconds: Long? = null,
    val message: String = stage.label,
    val error: String? = null,
) {
    val percent: Int
        get() = if (totalBytes > 0L) ((bytesDownloaded * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
}

/** Persisted snapshot of installed runtime metadata and health state. */
data class RuntimeSnapshot(
    val activeMode: ExecutionMode,
    val installedVersion: String?,
    val previousVersion: String?,
    val embeddedVersion: String,
    val opencodeInstalledPath: String?,
    val sha256Verified: Boolean,
    val serverHost: String,
    val serverPort: Int,
    val serverRunning: Boolean,
    val serverHealthy: Boolean,
    val rootAccessGranted: Boolean,
    val lastCheckedMs: Long,
    val lastError: String?,
    val logs: List<String>,
)
