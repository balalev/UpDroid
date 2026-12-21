package com.balalev.updroid.domain

import android.os.Build
import com.balalev.updroid.data.InstalledAppsRepository
import com.balalev.updroid.data.prefs.UserSettings
import com.balalev.updroid.data.source.AppSource
import com.balalev.updroid.data.source.FDroidRepoSource
import com.balalev.updroid.data.source.SourceContext
import com.balalev.updroid.domain.model.AppUpdate
import com.balalev.updroid.domain.model.SearchResult
import com.balalev.updroid.domain.model.SourceId
import com.balalev.updroid.domain.model.SourceScanStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

data class ScanSnapshot(
    val updates: List<AppUpdate> = emptyList(),
    val sourceStatuses: List<SourceScanStatus> = emptyList(),
    val isScanning: Boolean = false
)

data class SearchSnapshot(
    val results: List<SearchResult> = emptyList(),
    val isSearching: Boolean = false
)

class UpdateEngine(
    private val installedAppsRepo: InstalledAppsRepository,
    private val sources: List<AppSource>,
    private val cacheDir: File
) {

    fun scanForUpdates(
        settings: UserSettings,
        forceRefreshCache: Boolean = false
    ): Flow<ScanSnapshot> = channelFlow {
        val activeSources = sources.filter { it.sourceId in settings.enabledSources }
        if (activeSources.isEmpty()) {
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
        val collectedUpdates = mutableListOf<AppUpdate>()

        send(
            ScanSnapshot(
                updates = emptyList(),
                sourceStatuses = statuses.values.toList(),
                isScanning = true
            )
        )

        val jobs = activeSources.map { source ->
            launch {
                val result = runCatching {
                    source.checkUpdates(installedApps, sourceContext)
                }
                mutex.withLock {
                    val found = result.getOrDefault(emptyList())
                        .filterNot { it.ignoreVersionKey in settings.ignoredVersions }
                    collectedUpdates.addAll(found)
                    statuses[source.sourceId] = SourceScanStatus(
                        sourceId = source.sourceId,
                        isRunning = false,
                        foundCount = found.size,
                        error = result.exceptionOrNull()?.localizedMessage
                    )
                    val merged = deduplicateUpdates(collectedUpdates)
                    val stillScanning = statuses.values.any { it.isRunning }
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
        jobs.forEach { it.join() }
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

        val activeSources = sources.filter { it.sourceId in selectedSources }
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
        var remaining = activeSources.size

        send(SearchSnapshot(results = emptyList(), isSearching = true))

        val jobs = activeSources.map { source ->
            launch {
                val found = runCatching {
                    source.search(trimmed, sourceContext)
                }.getOrDefault(emptyList())

                mutex.withLock {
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
                    send(SearchSnapshot(results = sorted, isSearching = remaining > 0))
                }
            }
        }
        jobs.forEach { it.join() }
    }

    fun clearAllCaches() {
        sources.filterIsInstance<FDroidRepoSource>().forEach { it.clearCache() }
        File(cacheDir, "apks").deleteRecursively()
        File(cacheDir, "indices").deleteRecursively()
    }

    private fun deduplicateUpdates(updates: List<AppUpdate>): List<AppUpdate> {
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
                    when {
                        candidateIsNewer -> candidate
                        best.downloadUrl == null && candidate.downloadUrl != null -> candidate
                        else -> best
                    }
                }
            }
            .sortedBy { it.appName.lowercase() }
    }
}
