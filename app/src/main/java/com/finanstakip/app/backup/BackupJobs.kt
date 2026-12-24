package com.finanstakip.app.backup

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

internal object BackupJobs {
    private val ids = listOf(0x2b610a, 0x2b610b)
    private val running = mutableSetOf<Int>()
    @Synchronized fun started(id: Int) { running.add(id) }
    @Synchronized fun finished(id: Int) { running.remove(id) }

    @Synchronized fun schedule(context: Context) {
        if (!BackupManager.linked(context)) return
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        // An edit made while one upload is finishing must have its own pending job.
        val id = ids.firstOrNull { it !in running } ?: return
        if (scheduler.getPendingJob(id) != null) return
        val spec = JobInfo.Builder(id, ComponentName(context, BudgetBackupJob::class.java))
            .setMinimumLatency(3_000)
            .setPersisted(true)
            .setBackoffCriteria(30_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
        try {
            scheduler.schedule(spec.build())
        } catch (_: IllegalStateException) {
            // The ledger has already committed. The next foreground sync can retry if Android's job quota is full.
        }
    }
}

class BudgetBackupJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val active = mutableMapOf<Int, Job>()
    override fun onStartJob(params: JobParameters): Boolean {
        if (!BackupManager.linked(applicationContext)) return false
        BackupJobs.started(params.jobId)
        active[params.jobId] = scope.launch {
            val retry = BackupManager.save(applicationContext) == BackupState.FAILED
            jobFinished(params, retry)
            active.remove(params.jobId)
            BackupJobs.finished(params.jobId)
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean {
        active.remove(params.jobId)?.cancel()
        BackupJobs.finished(params.jobId)
        return BackupManager.linked(applicationContext)
    }
    override fun onDestroy() {
        scope.cancel()
        active.keys.forEach(BackupJobs::finished)
        super.onDestroy()
    }
}
