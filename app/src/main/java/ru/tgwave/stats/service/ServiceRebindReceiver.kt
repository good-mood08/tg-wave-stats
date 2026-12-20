package ru.tgwave.stats.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ServiceRebindReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val ctx = context ?: return
        val action = intent?.action ?: return
        if (action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED
        ) {
            TelegramMediaListenerService.ensureServiceBound(ctx, forceToggle = true)
            BackgroundJobs.scheduleWatchdog(ctx)
            BackgroundJobs.scheduleOfflineSync(ctx)
        }
    }
}
