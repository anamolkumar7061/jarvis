package com.jarvis.assistant.update

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.jarvis.assistant.config.AppLinks
import com.jarvis.assistant.security.DiagnosticLog
import java.util.concurrent.Executors

/**
 * Android JobScheduler-backed periodic update checker.
 * Matches the repository's existing WorkflowSchedulerService pattern (zero extra AAR dependencies),
 * respects network type, charging/battery constraints, and auto-check user settings.
 */
class UpdateSchedulerService : JobService() {
    private val io = Executors.newSingleThreadExecutor()

    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        val prefs = UpdatePrefs(app)
        if (!prefs.autoCheckEnabled || !AppLinks.isRepoConfigured) return false

        io.execute {
            runCatching {
                val res = GitHubReleaseChecker().checkForUpdate(app, includePrereleases = prefs.includePrereleases)
                prefs.lastCheckedAtMs = System.currentTimeMillis()
                when (res) {
                    is UpdateCheckResult.UpdateAvailable -> {
                        prefs.cachedLatestTag = res.release.tagName
                        prefs.cachedLatestUrl = res.release.htmlUrl
                        UpdateNotifier.notifyUpdateAvailable(app, res)
                        DiagnosticLog.record(app, "INFO", "UpdateJob", "Update available: ${res.release.tagName}")
                    }
                    is UpdateCheckResult.UpToDate -> {
                        prefs.cachedLatestTag = res.latestRelease?.tagName.orEmpty()
                        prefs.cachedLatestUrl = res.latestRelease?.htmlUrl.orEmpty()
                    }
                    is UpdateCheckResult.Error -> {
                        DiagnosticLog.record(app, "WARN", "UpdateJob", res.message)
                    }
                    is UpdateCheckResult.NotConfigured -> Unit
                }
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    companion object {
        const val JOB_ID = 49100

        fun syncSchedule(context: Context) {
            val app = context.applicationContext
            val js = app.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            val prefs = UpdatePrefs(app)
            if (!prefs.autoCheckEnabled || prefs.checkIntervalHours <= 0 || !AppLinks.isRepoConfigured) {
                js.cancel(JOB_ID)
                UpdateCheckWorker.sync(app)
                return
            }
            val intervalMs = prefs.checkIntervalHours.coerceAtLeast(6) * 3_600_000L
            val netType = if (prefs.wifiOnlyChecks) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY
            val job = JobInfo.Builder(JOB_ID, ComponentName(app, UpdateSchedulerService::class.java))
                .setRequiredNetworkType(netType)
                .setRequiresBatteryNotLow(true)
                .setPeriodic(intervalMs)
                .setPersisted(true)
                .build()
            js.schedule(job)
            UpdateCheckWorker.sync(app)
        }

        /** Triggers a throttled non-blocking startup check if due and auto-check is enabled. */
        fun maybeRunStartupCheck(context: Context) {
            val app = context.applicationContext
            val prefs = UpdatePrefs(app)
            if (!AppLinks.isRepoConfigured || !prefs.shouldRunStartupCheck()) return
            Thread({
                runCatching {
                    val res = GitHubReleaseChecker().checkForUpdate(app, includePrereleases = prefs.includePrereleases)
                    prefs.lastCheckedAtMs = System.currentTimeMillis()
                    if (res is UpdateCheckResult.UpdateAvailable) {
                        prefs.cachedLatestTag = res.release.tagName
                        prefs.cachedLatestUrl = res.release.htmlUrl
                        UpdateNotifier.notifyUpdateAvailable(app, res)
                    }
                }
            }, "jarvis-update-startup").apply {
                isDaemon = true
                start()
            }
        }
    }
}
