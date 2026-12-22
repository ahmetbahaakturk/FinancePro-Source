package com.finanstakip.app.backup

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.finanstakip.app.auth.PersonalServices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

internal object BackupJobs {
    private const val PERIODIC_JOB = 0x2b610c
    private const val SIX_HOURS_MS = 6L * 60 * 60 * 1000
    private val ids = listOf(0x2b610a, 0x2b610b)
    private val running = mutableSetOf<Int>()
    @Synchronized fun started(id: Int) { running.add(id) }
    @Synchronized fun finished(id: Int) { running.remove(id) }

    fun isPeriodic(id: Int) = id == PERIODIC_JOB

    fun ensurePeriodic(context: Context) {
        if (PersonalServices.configured == null) return
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (scheduler.getPendingJob(PERIODIC_JOB) != null) return
        val spec = JobInfo.Builder(PERIODIC_JOB, ComponentName(context, BudgetBackupJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(SIX_HOURS_MS)
            .setPersisted(true)
            .build()
        try {
            scheduler.schedule(spec)
        } catch (_: IllegalStateException) {
            // Foreground reconciliation also checks edits after an interrupted process.
        }
    }

    @Synchronized fun schedule(context: Context) {
        if (PersonalServices.configured == null) return
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        // An edit made while one upload is finishing must have its own pending job.
        val id = ids.firstOrNull { it !in running } ?: return
        if (scheduler.getPendingJob(id) != null) return
        val spec = JobInfo.Builder(id, ComponentName(context, BudgetBackupJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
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
        if (PersonalServices.configured == null) return false
        BackupJobs.started(params.jobId)
        active[params.jobId] = scope.launch {
            val periodic = BackupJobs.isPeriodic(params.jobId)
            val alreadySaved = BackupManager.status.value.phase == BackupPhase.SAVED && !BackupManager.pending(applicationContext)
            val phase = if (periodic || !alreadySaved) BackupManager.sync(applicationContext) else BackupPhase.SAVED
            val retry = phase == BackupPhase.PENDING || phase == BackupPhase.SAVED && BackupManager.pending(applicationContext)
            if (periodic && retry) BackupJobs.schedule(applicationContext)
            jobFinished(params, !periodic && retry)
            active.remove(params.jobId)
            BackupJobs.finished(params.jobId)
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean {
        active.remove(params.jobId)?.cancel()
        BackupJobs.finished(params.jobId)
        return !BackupJobs.isPeriodic(params.jobId)
    }
    override fun onDestroy() {
        scope.cancel()
        active.keys.forEach(BackupJobs::finished)
        super.onDestroy()
    }
}
