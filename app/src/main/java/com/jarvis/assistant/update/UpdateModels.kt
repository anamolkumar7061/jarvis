package com.jarvis.assistant.update

/**
 * Strongly-typed models for the Jarvis GitHub Releases APK update pipeline.
 */
enum class UpdateCheckInterval(val hours: Int, val label: String) {
    DAILY(24, "Daily"),
    EVERY_3_DAYS(72, "Every 3 days"),
    WEEKLY(168, "Weekly"),
    MANUAL(0, "Manual only");

    companion object {
        fun fromHours(hours: Int): UpdateCheckInterval =
            entries.firstOrNull { it.hours == hours } ?: DAILY
    }
}

data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val contentType: String,
    val abi: String,
    val sha256: String = "",
)

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val versionCode: Int?,
    val title: String,
    val releaseNotes: String,
    val publishedAtIso: String,
    val htmlUrl: String,
    val isPrerelease: Boolean,
    val isDraft: Boolean,
    val apkAsset: ReleaseAsset?,
    val allApkAssets: List<ReleaseAsset>,
    val checksumFileUrl: String = "",
    val checksumMap: Map<String, String> = emptyMap(),
) {
    fun expectedSha256For(asset: ReleaseAsset): String {
        if (asset.sha256.length == 64) return asset.sha256.lowercase(java.util.Locale.US)
        val exact = checksumMap[asset.name]
        if (!exact.isNullOrBlank() && exact.length == 64) return exact.lowercase(java.util.Locale.US)
        return checksumMap.entries.firstOrNull {
            it.key.equals(asset.name, ignoreCase = true)
        }?.value?.lowercase(java.util.Locale.US).orEmpty()
    }
}

sealed class UpdateCheckResult {
    data class UpdateAvailable(
        val currentVersionName: String,
        val currentVersionCode: Int,
        val release: ReleaseInfo,
        val selectedAsset: ReleaseAsset,
    ) : UpdateCheckResult()

    data class UpToDate(
        val currentVersionName: String,
        val currentVersionCode: Int,
        val latestRelease: ReleaseInfo?,
    ) : UpdateCheckResult()

    data class NotConfigured(val message: String) : UpdateCheckResult()

    data class Error(val message: String, val isNetworkError: Boolean = false) : UpdateCheckResult()
}

enum class DownloadPhase {
    IDLE,
    CHECKING_STORAGE,
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    READY_TO_INSTALL,
    CANCELLED,
    ERROR,
}

data class DownloadProgress(
    val phase: DownloadPhase,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val bytesPerSecond: Long = 0L,
    val filePath: String = "",
    val sha256Verified: Boolean? = null,
    val errorMessage: String = "",
) {
    val percent: Int
        get() = if (totalBytes > 0L) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
}

sealed class InstallCheckResult {
    data object Ready : InstallCheckResult()
    data object NeedsInstallPermission : InstallCheckResult()
    data class InvalidApk(val reason: String) : InstallCheckResult()
}
