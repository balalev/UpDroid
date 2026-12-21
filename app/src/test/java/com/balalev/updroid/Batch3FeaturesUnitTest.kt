package com.balalev.updroid

import com.balalev.updroid.data.InstalledAppsProvider
import com.balalev.updroid.data.prefs.PreferencesRepository
import com.balalev.updroid.data.prefs.UserSettings
import com.balalev.updroid.data.source.AppSource
import com.balalev.updroid.data.source.SourceContext
import com.balalev.updroid.domain.UpdateEngine
import com.balalev.updroid.domain.model.AppUpdate
import com.balalev.updroid.domain.model.InstalledApp
import com.balalev.updroid.domain.model.SearchResult
import com.balalev.updroid.domain.model.SourceId
import com.balalev.updroid.ui.AppLanguage
import com.balalev.updroid.ui.LaunchShortcutTarget
import com.balalev.updroid.ui.ShortcutIntentResolver
import com.balalev.updroid.ui.components.MarkdownBlock
import com.balalev.updroid.ui.components.MarkdownParser
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class Batch3FeaturesUnitTest {

    @Test
    fun recentSearchMerge_deduplicatesAndCapsAtMaxSize() {
        val initial = listOf("vlc", "firefox", "signal")
        val merged = PreferencesRepository.mergeRecentSearch(initial, "Firefox")
        assertEquals(listOf("Firefox", "vlc", "signal"), merged)

        val shortIgnored = PreferencesRepository.mergeRecentSearch(initial, "a")
        assertEquals(initial, shortIgnored)

        val many = (1..10).map { "app$it" }
        val capped = PreferencesRepository.mergeRecentSearch(many, "newapp", maxSize = 8)
        assertEquals(8, capped.size)
        assertEquals("newapp", capped.first())
    }

    @Test
    fun markdownParser_parsesHeadingsBulletsParagraphsAndInlineStyles() {
        val raw = """
            ### What's New
            - Added **Dark Mode** support
            * Fixed `NullPointerException` crash
            Plain summary line
        """.trimIndent()

        val blocks = MarkdownParser.parse(raw)
        assertEquals(4, blocks.size)
        assertEquals(MarkdownBlock.Heading(3, "What's New"), blocks[0])
        assertEquals(MarkdownBlock.Bullet("Added **Dark Mode** support"), blocks[1])
        assertEquals(MarkdownBlock.Bullet("Fixed `NullPointerException` crash"), blocks[2])
        assertEquals(MarkdownBlock.Paragraph("Plain summary line"), blocks[3])

        val annotated = MarkdownParser.parseInlineAnnotated("Added **Dark Mode** and `code`")
        assertEquals("Added Dark Mode and code", annotated.text)
        assertEquals(2, annotated.spanStyles.size)
    }

    @Test
    fun updateEngine_respectsPinnedAppSource() = runTest {
        val app = InstalledApp("org.videolan.vlc", "VLC", "3.6.0", 360, false, null, 0L)
        val provider = object : InstalledAppsProvider {
            override suspend fun getInstalledApps(includeSystemApps: Boolean) = listOf(app)
            override fun getDeviceAbis() = listOf("arm64-v8a")
        }
        val aptoide = object : AppSource {
            override val sourceId = SourceId.APTOIDE
            override suspend fun checkUpdates(apps: List<InstalledApp>, context: SourceContext) = listOf(
                AppUpdate(app.packageName, app.name, "3.6.0", 360, "3.9.0", 390, SourceId.APTOIDE, "https://a/vlc.apk", null)
            )
            override suspend fun search(query: String, context: SourceContext) = emptyList<SearchResult>()
        }
        val fdroid = object : AppSource {
            override val sourceId = SourceId.FDROID
            override suspend fun checkUpdates(apps: List<InstalledApp>, context: SourceContext) = listOf(
                AppUpdate(app.packageName, app.name, "3.6.0", 360, "3.7.0", 370, SourceId.FDROID, "https://f/vlc.apk", null)
            )
            override suspend fun search(query: String, context: SourceContext) = emptyList<SearchResult>()
        }

        val engine = UpdateEngine(provider, listOf(aptoide, fdroid), File(System.getProperty("java.io.tmpdir") ?: "."))
        val snap = engine.scanForUpdates(
            UserSettings(
                enabledSources = setOf(SourceId.APTOIDE, SourceId.FDROID),
                pinnedAppSources = mapOf(app.packageName to SourceId.FDROID)
            )
        ).last()

        assertEquals(1, snap.updates.size)
        assertEquals(SourceId.FDROID, snap.updates.single().sourceId)
        assertEquals("3.7.0", snap.updates.single().newVersionName)
    }

    @Test
    fun cacheDirectorySize_sumsNestedFilesAndHandlesMissingDir() {
        val tempRoot = Files.createTempDirectory("updroid_cache_test").toFile()
        try {
            val nested = File(tempRoot, "sub").apply { mkdirs() }
            File(tempRoot, "a.bin").writeBytes(ByteArray(1200))
            File(nested, "b.bin").writeBytes(ByteArray(800))
            assertEquals(2000L, UpdateEngine.calculateDirectorySize(tempRoot))
            assertEquals(0L, UpdateEngine.calculateDirectorySize(File(tempRoot, "nonexistent")))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun appLanguageAndShortcutResolversWorkAccurately() {
        assertEquals(AppLanguage.HUNGARIAN, AppLanguage.fromTag("hu-HU"))
        assertEquals(AppLanguage.GERMAN, AppLanguage.fromTag("de"))
        assertEquals(AppLanguage.PORTUGUESE, AppLanguage.fromTag("pt-BR"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("en_US".replace('_', '-')))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag(""))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag("fr"))

        assertEquals(
            LaunchShortcutTarget.CHECK_UPDATES,
            ShortcutIntentResolver.resolve(ShortcutIntentResolver.ACTION_CHECK_UPDATES)
        )
        assertEquals(
            LaunchShortcutTarget.SEARCH,
            ShortcutIntentResolver.resolve(ShortcutIntentResolver.ACTION_SEARCH)
        )
        assertEquals(null, ShortcutIntentResolver.resolve("android.intent.action.MAIN"))
    }
}
