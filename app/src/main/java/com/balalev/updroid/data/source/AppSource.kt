package com.balalev.updroid.data.source

import com.balalev.updroid.domain.model.AppUpdate
import com.balalev.updroid.domain.model.InstalledApp
import com.balalev.updroid.domain.model.SearchResult
import com.balalev.updroid.domain.model.SourceId
import com.balalev.updroid.domain.model.TrackedRepo

data class SourceContext(
    val deviceAbis: List<String>,
    val sdkInt: Int,
    val trackedRepos: List<TrackedRepo>,
    val githubToken: String,
    val includePreReleases: Boolean = false,
    val forceRefreshCache: Boolean = false
)

interface AppSource {
    val sourceId: SourceId

    suspend fun checkUpdates(
        apps: List<InstalledApp>,
        context: SourceContext
    ): List<AppUpdate>

    suspend fun search(
        query: String,
        context: SourceContext
    ): List<SearchResult>
}
