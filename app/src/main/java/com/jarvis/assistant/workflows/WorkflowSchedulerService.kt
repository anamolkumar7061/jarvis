package com.jarvis.assistant.workflows

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.PersistableBundle
import com.jarvis.assistant.security.DiagnosticLog
import java.util.concurrent.Executors

/**
 * Android JobScheduler-backed runner for enabled [TriggerType.SCHEDULED] workflows.
 * Respects device battery optimization, network constraints, and reboot persistence without extra AAR dependencies.
 */
class WorkflowSchedulerService : JobService() {
    private val io = Executors.newSingleThreadExecutor()

    override fun onStartJob(params: JobParameters): Boolean {
        val workflowId = params.extras.getString(EXTRA_WORKFLOW_ID).orEmpty()
        if (workflowId.isBlank()) return false
        io.execute {
            runCatching {
                val store = WorkflowStore(applicationContext)
                val wf = store.findById(workflowId)
                if (wf != null && wf.enabled) {
                    val outcome = WorkflowEngine(applicationContext, store = store).runWorkflow(wf)
                    DiagnosticLog.record(
                        applicationContext,
                        if (outcome.success) "INFO" else "WARN",
                        "WorkflowJob",
                        "${wf.name}: ${outcome.summary.take(120)}",
                    )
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
        private const val EXTRA_WORKFLOW_ID = "workflow_id"
        private const val JOB_ID_BASE = 42000

        fun jobIdFor(workflowId: String): Int =
            JOB_ID_BASE + (workflowId.hashCode() and 0x7FFF) % 5000

        fun syncSchedules(context: Context) {
            val app = context.applicationContext
            val js = app.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            val workflows = WorkflowStore(app).all()

            // Cancel existing workflow jobs in our ID range before re-scheduling active ones.
            js.allPendingJobs.forEach { info ->
                if (info.id in JOB_ID_BASE until (JOB_ID_BASE + 5000)) {
                    js.cancel(info.id)
                }
            }

            workflows.filter { it.enabled && it.triggerType == TriggerType.SCHEDULED }.forEach { wf ->
                val intervalMs = wf.intervalMinutes.coerceAtLeast(15) * 60_000L
                val extras = PersistableBundle().apply { putString(EXTRA_WORKFLOW_ID, wf.id) }
                val netType = if (wf.requireWifi) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY
                val job = JobInfo.Builder(jobIdFor(wf.id), ComponentName(app, WorkflowSchedulerService::class.java))
                    .setExtras(extras)
                    .setRequiredNetworkType(netType)
                    .setPeriodic(intervalMs)
                    .setPersisted(true)
                    .build()
                js.schedule(job)
            }
        }
    }
}
