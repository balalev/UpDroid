package com.balalev.updroid.ui.screens

import android.os.Build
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.balalev.updroid.BuildConfig
import com.balalev.updroid.R
import com.balalev.updroid.data.prefs.UserSettings
import com.balalev.updroid.domain.model.BackgroundInterval
import com.balalev.updroid.domain.model.CustomFDroidRepo
import com.balalev.updroid.domain.model.SourceId
import com.balalev.updroid.domain.model.ThemeMode
import com.balalev.updroid.domain.model.TrackedRepo
import com.balalev.updroid.installer.ShizukuStatus
import com.balalev.updroid.ui.AppLanguage
import com.balalev.updroid.ui.components.formatFileSize
import com.balalev.updroid.ui.descriptionRes
import com.balalev.updroid.ui.labelRes

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class,
    ExperimentalMaterial3ExpressiveApi::class
)
@Composable
fun SettingsScreen(
    settings: UserSettings,
    shizukuStatus: ShizukuStatus,
    cacheSizeBytes: Long = 0L,
    currentLanguage: AppLanguage = AppLanguage.SYSTEM,
    extraBottomPadding: Dp = 0.dp,
    onToggleSource: (SourceId, Boolean) -> Unit,
    onMoveSourcePriority: (SourceId, Boolean) -> Unit = { _, _ -> },
    onAddCustomFDroidRepo: (String, String) -> Unit = { _, _ -> },
    onToggleCustomFDroidRepo: (String, Boolean) -> Unit = { _, _ -> },
    onRemoveCustomFDroidRepo: (String) -> Unit = {},
    onUseShizukuChange: (Boolean) -> Unit,
    onAutoUpdateWithShizukuChange: (Boolean) -> Unit = {},
    onRequestShizukuPermission: () -> Unit,
    onRefreshShizukuStatus: () -> Unit,
    onRemoveTrackedRepo: (TrackedRepo) -> Unit,
    onSaveGithubToken: (String) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit = {},
    onDynamicColorChange: (Boolean) -> Unit,
    onShowSystemAppsChange: (Boolean) -> Unit,
    onIncludePreReleasesChange: (Boolean) -> Unit,
    onBackgroundIntervalChange: (BackgroundInterval) -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onClearIgnoredVersions: () -> Unit,
    onClearCache: () -> Unit,
    onInstallLocalApk: () -> Unit = {},
    onCheckSelfUpdate: () -> Unit = {},
    onOpenProjectUrl: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    var tokenInput by rememberSaveable(settings.githubToken) { mutableStateOf(settings.githubToken) }
    var tokenVisible by rememberSaveable { mutableStateOf(false) }
    var showAddRepoDialog by rememberSaveable { mutableStateOf(false) }
    var newRepoName by rememberSaveable { mutableStateOf("") }
    var newRepoUrl by rememberSaveable { mutableStateOf("") }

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
                    text = stringResource(R.string.nav_settings),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        )

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 16.dp,
                    bottom = 16.dp + extraBottomPadding
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "section_sources", contentType = "settings_card") {
                    SettingsSectionCard(title = stringResource(R.string.settings_section_sources)) {
                        Text(
                            text = stringResource(R.string.settings_source_priority_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        val orderedSources = settings.sourcePriority
                        orderedSources.forEachIndexed { index, source ->
                            val enabled = source in settings.enabledSources
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${index + 1}. ${source.displayName}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = stringResource(source.descriptionRes()),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { onMoveSourcePriority(source, true) },
                                    enabled = index > 0
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowUp,
                                        contentDescription = stringResource(R.string.settings_move_up)
                                    )
                                }
                                IconButton(
                                    onClick = { onMoveSourcePriority(source, false) },
                                    enabled = index < orderedSources.lastIndex
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = stringResource(R.string.settings_move_down)
                                    )
                                }
                                Switch(
                                    checked = enabled,
                                    onCheckedChange = { onToggleSource(source, it) }
                                )
                            }
                            if (index < orderedSources.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            }
                        }
                    }
                }

                item(key = "section_custom_repos", contentType = "settings_card") {
                    SettingsSectionCard(title = stringResource(R.string.settings_section_custom_repos)) {
                        Text(
                            text = stringResource(R.string.settings_custom_repos_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        if (settings.customFDroidRepos.isNotEmpty()) {
                            settings.customFDroidRepos.forEachIndexed { idx, repo ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = repo.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = repo.url,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = repo.enabled,
                                        onCheckedChange = { onToggleCustomFDroidRepo(repo.url, it) }
                                    )
                                    IconButton(onClick = { onRemoveCustomFDroidRepo(repo.url) }) {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = stringResource(R.string.settings_remove)
                                        )
                                    }
                                }
                                if (idx < settings.customFDroidRepos.lastIndex) {
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        FilledTonalButton(
                            onClick = { showAddRepoDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.settings_add_custom_repo))
                        }
                    }
                }

                item(key = "section_installer", contentType = "settings_card") {
                    SettingsSectionCard(title = stringResource(R.string.settings_section_installer)) {
                        SettingsToggleRow(
                            title = stringResource(R.string.settings_shizuku_title),
                            subtitle = stringResource(R.string.settings_shizuku_subtitle),
                            checked = settings.useShizuku,
                            onCheckedChange = onUseShizukuChange
                        )
                        if (settings.useShizuku) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            SettingsToggleRow(
                                title = stringResource(R.string.settings_shizuku_auto_title),
                                subtitle = stringResource(R.string.settings_shizuku_auto_subtitle),
                                checked = settings.autoUpdateWithShizuku,
                                onCheckedChange = onAutoUpdateWithShizukuChange
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        val statusText = when (shizukuStatus) {
                            ShizukuStatus.READY -> stringResource(R.string.shizuku_status_ready)
                            ShizukuStatus.PERMISSION_REQUIRED -> stringResource(R.string.shizuku_status_permission)
                            ShizukuStatus.NOT_RUNNING -> stringResource(R.string.shizuku_status_not_running)
                            ShizukuStatus.NOT_INSTALLED -> stringResource(R.string.shizuku_status_not_installed)
                        }
                        val statusColor = when (shizukuStatus) {
                            ShizukuStatus.READY -> MaterialTheme.colorScheme.primary
                            ShizukuStatus.PERMISSION_REQUIRED -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = statusColor
                        )
                        if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
                            Spacer(Modifier.height(8.dp))
                            FilledTonalButton(
                                onClick = onRequestShizukuPermission,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Bolt, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.shizuku_grant_permission))
                            }
                        } else if (shizukuStatus != ShizukuStatus.READY) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = onRefreshShizukuStatus,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(stringResource(R.string.shizuku_recheck))
                            }
                        }
                    }
                }

                item(key = "section_background", contentType = "settings_card") {
                    SettingsSectionCard(title = stringResource(R.string.settings_section_background)) {
                        Text(
                            text = stringResource(R.string.settings_check_interval),
                            style = MaterialTheme.typography.labelLarge
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (interval in BackgroundInterval.entries) {
                                ToggleButton(
                                    checked = settings.backgroundInterval == interval,
                                    onCheckedChange = { if (it) onBackgroundIntervalChange(interval) },
                                    colors = ToggleButtonDefaults.colors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = stringResource(interval.labelRes()),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        SettingsToggleRow(
                            title = stringResource(R.string.settings_wifi_only_title),
                            subtitle = stringResource(R.string.settings_wifi_only_subtitle),
                            checked = settings.wifiOnlyBackground,
                            onCheckedChange = onWifiOnlyChange
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onRequestNotificationPermission,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.settings_check_notifications))
                        }
                    }
                }

                item(key = "section_appearance", contentType = "settings_card") {
                    SettingsSectionCard(title = stringResource(R.string.settings_section_appearance)) {
                        Text(
                            text = stringResource(R.string.settings_theme),
                            style = MaterialTheme.typography.labelLarge
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                        ) {
                            ThemeMode.entries.forEachIndexed { index, mode ->
                                ToggleButton(
                                    checked = settings.themeMode == mode,
                                    onCheckedChange = { if (it) onThemeModeChange(mode) },
                                    modifier = Modifier.weight(1f),
                                    colors = ToggleButtonDefaults.colors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    shapes = when (index) {
                                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                        ThemeMode.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                    }
                                ) {
                                    Text(
                                        text = stringResource(mode.labelRes()),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.settings_language),
                            style = MaterialTheme.typography.labelLarge
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (lang in AppLanguage.entries) {
                                ToggleButton(
                                    checked = currentLanguage == lang,
                                    onCheckedChange = { if (it) onLanguageChange(lang) },
                                    colors = ToggleButtonDefaults.colors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = if (lang == AppLanguage.SYSTEM) {
                                            stringResource(R.string.theme_system)
                                        } else {
                                            lang.nativeLabel
                                        },
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        SettingsToggleRow(
                            title = stringResource(R.string.settings_dynamic_color_title),
                            subtitle = stringResource(R.string.settings_dynamic_color_subtitle),
                            checked = settings.dynamicColor,
                            onCheckedChange = onDynamicColorChange
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        SettingsToggleRow(
                            title = stringResource(R.string.settings_system_apps_title),
                            subtitle = stringResource(R.string.settings_system_apps_subtitle),
                            checked = settings.showSystemApps,
                            onCheckedChange = onShowSystemAppsChange
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        SettingsToggleRow(
                            title = stringResource(R.string.settings_prerelease_title),
                            subtitle = stringResource(R.string.settings_prerelease_subtitle),
                            checked = settings.includePreReleases,
                            onCheckedChange = onIncludePreReleasesChange
                        )
                    }
                }

                item(key = "section_github", contentType = "settings_card") {
                    SettingsSectionCard(title = stringResource(R.string.settings_section_github)) {
                        Text(
                            text = stringResource(R.string.settings_github_token_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        TextField(
                            value = tokenInput,
                            onValueChange = { tokenInput = it },
                            label = {
                                Text(text = stringResource(R.string.settings_github_token_label))
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Key,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            trailingIcon = {
                                Row {
                                    if (tokenInput.isNotEmpty()) {
                                        IconButton(onClick = { tokenVisible = !tokenVisible }) {
                                            Icon(
                                                imageVector = if (tokenVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                contentDescription = null
                                            )
                                        }
                                        IconButton(onClick = { tokenInput = "" }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Clear,
                                                contentDescription = stringResource(R.string.action_clear)
                                            )
                                        }
                                    }
                                }
                            },
                            visualTransformation = if (tokenVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(20.dp),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor = Color.Transparent
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        FilledTonalButton(
                            onClick = { onSaveGithubToken(tokenInput) },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(stringResource(R.string.settings_save_token))
                        }

                        if (settings.trackedRepos.isNotEmpty()) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                            Text(
                                text = stringResource(R.string.settings_tracked_repos),
                                style = MaterialTheme.typography.labelLarge
                            )
                            Spacer(Modifier.height(6.dp))
                            for (repo in settings.trackedRepos) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = repo.repoPath,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = "${repo.sourceId.displayName} • ${repo.packageName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { onRemoveTrackedRepo(repo) }) {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = stringResource(R.string.settings_remove)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "section_backup", contentType = "settings_card") {
                    SettingsSectionCard(title = stringResource(R.string.settings_section_backup)) {
                        OutlinedButton(
                            onClick = onExportBackup,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Upload, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.settings_export_backup))
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onImportBackup,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.settings_import_backup))
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                        OutlinedButton(
                            onClick = onClearIgnoredVersions,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                stringResource(
                                    R.string.settings_clear_ignored_versions,
                                    settings.ignoredVersions.size
                                )
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onInstallLocalApk,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.settings_install_local_apk))
                        }
                        Spacer(Modifier.height(8.dp))
                        val cacheLabel = formatFileSize(cacheSizeBytes) ?: "0 B"
                        OutlinedButton(
                            onClick = onClearCache,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.settings_clear_cache_with_size, cacheLabel))
                        }
                    }
                }

                item(key = "section_about", contentType = "settings_card") {
                    SettingsSectionCard(title = stringResource(R.string.settings_section_about)) {
                        Text(
                            text = "UpDroid v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(
                                R.string.settings_about_device_info,
                                Build.SUPPORTED_ABIS.joinToString(", "),
                                Build.VERSION.RELEASE,
                                Build.VERSION.SDK_INT
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        FilledTonalButton(
                            onClick = onCheckSelfUpdate,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.settings_about_check_update))
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { onOpenProjectUrl("https://github.com/balalev/UpDroid") },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.settings_about_github))
                        }
                    }
                }
            }
        }
    }

    if (showAddRepoDialog) {
        AlertDialog(
            onDismissRequest = { showAddRepoDialog = false },
            title = { Text(stringResource(R.string.settings_add_custom_repo)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.settings_custom_repo_presets),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (preset in CustomFDroidRepo.PRESETS) {
                            SuggestionChip(
                                onClick = {
                                    newRepoName = preset.name
                                    newRepoUrl = preset.url
                                },
                                label = { Text(preset.name) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = newRepoName,
                        onValueChange = { newRepoName = it },
                        label = { Text(stringResource(R.string.settings_custom_repo_name)) },
                        placeholder = { Text("microG") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newRepoUrl,
                        onValueChange = { newRepoUrl = it },
                        label = { Text(stringResource(R.string.settings_custom_repo_url)) },
                        placeholder = { Text("https://microg.org/fdroid/repo") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onAddCustomFDroidRepo(newRepoName, newRepoUrl)
                        newRepoName = ""
                        newRepoUrl = ""
                        showAddRepoDialog = false
                    },
                    enabled = newRepoUrl.trim().startsWith("https://") || newRepoUrl.trim().startsWith("http://")
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddRepoDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 12.dp, bottom = 8.dp)
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer
            ),
            border = BorderStroke(
                width = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
