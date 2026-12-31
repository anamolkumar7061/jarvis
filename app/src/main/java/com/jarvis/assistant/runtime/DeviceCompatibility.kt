package com.jarvis.assistant.runtime

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import java.io.File

/** Snapshot of real device capabilities for the Jarvis Agent Runtime Manager. */
data class DeviceCompatibilityReport(
    val androidVersion: String,
    val sdkInt: Int,
    val primaryAbi: String,
    val supportedAbis: List<String>,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val lowMemory: Boolean,
    val totalStorageMb: Long,
    val freeStorageMb: Long,
    val termuxInstalled: Boolean,
    val suBinaryPresent: Boolean,
    val supportsOpenCodeAsset: Boolean,
    val openCodeAssetName: String?,
    val recommendedMode: ExecutionMode,
    val compatibilityNotes: List<String>,
) {
    fun hasEnoughStorage(requiredMb: Long): Boolean = freeStorageMb >= requiredMb

    fun summaryText(): String = buildString {
        append("Android $androidVersion (API $sdkInt) · ABI: $primaryAbi\n")
        append("RAM: ${availableRamMb} MB free / ${totalRamMb} MB total")
        if (lowMemory) append(" (LOW MEMORY)")
        append("\nStorage: ${freeStorageMb} MB free / ${totalStorageMb} MB total\n")
        append("Termux: ${if (termuxInstalled) "Installed" else "Not installed"} · ")
        append("Root binary: ${if (suBinaryPresent) "Detected (permission not requested)" else "Not detected"}\n")
        append("Recommended mode: ${recommendedMode.title}")
    }
}

object DeviceCompatibility {
    const val MIN_STORAGE_EMBEDDED_MB = 30L
    const val MIN_STORAGE_OPENCODE_MB = 250L
    const val TERMUX_PACKAGE = "com.termux"

    private val commonSuPaths = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/system/sd/xbin/su",
        "/su/bin/su",
        "/data/adb/magisk/magisk",
        "/data/adb/ksu/ksud",
    )

    fun inspect(context: Context): DeviceCompatibilityReport {
        val abis = Build.SUPPORTED_ABIS?.toList()?.filter { it.isNotBlank() }.orEmpty()
        val primaryAbi = abis.firstOrNull() ?: "unknown"

        val am = context.getSystemService(ActivityManager::class.java)
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }
        val totalRamMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(0L)
        val availRamMb = (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(0L)
        val lowMem = memInfo.lowMemory || (totalRamMb in 1..4300)

        val stat = runCatching { StatFs(context.filesDir.absolutePath) }.getOrNull()
        val totalStorageMb = stat?.let { (it.blockCountLong * it.blockSizeLong) / (1024L * 1024L) } ?: 0L
        val freeStorageMb = stat?.let { (it.availableBlocksLong * it.blockSizeLong) / (1024L * 1024L) } ?: 0L

        val termuxInstalled = runCatching {
            context.packageManager.getPackageInfo(TERMUX_PACKAGE, 0) != null
        }.getOrDefault(false)

        // Read-only filesystem probe — never invokes `su` or prompts Magisk/KernelSU unexpectedly.
        val suPresent = commonSuPaths.any { runCatching { File(it).exists() }.getOrDefault(false) }

        val assetName = openCodeAssetForAbi(primaryAbi)
        val notes = buildList {
            if (assetName != null) {
                add("Upstream OpenCode publishes $assetName (Linux ELF). On Android 10+ non-root devices, direct exec from app storage is blocked by OS W^X/SELinux policies; run it via Termux or use the built-in Embedded Agent Server.")
            } else {
                add("CPU architecture '$primaryAbi' has no prebuilt upstream OpenCode Linux archive. Use the built-in Embedded Agent Server (works on all ABIs).")
            }
            if (freeStorageMb < MIN_STORAGE_OPENCODE_MB) {
                add("Free storage (${freeStorageMb} MB) is below ${MIN_STORAGE_OPENCODE_MB} MB recommended for optional OpenCode downloads.")
            }
            if (lowMem) {
                add("Low/4 GB RAM profile detected — lightweight Embedded Agent Server is recommended to avoid background kills.")
            }
            if (suPresent) {
                add("Optional root manager path detected. Root access is never requested unless you explicitly enable Root Mode.")
            }
        }

        val recommended = when {
            termuxInstalled && assetName != null && !lowMem -> ExecutionMode.OPENCODE_BRIDGE
            else -> ExecutionMode.NON_ROOT_EMBEDDED
        }

        return DeviceCompatibilityReport(
            androidVersion = Build.VERSION.RELEASE ?: "unknown",
            sdkInt = Build.VERSION.SDK_INT,
            primaryAbi = primaryAbi,
            supportedAbis = abis,
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            lowMemory = lowMem,
            totalStorageMb = totalStorageMb,
            freeStorageMb = freeStorageMb,
            termuxInstalled = termuxInstalled,
            suBinaryPresent = suPresent,
            supportsOpenCodeAsset = assetName != null,
            openCodeAssetName = assetName,
            recommendedMode = recommended,
            compatibilityNotes = notes,
        )
    }

    /** Maps Android ABI to the verified upstream OpenCode GitHub release archive name. */
    fun openCodeAssetForAbi(abi: String): String? = when (abi.lowercase()) {
        "arm64-v8a", "aarch64" -> "opencode-linux-arm64.tar.gz"
        "x86_64", "amd64" -> "opencode-linux-x64.tar.gz"
        else -> null
    }
}
