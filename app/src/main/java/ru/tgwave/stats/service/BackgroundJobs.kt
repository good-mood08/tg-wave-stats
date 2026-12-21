package ru.tgwave.stats.service

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context

object BackgroundJobs {

    const val JOB_ID_OFFLINE_SYNC = 4101
    const val JOB_ID_WATCHDOG = 4102

    fun scheduleOfflineSync(context: Context) {
        val appCtx = context.applicationContext
        val scheduler = appCtx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        if (scheduler.getPendingJob(JOB_ID_OFFLINE_SYNC) != null) return
        val component = ComponentName(appCtx, OfflineSyncJobService::class.java)
        val info = JobInfo.Builder(JOB_ID_OFFLINE_SYNC, component)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .setBackoffCriteria(60_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .build()
        runCatching { scheduler.schedule(info) }
    }

    fun scheduleWatchdog(context: Context) {
        val appCtx = context.applicationContext
        val scheduler = appCtx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        if (scheduler.getPendingJob(JOB_ID_WATCHDOG) != null) return
        val component = ComponentName(appCtx, ListenerWatchdogJobService::class.java)
        val info = JobInfo.Builder(JOB_ID_WATCHDOG, component)
            .setPeriodic(6L * 60L * 60_000L)
            .setPersisted(true)
            .build()
        runCatching { scheduler.schedule(info) }
    }
}
