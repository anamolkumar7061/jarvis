package com.jarvis.assistant.update

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.jarvis.assistant.config.AppLinks
import com.jarvis.assistant.security.DiagnosticLog
import java.util.concurrent.TimeUnit

/**
 * WorkManager periodic update checker complementing [UpdateSchedulerService].
 * Honors Wi-Fi-only preference, battery-not-low constraint, draft exclusion,
 * prerelease channel toggle, and deduplicated notifications via [UpdateNotifier].
 */
class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : Worker(appContext, params) {

    override fun doWork(): Result {
        val app = applicationContext
        val prefs = UpdatePrefs(app)
        if (!prefs.autoCheckEnabled || !AppLinks.isRepoConfigured) {
            return Result.success()
        }
        return runCatching {
            val res = GitHubReleaseChecker().checkForUpdate(app, includePrereleases = prefs.includePrereleases)
            prefs.lastCheckedAtMs = System.currentTimeMillis()
            when (res) {
                is UpdateCheckResult.UpdateAvailable -> {
                    prefs.cachedLatestTag = res.release.tagName
                    prefs.cachedLatestUrl = res.release.htmlUrl
                    UpdateNotifier.notifyUpdateAvailable(app, res)
                    DiagnosticLog.record(app, "INFO", "UpdateWorker", "Update available: ${res.release.tagName}")
                }
                is UpdateCheckResult.UpToDate -> {
                    prefs.cachedLatestTag = res.latestRelease?.tagName.orEmpty()
                    prefs.cachedLatestUrl = res.latestRelease?.htmlUrl.orEmpty()
                }
                is UpdateCheckResult.Error -> {
                    DiagnosticLog.record(app, "WARN", "UpdateWorker", res.message)
                    return Result.retry()
                }
                is UpdateCheckResult.NotConfigured -> Unit
            }
            Result.success()
        }.getOrElse { err ->
            DiagnosticLog.record(app, "WARN", "UpdateWorker", err.message ?: "Update check failed")
            Result.retry()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "jarvis_periodic_update_check"

        fun sync(context: Context) {
            val app = context.applicationContext
            val prefs = UpdatePrefs(app)
            val wm = runCatching { WorkManager.getInstance(app) }.getOrNull() ?: return
            if (!prefs.autoCheckEnabled || prefs.checkIntervalHours <= 0 || !AppLinks.isRepoConfigured) {
                runCatching { wm.cancelUniqueWork(UNIQUE_WORK_NAME) }
                return
            }
            val hours = prefs.checkIntervalHours.toLong().coerceAtLeast(6L)
            val net = if (prefs.wifiOnlyChecks) NetworkType.UNMETERED else NetworkType.CONNECTED
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(net)
                .setRequiresBatteryNotLow(true)
                .build()
            val req = PeriodicWorkRequestBuilder<UpdateCheckWorker>(hours, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            runCatching {
                wm.enqueueUniquePeriodicWork(UNIQUE_WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
            }
        }
    }
}
