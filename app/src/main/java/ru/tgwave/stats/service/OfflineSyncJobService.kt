package ru.tgwave.stats.service

import android.app.job.JobParameters
import android.app.job.JobService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import ru.tgwave.stats.data.StatsRepository

class OfflineSyncJobService : JobService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val jobParams = params ?: return false
        activeJob?.cancel()
        activeJob = scope.launch {
            var reschedule = false
            try {
                val repo = StatsRepository.getInstance(applicationContext)
                if (!repo.isCatalogV5Migrated()) {
                    reschedule = !repo.runCatalogV5MigrationIfNeeded()
                } else {
                    repo.refreshMissingEnrichments(maxItems = 50)
                }
            } catch (_: Throwable) {
                reschedule = true
            } finally {
                jobFinished(jobParams, reschedule)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        activeJob?.cancel()
        activeJob = null
        return true
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}
