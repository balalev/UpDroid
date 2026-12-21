package com.balalev.updroid.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.balalev.updroid.UpDroidApplication
import com.balalev.updroid.domain.model.BackgroundInterval
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import java.util.concurrent.TimeUnit

class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? UpDroidApplication ?: return Result.failure()
        val container = app.container

        return try {
            val settings = container.preferencesRepository.settingsFlow.first()
            val finalSnapshot = container.updateEngine
                .scanForUpdates(settings = settings, forceRefreshCache = false)
                .last()

            if (finalSnapshot.updates.isNotEmpty()) {
                NotificationHelper.showUpdatesNotification(applicationContext, finalSnapshot.updates)
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

class UpdateWorkScheduler(private val context: Context) {

    fun schedule(interval: BackgroundInterval, wifiOnly: Boolean) {
        val workManager = WorkManager.getInstance(context)
        if (interval == BackgroundInterval.OFF || interval.hours <= 0L) {
            workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
            return
        }

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(
                if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
            )
            .setRequiresBatteryNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(
            repeatInterval = interval.hours,
            repeatIntervalTimeUnit = TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "updroid_periodic_update_check"
    }
}
