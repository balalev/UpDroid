package com.balalev.updroid

import com.balalev.updroid.data.InstalledAppsProvider
import com.balalev.updroid.data.prefs.UserSettings
import com.balalev.updroid.data.source.AppSource
import com.balalev.updroid.data.source.GitHubRateLimitException
import com.balalev.updroid.data.source.SourceContext
import com.balalev.updroid.domain.UpdateEngine
import com.balalev.updroid.domain.model.AppUpdate
import com.balalev.updroid.domain.model.CustomFDroidRepo
import com.balalev.updroid.domain.model.InstalledApp
import com.balalev.updroid.domain.model.SearchResult
import com.balalev.updroid.domain.model.SourceId
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UpdateEngineTest {

    private class FakeInstalledAppsProvider(
        private val apps: List<InstalledApp>,
        private val abis: List<String> = listOf("arm64-v8a")
    ) : InstalledAppsProvider {
        override suspend fun getInstalledApps(includeSystemApps: Boolean): List<InstalledApp> =
            if (includeSystemApps) apps else apps.filterNot { it.isSystemApp }

        override fun getDeviceAbis(): List<String> = abis
    }

    private class FakeAppSource(
        override val sourceId: SourceId,
        private val updatesBlock: suspend (List<InstalledApp>, SourceContext) -> List<AppUpdate> = { _, _ -> emptyList() },
        private val searchBlock: suspend (String, SourceContext) -> List<SearchResult> = { _, _ -> emptyList() }
    ) : AppSource {
        override suspend fun checkUpdates(apps: List<InstalledApp>, context: SourceContext): List<AppUpdate> =
            updatesBlock(apps, context)

        override suspend fun search(query: String, context: SourceContext): List<SearchResult> =
            searchBlock(query, context)
    }

    private val sampleApps = listOf(
        InstalledApp("com.example.alpha", "Alpha", "1.0", 1, false, null, 0L),
        InstalledApp("com.balalev.updroid", "UpDroid", "0.1.2", 3, false, null, 0L),
        InstalledApp("com.example.sys", "SystemTool", "1.0", 1, true, null, 0L)
    )

    @Test
    fun scanForUpdates_pinsSelfUpdateFirstAndFiltersIgnored() = runTest {
        val fdroid = FakeAppSource(
            sourceId = SourceId.FDROID,
            updatesBlock = { apps, _ ->
                apps.filter { it.packageName == "com.example.alpha" }.map {
                    AppUpdate(it.packageName, it.name, "1.0", 1, "2.0", 2, SourceId.FDROID, "https://f/a.apk", null)
                }
            }
        )
        val github = FakeAppSource(
            sourceId = SourceId.GITHUB,
            updatesBlock = { apps, _ ->
                apps.filter { it.packageName == UpdateEngine.SELF_PACKAGE_NAME }.map {
                    AppUpdate(it.packageName, it.name, "0.1.2", 3, "0.2.0", 5, SourceId.GITHUB, "https://g/u.apk", null)
                }
            }
        )

        val engine = UpdateEngine(
            installedAppsRepo = FakeInstalledAppsProvider(sampleApps),
            sources = listOf(fdroid, github),
            cacheDir = File(System.getProperty("java.io.tmpdir"))
        )

        val snap = engine.scanForUpdates(
            UserSettings(enabledSources = setOf(SourceId.FDROID, SourceId.GITHUB))
        ).last()

        assertFalse(snap.isScanning)
        assertEquals(2, snap.updates.size)
        assertEquals(UpdateEngine.SELF_PACKAGE_NAME, snap.updates[0].packageName)
        assertEquals("com.example.alpha", snap.updates[1].packageName)

        // Now ignore com.example.alpha
        val filtered = engine.scanForUpdates(
            UserSettings(
                enabledSources = setOf(SourceId.FDROID, SourceId.GITHUB),
                ignoredPackages = setOf("com.example.alpha")
            )
        ).last()
        assertEquals(1, filtered.updates.size)
        assertEquals(UpdateEngine.SELF_PACKAGE_NAME, filtered.updates.single().packageName)
    }

    @Test
    fun scanForUpdates_propagatesGitHubRateLimitError() = runTest {
        val github = FakeAppSource(
            sourceId = SourceId.GITHUB,
            updatesBlock = { _, _ -> throw GitHubRateLimitException() }
        )
        val engine = UpdateEngine(
            installedAppsRepo = FakeInstalledAppsProvider(sampleApps),
            sources = listOf(github),
            cacheDir = File(System.getProperty("java.io.tmpdir"))
        )

        val snap = engine.scanForUpdates(
            UserSettings(enabledSources = setOf(SourceId.GITHUB))
        ).last()

        assertFalse(snap.isScanning)
        val status = snap.sourceStatuses.single()
        assertEquals(SourceId.GITHUB, status.sourceId)
        assertEquals(GitHubRateLimitException.ERROR_CODE, status.error)
    }

    @Test
    fun scanForUpdates_mergesCustomFDroidRepos() = runTest {
        val customUpdate = AppUpdate(
            packageName = "com.example.alpha",
            appName = "Alpha",
            currentVersionName = "1.0",
            currentVersionCode = 1,
            newVersionName = "3.0",
            newVersionCode = 3,
            sourceId = SourceId.FDROID,
            downloadUrl = "https://custom.repo/alpha.apk",
            externalPageUrl = null
        )
        val engine = UpdateEngine(
            installedAppsRepo = FakeInstalledAppsProvider(sampleApps),
            sources = listOf(FakeAppSource(SourceId.FDROID)),
            cacheDir = File(System.getProperty("java.io.tmpdir")),
            customFDroidSourceFactory = { _ ->
                FakeAppSource(SourceId.FDROID, updatesBlock = { _, _ -> listOf(customUpdate) })
            }
        )

        val snap = engine.scanForUpdates(
            UserSettings(
                enabledSources = setOf(SourceId.FDROID),
                customFDroidRepos = listOf(CustomFDroidRepo("MyRepo", "https://custom.repo/fdroid/repo"))
            )
        ).last()

        assertFalse(snap.isScanning)
        assertEquals(1, snap.updates.size)
        assertEquals("3.0", snap.updates.single().newVersionName)
    }

    @Test
    fun deduplicateUpdates_respectsSourcePriorityAndDirectDownload() {
        val fromAptoide = AppUpdate(
            "org.videolan.vlc", "VLC", "3.6.0", 360, "3.7.0", 370,
            SourceId.APTOIDE, "https://aptoide/vlc.apk", null
        )
        val fromGitHub = fromAptoide.copy(
            sourceId = SourceId.GITHUB,
            downloadUrl = "https://github/vlc.apk"
        )
        val browserOnly = fromAptoide.copy(
            sourceId = SourceId.FDROID,
            downloadUrl = null
        )

        val githubPreferred = UpdateEngine.deduplicateUpdates(
            listOf(fromAptoide, fromGitHub),
            sourcePriority = listOf(SourceId.GITHUB, SourceId.APTOIDE)
        )
        assertEquals(SourceId.GITHUB, githubPreferred.single().sourceId)

        val aptoidePreferred = UpdateEngine.deduplicateUpdates(
            listOf(fromAptoide, fromGitHub),
            sourcePriority = listOf(SourceId.APTOIDE, SourceId.GITHUB)
        )
        assertEquals(SourceId.APTOIDE, aptoidePreferred.single().sourceId)

        // Direct download beats browser-only even if browser-only has higher priority
        val directWins = UpdateEngine.deduplicateUpdates(
            listOf(browserOnly, fromAptoide),
            sourcePriority = listOf(SourceId.FDROID, SourceId.APTOIDE)
        )
        assertEquals(SourceId.APTOIDE, directWins.single().sourceId)
    }

    @Test
    fun searchApps_ranksExactAndPrefixAndDirectDownloadFirst() = runTest {
        val source = FakeAppSource(
            sourceId = SourceId.FDROID,
            searchBlock = { _, _ ->
                listOf(
                    SearchResult("pkg.other", "My VLC Remote", "", "1.0", 1, SourceId.FDROID, "https://a.apk", null),
                    SearchResult("pkg.prefix", "VLC Player", "", "2.0", 2, SourceId.FDROID, "https://b.apk", null),
                    SearchResult("pkg.exact", "VLC", "", "3.0", 3, SourceId.FDROID, "https://c.apk", null)
                )
            }
        )
        val engine = UpdateEngine(
            installedAppsRepo = FakeInstalledAppsProvider(emptyList()),
            sources = listOf(source),
            cacheDir = File(System.getProperty("java.io.tmpdir"))
        )

        val snap = engine.searchApps("vlc", setOf(SourceId.FDROID), UserSettings()).last()
        assertFalse(snap.isSearching)
        assertEquals(listOf("VLC", "VLC Player", "My VLC Remote"), snap.results.map { it.name })
    }

    @Test
    fun searchApps_ignoresQueriesShorterThanTwoChars() = runTest {
        val engine = UpdateEngine(
            installedAppsRepo = FakeInstalledAppsProvider(emptyList()),
            sources = listOf(FakeAppSource(SourceId.FDROID)),
            cacheDir = File(System.getProperty("java.io.tmpdir"))
        )
        val snap = engine.searchApps("a", setOf(SourceId.FDROID), UserSettings()).last()
        assertTrue(snap.results.isEmpty())
        assertFalse(snap.isSearching)
    }
}
