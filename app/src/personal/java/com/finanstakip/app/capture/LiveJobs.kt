package com.finanstakip.app.capture

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.PersistableBundle
import com.finanstakip.app.auth.AuthRejected
import com.finanstakip.app.auth.PersonalServices
import com.finanstakip.app.rehearsal.ServiceFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

internal object LiveJobs {
    fun schedule(context: Context, due: Long) {
        if (PersonalServices.configured == null) return
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        val id = ((due xor (due ushr 32)).toInt() and 0x3fffffff) or 0x40000000
        if (scheduler.getPendingJob(id) != null) return
        val spec = JobInfo.Builder(id, ComponentName(context, LiveCaptureJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency((due - System.currentTimeMillis()).coerceAtLeast(0))
            .setBackoffCriteria(60_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .setPersisted(true)
            .setExtras(PersistableBundle().apply { putBoolean("foreground_flush", due == 0L) })
        scheduler.schedule(spec.build())
    }
}

class LiveCaptureJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val active = mutableMapOf<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        if (PersonalServices.configured == null) return false
        active[params.jobId] = scope.launch {
            var retry = false
            try {
                LiveDelivery.drain(applicationContext, params.extras.getBoolean("foreground_flush"))
            } catch (e: CancellationException) {
                throw e
            } catch (_: AuthRejected) {
                LiveIntake.update(LiveState.CHECK_LOGIN)
            } catch (e: ServiceFailure) {
                retry = e.status !in setOf(401, 403)
                LiveIntake.update(if (retry) LiveState.RETRY else LiveState.CHECK_LOGIN)
            } catch (_: Exception) {
                retry = true
                LiveIntake.update(LiveState.RETRY)
            }
            active.remove(params.jobId)
            jobFinished(params, retry)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        active.remove(params.jobId)?.cancel()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
