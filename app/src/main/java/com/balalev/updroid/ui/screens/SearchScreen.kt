package com.balalev.updroid.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.balalev.updroid.R
import com.balalev.updroid.domain.SearchGrouping
import com.balalev.updroid.domain.SearchSnapshot
import com.balalev.updroid.domain.VersionComparator
import com.balalev.updroid.domain.model.InstallTaskState
import com.balalev.updroid.domain.model.InstalledApp
import com.balalev.updroid.domain.model.SearchResult
import com.balalev.updroid.domain.model.SourceId
import com.balalev.updroid.ui.components.ExpressiveSearchBar
import com.balalev.updroid.ui.components.RemoteAppIcon
import com.balalev.updroid.ui.components.SourceBadge
import com.balalev.updroid.ui.components.formatFileSize

enum class SearchCardAction {
    INSTALL,
    UPDATE,
    OPEN_APP,
    OPEN_EXTERNAL
}

object SearchActionResolver {
    fun resolve(
        result: SearchResult,
        installedApp: InstalledApp?,
        installState: InstallTaskState
    ): SearchCardAction {
        if (installState is InstallTaskState.Success) {
            return SearchCardAction.OPEN_APP
        }
        val isDirect = !result.downloadUrl.isNullOrBlank()
        if (installedApp != null) {
            val hasNewer = VersionComparator.isNewer(
                installedVersionCode = installedApp.versionCode,
                installedVersionName = installedApp.versionName,
                remoteVersionCode = result.versionCode,
                remoteVersionName = result.versionName
            )
            return when {
                hasNewer && isDirect -> SearchCardAction.UPDATE
                hasNewer -> SearchCardAction.OPEN_EXTERNAL
                else -> SearchCardAction.OPEN_APP
            }
        }
        return if (isDirect) SearchCardAction.INSTALL else SearchCardAction.OPEN_EXTERNAL
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    query: String,
    selectedSources: Set<SourceId>,
    searchSnapshot: SearchSnapshot,
    installStates: Map<String, InstallTaskState>,
    installedAppsByPackage: Map<String, InstalledApp> = emptyMap(),
    recentSearches: List<String> = emptyList(),
    sourcePriority: List<SourceId> = SourceId.entries,
    extraBottomPadding: Dp = 0.dp,
    onQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onSelectRecentSearch: (String) -> Unit = onQueryChange,
    onClearRecentSearches: () -> Unit = {},
    onToggleSource: (SourceId) -> Unit,
    onInstallClick: (SearchResult) -> Unit,
    onOpenApp: (String) -> Unit = {},
    onCancelDownload: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val gridState = rememberLazyGridState()
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    var userScrolledAway by remember(query) { mutableStateOf(false) }

    LaunchedEffect(gridState.isScrollInProgress, gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset) {
        if (gridState.isScrollInProgress) {
            userScrolledAway = gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0
        } else if (gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0) {
            userScrolledAway = false
        }
    }

    val groups = remember(searchSnapshot.results, sourcePriority) {
        SearchGrouping.group(searchSnapshot.results, sourcePriority)
    }
    val topResultKey = groups.firstOrNull()?.packageName
    LaunchedEffect(topResultKey) {
        if (topResultKey != null && !userScrolledAway && !gridState.isScrollInProgress) {
            gridState.scrollToItem(0)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
            .imePadding()
    ) {
        TopAppBar(
            scrollBehavior = scrollBehavior,
            title = {
                Text(
                    text = stringResource(R.string.nav_search),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        )

        ExpressiveSearchBar(
            query = query,
            onQueryChange = onQueryChange,
            placeholder = stringResource(R.string.search_placeholder),
            clearContentDescription = stringResource(R.string.action_clear),
            onSearch = onSearchSubmit,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(
                items = SourceId.entries,
                key = { it.name },
                contentType = { "source_filter_chip" }
            ) { source ->
                FilterChip(
                    selected = source in selectedSources,
                    onClick = { onToggleSource(source) },
                    label = { Text(source.displayName) }
                )
            }
        }

        if (searchSnapshot.isSearching) {
            LinearWavyProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )
        }

        if (query.trim().length < 2) {
            if (recentSearches.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.search_recent_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        TextButton(onClick = onClearRecentSearches) {
                            Text(stringResource(R.string.history_clear))
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (recent in recentSearches) {
                            SuggestionChip(
                                onClick = { onSelectRecentSearch(recent) },
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text(recent) }
                            )
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.search_hint_min_chars),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else if (searchSnapshot.results.isEmpty() && !searchSnapshot.isSearching) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.search_no_results, query),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (searchSnapshot.failedSources.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(
                                R.string.updates_partial,
                                searchSnapshot.failedSources.joinToString { it.displayName }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 310.dp),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 16.dp,
                    bottom = 16.dp + extraBottomPadding
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(
                    items = groups,
                    key = { it.packageName },
                    contentType = { "search_result" }
                ) { group ->
                    var selectedSource by rememberSaveable(group.packageName) {
                        mutableStateOf<SourceId?>(null)
                    }
                    val result = group.offers.firstOrNull { it.sourceId == selectedSource } ?: group.offers.first()
                    val state = installStates[result.packageName] ?: InstallTaskState.Idle
                    val cardAction = SearchActionResolver.resolve(
                        result = result,
                        installedApp = installedAppsByPackage[result.packageName],
                        installState = state
                    )
                    SearchResultCard(
                        result = result,
                        offers = group.offers,
                        onSelectSource = { selectedSource = it },
                        installState = state,
                        cardAction = cardAction,
                        onInstallClick = { onInstallClick(result) },
                        onOpenApp = { onOpenApp(result.packageName) },
                        onCancelDownload = { onCancelDownload(result.packageName) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun SearchResultCard(
    result: SearchResult,
    offers: List<SearchResult>,
    onSelectSource: (SourceId) -> Unit,
    installState: InstallTaskState,
    cardAction: SearchCardAction,
    onInstallClick: () -> Unit,
    onOpenApp: () -> Unit,
    onCancelDownload: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        border = BorderStroke(
            width = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RemoteAppIcon(iconUrl = result.iconUrl, size = 50.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = result.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SourceBadge(sourceId = result.sourceId)
                        Text(
                            text = result.versionName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        formatFileSize(result.fileSizeBytes)?.let { size ->
                            Text(
                                text = "• $size",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (result.summary.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = result.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (offers.size > 1) {
                FlowRow(
                    modifier = Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (offer in offers) {
                        FilterChip(
                            selected = offer.sourceId == result.sourceId,
                            onClick = { onSelectSource(offer.sourceId) },
                            label = { Text(offer.sourceId.displayName) }
                        )
                    }
                }
            }
            if (result.uploader != null) {
                Row(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.search_uploader, result.uploader),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            AnimatedVisibility(
                visible = installState !is InstallTaskState.Idle &&
                    installState !is InstallTaskState.Success
            ) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    when (installState) {
                        is InstallTaskState.Downloading -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    if (installState.progress >= 0f) {
                                        LinearWavyProgressIndicator(
                                            progress = { installState.progress },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    } else {
                                        LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    }
                                }
                                IconButton(
                                    onClick = onCancelDownload,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.action_cancel),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        InstallTaskState.Installing -> LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                        is InstallTaskState.Error -> Text(
                            text = if (installState.message == "SIGNATURE_MISMATCH") {
                                stringResource(R.string.error_signature_mismatch)
                            } else {
                                installState.message
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        else -> Unit
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                val isBusy = installState is InstallTaskState.Downloading ||
                    installState is InstallTaskState.Installing
                if (cardAction == SearchCardAction.OPEN_APP && !isBusy) {
                    FilledTonalButton(
                        onClick = onOpenApp,
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(text = stringResource(R.string.action_open))
                    }
                } else {
                    val isDirect = cardAction == SearchCardAction.INSTALL || cardAction == SearchCardAction.UPDATE
                    val labelRes = when (cardAction) {
                        SearchCardAction.UPDATE -> R.string.action_update
                        SearchCardAction.INSTALL -> R.string.action_install
                        else -> R.string.action_open
                    }
                    Button(
                        onClick = onInstallClick,
                        enabled = !isBusy,
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = if (isDirect) Icons.Rounded.Download else Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(text = stringResource(labelRes))
                    }
                }
            }
        }
    }
}
