package com.balalev.updroid

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.balalev.updroid.ui.AppLanguage
import com.balalev.updroid.ui.AppLanguageHelper
import com.balalev.updroid.ui.KeyboardShortcutHandler
import com.balalev.updroid.ui.LaunchShortcutTarget
import com.balalev.updroid.ui.ShortcutAction
import com.balalev.updroid.ui.ShortcutIntentResolver
import com.balalev.updroid.ui.UpDroidViewModel
import com.balalev.updroid.ui.navigation.TopLevelBackStack
import com.balalev.updroid.ui.screens.AppsScreen
import com.balalev.updroid.ui.screens.SearchScreen
import com.balalev.updroid.ui.screens.SettingsPage
import com.balalev.updroid.ui.screens.SettingsScreen
import com.balalev.updroid.ui.screens.UpdatesScreen
import com.balalev.updroid.ui.theme.UpDroidTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

private sealed interface UpDroidRoute {
    @get:StringRes
    val labelRes: Int
    val icon: ImageVector
}

private data object UpdatesRoute : UpDroidRoute {
    override val labelRes = R.string.nav_updates
    override val icon = Icons.Rounded.SystemUpdateAlt
}

private data object SearchRoute : UpDroidRoute {
    override val labelRes = R.string.nav_search
    override val icon = Icons.Rounded.Search
}

private data object AppsRoute : UpDroidRoute {
    override val labelRes = R.string.nav_apps
    override val icon = Icons.Rounded.Apps
}

private data object SettingsRoute : UpDroidRoute {
    override val labelRes = R.string.nav_settings
    override val icon = Icons.Rounded.Settings
}

private data class SettingsPageRoute(val page: SettingsPage)

private val TOP_LEVEL_ROUTES: List<UpDroidRoute> = listOf(
    UpdatesRoute,
    SearchRoute,
    AppsRoute,
    SettingsRoute
)

class MainActivity : ComponentActivity() {

    private val viewModel: UpDroidViewModel by viewModels {
        UpDroidViewModel.Factory((application as UpDroidApplication).container)
    }

    private var showNotificationRationale by mutableStateOf(false)
    private var showInstallPermissionDialog by mutableStateOf(false)
    private var pendingSnackbar by mutableStateOf<String?>(null)
    private var pendingShortcutTarget by mutableStateOf<LaunchShortcutTarget?>(null)

    private val shizukuPermissionListener =
        Shizuku.OnRequestPermissionResultListener { _, _ ->
            viewModel.refreshShizukuStatus()
        }
    private val shizukuBinderReceivedListener =
        Shizuku.OnBinderReceivedListener { viewModel.refreshShizukuStatus() }
    private val shizukuBinderDeadListener =
        Shizuku.OnBinderDeadListener { viewModel.refreshShizukuStatus() }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (!isGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (!shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
                    openAppDetailsSettings(packageName)
                }
            }
        }

    private val exportBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@registerForActivityResult
            lifecycleScope.launch {
                val success = withContext(Dispatchers.IO) {
                    try {
                        val json = viewModel.exportBackupJson()
                        contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        } != null
                    } catch (_: Exception) {
                        false
                    }
                }
                pendingSnackbar = getString(
                    if (success) R.string.backup_export_success else R.string.backup_export_error
                )
            }
        }

    private val importBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            lifecycleScope.launch {
                val rawJson = withContext(Dispatchers.IO) {
                    try {
                        contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    } catch (_: Exception) {
                        null
                    }
                }
                if (rawJson != null) {
                    viewModel.importBackupJson(rawJson) { ok ->
                        pendingSnackbar = getString(
                            if (ok) R.string.backup_import_success else R.string.backup_import_error
                        )
                    }
                } else {
                    pendingSnackbar = getString(R.string.backup_import_error)
                }
            }
        }

    private val localApkPickerLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                viewModel.installLocalApkUri(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false
        pendingShortcutTarget = ShortcutIntentResolver.resolve(intent?.action)

        try {
            Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
            Shizuku.addBinderReceivedListenerSticky(shizukuBinderReceivedListener)
            Shizuku.addBinderDeadListener(shizukuBinderDeadListener)
        } catch (_: Exception) {
        }

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            UpDroidTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor
            ) {
                UpDroidAppContent(
                    viewModel = viewModel,
                    externalSnackbarMessage = pendingSnackbar,
                    onConsumeExternalSnackbar = { pendingSnackbar = null },
                    shortcutTarget = pendingShortcutTarget,
                    onConsumeShortcutTarget = { pendingShortcutTarget = null },
                    currentLanguage = AppLanguageHelper.getCurrentLanguage(this@MainActivity),
                    onLanguageChange = { lang -> AppLanguageHelper.setLanguage(this@MainActivity, lang) },
                    onRequestNotificationPermission = ::requestNotificationPermissionSafely,
                    onRequestInstallPermission = { showInstallPermissionDialog = true },
                    onOpenExternalUrl = ::openExternalUrl,
                    onOpenApp = ::launchInstalledApp,
                    onOpenAppSystemSettings = ::openAppDetailsSettings,
                    onExportBackup = { exportBackupLauncher.launch("updroid-backup.json") },
                    onImportBackup = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                    onInstallLocalApk = {
                        localApkPickerLauncher.launch(
                            arrayOf(
                                "application/vnd.android.package-archive",
                                "application/octet-stream",
                                "application/zip",
                                "*/*"
                            )
                        )
                    }
                )

                if (showNotificationRationale) {
                    AlertDialog(
                        onDismissRequest = { showNotificationRationale = false },
                        title = { Text(stringResource(R.string.perm_notification_title)) },
                        text = { Text(stringResource(R.string.perm_notification_body)) },
                        confirmButton = {
                            TextButton(onClick = {
                                showNotificationRationale = false
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }) {
                                Text(stringResource(R.string.action_continue))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showNotificationRationale = false }) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        }
                    )
                }

                if (showInstallPermissionDialog) {
                    AlertDialog(
                        onDismissRequest = { showInstallPermissionDialog = false },
                        title = { Text(stringResource(R.string.perm_install_title)) },
                        text = { Text(stringResource(R.string.perm_install_body)) },
                        confirmButton = {
                            TextButton(onClick = {
                                showInstallPermissionDialog = false
                                openInstallUnknownAppsSettings()
                            }) {
                                Text(stringResource(R.string.perm_open_settings))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showInstallPermissionDialog = false }) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingShortcutTarget = ShortcutIntentResolver.resolve(intent.action)
    }

    override fun onDestroy() {
        try {
            Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
            Shizuku.removeBinderReceivedListener(shizukuBinderReceivedListener)
            Shizuku.removeBinderDeadListener(shizukuBinderDeadListener)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    private fun requestNotificationPermissionSafely() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val permission = Manifest.permission.POST_NOTIFICATIONS
        when {
            ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED -> Unit
            shouldShowRequestPermissionRationale(permission) -> {
                showNotificationRationale = true
            }
            else -> {
                notificationPermissionLauncher.launch(permission)
            }
        }
    }

    private fun openInstallUnknownAppsSettings() {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:$packageName")
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
        }
    }

    private fun openAppDetailsSettings(targetPackage: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", targetPackage, null)
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
        }
    }

    private fun launchInstalledApp(targetPackage: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(targetPackage) ?: return
        try {
            startActivity(launchIntent)
        } catch (_: Exception) {
        }
    }

    private fun openExternalUrl(url: String) {
        val uri = try {
            Uri.parse(url)
        } catch (_: Exception) {
            return
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") return
        val intent = Intent(Intent.ACTION_VIEW, uri)
        try {
            startActivity(intent)
        } catch (_: Exception) {
        }
    }
}

@Composable
private fun UpDroidAppContent(
    viewModel: UpDroidViewModel,
    externalSnackbarMessage: String?,
    onConsumeExternalSnackbar: () -> Unit,
    shortcutTarget: LaunchShortcutTarget?,
    onConsumeShortcutTarget: () -> Unit,
    currentLanguage: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestInstallPermission: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onOpenApp: (String) -> Unit,
    onOpenAppSystemSettings: (String) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onInstallLocalApk: () -> Unit
) {
    val signatureMismatchText = stringResource(R.string.error_signature_mismatch)
    val rateLimitText = stringResource(R.string.github_rate_limit_message)
    val resources = LocalResources.current
    val isUpdatingAll by viewModel.isUpdatingAll.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val scanSnapshot by viewModel.scanSnapshot.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchSources by viewModel.searchSources.collectAsStateWithLifecycle()
    val searchSnapshot by viewModel.searchSnapshot.collectAsStateWithLifecycle()
    val installStates by viewModel.installStates.collectAsStateWithLifecycle()
    val shizukuStatus by viewModel.shizukuStatus.collectAsStateWithLifecycle()
    val updateHistory by viewModel.updateHistory.collectAsStateWithLifecycle()
    val cacheSizeBytes by viewModel.cacheSizeBytes.collectAsStateWithLifecycle()

    val topLevelBackStack = rememberSaveable(
        saver = Saver<TopLevelBackStack<Any>, String>(
            save = { stack ->
                when (stack.topLevelKey) {
                    SearchRoute -> "search"
                    AppsRoute -> "apps"
                    SettingsRoute -> (stack.backStack.last() as? SettingsPageRoute)
                        ?.let { "settings/${it.page.name}" }
                        ?: "settings"
                    else -> "updates"
                }
            },
            restore = { saved ->
                val page = saved.substringAfter('/', "").let { name ->
                    SettingsPage.entries.firstOrNull { it.name == name }
                }
                val route: Any = when (saved.substringBefore('/')) {
                    "search" -> SearchRoute
                    "apps" -> AppsRoute
                    "settings" -> SettingsRoute
                    else -> UpdatesRoute
                }
                TopLevelBackStack<Any>(UpdatesRoute).apply {
                    if (route != UpdatesRoute) addTopLevel(route)
                    if (page != null) add(SettingsPageRoute(page))
                }
            }
        )
    ) {
        TopLevelBackStack<Any>(UpdatesRoute)
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val useNavigationRail = screenWidthDp >= 600
    val navBarInsetBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val extraBottomPadding = if (useNavigationRail) {
        navBarInsetBottom
    } else {
        navBarInsetBottom + 92.dp
    }

    LaunchedEffect(externalSnackbarMessage) {
        if (externalSnackbarMessage != null) {
            snackbarHostState.showSnackbar(externalSnackbarMessage)
            onConsumeExternalSnackbar()
        }
    }

    LaunchedEffect(shortcutTarget) {
        when (shortcutTarget) {
            LaunchShortcutTarget.CHECK_UPDATES -> {
                topLevelBackStack.addTopLevel(UpdatesRoute)
                viewModel.scanForUpdates(forceRefreshCache = true)
                onConsumeShortcutTarget()
            }
            LaunchShortcutTarget.SEARCH -> {
                topLevelBackStack.addTopLevel(SearchRoute)
                onConsumeShortcutTarget()
            }
            null -> Unit
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is UpDroidViewModel.UiEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(event.message)
                }
                is UpDroidViewModel.UiEvent.OpenUrl -> {
                    onOpenExternalUrl(event.url)
                }
                is UpDroidViewModel.UiEvent.SignatureMismatch -> {
                    snackbarHostState.showSnackbar(signatureMismatchText)
                }
                UpDroidViewModel.UiEvent.RequestInstallPermission -> {
                    onRequestInstallPermission()
                }
            }
        }
    }

    val settingsContent: @Composable (SettingsPage?) -> Unit = { page ->
        SettingsScreen(
            page = page,
            onOpenPage = { topLevelBackStack.add(SettingsPageRoute(it)) },
            onBack = { topLevelBackStack.removeLast() },
            settings = settings,
            shizukuStatus = shizukuStatus,
            cacheSizeBytes = cacheSizeBytes,
            currentLanguage = currentLanguage,
            extraBottomPadding = extraBottomPadding,
            onToggleSource = viewModel::setSourceEnabled,
            onReorderSources = viewModel::setSourcePriority,
            onAddCustomFDroidRepo = viewModel::addCustomFDroidRepo,
            onToggleCustomFDroidRepo = viewModel::toggleCustomFDroidRepo,
            onRemoveCustomFDroidRepo = viewModel::removeCustomFDroidRepo,
            onUseShizukuChange = viewModel::setUseShizuku,
            onAutoUpdateWithShizukuChange = viewModel::setAutoUpdateWithShizuku,
            onRequestShizukuPermission = viewModel::requestShizukuPermission,
            onRefreshShizukuStatus = viewModel::refreshShizukuStatus,
            onRemoveTrackedRepo = viewModel::removeTrackedRepo,
            onSaveGithubToken = viewModel::setGithubToken,
            onThemeModeChange = viewModel::setThemeMode,
            onLanguageChange = onLanguageChange,
            onDynamicColorChange = viewModel::setDynamicColor,
            onShowSystemAppsChange = viewModel::setShowSystemApps,
            onIncludePreReleasesChange = viewModel::setIncludePreReleases,
            onBackgroundIntervalChange = viewModel::setBackgroundInterval,
            onWifiOnlyChange = viewModel::setWifiOnlyBackground,
            onRequestNotificationPermission = onRequestNotificationPermission,
            onExportBackup = onExportBackup,
            onImportBackup = onImportBackup,
            onClearIgnoredVersions = viewModel::clearIgnoredVersions,
            onClearCache = viewModel::clearAllCaches,
            onInstallLocalApk = onInstallLocalApk,
            onCheckSelfUpdate = {
                topLevelBackStack.addTopLevel(UpdatesRoute)
                viewModel.scanForUpdates(forceRefreshCache = true)
            },
            onOpenProjectUrl = onOpenExternalUrl
        )
    }

    val navContent: @Composable () -> Unit = {
        NavDisplay(
            backStack = topLevelBackStack.backStack,
            onBack = { topLevelBackStack.removeLast() },
            entryProvider = entryProvider {
                entry<UpdatesRoute> {
                    LaunchedEffect(Unit) { viewModel.rescanIfSettingsChanged() }
                    UpdatesScreen(
                        scanSnapshot = scanSnapshot,
                        installStates = installStates,
                        updateHistory = updateHistory,
                        extraBottomPadding = extraBottomPadding,
                        onRefresh = { force -> viewModel.scanForUpdates(forceRefreshCache = force) },
                        onInstallClick = { update -> viewModel.downloadAndInstall(update) },
                        onCancelDownload = viewModel::cancelDownload,
                        onOpenUrl = onOpenExternalUrl,
                        onUpdateAllClick = { viewModel.updateAllAvailable() },
                        onIgnoreVersion = { update -> viewModel.ignoreUpdateVersion(update) },
                        onIgnoreApp = { pkg -> viewModel.toggleIgnoreApp(pkg) },
                        onSaveApk = { update -> viewModel.saveUpdateApkToDownloads(update) },
                        onClearHistory = viewModel::clearUpdateHistory,
                        onRateLimitClick = {
                            scope.launch { snackbarHostState.showSnackbar(rateLimitText) }
                        },
                        onSourceErrorClick = { status ->
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    resources.getString(
                                        R.string.source_error_message,
                                        status.sourceId.displayName,
                                        status.error.orEmpty()
                                    )
                                )
                            }
                        },
                        isUpdatingAll = isUpdatingAll,
                        onCancelUpdateAll = viewModel::cancelUpdateAll
                    )
                }
                entry<SearchRoute> {
                    val installedByPackage = remember(installedApps) {
                        installedApps.associateBy { it.packageName }
                    }
                    SearchScreen(
                        query = searchQuery,
                        selectedSources = searchSources,
                        searchSnapshot = searchSnapshot,
                        installStates = installStates,
                        installedAppsByPackage = installedByPackage,
                        recentSearches = settings.recentSearches,
                        sourcePriority = settings.sourcePriority,
                        extraBottomPadding = extraBottomPadding,
                        onQueryChange = viewModel::onSearchQueryChange,
                        onSearchSubmit = viewModel::executeSearchNow,
                        onSelectRecentSearch = viewModel::selectRecentSearch,
                        onClearRecentSearches = viewModel::clearRecentSearches,
                        onToggleSource = viewModel::toggleSearchSource,
                        onInstallClick = { result -> viewModel.downloadAndInstall(result) },
                        onOpenApp = onOpenApp,
                        onCancelDownload = viewModel::cancelDownload
                    )
                }
                entry<AppsRoute> {
                    val linkedPackages = remember(settings.trackedRepos) {
                        settings.trackedRepos.mapTo(HashSet()) { it.packageName }
                    }
                    AppsScreen(
                        installedApps = installedApps,
                        ignoredPackages = settings.ignoredPackages,
                        linkedPackages = linkedPackages,
                        pinnedAppSources = settings.pinnedAppSources,
                        extraBottomPadding = extraBottomPadding,
                        onToggleIgnore = viewModel::toggleIgnoreApp,
                        onLinkRepo = viewModel::addTrackedRepo,
                        onPinSource = viewModel::setPinnedAppSource,
                        onLoadSignature = viewModel::getAppSha256Signature,
                        onOpenApp = onOpenApp,
                        onOpenAppSystemSettings = onOpenAppSystemSettings,
                        onExportApk = viewModel::exportInstalledApk
                    )
                }
                entry<SettingsRoute> { settingsContent(null) }
                entry<SettingsPageRoute> { route -> settingsContent(route.page) }
            }
        )
    }

    val shortcutModifier = Modifier.onPreviewKeyEvent { keyEvent ->
        if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (KeyboardShortcutHandler.resolve(keyEvent.isCtrlPressed, keyEvent.key)) {
            ShortcutAction.REFRESH -> {
                viewModel.scanForUpdates(forceRefreshCache = true)
                true
            }
            ShortcutAction.SEARCH -> {
                topLevelBackStack.addTopLevel(SearchRoute)
                true
            }
            null -> false
        }
    }

    if (useNavigationRail) {
        Row(modifier = Modifier.fillMaxSize().then(shortcutModifier)) {
            NavigationRail(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                TOP_LEVEL_ROUTES.forEach { route ->
                    val isSelected = route == topLevelBackStack.topLevelKey
                    NavigationRailItem(
                        selected = isSelected,
                        onClick = { topLevelBackStack.addTopLevel(route) },
                        icon = {
                            if (route == UpdatesRoute && scanSnapshot.updates.isNotEmpty()) {
                                BadgedBox(badge = { Badge { Text("${scanSnapshot.updates.size}") } }) {
                                    Icon(route.icon, contentDescription = stringResource(route.labelRes))
                                }
                            } else {
                                Icon(route.icon, contentDescription = stringResource(route.labelRes))
                            }
                        },
                        label = { Text(stringResource(route.labelRes)) }
                    )
                }
            }
            Scaffold(
                modifier = Modifier.weight(1f),
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets(0, 0, 0, 0)
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    navContent()
                }
            }
        }
    } else {
        Scaffold(
            modifier = Modifier.fillMaxSize().then(shortcutModifier),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = 88.dp)
                )
            },
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                navContent()

                FloatingExpressiveNavBar(
                    routes = TOP_LEVEL_ROUTES,
                    selectedRoute = topLevelBackStack.topLevelKey,
                    updatesCount = scanSnapshot.updates.size,
                    onSelectRoute = { topLevelBackStack.addTopLevel(it) },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun FloatingExpressiveNavBar(
    routes: List<UpDroidRoute>,
    selectedRoute: Any,
    updatesCount: Int,
    onSelectRoute: (UpDroidRoute) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
        tonalElevation = 3.dp,
        border = BorderStroke(
            width = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            routes.forEach { route ->
                val isSelected = route == selectedRoute
                val containerColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        Color.Transparent
                    },
                    label = "nav_pill_bg"
                )
                val contentColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    label = "nav_pill_fg"
                )

                Surface(
                    shape = CircleShape,
                    color = containerColor,
                    modifier = Modifier
                        .clip(CircleShape)
                        .semantics {
                            role = Role.Tab
                            selected = isSelected
                        }
                        .clickable { onSelectRoute(route) }
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (route == UpdatesRoute && updatesCount > 0) {
                            BadgedBox(
                                badge = { Badge { Text("$updatesCount") } }
                            ) {
                                Icon(
                                    imageVector = route.icon,
                                    contentDescription = stringResource(route.labelRes),
                                    tint = contentColor
                                )
                            }
                        } else {
                            Icon(
                                imageVector = route.icon,
                                contentDescription = stringResource(route.labelRes),
                                tint = contentColor
                            )
                        }
                        Text(
                            text = stringResource(route.labelRes),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = contentColor,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
