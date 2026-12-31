package com.jarvis.assistant.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.config.AppLinks
import com.jarvis.assistant.update.DownloadPhase
import com.jarvis.assistant.update.DownloadProgress
import com.jarvis.assistant.update.GitHubReleaseChecker
import com.jarvis.assistant.update.InstallCheckResult
import com.jarvis.assistant.update.ReleaseAsset
import com.jarvis.assistant.update.ReleaseInfo
import com.jarvis.assistant.update.UpdateCheckInterval
import com.jarvis.assistant.update.UpdateCheckResult
import com.jarvis.assistant.update.UpdateDownloadManager
import com.jarvis.assistant.update.UpdateInstaller
import com.jarvis.assistant.update.UpdatePrefs
import com.jarvis.assistant.update.UpdateSchedulerService
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.materialswitch.MaterialSwitch
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Full Android-style APK Update Center backed by official GitHub Releases.
 * Shows current vs latest version, release notes, APK size, ABI match, SHA-256 status,
 * pause/resume/cancel/retry download controls, official Package Installer handoff,
 * unknown-app permission guidance, and automatic check settings.
 */
class UpdateActivity : AppCompatActivity() {

    private lateinit var prefs: UpdatePrefs
    private lateinit var downloader: UpdateDownloadManager
    private val io = Executors.newSingleThreadExecutor()

    private lateinit var statusTitle: TextView
    private lateinit var statusBody: TextView
    private lateinit var notesCard: MaterialCardView
    private lateinit var notesText: TextView
    private lateinit var metaText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var progressText: TextView
    private lateinit var primaryActionBtn: MaterialButton
    private lateinit var secondaryActionBtn: MaterialButton
    private lateinit var checkBtn: MaterialButton
    private lateinit var releasePageBtn: MaterialButton
    private lateinit var laterBtn: MaterialButton
    private lateinit var lastCheckedText: TextView
    private lateinit var historyText: TextView

    private var currentRelease: ReleaseInfo? = null
    private var currentAsset: ReleaseAsset? = null
    private var downloadedFile: File? = null
    private var isDownloading = false
    private var isPaused = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = UpdatePrefs(this)
        downloader = UpdateDownloadManager(this)

        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(color(R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(36))
        }
        scroll.addView(root)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = getString(R.string.updates_title)
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        // Current vs Latest Status Card
        val (curName, curCode) = GitHubReleaseChecker.installedVersion(this)
        val statusCard = card().apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }
        }
        val statusBodyLayout = body(statusCard)
        statusTitle = TextView(this).apply {
            text = getString(R.string.updates_installed_label, curName, curCode)
            typeface = display
            textSize = 16f
            setTextColor(color(R.color.text))
        }
        statusBodyLayout.addView(statusTitle)
        statusBody = TextView(this).apply {
            text = if (AppLinks.isRepoConfigured) {
                getString(R.string.updates_ready_hint)
            } else {
                getString(R.string.updates_unconfigured_hint)
            }
            textSize = 13f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(6), 0, dp(8))
        }
        statusBodyLayout.addView(statusBody)
        metaText = TextView(this).apply {
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.accent_silver))
            visibility = View.GONE
            setPadding(0, 0, 0, dp(8))
        }
        statusBodyLayout.addView(metaText)

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(-1, dp(8)).apply { bottomMargin = dp(6) }
        }
        statusBodyLayout.addView(progressBar)

        progressText = TextView(this).apply {
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.text_dim))
            visibility = View.GONE
            setPadding(0, 0, 0, dp(10))
        }
        statusBodyLayout.addView(progressText)

        primaryActionBtn = tonalBtn(getString(R.string.updates_download_btn)) {
            onPrimaryAction()
        }.apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(6) }
        }
        statusBodyLayout.addView(primaryActionBtn)

        val subBtnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        secondaryActionBtn = outlinedBtn(getString(R.string.updates_cancel_btn)) {
            onSecondaryAction()
        }.apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) }
        }
        laterBtn = outlinedBtn(getString(R.string.updates_later_btn)) {
            val tag = currentRelease?.tagName.orEmpty()
            if (tag.isNotBlank()) prefs.skippedTag = tag
            Toast.makeText(this, getString(R.string.updates_skipped_toast), Toast.LENGTH_SHORT).show()
            finish()
        }.apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
        }
        subBtnRow.addView(secondaryActionBtn)
        subBtnRow.addView(laterBtn)
        statusBodyLayout.addView(subBtnRow)

        checkBtn = tonalBtn(getString(R.string.updates_check_btn)) {
            checkNow()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) }
        }
        statusBodyLayout.addView(checkBtn)

        releasePageBtn = outlinedBtn(getString(R.string.updates_view_notes_btn)) {
            val url = currentRelease?.htmlUrl?.takeIf { it.isNotBlank() } ?: AppLinks.githubReleasesUrl
            if (!AppLinks.openHttps(this, url)) {
                Toast.makeText(this, getString(R.string.link_not_configured), Toast.LENGTH_SHORT).show()
            }
        }.apply {
            visibility = if (AppLinks.isRepoConfigured) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) }
        }
        statusBodyLayout.addView(releasePageBtn)

        lastCheckedText = TextView(this).apply {
            typeface = mono
            textSize = 10.5f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(8), 0, 0)
        }
        statusBodyLayout.addView(lastCheckedText)
        root.addView(statusCard)

        // Release notes card
        notesCard = card().apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        }
        val notesBody = body(notesCard)
        notesBody.addView(TextView(this).apply {
            text = getString(R.string.updates_release_notes_header)
            typeface = display
            textSize = 14f
            setTextColor(color(R.color.text))
            setPadding(0, 0, 0, dp(6))
        })
        notesText = TextView(this).apply {
            textSize = 12.5f
            setLineSpacing(dp(3).toFloat(), 1f)
            setTextColor(color(R.color.text_dim))
        }
        notesBody.addView(notesText)
        root.addView(notesCard)

        // Settings Card
        root.addView(sectionHeader(getString(R.string.updates_settings_header)))
        val settingsCard = card()
        val sb = body(settingsCard)
        sb.addView(MaterialSwitch(this).apply {
            text = getString(R.string.updates_auto_check)
            isChecked = prefs.autoCheckEnabled
            minimumHeight = dp(48)
            setTextColor(color(R.color.text))
            setOnCheckedChangeListener { _, checked ->
                prefs.autoCheckEnabled = checked
                UpdateSchedulerService.syncSchedule(this@UpdateActivity)
            }
        })
        sb.addView(MaterialSwitch(this).apply {
            text = getString(R.string.updates_wifi_only)
            isChecked = prefs.wifiOnlyChecks
            minimumHeight = dp(48)
            setTextColor(color(R.color.text))
            setOnCheckedChangeListener { _, checked ->
                prefs.wifiOnlyChecks = checked
                UpdateSchedulerService.syncSchedule(this@UpdateActivity)
            }
        })
        sb.addView(MaterialSwitch(this).apply {
            text = getString(R.string.updates_include_prerelease)
            isChecked = prefs.includePrereleases
            minimumHeight = dp(48)
            setTextColor(color(R.color.text))
            setOnCheckedChangeListener { _, checked -> prefs.includePrereleases = checked }
        })
        sb.addView(TextView(this).apply {
            text = getString(R.string.updates_interval_label)
            textSize = 12f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(8), 0, dp(4))
        })
        val chipGroup = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
        }
        val currentInterval = UpdateCheckInterval.fromHours(prefs.checkIntervalHours)
        UpdateCheckInterval.entries.forEach { iv ->
            chipGroup.addView(Chip(this).apply {
                text = iv.label
                isCheckable = true
                isChecked = iv == currentInterval
                minimumHeight = dp(48)
                setOnClickListener {
                    prefs.checkIntervalHours = iv.hours
                    UpdateSchedulerService.syncSchedule(this@UpdateActivity)
                }
            })
        }
        sb.addView(chipGroup)

        sb.addView(outlinedBtn(getString(R.string.storage_manage_title)) {
            startActivity(Intent(this, StorageDownloadsActivity::class.java))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) }
        })
        root.addView(settingsCard)

        // Update History Card
        root.addView(sectionHeader(getString(R.string.updates_history_header)))
        val historyCard = card()
        val hb = body(historyCard)
        historyText = TextView(this).apply {
            typeface = mono
            textSize = 11f
            setLineSpacing(dp(3).toFloat(), 1f)
            setTextColor(color(R.color.text_dim))
        }
        hb.addView(historyText)
        root.addView(historyCard)

        setContentView(scroll)
        scroll.padForSystemBars()
        updateLastCheckedLabel()
        refreshHistoryLabel()

        // Confirm any previously launched update completed cleanly
        UpdateInstaller.checkPostInstallStatus(this)?.let { msg ->
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            refreshHistoryLabel()
        }
    }

    override fun onResume() {
        super.onResume()
        UpdateInstaller.checkPostInstallStatus(this)?.let { msg ->
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        }
        updateLastCheckedLabel()
        refreshHistoryLabel()
    }

    override fun onDestroy() {
        downloader.cancel()
        io.shutdownNow()
        super.onDestroy()
    }

    private fun checkNow() {
        if (isDownloading) return
        checkBtn.isEnabled = false
        statusBody.text = getString(R.string.updates_checking)
        metaText.visibility = View.GONE
        primaryActionBtn.visibility = View.GONE
        secondaryActionBtn.visibility = View.GONE
        laterBtn.visibility = View.GONE
        notesCard.visibility = View.GONE

        io.execute {
            val result = GitHubReleaseChecker().checkForUpdate(
                this,
                includePrereleases = prefs.includePrereleases,
            )
            prefs.lastCheckedAtMs = System.currentTimeMillis()
            runOnUiThread {
                checkBtn.isEnabled = true
                updateLastCheckedLabel()
                renderCheckResult(result)
            }
        }
    }

    private fun renderCheckResult(result: UpdateCheckResult) {
        when (result) {
            is UpdateCheckResult.NotConfigured -> {
                statusTitle.text = getString(R.string.updates_not_configured_title)
                statusBody.text = result.message
            }
            is UpdateCheckResult.Error -> {
                statusTitle.text = getString(R.string.updates_check_failed_title)
                statusBody.text = result.message
            }
            is UpdateCheckResult.UpToDate -> {
                currentRelease = result.latestRelease
                currentAsset = null
                statusTitle.text = getString(R.string.updates_uptodate_title, result.currentVersionName)
                statusBody.text = getString(R.string.updates_uptodate_body)
                if (result.latestRelease != null && result.latestRelease.htmlUrl.isNotBlank()) {
                    releasePageBtn.visibility = View.VISIBLE
                }
            }
            is UpdateCheckResult.UpdateAvailable -> {
                currentRelease = result.release
                currentAsset = result.selectedAsset
                val rel = result.release
                val asset = result.selectedAsset
                val shaKnown = rel.expectedSha256For(asset).length == 64

                statusTitle.text = getString(
                    R.string.updates_available_title,
                    rel.versionName,
                    result.currentVersionName,
                )
                statusBody.text = if (rel.isPrerelease) {
                    getString(R.string.updates_available_prerelease_body)
                } else {
                    getString(R.string.updates_available_body)
                }
                metaText.visibility = View.VISIBLE
                metaText.text = buildString {
                    append("File: ${asset.name}\n")
                    append("Channel: ${if (rel.isPrerelease) "Beta / Pre-release" else "Stable"}\n")
                    append("ABI: ${asset.abi} · Size: ${formatBytes(asset.sizeBytes)}\n")
                    if (rel.publishedAtIso.isNotBlank()) append("Published: ${rel.publishedAtIso.take(10)}\n")
                    append("SHA-256: ${if (shaKnown) "Published (will verify)" else "Not published in release"}\n")
                    append("Safety: Package ID, minSdk & signing key checked before install")
                }
                notesCard.visibility = View.VISIBLE
                notesText.text = rel.releaseNotes.ifBlank { getString(R.string.updates_no_notes) }
                primaryActionBtn.text = getString(R.string.updates_download_btn)
                primaryActionBtn.visibility = View.VISIBLE
                laterBtn.visibility = View.VISIBLE
                releasePageBtn.visibility = View.VISIBLE
            }
        }
    }

    private fun onPrimaryAction() {
        val ready = downloadedFile
        val rel = currentRelease
        if (ready != null && ready.exists() && rel != null) {
            attemptInstall(ready, rel)
            return
        }
        val asset = currentAsset ?: return
        if (isDownloading && !isPaused) {
            downloader.pause()
            isPaused = true
            primaryActionBtn.text = getString(R.string.updates_resume_btn)
            return
        }
        startDownload(asset, rel?.expectedSha256For(asset).orEmpty())
    }

    private fun onSecondaryAction() {
        if (isDownloading || isPaused) {
            downloader.cancel()
            isDownloading = false
            isPaused = false
            progressBar.visibility = View.GONE
            progressText.visibility = View.GONE
            secondaryActionBtn.visibility = View.GONE
            primaryActionBtn.text = getString(R.string.updates_download_btn)
            statusBody.text = getString(R.string.updates_cancelled)
        }
    }

    private fun startDownload(asset: ReleaseAsset, expectedSha: String) {
        isDownloading = true
        isPaused = false
        downloadedFile = null
        progressBar.visibility = View.VISIBLE
        progressText.visibility = View.VISIBLE
        secondaryActionBtn.visibility = View.VISIBLE
        secondaryActionBtn.text = getString(R.string.updates_cancel_btn)
        primaryActionBtn.text = getString(R.string.updates_pause_btn)
        laterBtn.visibility = View.GONE
        checkBtn.isEnabled = false

        io.execute {
            val finalState = downloader.download(asset, expectedSha) { p ->
                runOnUiThread { renderDownloadProgress(p) }
            }
            runOnUiThread {
                isDownloading = false
                checkBtn.isEnabled = true
                if (finalState.phase == DownloadPhase.READY_TO_INSTALL) {
                    val file = File(finalState.filePath)
                    downloadedFile = file
                    isPaused = false
                    secondaryActionBtn.visibility = View.GONE
                    primaryActionBtn.text = getString(R.string.updates_install_btn)
                    statusBody.text = when (finalState.sha256Verified) {
                        true -> getString(R.string.updates_verified_ready)
                        else -> getString(R.string.updates_ready_unverified_sha)
                    }
                } else if (finalState.phase == DownloadPhase.PAUSED) {
                    isPaused = true
                    primaryActionBtn.text = getString(R.string.updates_resume_btn)
                } else {
                    isPaused = false
                    secondaryActionBtn.visibility = View.GONE
                    primaryActionBtn.text = getString(R.string.updates_retry_btn)
                }
            }
        }
    }

    private fun renderDownloadProgress(p: DownloadProgress) {
        when (p.phase) {
            DownloadPhase.CHECKING_STORAGE -> progressText.text = getString(R.string.updates_checking_storage)
            DownloadPhase.DOWNLOADING -> {
                progressBar.progress = p.percent
                progressText.text = String.format(
                    Locale.US,
                    "%d%% · %s / %s · %s/s",
                    p.percent,
                    formatBytes(p.downloadedBytes),
                    formatBytes(p.totalBytes),
                    formatBytes(p.bytesPerSecond),
                )
            }
            DownloadPhase.PAUSED -> progressText.text = getString(R.string.updates_paused_label, p.percent)
            DownloadPhase.VERIFYING -> {
                progressBar.progress = 100
                progressText.text = getString(R.string.updates_verifying_sha)
            }
            DownloadPhase.READY_TO_INSTALL -> progressText.text = getString(R.string.updates_download_done)
            DownloadPhase.CANCELLED -> progressText.text = getString(R.string.updates_cancelled)
            DownloadPhase.ERROR -> {
                progressText.text = p.errorMessage
                statusBody.text = p.errorMessage
            }
            DownloadPhase.IDLE -> Unit
        }
    }

    private fun attemptInstall(apkFile: File, rel: ReleaseInfo) {
        when (val check = UpdateInstaller.validateApk(this, apkFile)) {
            is InstallCheckResult.Ready -> {
                val res = UpdateInstaller.launchInstaller(
                    this,
                    apkFile,
                    rel.versionName,
                    rel.versionCode ?: -1,
                )
                if (res.isFailure) {
                    Toast.makeText(
                        this,
                        getString(R.string.updates_install_error, res.exceptionOrNull()?.message ?: "unknown"),
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
            is InstallCheckResult.NeedsInstallPermission -> {
                Toast.makeText(this, getString(R.string.updates_need_install_perm), Toast.LENGTH_LONG).show()
                runCatching { startActivity(UpdateInstaller.unknownSourcesSettingsIntent(this)) }
            }
            is InstallCheckResult.InvalidApk -> {
                apkFile.delete()
                downloadedFile = null
                primaryActionBtn.text = getString(R.string.updates_download_btn)
                statusBody.text = check.reason
                Toast.makeText(this, check.reason, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun updateLastCheckedLabel() {
        val ts = prefs.lastCheckedAtMs
        lastCheckedText.text = if (ts > 0L) {
            getString(R.string.updates_last_checked, DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ts)))
        } else {
            getString(R.string.updates_never_checked)
        }
    }

    private fun refreshHistoryLabel() {
        val entries = prefs.history(10)
        if (entries.isEmpty()) {
            historyText.text = getString(R.string.updates_history_empty)
            return
        }
        val df = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        historyText.text = entries.joinToString("\n\n") { e ->
            val codePart = if (e.versionCode > 0) " (${e.versionCode})" else ""
            "v${e.versionName}$codePart · ${e.outcome}\n${df.format(Date(e.timestampMs))}${if (e.note.isNotBlank()) " · ${e.note}" else ""}"
        }
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
        bytes >= 1_024L -> String.format(Locale.US, "%.0f KB", bytes / 1_024.0)
        else -> "$bytes B"
    }

    private fun sectionHeader(title: String) = TextView(this).apply {
        text = title.uppercase(Locale.US)
        typeface = ResourcesCompat.getFont(this@UpdateActivity, R.font.space_grotesk)
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(color(R.color.text_dim))
        setPadding(dp(2), dp(16), dp(2), dp(6))
    }

    private fun card() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(16).toFloat()
    }

    private fun body(c: MaterialCardView) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        c.addView(this)
    }

    private fun tonalBtn(label: String, onClick: () -> Unit) = MaterialButton(this).apply {
        text = label
        isAllCaps = false
        minimumHeight = dp(48)
        setBackgroundColor(color(R.color.surface_high))
        setTextColor(color(R.color.text))
        cornerRadius = dp(12)
        setOnClickListener { onClick() }
    }

    private fun outlinedBtn(label: String, onClick: () -> Unit) = MaterialButton(
        this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle,
    ).apply {
        text = label
        isAllCaps = false
        minimumHeight = dp(48)
        setTextColor(color(R.color.text))
        strokeColor = ColorStateList.valueOf(color(R.color.stroke))
        cornerRadius = dp(12)
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
