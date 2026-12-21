package com.balalev.updroid

import com.balalev.updroid.data.InstalledAppsProvider
import com.balalev.updroid.data.prefs.UserSettings
import com.balalev.updroid.data.source.AppSource
import com.balalev.updroid.data.source.FDroidRepoSource
import com.balalev.updroid.data.source.GitHubSource
import com.balalev.updroid.data.source.SourceContext
import com.balalev.updroid.data.source.localizedValue
import com.balalev.updroid.domain.ScanSnapshot
import com.balalev.updroid.domain.SearchGrouping
import com.balalev.updroid.domain.UpdateEngine
import com.balalev.updroid.domain.model.AppUpdate
import com.balalev.updroid.domain.model.CustomFDroidRepo
import com.balalev.updroid.domain.model.InstalledApp
import com.balalev.updroid.domain.model.SearchResult
import com.balalev.updroid.domain.model.SourceId
import com.balalev.updroid.domain.model.SourceScanStatus
import com.balalev.updroid.installer.ApkExporter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.util.Locale
import java.util.zip.ZipFile

class ReliabilityTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    private val app = InstalledApp("org.example", "Example", "1.0", 1, false, null, 0L)

    private fun client(respond: (Request) -> Triple<Int, String, String?>) = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val (code, body, etag) = respond(chain.request())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("")
                .apply { if (etag != null) header("ETag", etag) }
                .body(body.toResponseBody()).build()
        }.build()

    private fun context(force: Boolean = false, preReleases: Boolean = false, onFailure: (Throwable) -> Unit = {}) =
        SourceContext(listOf("arm64-v8a"), 35, emptyList(), "", preReleases, force, onFailure)

    private fun index(pkg: String, code: Int) = """
        {"repo":{"x":[1,2]},"packages":{"$pkg":{
          "metadata":{"name":{"de":"Beispiel","en-US":"Example"},"icon":{"en-US":{"name":"/i.png","size":3}}},
          "versions":{"hash1":{"file":{"name":"/a.apk","size":9},"whatsNew":{"en-US":"News"},
            "manifest":{"versionName":"$code.0","versionCode":$code}}}}}}
    """.trimIndent()

    private fun fdroid(http: OkHttpClient, key: String = "fdroid") =
        FDroidRepoSource(SourceId.FDROID, "https://repo.example/repo", tmp.root, http, json, key)

    @Test
    fun fdroidIndexIsParsedAndForcedRefreshIsConditional() = runTest {
        val sentEtags = mutableListOf<String?>()
        val source = fdroid(client { req ->
            sentEtags += req.header("If-None-Match")
            if (req.header("If-None-Match") == "\"v1\"") Triple(304, "", null)
            else Triple(200, index("org.example", 2), "\"v1\"")
        })

        val update = source.checkUpdates(listOf(app), context()).single()
        assertEquals("2.0", update.newVersionName)
        assertEquals("News", update.changelog)
        assertEquals("https://repo.example/repo/a.apk", update.downloadUrl)
        assertEquals("https://repo.example/repo/i.png", update.iconUrl)

        assertEquals(1, source.checkUpdates(listOf(app), context(force = true)).size)
        assertEquals(listOf(null, "\"v1\""), sentEtags)
    }

    @Test
    fun repositoriesWithDifferentKeysDoNotOverwriteEachOther() = runTest {
        val main = fdroid(client { Triple(200, index("org.example", 2), null) })
        val custom = fdroid(client { Triple(200, index("org.other", 9), null) }, key = "custom_1")
        main.checkUpdates(listOf(app), context())
        custom.checkUpdates(listOf(app), context())

        val restarted = fdroid(client { throw IOException("offline") })
        assertEquals("2.0", restarted.checkUpdates(listOf(app), context()).single().newVersionName)
    }

    @Test
    fun staleIndexIsUsedButFailureIsReported() = runTest {
        fdroid(client { Triple(200, index("org.example", 2), null) }).checkUpdates(listOf(app), context())
        val failures = mutableListOf<Throwable>()
        val offline = fdroid(client { throw IOException("offline") })
        assertEquals(1, offline.checkUpdates(listOf(app), context(force = true) { failures += it }).size)
        assertEquals("offline", failures.single().message)
    }

    @Test
    fun localizedValueFollowsLanguageWithEnglishFallback() {
        val texts = mapOf("hu" to "magyar", "en-US" to "english", "pt-BR" to "português")
        assertEquals("english", texts.localizedValue(Locale.GERMANY))
        assertEquals("magyar", texts.localizedValue(Locale.forLanguageTag("hu-HU")))
        assertEquals("português", texts.localizedValue(Locale.forLanguageTag("pt")))
    }

    @Test
    fun githubOffersPreReleasesOnlyWhenEnabled() = runTest {
        fun release(tag: String, pre: Boolean) =
            """{"tag_name":"$tag","prerelease":$pre,"assets":[{"name":"a.apk","browser_download_url":"https://x/$tag.apk"}]}"""
        val source = GitHubSource(client { req ->
            if (req.url.encodedPath.endsWith("/latest")) Triple(200, release("v2.0", false), null)
            else Triple(200, "[${release("v3.0-beta1", true)},${release("v2.0", false)}]", null)
        }, json)
        val newPipe = app.copy(packageName = "org.schabi.newpipe")
        assertEquals("2.0", source.checkUpdates(listOf(newPipe), context()).single().newVersionName)
        assertEquals(
            "3.0-beta1",
            source.checkUpdates(listOf(newPipe), context(preReleases = true)).single().newVersionName
        )
    }

    private class FakeSource(
        override val sourceId: SourceId,
        val check: suspend (SourceContext) -> List<AppUpdate>
    ) : AppSource {
        override suspend fun checkUpdates(apps: List<InstalledApp>, context: SourceContext) = check(context)
        override suspend fun search(query: String, context: SourceContext): List<SearchResult> =
            throw IOException("offline")
    }

    private fun engine(vararg sources: AppSource, custom: AppSource? = null) = UpdateEngine(
        object : InstalledAppsProvider {
            override suspend fun getInstalledApps(includeSystemApps: Boolean) = listOf(app)
            override fun getDeviceAbis() = listOf("arm64-v8a")
        },
        sources.toList(), tmp.root, { custom }
    )

    @Test
    fun failuresAreVisibleInScanAndSearch() = runTest {
        val engine = engine(
            FakeSource(SourceId.FDROID) { throw OutOfMemoryError("heap") },
            FakeSource(SourceId.APTOIDE) { it.reportFailure(IOException("offline")); emptyList() },
            FakeSource(SourceId.GITLAB) { emptyList() }
        )
        val settings = UserSettings(enabledSources = SourceId.entries.toSet())
        val snapshot = engine.scanForUpdates(settings).last()
        assertEquals(setOf(SourceId.FDROID, SourceId.APTOIDE), snapshot.failedSources.map { it.sourceId }.toSet())
        assertTrue(snapshot.isInconclusive)

        val search = engine.searchApps("example", setOf(SourceId.GITLAB), settings).last()
        assertEquals(setOf(SourceId.GITLAB), search.failedSources)
    }

    @Test
    fun oneFailureAmongManyIsNotInconclusive() {
        val statuses = SourceId.entries.map {
            SourceScanStatus(it, isRunning = false, error = "HTTP 429".takeIf { _ -> it == SourceId.APKMIRROR })
        }
        assertFalse(ScanSnapshot(sourceStatuses = statuses).isInconclusive)
    }

    @Test
    fun scanStaysRunningUntilMainFDroidFinishesAfterCustomRepo() = runTest {
        val engine = engine(
            FakeSource(SourceId.FDROID) { delay(1_000); emptyList() },
            custom = FakeSource(SourceId.FDROID) { emptyList() }
        )
        val snapshots = engine.scanForUpdates(
            UserSettings(
                enabledSources = setOf(SourceId.FDROID),
                customFDroidRepos = listOf(CustomFDroidRepo("c", "https://c"))
            )
        ).toList()
        assertEquals(listOf(true, true, false), snapshots.map { it.isScanning })
    }

    @Test
    fun searchResultsAreGroupedByAppWithPreferredSourceFirst() {
        fun result(pkg: String, source: SourceId, url: String? = "https://x") =
            SearchResult(pkg, pkg, "", "1.0", 1, source, url, null)
        val groups = SearchGrouping.group(
            listOf(
                result("b", SourceId.APTOIDE), result("a", SourceId.GITHUB),
                result("b", SourceId.FDROID), result("b", SourceId.APKMIRROR, url = null)
            ),
            listOf(SourceId.APKMIRROR, SourceId.FDROID, SourceId.APTOIDE, SourceId.GITHUB)
        )
        assertEquals(listOf("b", "a"), groups.map { it.packageName })
        assertEquals(
            listOf(SourceId.FDROID, SourceId.APTOIDE, SourceId.APKMIRROR),
            groups.first().offers.map { it.sourceId }
        )
    }

    @Test
    fun exportedBundleContainsBaseAndSplits() {
        val base = tmp.newFile("whatever.apk").apply { writeText("base") }
        val split = tmp.newFile("split_config.hu.apk").apply { writeText("hu") }
        val target = tmp.newFile("out.apks")
        ApkExporter.writeBundle(base, listOf(split), target)
        ZipFile(target).use { zip ->
            assertEquals(
                mapOf("base.apk" to "base", "split_config.hu.apk" to "hu"),
                zip.entries().toList().associate { it.name to zip.getInputStream(it).reader().readText() }
            )
        }
    }
}
