package com.jarvis.assistant.config

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Centralized official links, repository identifiers, and legal/support metadata for Jarvis.
 *
 * Configure [GITHUB_OWNER], [GITHUB_REPO], [WEBSITE_BASE_URL], and [CONTACT_EMAIL] before
 * publishing a public release. Keeping these values in one file ensures the Android Update
 * System, About screen, Privacy Policy, and legal links stay in sync without hardcoding URLs
 * across multiple classes.
 */
object AppLinks {
    /** GitHub repository owner/org hosting official Jarvis releases (e.g. "your-org"). */
    const val GITHUB_OWNER: String = "anamolkumar7061"

    /** GitHub repository name hosting official Jarvis releases. */
    const val GITHUB_REPO: String = "jarvis"

    /** Optional custom base URL for the GitHub Pages site (leave blank to derive from owner/repo when configured). */
    const val WEBSITE_BASE_URL: String = ""

    /** Optional public support email (leave blank if support is handled via GitHub Issues). */
    const val CONTACT_EMAIL: String = ""

    /** Original upstream attribution repository noted in NOTICE for GPL-3.0 licensing history. */
    const val UPSTREAM_LICENSE_REF: String = "https://github.com/judejulius/jarvis"

    /** Allowlisted hosts for official GitHub release downloads and redirects. */
    val ALLOWED_DOWNLOAD_HOSTS: Set<String> = setOf(
        "github.com",
        "api.github.com",
        "objects.githubusercontent.com",
        "github-releases.githubusercontent.com",
        "release-assets.githubusercontent.com",
    )

    val isRepoConfigured: Boolean
        get() = GITHUB_OWNER.isNotBlank() &&
            !GITHUB_OWNER.startsWith("YOUR_") &&
            GITHUB_REPO.isNotBlank() &&
            !GITHUB_REPO.startsWith("YOUR_")

    val githubRepoUrl: String
        get() = if (isRepoConfigured) "https://github.com/$GITHUB_OWNER/$GITHUB_REPO" else ""

    val githubReleasesUrl: String
        get() = if (isRepoConfigured) "$githubRepoUrl/releases" else ""

    val githubIssuesUrl: String
        get() = if (isRepoConfigured) "$githubRepoUrl/issues" else ""

    val githubReleasesApiUrl: String
        get() = if (isRepoConfigured) "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases?per_page=15" else ""

    val websiteUrl: String
        get() {
            val custom = WEBSITE_BASE_URL.trim().trimEnd('/')
            if (custom.startsWith("https://")) return custom
            return if (isRepoConfigured) "https://${GITHUB_OWNER.lowercase(java.util.Locale.US)}.github.io/$GITHUB_REPO" else ""
        }

    val privacyPolicyUrl: String
        get() = websiteUrl.takeIf { it.isNotBlank() }?.let { "$it/privacy.html" }.orEmpty()

    val termsUrl: String
        get() = websiteUrl.takeIf { it.isNotBlank() }?.let { "$it/terms.html" }.orEmpty()

    val licensesUrl: String
        get() = websiteUrl.takeIf { it.isNotBlank() }?.let { "$it/licenses.html" }.orEmpty()

    val docsUrl: String
        get() = websiteUrl.takeIf { it.isNotBlank() }?.let { "$it/docs.html" }.orEmpty()

    val supportUrl: String
        get() = websiteUrl.takeIf { it.isNotBlank() }?.let { "$it/support.html" }
            ?: githubIssuesUrl

    val isEmailConfigured: Boolean
        get() = CONTACT_EMAIL.contains("@") && !CONTACT_EMAIL.contains("example.", ignoreCase = true)

    /** Returns true only for safe HTTPS URLs. Blocks javascript:, data:, file:, and cleartext HTTP. */
    fun isSafeHttpsUrl(raw: String): Boolean {
        val uri = runCatching { Uri.parse(raw.trim()) }.getOrNull() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
    }

    /** Safely opens an HTTPS URL in the user's browser; returns false if unconfigured or unsafe. */
    fun openHttps(context: Context, url: String): Boolean {
        if (!isSafeHttpsUrl(url)) return false
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url.trim()))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /** Opens the user's email app only when [CONTACT_EMAIL] is configured. */
    fun openEmail(context: Context, subject: String = "Jarvis Support"): Boolean {
        if (!isEmailConfigured) return false
        val uri = Uri.parse("mailto:${Uri.encode(CONTACT_EMAIL)}?subject=${Uri.encode(subject)}")
        return runCatching {
            context.startActivity(Intent(Intent.ACTION_SENDTO, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }
}
