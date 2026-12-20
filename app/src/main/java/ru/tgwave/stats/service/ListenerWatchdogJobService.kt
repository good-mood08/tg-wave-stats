package ru.tgwave.stats.service

import android.app.job.JobParameters
import android.app.job.JobService

class ListenerWatchdogJobService : JobService() {

    override fun onStartJob(params: JobParameters?): Boolean {
        val ctx = applicationContext
        if (TelegramMediaListenerService.isNotificationAccessGranted(ctx) &&
            !TelegramMediaListenerService.isServiceConnected
        ) {
            TelegramMediaListenerService.ensureServiceBound(ctx, forceToggle = false)
        }
        return false
    }

    override fun onStopJob(params: JobParameters?): Boolean = false
}
