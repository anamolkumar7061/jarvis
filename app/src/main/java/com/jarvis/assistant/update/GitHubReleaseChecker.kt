package com.jarvis.assistant.update

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.jarvis.assistant.config.AppLinks
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Checks the configured official GitHub repository's Releases API for newer APK builds.
 *
 * Safeguards:
 * - Ignores drafts and separates prereleases unless opted in.
 * - Never confuses GitHub source archives (.zip / .tar.gz) with installable APKs.
 * - Validates HTTPS scheme and allowed GitHub hosts before accepting any download URL.
 * - Selects the best ABI-matched APK using [Build.SUPPORTED_ABIS], falling back to universal.
 * - Extracts published SHA-256 digests from GitHub API metadata, SHA256SUMS.txt, or release notes.
 */
class GitHubReleaseChecker(
    private val client: OkHttpClient = defaultClient(),
    private val apiUrlProvider: () -> String = { AppLinks.githubReleasesApiUrl },
    private val isRepoConfigured: () -> Boolean = { AppLinks.isRepoConfigured },
    private val allowedOwnerRepoPath: () -> String = {
        if (AppLinks.isRepoConfigured) "/${AppLinks.GITHUB_OWNER}/${AppLinks.GITHUB_REPO}/" else ""
    },
) {

    fun checkForUpdate(
        context: Context,
        includePrereleases: Boolean = false,
        supportedAbis: Array<String> = Build.SUPPORTED_ABIS ?: arrayOf("arm64-v8a"),
    ): UpdateCheckResult {
        val (curName, curCode) = installedVersion(context)
        return checkForUpdateWithVersion(curName, curCode, includePrereleases, supportedAbis)
    }

    fun checkForUpdateWithVersion(
        currentVersionName: String,
        currentVersionCode: Int,
        includePrereleases: Boolean = false,
        supportedAbis: Array<String> = Build.SUPPORTED_ABIS ?: arrayOf("arm64-v8a"),
    ): UpdateCheckResult {
        if (!isRepoConfigured()) {
            return UpdateCheckResult.NotConfigured(
                "Update repository is not configured yet. Set GITHUB_OWNER and GITHUB_REPO in AppLinks.kt to enable GitHub Releases updates."
            )
        }
        val apiUrl = apiUrlProvider()
        if (!AppLinks.isSafeHttpsUrl(apiUrl) && !apiUrl.startsWith("http://127.0.0.1:") && !apiUrl.startsWith("http://localhost:")) {
            return UpdateCheckResult.Error("Invalid update endpoint URL.")
        }

        val req = Request.Builder()
            .url(apiUrl)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Jarvis-Android/$currentVersionName")
            .build()

        val body = try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val msg = when (resp.code) {
                        403, 429 -> "GitHub API rate limit reached. Try again later or open GitHub Releases."
                        404 -> "Release repository not found. Verify GITHUB_OWNER and GITHUB_REPO."
                        else -> "Release check failed (HTTP ${resp.code})."
                    }
                    return UpdateCheckResult.Error(msg, isNetworkError = false)
                }
                resp.body?.string().orEmpty()
            }
        } catch (e: IOException) {
            return UpdateCheckResult.Error(
                "Unable to reach GitHub Releases. Check your internet connection.",
                isNetworkError = true,
            )
        }

        val releases = parseReleasesJson(body, supportedAbis, requireHttpsHosts = apiUrl.startsWith("https://"))
        val candidates = releases.filter { !it.isDraft && (includePrereleases || !it.isPrerelease) }
        val latest = candidates.firstOrNull()
            ?: return UpdateCheckResult.UpToDate(currentVersionName, currentVersionCode, null)

        val enriched = fetchChecksumMapIfAvailable(latest, apiUrl.startsWith("https://"))
        val asset = enriched.apkAsset
            ?: return UpdateCheckResult.Error(
                if (enriched.allApkAssets.isNotEmpty()) {
                    "Release ${enriched.tagName} has no APK compatible with this device ABI (${supportedAbis.joinToString(", ")})."
                } else {
                    "Release ${enriched.tagName} does not include an installable APK."
                }
            )

        val isNewer = isReleaseNewer(
            currentVersionName = currentVersionName,
            currentVersionCode = currentVersionCode,
            candidateVersionName = enriched.versionName,
            candidateVersionCode = enriched.versionCode,
        )

        return if (isNewer) {
            UpdateCheckResult.UpdateAvailable(currentVersionName, currentVersionCode, enriched, asset)
        } else {
            UpdateCheckResult.UpToDate(currentVersionName, currentVersionCode, enriched)
        }
    }

    internal fun parseReleasesJson(
        rawJson: String,
        supportedAbis: Array<String>,
        requireHttpsHosts: Boolean = true,
    ): List<ReleaseInfo> {
        val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
        val results = mutableListOf<ReleaseInfo>()
        val repoPath = allowedOwnerRepoPath()

        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val isDraft = obj.optBoolean("draft", false)
            if (isDraft) continue
            val tagName = obj.optString("tag_name").trim()
            if (tagName.isBlank()) continue
            val body = obj.optString("body").orEmpty()
            val assetsArr = obj.optJSONArray("assets") ?: JSONArray()

            val apkAssets = mutableListOf<ReleaseAsset>()
            var checksumUrl = ""
            val inlineDigests = extractSha256Map(body).toMutableMap()

            for (j in 0 until assetsArr.length()) {
                val a = assetsArr.optJSONObject(j) ?: continue
                val name = a.optString("name").trim()
                val downloadUrl = a.optString("browser_download_url").trim()
                val sizeBytes = a.optLong("size", 0L)
                val contentType = a.optString("content_type").trim()
                if (name.isBlank() || downloadUrl.isBlank()) continue

                if (requireHttpsHosts && !isAllowedReleaseAssetUrl(downloadUrl, repoPath)) continue

                val lower = name.lowercase(Locale.US)
                when {
                    lower.endsWith(".apk") -> {
                        val apiDigest = a.optString("digest")
                            .removePrefix("sha256:")
                            .trim()
                            .takeIf { it.length == 64 && HEX_64.matches(it) }
                            .orEmpty()
                        apkAssets += ReleaseAsset(
                            name = name,
                            downloadUrl = downloadUrl,
                            sizeBytes = sizeBytes,
                            contentType = contentType,
                            abi = detectAbiFromFilename(lower),
                            sha256 = apiDigest.lowercase(Locale.US),
                        )
                    }
                    lower == "sha256sums.txt" || lower == "sha256sums" || lower.endsWith(".sha256") -> {
                        if (checksumUrl.isBlank() || lower.startsWith("sha256sums")) {
                            checksumUrl = downloadUrl
                        }
                    }
                }
            }

            val bestApk = selectBestApkAsset(apkAssets, supportedAbis)
            val versionName = normalizeVersionName(tagName)
            val versionCode = extractVersionCode(body)

            results += ReleaseInfo(
                tagName = tagName,
                versionName = versionName,
                versionCode = versionCode,
                title = obj.optString("name").ifBlank { tagName },
                releaseNotes = body,
                publishedAtIso = obj.optString("published_at").orEmpty(),
                htmlUrl = obj.optString("html_url").takeIf {
                    !requireHttpsHosts || AppLinks.isSafeHttpsUrl(it)
                }.orEmpty(),
                isPrerelease = obj.optBoolean("prerelease", false),
                isDraft = false,
                apkAsset = bestApk,
                allApkAssets = apkAssets,
                checksumFileUrl = checksumUrl,
                checksumMap = inlineDigests,
            )
        }
        return results
    }

    private fun fetchChecksumMapIfAvailable(release: ReleaseInfo, requireHttpsHosts: Boolean): ReleaseInfo {
        val url = release.checksumFileUrl
        if (url.isBlank()) return release
        if (requireHttpsHosts && !isAllowedReleaseAssetUrl(url, allowedOwnerRepoPath())) return release
        val text = runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
            }
        }.getOrDefault("")
        if (text.isBlank()) return release
        val merged = release.checksumMap.toMutableMap()
        merged.putAll(extractSha256Map(text))
        return release.copy(checksumMap = merged)
    }

    companion object {
        private val HEX_64 = Regex("^[0-9a-fA-F]{64}$")
        private val SHA_LINE = Regex("([0-9a-fA-F]{64})\\s+\\*?([^\\s]+\\.apk)", RegexOption.IGNORE_CASE)
        private val VERSION_CODE_HINT = Regex("versionCode\\s*[:=]\\s*(\\d+)", RegexOption.IGNORE_CASE)

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        fun installedVersion(context: Context): Pair<String, Int> {
            return try {
                val info = if (Build.VERSION.SDK_INT >= 33) {
                    context.packageManager.getPackageInfo(
                        context.packageName,
                        PackageManager.PackageInfoFlags.of(0),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageInfo(context.packageName, 0)
                }
                val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt() else {
                    @Suppress("DEPRECATION")
                    info.versionCode
                }
                (info.versionName ?: "0.0.0") to code
            } catch (_: Exception) {
                "0.0.0" to 0
            }
        }

        fun normalizeVersionName(tag: String): String =
            tag.trim().removePrefix("v").removePrefix("V")

        fun extractVersionCode(releaseNotes: String): Int? =
            VERSION_CODE_HINT.find(releaseNotes)?.groupValues?.getOrNull(1)?.toIntOrNull()

        fun extractSha256Map(text: String): Map<String, String> {
            val map = linkedMapOf<String, String>()
            SHA_LINE.findAll(text).forEach { m ->
                val digest = m.groupValues[1].lowercase(Locale.US)
                val file = m.groupValues[2].substringAfterLast('/')
                if (file.isNotBlank()) map[file] = digest
            }
            return map
        }

        fun detectAbiFromFilename(lowerName: String): String = when {
            "arm64-v8a" in lowerName || "arm64" in lowerName -> "arm64-v8a"
            "armeabi-v7a" in lowerName || "armv7" in lowerName -> "armeabi-v7a"
            "x86_64" in lowerName -> "x86_64"
            Regex("(^|[^a-z0-9])x86([^a-z0-9_]|$)").containsMatchIn(lowerName) -> "x86"
            "universal" in lowerName -> "universal"
            else -> "universal"
        }

        /**
         * Picks the highest-priority ABI matching the device, falling back ONLY to a universal APK.
         * Returns null when only incompatible ABI builds exist (never downloads a wrong architecture).
         */
        fun selectBestApkAsset(assets: List<ReleaseAsset>, supportedAbis: Array<String>): ReleaseAsset? {
            if (assets.isEmpty()) return null
            for (abi in supportedAbis) {
                val match = assets.firstOrNull { it.abi.equals(abi, ignoreCase = true) }
                if (match != null) return match
            }
            return assets.firstOrNull { it.abi.equals("universal", ignoreCase = true) }
        }

        /** Compares versionCode first when available, falling back to semantic version comparison. */
        fun isReleaseNewer(
            currentVersionName: String,
            currentVersionCode: Int,
            candidateVersionName: String,
            candidateVersionCode: Int?,
        ): Boolean {
            if (candidateVersionCode != null && candidateVersionCode > 0 && currentVersionCode > 0) {
                if (candidateVersionCode != currentVersionCode) return candidateVersionCode > currentVersionCode
            }
            return compareSemver(candidateVersionName, currentVersionName) > 0
        }

        /** Returns >0 if a > b, 0 if equal, <0 if a < b. Handles pre-release suffixes safely. */
        fun compareSemver(a: String, b: String): Int {
            val cleanA = normalizeVersionName(a)
            val cleanB = normalizeVersionName(b)
            val (coreA, preA) = splitCoreAndPre(cleanA)
            val (coreB, preB) = splitCoreAndPre(cleanB)
            val partsA = coreA.split('.').map { it.toIntOrNull() ?: 0 }
            val partsB = coreB.split('.').map { it.toIntOrNull() ?: 0 }
            val max = maxOf(partsA.size, partsB.size)
            for (i in 0 until max) {
                val va = partsA.getOrElse(i) { 0 }
                val vb = partsB.getOrElse(i) { 0 }
                if (va != vb) return va.compareTo(vb)
            }
            return when {
                preA.isEmpty() && preB.isNotEmpty() -> 1
                preA.isNotEmpty() && preB.isEmpty() -> -1
                else -> preA.compareTo(preB)
            }
        }

        private fun splitCoreAndPre(v: String): Pair<String, String> {
            val noBuild = v.substringBefore('+')
            val idx = noBuild.indexOf('-')
            return if (idx >= 0) noBuild.substring(0, idx) to noBuild.substring(idx + 1)
            else noBuild to ""
        }

        fun isAllowedReleaseAssetUrl(rawUrl: String, requiredRepoPath: String = ""): Boolean {
            val uri = runCatching { Uri.parse(rawUrl.trim()) }.getOrNull() ?: return false
            if (!uri.scheme.equals("https", ignoreCase = true)) return false
            val host = uri.host?.lowercase(Locale.US) ?: return false
            if (host !in AppLinks.ALLOWED_DOWNLOAD_HOSTS) return false
            if (host == "github.com" && requiredRepoPath.isNotBlank()) {
                val path = uri.path.orEmpty()
                if (!path.startsWith(requiredRepoPath, ignoreCase = true)) return false
            }
            return true
        }
    }
}
