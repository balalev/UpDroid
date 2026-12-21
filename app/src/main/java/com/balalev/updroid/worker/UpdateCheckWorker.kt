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
import com.balalev.updroid.domain.model.AppUpdate
import com.balalev.updroid.domain.model.BackgroundInterval
import com.balalev.updroid.domain.model.UpdateHistoryEntry
import com.balalev.updroid.widget.UpDroidWidgetUpdater
import kotlinx.coroutines.CancellationException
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

            val updates = finalSnapshot.updates
            if (updates.isEmpty() && finalSnapshot.isInconclusive) {
                // Nothing was really checked: keep the previous widget content instead of "up to date".
                UpDroidWidgetUpdater.stopRefreshing(applicationContext)
                return if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.success()
            }
            val autoUpdated = mutableListOf<AppUpdate>()
            val remainingUpdates = mutableListOf<AppUpdate>()

            val canAutoUpdate = settings.useShizuku &&
                settings.autoUpdateWithShizuku &&
                container.apkInstaller.isShizukuReady()

            if (canAutoUpdate && updates.isNotEmpty()) {
                // Updating UpDroid kills this process, so it has to be the last one.
                for (update in updates.sortedBy { it.packageName == applicationContext.packageName }) {
                    val downloadUrl = update.downloadUrl
                    if (downloadUrl.isNullOrBlank()) {
                        remainingUpdates += update
                        continue
                    }
                    val ok = runCatching {
                        val file = container.apkDownloader.download(
                            url = downloadUrl,
                            packageName = update.packageName,
                            isSplitArchive = update.isSplitArchive
                        ) { _, _, _ -> }
                        container.apkInstaller.installApkFile(
                            file = file,
                            packageName = update.packageName,
                            useShizuku = true
                        )
                    }.isSuccess

                    if (ok) {
                        autoUpdated += update
                        container.preferencesRepository.addHistoryEntry(
                            UpdateHistoryEntry(
                                packageName = update.packageName,
                                appName = update.appName,
                                fromVersion = update.currentVersionName,
                                toVersion = update.newVersionName,
                                sourceId = update.sourceId,
                                timestampMillis = System.currentTimeMillis(),
                                autoInstalled = true
                            )
                        )
                    } else {
                        remainingUpdates += update
                    }
                }
            } else {
                remainingUpdates.addAll(updates)
            }

            runCatching {
                UpDroidWidgetUpdater.pushUpdates(applicationContext, remainingUpdates)
            }

            if (autoUpdated.isNotEmpty()) {
                NotificationHelper.showAutoUpdatedNotification(applicationContext, autoUpdated)
            }
            val hasNewUpdates = container.preferencesRepository.markNotified(
                versionKeys = remainingUpdates.mapTo(mutableSetOf()) { it.ignoreVersionKey },
                keepPrevious = finalSnapshot.failedSources.isNotEmpty()
            )
            if (hasNewUpdates) {
                NotificationHelper.showUpdatesNotification(applicationContext, remainingUpdates)
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            UpDroidWidgetUpdater.stopRefreshing(applicationContext)
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        }
    }

    private companion object {
        const val MAX_RETRIES = 3
    }
}

class UpdateWorkScheduler(private val context: Context) {

    fun schedule(
        interval: BackgroundInterval,
        wifiOnly: Boolean,
        requireCharging: Boolean = false
    ) {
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
            .setRequiresCharging(requireCharging)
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
