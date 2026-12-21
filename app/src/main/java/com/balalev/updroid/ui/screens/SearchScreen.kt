package com.balalev.updroid.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.balalev.updroid.domain.SearchSnapshot
import com.balalev.updroid.domain.model.InstallTaskState
import com.balalev.updroid.domain.model.SearchResult
import com.balalev.updroid.domain.model.SourceId
import com.balalev.updroid.ui.components.ExpressiveSearchBar
import com.balalev.updroid.ui.components.RemoteAppIcon
import com.balalev.updroid.ui.components.SourceBadge
import com.balalev.updroid.ui.components.formatFileSize

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SearchScreen(
    query: String,
    selectedSources: Set<SourceId>,
    searchSnapshot: SearchSnapshot,
    installStates: Map<String, InstallTaskState>,
    installedPackages: Set<String> = emptySet(),
    extraBottomPadding: Dp = 0.dp,
    onQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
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

    val topResultKey = searchSnapshot.results.firstOrNull()?.let { "${it.sourceId.name}:${it.packageName}" }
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
        } else if (searchSnapshot.results.isEmpty() && !searchSnapshot.isSearching) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.search_no_results, query),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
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
                    items = searchSnapshot.results,
                    key = { "${it.sourceId.name}:${it.packageName}" },
                    contentType = { "search_result" }
                ) { result ->
                    val state = installStates[result.packageName] ?: InstallTaskState.Idle
                    val isInstalled = result.packageName in installedPackages ||
                        state is InstallTaskState.Success
                    SearchResultCard(
                        result = result,
                        installState = state,
                        isInstalled = isInstalled,
                        onInstallClick = { onInstallClick(result) },
                        onOpenApp = { onOpenApp(result.packageName) },
                        onCancelDownload = { onCancelDownload(result.packageName) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchResultCard(
    result: SearchResult,
    installState: InstallTaskState,
    isInstalled: Boolean,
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
                if (isInstalled && !isBusy) {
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
                    val isDirect = !result.downloadUrl.isNullOrBlank()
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
                        Text(
                            text = stringResource(
                                if (isDirect) R.string.action_install else R.string.action_open
                            )
                        )
                    }
                }
            }
        }
    }
}
