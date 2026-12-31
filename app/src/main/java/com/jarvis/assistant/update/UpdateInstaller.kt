package com.jarvis.assistant.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * Hands verified APKs to Android's official Package Installer via [FileProvider].
 * Checks package name, non-downgrade versionCode, minSdkVersion, and signing certificate
 * compatibility against the installed app. Never attempts silent installs or bypasses consent.
 */
object UpdateInstaller {

    fun canRequestPackageInstalls(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    fun unknownSourcesSettingsIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Pure helper: true if at least one signing certificate SHA-256 overlaps, or installed app has none reported. */
    fun certificatesCompatible(installedDigests: Set<String>, archiveDigests: Set<String>): Boolean {
        if (installedDigests.isEmpty() || archiveDigests.isEmpty()) return installedDigests.isEmpty()
        return installedDigests.any { it in archiveDigests }
    }

    /** Pure helper: true if device SDK satisfies archive minSdkVersion. */
    fun isMinSdkCompatible(archiveMinSdk: Int, deviceSdk: Int = Build.VERSION.SDK_INT): Boolean =
        archiveMinSdk <= 0 || deviceSdk >= archiveMinSdk

    /** Verifies APK structure, package name, minSdkVersion, non-downgrade versionCode, and signing certificate. */
    fun validateApk(context: Context, apkFile: File): InstallCheckResult {
        if (!apkFile.exists() || !apkFile.isFile || apkFile.length() < 1024L) {
            return InstallCheckResult.InvalidApk("Downloaded APK file is missing or incomplete.")
        }
        val updatesRoot = File(context.filesDir, UpdateDownloadManager.UPDATES_DIR_NAME).canonicalPath + File.separator
        if (!apkFile.canonicalPath.startsWith(updatesRoot)) {
            return InstallCheckResult.InvalidApk("APK path is outside the app update directory.")
        }

        val sigFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }

        val archiveInfo = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                context.packageManager.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(sigFlag.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, sigFlag)
            }
        }.getOrNull() ?: return InstallCheckResult.InvalidApk("Downloaded file is not a valid Android APK.")

        if (archiveInfo.packageName != context.packageName) {
            return InstallCheckResult.InvalidApk(
                "APK package (${archiveInfo.packageName}) does not match ${context.packageName}."
            )
        }

        val minSdk = archiveInfo.applicationInfo?.minSdkVersion ?: 0
        if (!isMinSdkCompatible(minSdk, Build.VERSION.SDK_INT)) {
            return InstallCheckResult.InvalidApk(
                "Update requires Android API $minSdk or newer (this device is API ${Build.VERSION.SDK_INT})."
            )
        }

        val installedInfo = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(sigFlag.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, sigFlag)
            }
        }.getOrNull()

        val installedCerts = extractCertDigests(installedInfo)
        val archiveCerts = extractCertDigests(archiveInfo)
        if (installedCerts.isNotEmpty() && !certificatesCompatible(installedCerts, archiveCerts)) {
            return InstallCheckResult.InvalidApk(
                "Update rejected: signing certificate does not match the installed app."
            )
        }

        val (_, currentCode) = GitHubReleaseChecker.installedVersion(context)
        val archiveCode = if (Build.VERSION.SDK_INT >= 28) {
            archiveInfo.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            archiveInfo.versionCode
        }
        if (archiveCode > 0 && currentCode > 0 && archiveCode < currentCode) {
            return InstallCheckResult.InvalidApk(
                "Downloaded APK versionCode ($archiveCode) is older than installed ($currentCode)."
            )
        }

        return if (canRequestPackageInstalls(context)) {
            InstallCheckResult.Ready
        } else {
            InstallCheckResult.NeedsInstallPermission
        }
    }

    private fun extractCertDigests(info: PackageInfo?): Set<String> {
        if (info == null) return emptySet()
        val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            if (signingInfo != null) {
                if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners
                else signingInfo.signingCertificateHistory
            } else {
                null
            }
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        } ?: return emptySet()
        return sigs.mapNotNull { sig ->
            runCatching {
                MessageDigest.getInstance("SHA-256")
                    .digest(sig.toByteArray())
                    .joinToString("") { "%02x".format(Locale.US, it) }
            }.getOrNull()
        }.toSet()
    }

    /** Opens Android's standard Package Installer confirmation screen for the verified APK. */
    fun launchInstaller(context: Context, apkFile: File, expectedVersion: String, expectedCode: Int): Result<Unit> =
        runCatching {
            val authority = "${context.packageName}.fileprovider"
            val contentUri = FileProvider.getUriForFile(context, authority, apkFile)
            UpdatePrefs(context).apply {
                pendingInstallVersion = expectedVersion
                pendingInstallCode = expectedCode
                recordHistory(expectedVersion, expectedCode, "Installer Opened", "Handed to Android Package Installer")
            }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }

    /** Checks whether a previously launched install actually upgraded the app. */
    fun checkPostInstallStatus(context: Context): String? {
        val prefs = UpdatePrefs(context)
        val pendingVersion = prefs.pendingInstallVersion
        val pendingCode = prefs.pendingInstallCode
        if (pendingVersion.isBlank() && pendingCode <= 0) return null
        val (curName, curCode) = GitHubReleaseChecker.installedVersion(context)
        return when {
            (pendingCode > 0 && curCode >= pendingCode) || (pendingVersion.isNotBlank() && curName == pendingVersion) -> {
                prefs.clearPendingInstall()
                prefs.recordHistory(curName, curCode, "Installed", "Upgrade confirmed")
                "Updated successfully to v$curName."
            }
            else -> null
        }
    }
}

