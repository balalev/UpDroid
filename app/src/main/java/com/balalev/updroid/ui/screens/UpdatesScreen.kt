package com.balalev.updroid.ui.screens

import android.content.pm.PackageManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.balalev.updroid.R
import com.balalev.updroid.domain.ScanSnapshot
import com.balalev.updroid.domain.model.AppUpdate
import com.balalev.updroid.domain.model.InstallTaskState
import com.balalev.updroid.domain.model.SourceScanStatus
import com.balalev.updroid.ui.components.InstalledAppIcon
import com.balalev.updroid.ui.components.SourceBadge
import com.balalev.updroid.ui.components.VersionTransitionPill
import com.balalev.updroid.ui.components.formatFileSize

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdatesScreen(
    scanSnapshot: ScanSnapshot,
    installStates: Map<String, InstallTaskState>,
    extraBottomPadding: Dp = 0.dp,
    onRefresh: (forceRefreshCache: Boolean) -> Unit,
    onInstallClick: (AppUpdate) -> Unit,
    onCancelDownload: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onUpdateAllClick: () -> Unit,
    onIgnoreVersion: (AppUpdate) -> Unit,
    onIgnoreApp: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val packageManager = LocalContext.current.packageManager
    val gridState = rememberLazyGridState()
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    var changelogUpdate by remember { mutableStateOf<AppUpdate?>(null) }
    var userScrolledAway by remember { mutableStateOf(false) }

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
                if (scanSnapshot.updates.any { !it.downloadUrl.isNullOrBlank() }) {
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
            SourceStatusStrip(statuses = scanSnapshot.sourceStatuses)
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
                    onRefreshClick = { onRefresh(true) },
                    modifier = Modifier.fillMaxSize()
                )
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
                        items = scanSnapshot.updates,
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
                            onIgnoreApp = { onIgnoreApp(update.packageName) }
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
                Text(
                    text = update.changelog?.ifBlank { null }
                        ?: stringResource(R.string.changelog_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SourceStatusStrip(statuses: List<SourceScanStatus>) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(
            items = statuses,
            key = { it.sourceId.name },
            contentType = { "source_status" }
        ) { status ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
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
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = if (!status.isRunning && status.foundCount > 0) {
                            "${status.sourceId.displayName} (${status.foundCount})"
                        } else {
                            status.sourceId.displayName
                        },
                        style = MaterialTheme.typography.labelSmall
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
    onIgnoreApp: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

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
                InstalledAppIcon(
                    packageName = update.packageName,
                    packageManager = packageManager,
                    fallbackIconUrl = update.iconUrl,
                    size = 50.dp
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
                    Spacer(Modifier.height(6.dp))
                    VersionTransitionPill(
                        currentVersion = update.currentVersionName,
                        newVersion = update.newVersionName
                    )
                }
            }

            AnimatedVisibility(visible = installState !is InstallTaskState.Idle) {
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

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val isBusy = installState is InstallTaskState.Downloading ||
                    installState is InstallTaskState.Installing
                val isDirect = !update.downloadUrl.isNullOrBlank()
                val rotation by animateFloatAsState(
                    targetValue = if (menuExpanded) 180f else 0f,
                    label = "split_arrow"
                )

                Box {
                    SplitButtonLayout(
                        leadingButton = {
                            SplitButtonDefaults.LeadingButton(
                                onClick = onInstallClick,
                                enabled = !isBusy
                            ) {
                                Icon(
                                    imageVector = if (isDirect) Icons.Rounded.Download else Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(SplitButtonDefaults.LeadingIconSize)
                                )
                                Spacer(Modifier.size(6.dp))
                                Text(
                                    text = stringResource(
                                        if (isDirect) R.string.action_update else R.string.action_open
                                    )
                                )
                            }
                        },
                        trailingButton = {
                            SplitButtonDefaults.TrailingButton(
                                checked = menuExpanded,
                                onCheckedChange = { menuExpanded = it }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.action_more),
                                    modifier = Modifier
                                        .size(SplitButtonDefaults.TrailingIconSize)
                                        .graphicsLayer { rotationZ = rotation }
                                )
                            }
                        }
                    )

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
        }
    }
}

@Composable
private fun EmptyUpdatesState(
    onRefreshClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(64.dp)
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.updates_empty_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.updates_empty_subtitle),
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
