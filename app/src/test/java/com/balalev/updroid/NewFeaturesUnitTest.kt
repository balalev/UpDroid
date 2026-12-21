package com.balalev.updroid

import androidx.compose.ui.input.key.Key
import com.balalev.updroid.domain.model.CustomFDroidRepo
import com.balalev.updroid.domain.model.InstallTaskState
import com.balalev.updroid.domain.model.InstalledApp
import com.balalev.updroid.domain.model.SearchResult
import com.balalev.updroid.domain.model.SourceId
import com.balalev.updroid.installer.ApkExporter
import com.balalev.updroid.ui.KeyboardShortcutHandler
import com.balalev.updroid.ui.ShortcutAction
import com.balalev.updroid.ui.screens.AppsFilter
import com.balalev.updroid.ui.screens.AppsListFilter
import com.balalev.updroid.ui.screens.AppsSortOrder
import com.balalev.updroid.ui.screens.SearchActionResolver
import com.balalev.updroid.ui.screens.SearchCardAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewFeaturesUnitTest {

    @Test
    fun fdroidPresetsAreValidUniqueHttpsRepos() {
        val presets = CustomFDroidRepo.PRESETS
        assertTrue(presets.size >= 5)
        assertEquals(presets.size, presets.map { it.url }.toSet().size)
        assertTrue(presets.all { it.name.isNotBlank() && it.url.startsWith("https://") })
        assertTrue(presets.any { it.name == "microG" })
    }

    @Test
    fun appsListFilter_filtersByAllCategoriesAndSorts() {
        val apps = listOf(
            InstalledApp("com.a", "Zeta", "1.0", 1, isSystemApp = false, installerPackage = null, lastUpdateTime = 300L),
            InstalledApp("com.b", "Alpha", "1.0", 1, isSystemApp = false, installerPackage = null, lastUpdateTime = 100L),
            InstalledApp("com.sys", "SysTool", "1.0", 1, isSystemApp = true, installerPackage = null, lastUpdateTime = 200L)
        )
        val ignored = setOf("com.a")
        val linked = setOf("com.b")

        assertEquals(
            listOf("Alpha", "SysTool", "Zeta"),
            AppsListFilter.filterAndSort(apps, ignored, linked, "", AppsFilter.ALL, AppsSortOrder.NAME).map { it.name }
        )
        assertEquals(
            listOf("Zeta", "SysTool", "Alpha"),
            AppsListFilter.filterAndSort(apps, ignored, linked, "", AppsFilter.ALL, AppsSortOrder.RECENTLY_UPDATED).map { it.name }
        )
        assertEquals(
            listOf("com.a"),
            AppsListFilter.filterAndSort(apps, ignored, linked, "", AppsFilter.IGNORED, AppsSortOrder.NAME).map { it.packageName }
        )
        assertEquals(
            listOf("com.b"),
            AppsListFilter.filterAndSort(apps, ignored, linked, "", AppsFilter.LINKED, AppsSortOrder.NAME).map { it.packageName }
        )
        assertEquals(
            listOf("com.sys"),
            AppsListFilter.filterAndSort(apps, ignored, linked, "", AppsFilter.SYSTEM, AppsSortOrder.NAME).map { it.packageName }
        )
    }

    @Test
    fun searchActionResolver_returnsUpdateForOutdatedInstalledApp() {
        val installed = InstalledApp("org.vlc", "VLC", "3.6.0", 360, false, null, 0L)
        val newerDirect = SearchResult("org.vlc", "VLC", "", "3.7.0", 370, SourceId.FDROID, "https://a.apk", null)
        val sameVersion = SearchResult("org.vlc", "VLC", "", "3.6.0", 360, SourceId.FDROID, "https://a.apk", null)
        val newerExternal = newerDirect.copy(downloadUrl = null, externalPageUrl = "https://page")

        assertEquals(SearchCardAction.UPDATE, SearchActionResolver.resolve(newerDirect, installed, InstallTaskState.Idle))
        assertEquals(SearchCardAction.OPEN_APP, SearchActionResolver.resolve(sameVersion, installed, InstallTaskState.Idle))
        assertEquals(SearchCardAction.OPEN_EXTERNAL, SearchActionResolver.resolve(newerExternal, installed, InstallTaskState.Idle))
        assertEquals(SearchCardAction.INSTALL, SearchActionResolver.resolve(newerDirect, null, InstallTaskState.Idle))
        assertEquals(SearchCardAction.OPEN_EXTERNAL, SearchActionResolver.resolve(newerExternal, null, InstallTaskState.Idle))
        assertEquals(SearchCardAction.OPEN_APP, SearchActionResolver.resolve(newerDirect, null, InstallTaskState.Success))
    }

    @Test
    fun apkExporter_buildsSafeFileNames() {
        assertEquals("VLC_Player-3.7.0.apk", ApkExporter.buildSafeFileName("VLC Player", "3.7.0", false))
        assertEquals("My_App-1.2.3.apks", ApkExporter.buildSafeFileName("My/App?", "1.2.3", true))
        assertEquals("app-latest.apk", ApkExporter.buildSafeFileName("   ", "", false))
    }

    @Test
    fun keyboardShortcutHandler_resolvesCtrlShortcutsOnly() {
        assertEquals(ShortcutAction.REFRESH, KeyboardShortcutHandler.resolve(true, Key.R))
        assertEquals(ShortcutAction.SEARCH, KeyboardShortcutHandler.resolve(true, Key.F))
        assertNull(KeyboardShortcutHandler.resolve(false, Key.R))
        assertNull(KeyboardShortcutHandler.resolve(false, Key.F))
        assertNull(KeyboardShortcutHandler.resolve(true, Key.A))
    }
}
