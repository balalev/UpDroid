package com.balalev.updroid.domain

import android.os.Build
import com.balalev.updroid.data.InstalledAppsProvider
import com.balalev.updroid.data.prefs.UserSettings
import com.balalev.updroid.data.source.AppSource
import com.balalev.updroid.data.source.FDroidRepoSource
import com.balalev.updroid.data.source.SourceContext
import com.balalev.updroid.domain.model.AppUpdate
import com.balalev.updroid.domain.model.CustomFDroidRepo
import com.balalev.updroid.domain.model.InstalledApp
import com.balalev.updroid.domain.model.SearchResult
import com.balalev.updroid.domain.model.SourceId
import com.balalev.updroid.domain.model.SourceScanStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.atomic.AtomicReference

data class ScanSnapshot(
    val updates: List<AppUpdate> = emptyList(),
    val sourceStatuses: List<SourceScanStatus> = emptyList(),
    val isScanning: Boolean = false
) {
    val failedSources: List<SourceScanStatus>
        get() = sourceStatuses.filter { !it.isRunning && it.error != null }

    /** True if so many sources failed that an empty list says nothing about the apps being up to date. */
    val isInconclusive: Boolean
        get() = !isScanning && failedSources.isNotEmpty() && failedSources.size * 2 >= sourceStatuses.size
}

data class SearchSnapshot(
    val results: List<SearchResult> = emptyList(),
    val isSearching: Boolean = false,
    val failedSources: Set<SourceId> = emptySet()
)

class UpdateEngine(
    private val installedAppsRepo: InstalledAppsProvider,
    private val sources: List<AppSource>,
    private val cacheDir: File,
    private val customFDroidSourceFactory: (CustomFDroidRepo) -> AppSource? = { null }
) {

    fun scanForUpdates(
        settings: UserSettings,
        forceRefreshCache: Boolean = false
    ): Flow<ScanSnapshot> = channelFlow {
        val activeSources = sources.filter { it.sourceId in settings.enabledSources }
        val customSources = settings.customFDroidRepos
            .filter { it.enabled && it.url.isNotBlank() }
            .mapNotNull { customFDroidSourceFactory(it) }

        if (activeSources.isEmpty() && customSources.isEmpty()) {
            send(ScanSnapshot(updates = emptyList(), sourceStatuses = emptyList(), isScanning = false))
            return@channelFlow
        }

        val installedApps = installedAppsRepo
            .getInstalledApps(includeSystemApps = settings.showSystemApps)
            .filterNot { it.packageName in settings.ignoredPackages }

        val sourceContext = SourceContext(
            deviceAbis = installedAppsRepo.getDeviceAbis(),
            sdkInt = Build.VERSION.SDK_INT,
            trackedRepos = settings.trackedRepos,
            githubToken = settings.githubToken,
            includePreReleases = settings.includePreReleases,
            forceRefreshCache = forceRefreshCache
        )

        val mutex = Mutex()
        val statuses = activeSources.associate {
            it.sourceId to SourceScanStatus(sourceId = it.sourceId, isRunning = true)
        }.toMutableMap()
        if (customSources.isNotEmpty() && SourceId.FDROID !in statuses) {
            statuses[SourceId.FDROID] = SourceScanStatus(sourceId = SourceId.FDROID, isRunning = true)
        }
        val collectedUpdates = mutableListOf<AppUpdate>()
        var remainingCustom = customSources.size
        var mainFDroidRunning = activeSources.any { it.sourceId == SourceId.FDROID }

        send(
            ScanSnapshot(
                updates = emptyList(),
                sourceStatuses = statuses.values.toList(),
                isScanning = true
            )
        )

        val jobs = activeSources.map { source ->
            launch {
                val outcome = checkSource(source, installedApps, sourceContext)
                mutex.withLock {
                    val found = outcome.updates.filter { it.isWanted(settings) }
                    collectedUpdates.addAll(found)
                    val prev = statuses[source.sourceId]
                    if (source.sourceId == SourceId.FDROID) mainFDroidRunning = false
                    val stillWaitingCustom = source.sourceId == SourceId.FDROID && remainingCustom > 0
                    statuses[source.sourceId] = SourceScanStatus(
                        sourceId = source.sourceId,
                        isRunning = stillWaitingCustom,
                        foundCount = (prev?.foundCount ?: 0) + found.size,
                        error = outcome.error ?: prev?.error
                    )
                    val merged = deduplicateUpdates(collectedUpdates, settings.sourcePriority)
                    val stillScanning = statuses.values.any { it.isRunning } || remainingCustom > 0
                    send(
                        ScanSnapshot(
                            updates = merged,
                            sourceStatuses = statuses.values.toList(),
                            isScanning = stillScanning
                        )
                    )
                }
            }
        }

        val customJobs = customSources.map { customSource ->
            launch {
                val outcome = checkSource(customSource, installedApps, sourceContext)
                mutex.withLock {
                    remainingCustom -= 1
                    val found = outcome.updates.filter { it.isWanted(settings) }
                    collectedUpdates.addAll(found)
                    val prev = statuses[SourceId.FDROID]
                    statuses[SourceId.FDROID] = SourceScanStatus(
                        sourceId = SourceId.FDROID,
                        isRunning = remainingCustom > 0 || mainFDroidRunning,
                        foundCount = (prev?.foundCount ?: 0) + found.size,
                        error = prev?.error ?: outcome.error
                    )
                    val merged = deduplicateUpdates(collectedUpdates, settings.sourcePriority)
                    val stillScanning = statuses.values.any { it.isRunning } || remainingCustom > 0
                    send(
                        ScanSnapshot(
                            updates = merged,
                            sourceStatuses = statuses.values.toList(),
                            isScanning = stillScanning
                        )
                    )
                }
            }
        }
        (jobs + customJobs).forEach { it.join() }
    }

    fun searchApps(
        query: String,
        selectedSources: Set<SourceId>,
        settings: UserSettings
    ): Flow<SearchSnapshot> = channelFlow {
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            send(SearchSnapshot(results = emptyList(), isSearching = false))
            return@channelFlow
        }

        val activeSources = sources.filter { it.sourceId in selectedSources }.toMutableList()
        if (SourceId.FDROID in selectedSources) {
            settings.customFDroidRepos
                .filter { it.enabled && it.url.isNotBlank() }
                .mapNotNull { customFDroidSourceFactory(it) }
                .let { activeSources.addAll(it) }
        }
        if (activeSources.isEmpty()) {
            send(SearchSnapshot(results = emptyList(), isSearching = false))
            return@channelFlow
        }

        val sourceContext = SourceContext(
            deviceAbis = installedAppsRepo.getDeviceAbis(),
            sdkInt = Build.VERSION.SDK_INT,
            trackedRepos = settings.trackedRepos,
            githubToken = settings.githubToken
        )

        val mutex = Mutex()
        val combined = mutableListOf<SearchResult>()
        val failed = mutableSetOf<SourceId>()
        var remaining = activeSources.size

        send(SearchSnapshot(results = emptyList(), isSearching = true))

        val jobs = activeSources.map { source ->
            launch {
                val failure = AtomicReference<Throwable?>(null)
                val found = try {
                    source.search(trimmed, sourceContext.copy(reportFailure = { failure.compareAndSet(null, it) }))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    failure.set(e)
                    emptyList()
                }

                mutex.withLock {
                    if (failure.get() != null) failed += source.sourceId
                    combined.addAll(found)
                    remaining -= 1
                    val sorted = combined
                        .distinctBy { "${it.sourceId}:${it.packageName}" }
                        .sortedWith(
                            compareByDescending<SearchResult> {
                                it.name.equals(trimmed, ignoreCase = true)
                            }.thenByDescending {
                                it.name.startsWith(trimmed, ignoreCase = true)
                            }.thenByDescending {
                                it.downloadUrl != null
                            }.thenBy {
                                it.name.lowercase()
                            }
                        )
                    send(SearchSnapshot(sorted, isSearching = remaining > 0, failedSources = failed.toSet()))
                }
            }
        }
        jobs.forEach { it.join() }
    }

    private class SourceOutcome(val updates: List<AppUpdate>, val error: String?)

    private suspend fun checkSource(
        source: AppSource,
        apps: List<InstalledApp>,
        context: SourceContext
    ): SourceOutcome {
        val failure = AtomicReference<Throwable?>(null)
        val updates = try {
            source.checkUpdates(apps, context.copy(reportFailure = { failure.compareAndSet(null, it) }))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Includes OutOfMemoryError: a failing source must be visible, not look like "no updates".
            failure.set(e)
            emptyList()
        }
        return SourceOutcome(updates, failure.get()?.let { it.message ?: it.javaClass.simpleName })
    }

    private fun AppUpdate.isWanted(settings: UserSettings): Boolean {
        val pinned = settings.pinnedAppSources[packageName]
        return ignoreVersionKey !in settings.ignoredVersions && (pinned == null || pinned == sourceId)
    }

    fun clearAllCaches() {
        sources.filterIsInstance<FDroidRepoSource>().forEach { it.clearCache() }
        File(cacheDir, "apks").deleteRecursively()
        File(cacheDir, "indices").deleteRecursively()
    }

    fun calculateCacheSizeBytes(): Long = calculateDirectorySize(File(cacheDir, "apks")) +
        calculateDirectorySize(File(cacheDir, "indices"))

    companion object {
        const val SELF_PACKAGE_NAME = "com.balalev.updroid"

        fun calculateDirectorySize(dir: File): Long {
            if (!dir.exists()) return 0L
            return dir.walkTopDown()
                .filter { it.isFile }
                .sumOf { it.length() }
        }

        fun deduplicateUpdates(
            updates: List<AppUpdate>,
            sourcePriority: List<SourceId> = SourceId.entries
        ): List<AppUpdate> {
            val priorityRank = sourcePriority.withIndex().associate { it.value to it.index }
            return updates
                .groupBy { it.packageName }
                .values
                .map { candidates ->
                    candidates.reduce { best, candidate ->
                        val candidateIsNewer = VersionComparator.isNewer(
                            installedVersionCode = best.newVersionCode,
                            installedVersionName = best.newVersionName,
                            remoteVersionCode = candidate.newVersionCode,
                            remoteVersionName = candidate.newVersionName
                        )
                        val bestIsNewer = VersionComparator.isNewer(
                            installedVersionCode = candidate.newVersionCode,
                            installedVersionName = candidate.newVersionName,
                            remoteVersionCode = best.newVersionCode,
                            remoteVersionName = best.newVersionName
                        )
                        val bestRank = priorityRank[best.sourceId] ?: Int.MAX_VALUE
                        val candidateRank = priorityRank[candidate.sourceId] ?: Int.MAX_VALUE
                        when {
                            candidateIsNewer -> candidate
                            bestIsNewer -> best
                            best.downloadUrl == null && candidate.downloadUrl != null -> candidate
                            candidate.downloadUrl == null && best.downloadUrl != null -> best
                            candidateRank < bestRank -> candidate
                            else -> best
                        }
                    }
                }
                .sortedWith(
                    compareByDescending<AppUpdate> { it.packageName == SELF_PACKAGE_NAME }
                        .thenBy { it.appName.lowercase() }
                )
        }
    }
}
