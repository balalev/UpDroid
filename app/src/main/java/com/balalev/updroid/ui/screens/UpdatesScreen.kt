package com.balalev.updroid.ui.screens

import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.balalev.updroid.R
import com.balalev.updroid.data.source.GitHubRateLimitException
import com.balalev.updroid.domain.ScanSnapshot
import com.balalev.updroid.domain.UpdateEngine
import com.balalev.updroid.domain.model.AppUpdate
import com.balalev.updroid.domain.model.InstallTaskState
import com.balalev.updroid.domain.model.SourceId
import com.balalev.updroid.domain.model.SourceScanStatus
import com.balalev.updroid.domain.model.UpdateHistoryEntry
import com.balalev.updroid.ui.components.InstalledAppIcon
import com.balalev.updroid.ui.components.MarkdownChangelog
import com.balalev.updroid.ui.components.SourceBadge
import com.balalev.updroid.ui.components.VersionTransitionPill
import com.balalev.updroid.ui.components.formatFileSize
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdatesScreen(
    scanSnapshot: ScanSnapshot,
    installStates: Map<String, InstallTaskState>,
    updateHistory: List<UpdateHistoryEntry> = emptyList(),
    extraBottomPadding: Dp = 0.dp,
    onRefresh: (forceRefreshCache: Boolean) -> Unit,
    onInstallClick: (AppUpdate) -> Unit,
    onCancelDownload: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onUpdateAllClick: () -> Unit,
    onIgnoreVersion: (AppUpdate) -> Unit,
    onIgnoreApp: (String) -> Unit,
    onSaveApk: (AppUpdate) -> Unit = {},
    onClearHistory: () -> Unit = {},
    onRateLimitClick: () -> Unit = {},
    onSourceErrorClick: (SourceScanStatus) -> Unit = {},
    isUpdatingAll: Boolean = false,
    onCancelUpdateAll: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val packageManager = LocalContext.current.packageManager
    val gridState = rememberLazyGridState()
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    var changelogUpdate by remember { mutableStateOf<AppUpdate?>(null) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var selectedSourceFilter by remember { mutableStateOf<SourceId?>(null) }
    var userScrolledAway by remember { mutableStateOf(false) }

    val displayedUpdates = remember(scanSnapshot.updates, selectedSourceFilter) {
        val filter = selectedSourceFilter
        if (filter == null) scanSnapshot.updates
        else scanSnapshot.updates.filter { it.sourceId == filter }
    }

    LaunchedEffect(gridState.isScrollInProgress, gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset) {
        if (gridState.isScrollInProgress) {
            userScrolledAway = gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0
        } else if (gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0) {
            userScrolledAway = false
        }
    }

    val topUpdateKey = scanSnapshot.updates.firstOrNull()?.packageName
    LaunchedEffect(topUpdateKey) {
        if (topUpdateKey != null && !userScrolledAway && !gridState.isScrollInProgress) {
            gridState.scrollToItem(0)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
    ) {
        TopAppBar(
            scrollBehavior = scrollBehavior,
            title = {
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge
                    )
                    val subtitle = when {
                        scanSnapshot.isScanning -> stringResource(R.string.updates_checking)
                        scanSnapshot.updates.isEmpty() && scanSnapshot.isInconclusive ->
                            stringResource(R.string.updates_failed_title)
                        scanSnapshot.updates.isEmpty() -> stringResource(R.string.updates_all_up_to_date)
                        scanSnapshot.updates.size == 1 -> stringResource(R.string.updates_available_single)
                        else -> stringResource(R.string.updates_available_count, scanSnapshot.updates.size)
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            actions = {
                if (isUpdatingAll) {
                    OutlinedButton(
                        onClick = onCancelUpdateAll,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.padding(end = 4.dp)
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_cancel))
                    }
                } else if (scanSnapshot.updates.any { !it.downloadUrl.isNullOrBlank() }) {
                    FilledTonalButton(
                        onClick = onUpdateAllClick,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.padding(end = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdateAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.updates_update_all),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
                IconButton(onClick = { showHistorySheet = true }) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = stringResource(R.string.history_title)
                    )
                }
                IconButton(onClick = { onRefresh(true) }) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.updates_refresh)
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )

        if (scanSnapshot.sourceStatuses.isNotEmpty()) {
            SourceStatusStrip(
                statuses = scanSnapshot.sourceStatuses,
                selectedSource = selectedSourceFilter,
                onSourceClick = { status ->
                    if (status.error == GitHubRateLimitException.ERROR_CODE) {
                        onRateLimitClick()
                    } else if (status.error != null && status.foundCount == 0) {
                        onSourceErrorClick(status)
                    } else {
                        selectedSourceFilter = if (selectedSourceFilter == status.sourceId) {
                            null
                        } else {
                            status.sourceId
                        }
                    }
                }
            )
        }

        AnimatedVisibility(visible = scanSnapshot.isScanning && scanSnapshot.updates.isNotEmpty()) {
            LinearWavyProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp)
            )
        }

        val pullRefreshState = rememberPullToRefreshState()
        var isUserPullRefreshing by remember { mutableStateOf(false) }
        LaunchedEffect(scanSnapshot.isScanning) {
            if (!scanSnapshot.isScanning) {
                isUserPullRefreshing = false
            }
        }
        val showPullIndicator = isUserPullRefreshing && scanSnapshot.isScanning

        PullToRefreshBox(
            isRefreshing = showPullIndicator,
            onRefresh = {
                isUserPullRefreshing = true
                onRefresh(true)
            },
            state = pullRefreshState,
            indicator = {
                PullToRefreshDefaults.LoadingIndicator(
                    state = pullRefreshState,
                    isRefreshing = showPullIndicator,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            },
            modifier = Modifier.fillMaxSize()
        ) {
            if (scanSnapshot.updates.isEmpty() && scanSnapshot.isScanning) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        ContainedLoadingIndicator()
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.updates_searching_progress),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (scanSnapshot.updates.isEmpty() && !scanSnapshot.isScanning) {
                EmptyUpdatesState(
                    failedSources = scanSnapshot.failedSources.map { it.sourceId.displayName },
                    isInconclusive = scanSnapshot.isInconclusive,
                    onRefreshClick = { onRefresh(true) },
                    modifier = Modifier.fillMaxSize()
                )
            } else if (displayedUpdates.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(
                            R.string.updates_filter_empty,
                            selectedSourceFilter?.displayName.orEmpty()
                        ),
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
                        top = 12.dp,
                        bottom = 16.dp + extraBottomPadding
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = displayedUpdates,
                        key = { it.packageName },
                        contentType = { "update_card" }
                    ) { update ->
                        val state = installStates[update.packageName] ?: InstallTaskState.Idle
                        UpdateItemCard(
                            update = update,
                            installState = state,
                            packageManager = packageManager,
                            onInstallClick = { onInstallClick(update) },
                            onCancelDownload = { onCancelDownload(update.packageName) },
                            onOpenBrowser = { update.externalPageUrl?.let(onOpenUrl) },
                            onShowChangelog = { changelogUpdate = update },
                            onIgnoreVersion = { onIgnoreVersion(update) },
                            onIgnoreApp = { onIgnoreApp(update.packageName) },
                            onSaveApk = { onSaveApk(update) }
                        )
                    }
                }
            }
        }
    }

    changelogUpdate?.let { update ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { changelogUpdate = null },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = "${update.appName} • ${update.newVersionName}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                SourceBadge(sourceId = update.sourceId)
                Spacer(Modifier.height(16.dp))
                val notes = update.changelog?.ifBlank { null }
                if (notes != null) {
                    MarkdownChangelog(markdown = notes)
                } else {
                    Text(
                        text = stringResource(R.string.changelog_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
    if (showHistorySheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showHistorySheet = false },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.history_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    if (updateHistory.isNotEmpty()) {
                        TextButton(onClick = onClearHistory) {
                            Text(stringResource(R.string.history_clear))
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (updateHistory.isEmpty()) {
                    Text(
                        text = stringResource(R.string.history_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    updateHistory.forEachIndexed { idx, entry ->
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = entry.appName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                        .format(Date(entry.timestampMillis)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SourceBadge(sourceId = entry.sourceId)
                                if (entry.fromVersion.isNotBlank()) {
                                    VersionTransitionPill(
                                        currentVersion = entry.fromVersion,
                                        newVersion = entry.toVersion
                                    )
                                } else {
                                    Text(
                                        text = entry.toVersion,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                if (entry.autoInstalled) {
                                    Text(
                                        text = stringResource(R.string.history_auto_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                            }
                        }
                        if (idx < updateHistory.lastIndex) {
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SourceStatusStrip(
    statuses: List<SourceScanStatus>,
    selectedSource: SourceId?,
    onSourceClick: (SourceScanStatus) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(
            items = statuses,
            key = { it.sourceId.name },
            contentType = { "source_status" }
        ) { status ->
            val isSelected = selectedSource == status.sourceId
            val isRateLimited = status.error == GitHubRateLimitException.ERROR_CODE
            Surface(
                onClick = { onSourceClick(status) },
                shape = RoundedCornerShape(20.dp),
                color = when {
                    isRateLimited -> MaterialTheme.colorScheme.errorContainer
                    isSelected -> MaterialTheme.colorScheme.primaryContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    when {
                        status.isRunning -> LoadingIndicator(modifier = Modifier.size(16.dp))
                        status.error != null -> Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(14.dp)
                        )
                        else -> Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = when {
                            isRateLimited -> stringResource(R.string.github_rate_limit_chip)
                            !status.isRunning && status.foundCount > 0 ->
                                "${status.sourceId.displayName} (${status.foundCount})"
                            else -> status.sourceId.displayName
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            isRateLimited -> MaterialTheme.colorScheme.onErrorContainer
                            isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun UpdateItemCard(
    update: AppUpdate,
    installState: InstallTaskState,
    packageManager: PackageManager,
    onInstallClick: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenBrowser: () -> Unit,
    onShowChangelog: () -> Unit,
    onIgnoreVersion: () -> Unit,
    onIgnoreApp: () -> Unit,
    onSaveApk: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val isSelfUpdate = update.packageName == UpdateEngine.SELF_PACKAGE_NAME

    Card(
        onClick = onShowChangelog,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelfUpdate) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            }
        ),
        border = BorderStroke(
            width = if (isSelfUpdate) 1.5.dp else 0.5.dp,
            color = if (isSelfUpdate) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            }
        )
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                InstalledAppIcon(
                    packageName = update.packageName,
                    packageManager = packageManager,
                    fallbackIconUrl = update.iconUrl,
                    size = 46.dp
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = update.appName,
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
                        SourceBadge(sourceId = update.sourceId)
                        formatFileSize(update.fileSizeBytes)?.let { sizeStr ->
                            Text(
                                text = sizeStr,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.action_more)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_changelog)) },
                            leadingIcon = { Icon(Icons.Rounded.Description, null) },
                            onClick = {
                                menuExpanded = false
                                onShowChangelog()
                            }
                        )
                        if (!update.downloadUrl.isNullOrBlank()) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_save_apk)) },
                                leadingIcon = { Icon(Icons.Rounded.SaveAlt, null) },
                                onClick = {
                                    menuExpanded = false
                                    onSaveApk()
                                }
                            )
                        }
                        if (!update.externalPageUrl.isNullOrBlank()) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_open_browser)) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenBrowser()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_ignore_version)) },
                            leadingIcon = { Icon(Icons.Rounded.VisibilityOff, null) },
                            onClick = {
                                menuExpanded = false
                                onIgnoreVersion()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_ignore_app)) },
                            leadingIcon = { Icon(Icons.Rounded.VisibilityOff, null) },
                            onClick = {
                                menuExpanded = false
                                onIgnoreApp()
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    VersionTransitionPill(
                        currentVersion = update.currentVersionName,
                        newVersion = update.newVersionName
                    )
                }
                val isBusy = installState is InstallTaskState.Downloading ||
                    installState is InstallTaskState.Installing
                val isDirect = !update.downloadUrl.isNullOrBlank()
                Button(
                    onClick = onInstallClick,
                    enabled = !isBusy,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = if (isDirect) Icons.Rounded.Download else Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(if (isDirect) R.string.action_update else R.string.action_open))
                }
            }

            AnimatedVisibility(visible = installState !is InstallTaskState.Idle) {
                Column(modifier = Modifier.padding(top = 8.dp, end = 8.dp)) {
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
                            val pct = if (installState.progress >= 0f) {
                                "${(installState.progress * 100).toInt()}%"
                            } else {
                                formatFileSize(installState.bytesRead).orEmpty()
                            }
                            Text(
                                text = stringResource(R.string.state_downloading, pct),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        InstallTaskState.Installing -> {
                            LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.state_installing),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        InstallTaskState.PendingUserAction -> {
                            Text(
                                text = stringResource(R.string.state_pending_user),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        InstallTaskState.Success -> {
                            Text(
                                text = stringResource(R.string.state_installed),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        is InstallTaskState.Error -> {
                            val errText = if (installState.message == "SIGNATURE_MISMATCH") {
                                stringResource(R.string.error_signature_mismatch)
                            } else {
                                installState.message
                            }
                            Text(
                                text = errText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        InstallTaskState.Idle -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyUpdatesState(
    failedSources: List<String>,
    isInconclusive: Boolean,
    onRefreshClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .verticalScroll(rememberScrollState()) // lets pull-to-refresh work here too
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = if (isInconclusive) Icons.Rounded.CloudOff else Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = if (isInconclusive) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.size(64.dp)
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(
                    if (isInconclusive) R.string.updates_failed_title else R.string.updates_empty_title
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = when {
                    isInconclusive -> stringResource(R.string.updates_failed_subtitle, failedSources.joinToString())
                    failedSources.isNotEmpty() ->
                        stringResource(R.string.updates_partial, failedSources.joinToString())
                    else -> stringResource(R.string.updates_empty_subtitle)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(onClick = onRefreshClick) {
                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.updates_check_now))
            }
        }
    }
}
