package com.balalev.updroid.domain

import com.balalev.updroid.domain.model.SearchResult
import com.balalev.updroid.domain.model.SourceId

/** The same app offered by one or more sources; the first offer is the preferred one. */
data class SearchResultGroup(
    val packageName: String,
    val offers: List<SearchResult>
)

object SearchGrouping {
    /** Keeps the ranking of [results]; within an app, direct downloads and higher-priority sources come first. */
    fun group(
        results: List<SearchResult>,
        sourcePriority: List<SourceId> = SourceId.entries
    ): List<SearchResultGroup> = results
        .groupBy { it.packageName }
        .map { (packageName, offers) ->
            SearchResultGroup(
                packageName = packageName,
                offers = offers.sortedWith(
                    compareByDescending<SearchResult> { !it.downloadUrl.isNullOrBlank() }
                        .thenBy { sourcePriority.indexOf(it.sourceId) }
                )
            )
        }
}
