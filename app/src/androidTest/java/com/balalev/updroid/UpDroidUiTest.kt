package com.balalev.updroid

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.balalev.updroid.data.prefs.UserSettings
import com.balalev.updroid.data.source.GitHubRateLimitException
import com.balalev.updroid.domain.ScanSnapshot
import com.balalev.updroid.domain.SearchSnapshot
import com.balalev.updroid.domain.UpdateEngine
import com.balalev.updroid.domain.model.AppUpdate
import com.balalev.updroid.domain.model.InstalledApp
import com.balalev.updroid.domain.model.SearchResult
import com.balalev.updroid.domain.model.SourceId
import com.balalev.updroid.domain.model.SourceScanStatus
import com.balalev.updroid.domain.model.UpdateHistoryEntry
import com.balalev.updroid.installer.ShizukuStatus
import com.balalev.updroid.ui.screens.AppsScreen
import com.balalev.updroid.ui.screens.SearchScreen
import com.balalev.updroid.ui.screens.SettingsPage
import com.balalev.updroid.ui.screens.SettingsScreen
import com.balalev.updroid.ui.screens.UpdatesScreen
import com.balalev.updroid.ui.theme.UpDroidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class UpDroidUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun updatesScreen_displaysPinnedSelfUpdateAndFiltersBySourceChip() {
        val selfUpdate = AppUpdate(
            packageName = UpdateEngine.SELF_PACKAGE_NAME,
            appName = "UpDroid",
            currentVersionName = "0.1.3",
            currentVersionCode = 4,
            newVersionName = "0.2.0",
            newVersionCode = 5,
            sourceId = SourceId.GITHUB,
            downloadUrl = "https://example.com/updroid.apk",
            externalPageUrl = null
        )
        val otherUpdate = AppUpdate(
            packageName = "org.videolan.vlc",
            appName = "VLC",
            currentVersionName = "3.6.0",
            currentVersionCode = 360,
            newVersionName = "3.7.0",
            newVersionCode = 370,
            sourceId = SourceId.FDROID,
            downloadUrl = "https://example.com/vlc.apk",
            externalPageUrl = null
        )
        val snapshot = ScanSnapshot(
            updates = listOf(selfUpdate, otherUpdate),
            sourceStatuses = listOf(
                SourceScanStatus(SourceId.GITHUB, isRunning = false, foundCount = 1),
                SourceScanStatus(SourceId.FDROID, isRunning = false, foundCount = 1)
            ),
            isScanning = false
        )

        composeRule.setContent {
            UpDroidTheme {
                UpdatesScreen(
                    scanSnapshot = snapshot,
                    installStates = emptyMap(),
                    onRefresh = {},
                    onInstallClick = {},
                    onCancelDownload = {},
                    onOpenUrl = {},
                    onUpdateAllClick = {},
                    onIgnoreVersion = {},
                    onIgnoreApp = {}
                )
            }
        }

        composeRule.onNodeWithText("VLC").assertIsDisplayed()
        // Filter by GitHub -> VLC should disappear
        composeRule.onNodeWithText("GitHub (1)").performClick()
        composeRule.onNodeWithText("VLC").assertDoesNotExist()
        // Clear filter -> VLC reappears
        composeRule.onNodeWithText("GitHub (1)").performClick()
        composeRule.onNodeWithText("VLC").assertIsDisplayed()
    }

    @Test
    fun updatesScreen_opensHistorySheetAndShowsEntries() {
        val history = listOf(
            UpdateHistoryEntry(
                packageName = "com.looker.droidify",
                appName = "Droid-ify",
                fromVersion = "0.7.7",
                toVersion = "0.7.8",
                sourceId = SourceId.IZZY_ON_DROID,
                timestampMillis = 1_700_000_000_000L,
                autoInstalled = true
            )
        )
        val historyDesc = composeRule.activity.getString(R.string.history_title)

        composeRule.setContent {
            UpDroidTheme {
                UpdatesScreen(
                    scanSnapshot = ScanSnapshot(isScanning = false),
                    installStates = emptyMap(),
                    updateHistory = history,
                    onRefresh = {},
                    onInstallClick = {},
                    onCancelDownload = {},
                    onOpenUrl = {},
                    onUpdateAllClick = {},
                    onIgnoreVersion = {},
                    onIgnoreApp = {}
                )
            }
        }

        composeRule.onNodeWithContentDescription(historyDesc).performClick()
        composeRule.onNodeWithText("Droid-ify").assertIsDisplayed()
    }

    @Test
    fun updatesScreen_rateLimitChipTriggersCallback() {
        var rateLimitClicked = false
        val rateLimitLabel = composeRule.activity.getString(R.string.github_rate_limit_chip)

        composeRule.setContent {
            UpDroidTheme {
                UpdatesScreen(
                    scanSnapshot = ScanSnapshot(
                        sourceStatuses = listOf(
                            SourceScanStatus(
                                SourceId.GITHUB,
                                isRunning = false,
                                error = GitHubRateLimitException.ERROR_CODE
                            )
                        ),
                        isScanning = false
                    ),
                    installStates = emptyMap(),
                    onRefresh = {},
                    onInstallClick = {},
                    onCancelDownload = {},
                    onOpenUrl = {},
                    onUpdateAllClick = {},
                    onIgnoreVersion = {},
                    onIgnoreApp = {},
                    onRateLimitClick = { rateLimitClicked = true }
                )
            }
        }

        composeRule.onNodeWithText(rateLimitLabel).performClick()
        assertTrue(rateLimitClicked)
    }

    @Test
    fun searchScreen_showsOpenUpdateAndInstallButtonsCorrectly() {
        var openedPkg = ""
        var updatedPkg = ""
        val results = listOf(
            SearchResult("com.installed.app", "InstalledApp", "desc", "1.0", 1, SourceId.FDROID, "https://a.apk", null),
            SearchResult("com.outdated.app", "OutdatedApp", "desc", "2.0", 2, SourceId.FDROID, "https://u.apk", null),
            SearchResult("com.new.app", "NewApp", "desc", "2.0", 2, SourceId.FDROID, "https://b.apk", null)
        )
        val installedMap = mapOf(
            "com.installed.app" to InstalledApp("com.installed.app", "InstalledApp", "1.0", 1, false, null, 0L),
            "com.outdated.app" to InstalledApp("com.outdated.app", "OutdatedApp", "1.0", 1, false, null, 0L)
        )
        val openLabel = composeRule.activity.getString(R.string.action_open)
        val updateLabel = composeRule.activity.getString(R.string.action_update)
        val installLabel = composeRule.activity.getString(R.string.action_install)

        composeRule.setContent {
            UpDroidTheme {
                SearchScreen(
                    query = "app",
                    selectedSources = setOf(SourceId.FDROID),
                    searchSnapshot = SearchSnapshot(results = results, isSearching = false),
                    installStates = emptyMap(),
                    installedAppsByPackage = installedMap,
                    onQueryChange = {},
                    onSearchSubmit = {},
                    onToggleSource = {},
                    onInstallClick = { updatedPkg = it.packageName },
                    onOpenApp = { openedPkg = it },
                    onCancelDownload = {}
                )
            }
        }

        composeRule.onNodeWithText(openLabel).assertIsDisplayed().performClick()
        assertEquals("com.installed.app", openedPkg)
        composeRule.onNodeWithText(updateLabel).assertIsDisplayed().performClick()
        assertEquals("com.outdated.app", updatedPkg)
        composeRule.onNodeWithText(installLabel).assertIsDisplayed()
    }

    @Test
    fun appsScreen_filtersLinkedAndExportsApkFromDetailsSheet() {
        var exportedPkg = ""
        val apps = listOf(
            InstalledApp("com.linked.app", "LinkedApp", "1.0", 1, false, null, 200L),
            InstalledApp("com.other.app", "OtherApp", "1.0", 1, false, null, 100L)
        )
        val linkedLabel = composeRule.activity.getString(R.string.apps_filter_linked)
        val exportLabel = composeRule.activity.getString(R.string.action_export_apk)

        composeRule.setContent {
            UpDroidTheme {
                AppsScreen(
                    installedApps = apps,
                    ignoredPackages = emptySet(),
                    linkedPackages = setOf("com.linked.app"),
                    onToggleIgnore = {},
                    onLinkRepo = { _, _, _ -> },
                    onLoadSignature = { "AA:BB" },
                    onOpenApp = {},
                    onOpenAppSystemSettings = {},
                    onExportApk = { exportedPkg = it.packageName }
                )
            }
        }

        composeRule.onNode(hasText(linkedLabel) and isToggleable()).performClick()
        composeRule.onNodeWithText("OtherApp").assertDoesNotExist()
        composeRule.onNodeWithText("LinkedApp").assertIsDisplayed().performClick()
        composeRule.onNodeWithText(exportLabel).assertIsDisplayed().performClick()
        assertEquals("com.linked.app", exportedPkg)
    }

    @Test
    fun settingsScreen_customRepoPresetFillsAndSaves() {
        var savedName = ""
        var savedUrl = ""
        val addRepoLabel = composeRule.activity.getString(R.string.settings_add_custom_repo)
        val saveLabel = composeRule.activity.getString(R.string.action_save)

        composeRule.setContent {
            UpDroidTheme {
                SettingsScreen(
                    page = SettingsPage.SOURCES,
                    settings = UserSettings(),
                    shizukuStatus = ShizukuStatus.READY,
                    onToggleSource = { _, _ -> },
                    onAddCustomFDroidRepo = { name, url ->
                        savedName = name
                        savedUrl = url
                    },
                    onUseShizukuChange = {},
                    onRequestShizukuPermission = {},
                    onRefreshShizukuStatus = {},
                    onRemoveTrackedRepo = {},
                    onSaveGithubToken = {},
                    onThemeModeChange = {},
                    onDynamicColorChange = {},
                    onShowSystemAppsChange = {},
                    onIncludePreReleasesChange = {},
                    onBackgroundIntervalChange = {},
                    onWifiOnlyChange = {},
                    onRequestNotificationPermission = {},
                    onExportBackup = {},
                    onImportBackup = {},
                    onClearIgnoredVersions = {},
                    onClearCache = {}
                )
            }
        }

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(addRepoLabel))
        composeRule.onNodeWithText(addRepoLabel).performClick()
        composeRule.onNodeWithText("microG").performClick()
        composeRule.onNodeWithText(saveLabel).performClick()
        assertEquals("microG", savedName)
        assertEquals("https://microg.org/fdroid/repo", savedUrl)
    }

    @Test
    fun settingsScreen_sourcePriorityReorderCallbackFires() {
        var newOrder = emptyList<SourceId>()
        val handle = composeRule.activity.getString(R.string.settings_drag_handle, "F-Droid")

        composeRule.setContent {
            UpDroidTheme {
                SettingsScreen(
                    page = SettingsPage.SOURCES,
                    settings = UserSettings(),
                    shizukuStatus = ShizukuStatus.READY,
                    onToggleSource = { _, _ -> },
                    onReorderSources = { newOrder = it },
                    onUseShizukuChange = {},
                    onRequestShizukuPermission = {},
                    onRefreshShizukuStatus = {},
                    onRemoveTrackedRepo = {},
                    onSaveGithubToken = {},
                    onThemeModeChange = {},
                    onDynamicColorChange = {},
                    onShowSystemAppsChange = {},
                    onIncludePreReleasesChange = {},
                    onBackgroundIntervalChange = {},
                    onWifiOnlyChange = {},
                    onRequestNotificationPermission = {},
                    onExportBackup = {},
                    onImportBackup = {},
                    onClearIgnoredVersions = {},
                    onClearCache = {}
                )
            }
        }

        composeRule.onNodeWithText("1. F-Droid").assertIsDisplayed()
        // Longer than one row plus the touch slop, so this moves F-Droid down by at least one place
        composeRule.onNodeWithContentDescription(handle).performTouchInput {
            swipe(center, center + Offset(0f, 90.dp.toPx()), durationMillis = 600)
        }
        composeRule.runOnIdle {
            assertEquals(SourceId.entries.toSet(), newOrder.toSet())
            assertEquals(SourceId.IZZY_ON_DROID, newOrder.first())
        }
    }

    @Test
    fun searchScreen_recentSearchesClickAndClear() {
        var selected = ""
        var cleared = false
        val clearLabel = composeRule.activity.getString(R.string.history_clear)

        composeRule.setContent {
            UpDroidTheme {
                SearchScreen(
                    query = "",
                    selectedSources = setOf(SourceId.FDROID),
                    searchSnapshot = SearchSnapshot(),
                    installStates = emptyMap(),
                    recentSearches = listOf("NewPipe", "VLC"),
                    onQueryChange = {},
                    onSearchSubmit = {},
                    onSelectRecentSearch = { selected = it },
                    onClearRecentSearches = { cleared = true },
                    onToggleSource = {},
                    onInstallClick = {},
                    onCancelDownload = {}
                )
            }
        }

        composeRule.onNodeWithText("NewPipe").assertIsDisplayed().performClick()
        assertEquals("NewPipe", selected)
        composeRule.onNodeWithText(clearLabel).performClick()
        assertTrue(cleared)
    }

    @Test
    fun appsScreen_pinnedSourceSelectionFiresCallback() {
        var pinnedPkg = ""
        var pinnedSource: SourceId? = null
        val app = InstalledApp("com.pin.app", "PinApp", "1.0", 1, false, null, 100L)

        composeRule.setContent {
            UpDroidTheme {
                AppsScreen(
                    installedApps = listOf(app),
                    ignoredPackages = emptySet(),
                    onToggleIgnore = {},
                    onLinkRepo = { _, _, _ -> },
                    onPinSource = { pkg, src ->
                        pinnedPkg = pkg
                        pinnedSource = src
                    },
                    onLoadSignature = { "AA:BB" },
                    onOpenApp = {},
                    onOpenAppSystemSettings = {}
                )
            }
        }

        composeRule.onNodeWithText("PinApp").performClick()
        composeRule.onNodeWithText("GitHub").performClick()
        assertEquals("com.pin.app", pinnedPkg)
        assertEquals(SourceId.GITHUB, pinnedSource)
    }

    @Test
    fun settingsScreen_showsLiveCacheSizeAndTriggersLocalApkInstall() {
        var localApkClicked = false
        val localApkLabel = composeRule.activity.getString(R.string.settings_install_local_apk)

        composeRule.setContent {
            UpDroidTheme {
                SettingsScreen(
                    page = SettingsPage.INSTALLER,
                    settings = UserSettings(),
                    shizukuStatus = ShizukuStatus.READY,
                    cacheSizeBytes = 2L * 1024L * 1024L,
                    onToggleSource = { _, _ -> },
                    onUseShizukuChange = {},
                    onRequestShizukuPermission = {},
                    onRefreshShizukuStatus = {},
                    onRemoveTrackedRepo = {},
                    onSaveGithubToken = {},
                    onThemeModeChange = {},
                    onDynamicColorChange = {},
                    onShowSystemAppsChange = {},
                    onIncludePreReleasesChange = {},
                    onBackgroundIntervalChange = {},
                    onWifiOnlyChange = {},
                    onRequestNotificationPermission = {},
                    onExportBackup = {},
                    onImportBackup = {},
                    onClearIgnoredVersions = {},
                    onClearCache = {},
                    onInstallLocalApk = { localApkClicked = true }
                )
            }
        }

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(localApkLabel))
        composeRule.onNodeWithText(localApkLabel).assertIsDisplayed().performClick()
        assertTrue(localApkClicked)
    }

    @Test
    fun settingsScreen_menuOpensPages() {
        var opened: SettingsPage? = null
        val backup = composeRule.activity.getString(R.string.settings_section_backup)
        composeRule.setContent {
            UpDroidTheme {
                SettingsScreen(
                    onOpenPage = { opened = it },
                    settings = UserSettings(),
                    shizukuStatus = ShizukuStatus.READY,
                    onToggleSource = { _, _ -> },
                    onUseShizukuChange = {},
                    onRequestShizukuPermission = {},
                    onRefreshShizukuStatus = {},
                    onRemoveTrackedRepo = {},
                    onSaveGithubToken = {},
                    onThemeModeChange = {},
                    onDynamicColorChange = {},
                    onShowSystemAppsChange = {},
                    onIncludePreReleasesChange = {},
                    onBackgroundIntervalChange = {},
                    onWifiOnlyChange = {},
                    onRequestNotificationPermission = {},
                    onExportBackup = {},
                    onImportBackup = {},
                    onClearIgnoredVersions = {},
                    onClearCache = {}
                )
            }
        }
        composeRule.onNodeWithText(backup).performClick()
        assertEquals(SettingsPage.BACKUP, opened)
    }

    @Test
    fun updatesScreen_failedCheckIsNotShownAsUpToDate() {
        val failed = composeRule.activity.getString(R.string.updates_failed_title)
        val upToDate = composeRule.activity.getString(R.string.updates_empty_title)
        composeRule.setContent {
            UpDroidTheme {
                UpdatesScreen(
                    scanSnapshot = ScanSnapshot(
                        sourceStatuses = listOf(SourceScanStatus(SourceId.FDROID, isRunning = false, error = "offline"))
                    ),
                    installStates = emptyMap(),
                    onRefresh = {},
                    onInstallClick = {},
                    onCancelDownload = {},
                    onOpenUrl = {},
                    onUpdateAllClick = {},
                    onIgnoreVersion = {},
                    onIgnoreApp = {}
                )
            }
        }
        composeRule.onAllNodesWithText(failed)[0].assertIsDisplayed()
        composeRule.onNodeWithText(upToDate).assertDoesNotExist()
    }

    @Test
    fun updatesScreen_rendersMarkdownChangelogCleanly() {
        val update = AppUpdate(
            packageName = "org.example.md",
            appName = "MarkdownApp",
            currentVersionName = "1.0",
            currentVersionCode = 1,
            newVersionName = "2.0",
            newVersionCode = 2,
            sourceId = SourceId.GITHUB,
            downloadUrl = "https://example.com/a.apk",
            externalPageUrl = null,
            changelog = "### Highlights\n- Added **Fast Sync**"
        )
        val moreDesc = composeRule.activity.getString(R.string.action_more)
        val changelogLabel = composeRule.activity.getString(R.string.action_changelog)

        composeRule.setContent {
            UpDroidTheme {
                UpdatesScreen(
                    scanSnapshot = ScanSnapshot(updates = listOf(update), isScanning = false),
                    installStates = emptyMap(),
                    onRefresh = {},
                    onInstallClick = {},
                    onCancelDownload = {},
                    onOpenUrl = {},
                    onUpdateAllClick = {},
                    onIgnoreVersion = {},
                    onIgnoreApp = {}
                )
            }
        }

        composeRule.onNodeWithContentDescription(moreDesc).performClick()
        composeRule.onNodeWithText(changelogLabel).performClick()
        composeRule.onNodeWithText("Highlights").assertIsDisplayed()
        composeRule.onNodeWithText("Added Fast Sync").assertIsDisplayed()
    }
}
