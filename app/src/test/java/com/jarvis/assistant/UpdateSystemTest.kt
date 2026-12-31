package com.jarvis.assistant

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.config.AppLinks
import com.jarvis.assistant.ui.LegalInfoActivity
import com.jarvis.assistant.ui.StorageDownloadsActivity
import com.jarvis.assistant.ui.UpdateActivity
import com.jarvis.assistant.update.DownloadPhase
import com.jarvis.assistant.update.GitHubReleaseChecker
import com.jarvis.assistant.update.ReleaseAsset
import com.jarvis.assistant.update.UpdateCheckResult
import com.jarvis.assistant.update.UpdateDownloadManager
import com.jarvis.assistant.update.UpdatePrefs
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
class UpdateSystemTest {

    @Test
    fun `version comparison handles semver, v prefixes, prereleases, and versionCode`() {
        assertTrue(GitHubReleaseChecker.compareSemver("v0.7.0", "0.6.1") > 0)
        assertTrue(GitHubReleaseChecker.compareSemver("0.6.1", "0.6.1-rc1") > 0)
        assertEquals(0, GitHubReleaseChecker.compareSemver("v0.6.1", "0.6.1"))
        assertTrue(GitHubReleaseChecker.isReleaseNewer("0.6.1", 7, "0.6.1", 8))
        assertFalse(GitHubReleaseChecker.isReleaseNewer("0.6.1", 8, "0.6.1", 8))
        assertFalse(GitHubReleaseChecker.isReleaseNewer("0.6.1", 8, "0.7.0", 7))
        assertTrue(GitHubReleaseChecker.isReleaseNewer("0.6.1", 8, "0.7.0", 8))
    }

    @Test
    fun `abi selector matches preferred device abi and ignores non-apk assets`() {
        val assets = listOf(
            ReleaseAsset("Jarvis-v0.7.0.apk", "https://github.com/a/b/releases/download/v0.7.0/Jarvis-v0.7.0.apk", 50_000, "application/vnd.android.package-archive", "universal"),
            ReleaseAsset("Jarvis-v0.7.0-arm64-v8a.apk", "https://github.com/a/b/releases/download/v0.7.0/Jarvis-v0.7.0-arm64-v8a.apk", 32_000, "application/vnd.android.package-archive", "arm64-v8a"),
            ReleaseAsset("Jarvis-v0.7.0-armeabi-v7a.apk", "https://github.com/a/b/releases/download/v0.7.0/Jarvis-v0.7.0-armeabi-v7a.apk", 30_000, "application/vnd.android.package-archive", "armeabi-v7a"),
        )
        assertEquals("arm64-v8a", GitHubReleaseChecker.selectBestApkAsset(assets, arrayOf("arm64-v8a", "armeabi-v7a"))?.abi)
        assertEquals("universal", GitHubReleaseChecker.selectBestApkAsset(assets, arrayOf("mips64"))?.abi)
    }

    @Test
    fun `github release checker ignores drafts, separates prereleases, and reads checksums`() {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/").toString().trimEnd('/')
            val json = """
                [
                  {
                    "tag_name": "v0.9.0-draft",
                    "name": "Draft",
                    "draft": true,
                    "prerelease": false,
                    "body": "draft",
                    "assets": []
                  },
                  {
                    "tag_name": "v0.8.0-beta.1",
                    "name": "Beta",
                    "draft": false,
                    "prerelease": true,
                    "body": "beta notes",
                    "assets": [
                      {"name": "Jarvis-v0.8.0-beta.1.apk", "browser_download_url": "https://github.com/org/jarvis/releases/download/v0.8.0-beta.1/Jarvis-v0.8.0-beta.1.apk", "size": 2048}
                    ]
                  },
                  {
                    "tag_name": "v0.7.0",
                    "name": "Jarvis v0.7.0",
                    "draft": false,
                    "prerelease": false,
                    "published_at": "2026-12-30T10:00:00Z",
                    "html_url": "https://github.com/org/jarvis/releases/tag/v0.7.0",
                    "body": "versionCode: 8\nBug fixes and speedups",
                    "assets": [
                      {"name": "Jarvis-v0.7.0-arm64-v8a.apk", "browser_download_url": "https://github.com/org/jarvis/releases/download/v0.7.0/Jarvis-v0.7.0-arm64-v8a.apk", "size": 4096, "digest": "sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"},
                      {"name": "SHA256SUMS.txt", "browser_download_url": "https://github.com/org/jarvis/releases/download/v0.7.0/SHA256SUMS.txt", "size": 120}
                    ]
                  }
                ]
            """.trimIndent()
            server.enqueue(MockResponse().setResponseCode(200).setBody(json))

            val checker = GitHubReleaseChecker(
                apiUrlProvider = { "$base/releases" },
                isRepoConfigured = { true },
                allowedOwnerRepoPath = { "/org/jarvis/" },
            )
            val result = checker.checkForUpdateWithVersion("0.6.1", 7, includePrereleases = false, supportedAbis = arrayOf("arm64-v8a"))
            assertTrue(result is UpdateCheckResult.UpdateAvailable)
            val avail = result as UpdateCheckResult.UpdateAvailable
            assertEquals("v0.7.0", avail.release.tagName)
            assertEquals("Jarvis-v0.7.0-arm64-v8a.apk", avail.selectedAsset.name)
            assertEquals(
                "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
                avail.release.expectedSha256For(avail.selectedAsset),
            )
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `download manager verifies sha256 and rejects mismatched checksum`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val mgr = UpdateDownloadManager(app, allowLoopbackForTests = true)
        mgr.clearAllDownloads()

        val payload = ByteArray(4096) { (it % 127).toByte() }
        val expectedSha = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }

        val server = MockWebServer()
        server.start()
        try {
            val url = server.url("/Jarvis-v0.7.0.apk").toString()
            val asset = ReleaseAsset("Jarvis-v0.7.0.apk", url, payload.size.toLong(), "application/vnd.android.package-archive", "universal", expectedSha)

            // Valid download + SHA match
            server.enqueue(MockResponse().setResponseCode(200).setBody(okio.Buffer().write(payload)))
            val ok = mgr.download(asset, expectedSha) {}
            assertEquals(DownloadPhase.READY_TO_INSTALL, ok.phase)
            assertEquals(true, ok.sha256Verified)
            assertTrue(File(ok.filePath).exists())

            // Mismatch rejected & deleted
            server.enqueue(MockResponse().setResponseCode(200).setBody(okio.Buffer().write(payload)))
            val bad = mgr.download(asset, "f".repeat(64)) {}
            assertEquals(DownloadPhase.ERROR, bad.phase)
            assertTrue(bad.errorMessage.contains("Checksum mismatch"))
        } finally {
            mgr.clearAllDownloads()
            server.shutdown()
        }
    }

    @Test
    fun `host allowlist and url validation reject unsafe schemes and unknown domains`() {
        assertFalse(AppLinks.isSafeHttpsUrl("http://example.com"))
        assertFalse(AppLinks.isSafeHttpsUrl("javascript:alert(1)"))
        assertTrue(GitHubReleaseChecker.isAllowedReleaseAssetUrl("https://github.com/org/jarvis/releases/download/v1.0/app.apk", "/org/jarvis/"))
        assertFalse(GitHubReleaseChecker.isAllowedReleaseAssetUrl("https://evil.example/app.apk", "/org/jarvis/"))
    }

    @Test
    fun `update, legal, and storage activities launch cleanly under Robolectric`() {
        val updateAct = Robolectric.buildActivity(UpdateActivity::class.java).setup().get()
        assertNotNull(updateAct)

        val legalAct = Robolectric.buildActivity(
            LegalInfoActivity::class.java,
            LegalInfoActivity.intent(ApplicationProvider.getApplicationContext(), LegalInfoActivity.SECTION_PRIVACY),
        ).setup().get()
        assertNotNull(legalAct)

        val storageAct = Robolectric.buildActivity(StorageDownloadsActivity::class.java).setup().get()
        assertNotNull(storageAct)

        val prefs = UpdatePrefs(ApplicationProvider.getApplicationContext())
        assertTrue(prefs.autoCheckEnabled)
    }
}
