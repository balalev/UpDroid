package com.balalev.updroid.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.balalev.updroid.R
import com.balalev.updroid.domain.model.InstalledApp
import com.balalev.updroid.domain.model.SourceId
import com.balalev.updroid.ui.components.ExpressiveSearchBar
import com.balalev.updroid.ui.components.InstalledAppIcon

enum class AppsFilter(@StringRes val labelRes: Int) {
    ALL(R.string.apps_filter_all),
    ACTIVE(R.string.apps_filter_active),
    IGNORED(R.string.apps_filter_ignored),
    LINKED(R.string.apps_filter_linked),
    SYSTEM(R.string.apps_filter_system)
}

enum class AppsSortOrder(@StringRes val labelRes: Int) {
    NAME(R.string.apps_sort_name),
    RECENTLY_UPDATED(R.string.apps_sort_recent)
}

object AppsListFilter {
    fun filterAndSort(
        apps: List<InstalledApp>,
        ignoredPackages: Set<String>,
        linkedPackages: Set<String>,
        query: String,
        filter: AppsFilter,
        sortOrder: AppsSortOrder
    ): List<InstalledApp> {
        val q = query.trim().lowercase()
        val filtered = apps.filter { app ->
            val matchesFilter = when (filter) {
                AppsFilter.ALL -> true
                AppsFilter.ACTIVE -> app.packageName !in ignoredPackages
                AppsFilter.IGNORED -> app.packageName in ignoredPackages
                AppsFilter.LINKED -> app.packageName in linkedPackages
                AppsFilter.SYSTEM -> app.isSystemApp
            }
            val matchesQuery = q.isEmpty() ||
                app.name.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
        return when (sortOrder) {
            AppsSortOrder.NAME -> filtered.sortedBy { it.name.lowercase() }
            AppsSortOrder.RECENTLY_UPDATED -> filtered.sortedByDescending { it.lastUpdateTime }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun AppsScreen(
    installedApps: List<InstalledApp>,
    ignoredPackages: Set<String>,
    linkedPackages: Set<String> = emptySet(),
    pinnedAppSources: Map<String, SourceId> = emptyMap(),
    extraBottomPadding: Dp = 0.dp,
    onToggleIgnore: (String) -> Unit,
    onLinkRepo: (packageName: String, sourceId: SourceId, repoPath: String) -> Unit,
    onPinSource: (packageName: String, sourceId: SourceId?) -> Unit = { _, _ -> },
    onLoadSignature: suspend (String) -> String?,
    onOpenApp: (String) -> Unit,
    onOpenAppSystemSettings: (String) -> Unit,
    onExportApk: (InstalledApp) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val packageManager = LocalContext.current.packageManager
    val gridState = rememberLazyGridState()
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    var filterQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilter by rememberSaveable { mutableStateOf(AppsFilter.ALL) }
    var sortOrder by rememberSaveable { mutableStateOf(AppsSortOrder.NAME) }
    var repoDialogApp by remember { mutableStateOf<InstalledApp?>(null) }
    var detailsApp by remember { mutableStateOf<InstalledApp?>(null) }

    val filteredApps = remember(installedApps, ignoredPackages, linkedPackages, filterQuery, selectedFilter, sortOrder) {
        AppsListFilter.filterAndSort(
            apps = installedApps,
            ignoredPackages = ignoredPackages,
            linkedPackages = linkedPackages,
            query = filterQuery,
            filter = selectedFilter,
            sortOrder = sortOrder
        )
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
                Column {
                    Text(
                        text = stringResource(R.string.nav_apps),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.apps_installed_count, filteredApps.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            actions = {
                FilledTonalButton(
                    onClick = {
                        sortOrder = if (sortOrder == AppsSortOrder.NAME) {
                            AppsSortOrder.RECENTLY_UPDATED
                        } else {
                            AppsSortOrder.NAME
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.padding(end = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(sortOrder.labelRes),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        )

        ExpressiveSearchBar(
            query = filterQuery,
            onQueryChange = { filterQuery = it },
            placeholder = stringResource(R.string.apps_filter_placeholder),
            clearContentDescription = stringResource(R.string.action_clear),
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(
                items = AppsFilter.entries,
                key = { it.name },
                contentType = { "apps_filter_chip" }
            ) { filter ->
                ToggleButton(
                    checked = selectedFilter == filter,
                    onCheckedChange = { if (it) selectedFilter = filter },
                    colors = ToggleButtonDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = stringResource(filter.labelRes),
                        maxLines = 1
                    )
                }
            }
        }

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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(
                items = filteredApps,
                key = { it.packageName },
                contentType = { "installed_app" }
            ) { app ->
                val isIgnored = app.packageName in ignoredPackages
                Card(
                    onClick = { detailsApp = app },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    border = BorderStroke(
                        width = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InstalledAppIcon(
                            packageName = app.packageName,
                            packageManager = packageManager,
                            size = 44.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = app.packageName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "v${app.versionName} (${app.versionCode})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (isIgnored) {
                                AppStatusLabel(
                                    text = stringResource(R.string.apps_filter_ignored),
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            if (app.packageName in linkedPackages) {
                                AppStatusLabel(
                                    text = stringResource(R.string.apps_filter_linked),
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    detailsApp?.let { app ->
        val isIgnored = app.packageName in ignoredPackages
        val loadingLabel = stringResource(R.string.apps_details_signature_loading)
        val signature by produceState<String?>(initialValue = loadingLabel, key1 = app.packageName) {
            value = onLoadSignature(app.packageName) ?: "—"
        }

        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { detailsApp = null },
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InstalledAppIcon(
                        packageName = app.packageName,
                        packageManager = packageManager,
                        size = 56.dp
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = app.name,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "v${app.versionName} (${app.versionCode})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                HorizontalDivider()
                Spacer(Modifier.height(12.dp))

                DetailMetadataRow(
                    label = stringResource(R.string.apps_details_package),
                    value = app.packageName,
                    monospace = true
                )
                DetailMetadataRow(
                    label = stringResource(R.string.apps_details_installer),
                    value = app.installerPackage ?: stringResource(R.string.apps_details_installer_unknown)
                )
                DetailMetadataRow(
                    label = stringResource(R.string.apps_details_type),
                    value = stringResource(
                        if (app.isSystemApp) R.string.apps_details_system else R.string.apps_details_user
                    )
                )
                DetailMetadataRow(
                    label = stringResource(R.string.apps_details_signature),
                    value = signature ?: "—",
                    monospace = true
                )

                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.apps_details_pinned_source),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                val currentPin = pinnedAppSources[app.packageName]
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = currentPin == null,
                        onClick = { onPinSource(app.packageName, null) },
                        label = { Text(stringResource(R.string.apps_source_auto)) }
                    )
                    for (src in SourceId.entries) {
                        FilterChip(
                            selected = currentPin == src,
                            onClick = { onPinSource(app.packageName, src) },
                            label = { Text(src.displayName) }
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            detailsApp = null
                            onOpenApp(app.packageName)
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_open_app), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = {
                            detailsApp = null
                            onOpenAppSystemSettings(app.packageName)
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Info, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_app_info), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            detailsApp = null
                            repoDialogApp = app
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Link, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("GitHub/GitLab", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { onToggleIgnore(app.packageName) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            if (isIgnored) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                            null,
                            Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                if (isIgnored) R.string.action_unignore_app else R.string.action_ignore_app
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        detailsApp = null
                        onExportApk(app)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.SaveAlt, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_export_apk))
                }
            }
        }
    }

    repoDialogApp?.let { app ->
        LinkRepoDialog(
            app = app,
            onDismiss = { repoDialogApp = null },
            onConfirm = { sourceId, repoPath ->
                onLinkRepo(app.packageName, sourceId, repoPath)
                repoDialogApp = null
            }
        )
    }
}

@Composable
private fun AppStatusLabel(text: String, containerColor: Color, contentColor: Color) {
    Surface(shape = MaterialTheme.shapes.extraSmall, color = containerColor) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun DetailMetadataRow(
    label: String,
    value: String,
    monospace: Boolean = false
) {
    Column(modifier = Modifier.padding(vertical = 5.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default
        )
    }
}

@Composable
private fun LinkRepoDialog(
    app: InstalledApp,
    onDismiss: () -> Unit,
    onConfirm: (SourceId, String) -> Unit
) {
    var selectedSource by rememberSaveable { mutableStateOf(SourceId.GITHUB) }
    var repoPath by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.apps_link_repo_title)) },
        text = {
            Column {
                Text(
                    text = "${app.name} (${app.packageName})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedSource == SourceId.GITHUB,
                        onClick = { selectedSource = SourceId.GITHUB },
                        label = { Text("GitHub") }
                    )
                    FilterChip(
                        selected = selectedSource == SourceId.GITLAB,
                        onClick = { selectedSource = SourceId.GITLAB },
                        label = { Text("GitLab") }
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = repoPath,
                    onValueChange = { repoPath = it },
                    label = { Text("owner/repo") },
                    placeholder = { Text(stringResource(R.string.apps_link_repo_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(selectedSource, repoPath) },
                enabled = repoPath.contains('/')
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
